package cn.funthrive.gravbit.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.voice.CallProblem
import cn.funthrive.gravbit.voice.SpokenSentences
import cn.funthrive.gravbit.voice.VoiceMedia
import cn.funthrive.gravbit.voice.VoiceTurnMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

internal enum class CallStage { READY, LISTEN, VOICE, RECOGNIZE, ANSWER, READ, MUTED, ERROR }

/** The dialog outlives the empty composer when the first voice turn creates a conversation. */
internal object VoiceCalls {
    var current by mutableStateOf<VoiceConversation?>(null)
        private set
    private var suppressAutoReadFor: String? = null

    fun open(factory: (Boolean) -> VoiceTurnMedia = ::VoiceMedia) {
        if (current == null && AppChat.streamingId == null && !localHistoryOnly) {
            TtsHelper.stop()
            current = VoiceConversation(AppChat.accountScope, AppChat.activeId, factory)
        }
    }

    fun close(call: VoiceConversation) {
        if (call !== current) return
        current = null
        call.release()
    }

    fun claimReply(id: String) { suppressAutoReadFor = id }
    fun allowOrdinaryRead(completed: String?): Boolean {
        val suppressed = suppressAutoReadFor != null && suppressAutoReadFor == completed
        if (suppressed) suppressAutoReadFor = null
        return !suppressed && current == null
    }
}

internal class VoiceConversation(
    private val owner: String,
    private var sessionId: String?,
    private val mediaFactory: (Boolean) -> VoiceTurnMedia,
) {
    private val byok = ByokStore.isByok
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var turn: Job? = null
    private var media: VoiceTurnMedia? = null
    private var generation = 0
    private var awaiting: String? = null
    var stage by mutableStateOf(CallStage.READY)
        private set
    var muted by mutableStateOf(false)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var caption by mutableStateOf("")
        private set
    var problem by mutableStateOf<CallProblem?>(null)
        private set
    var started by mutableStateOf(0L)
        private set

    fun belongsHere() = owner == AppChat.accountScope && sessionId == AppChat.activeId &&
        Session.screen == Screen.Home && byok == ByokStore.isByok && !localHistoryOnly

    private fun cancelTurn() {
        generation++
        turn?.cancel()
        turn = null
        media?.cancel()
        media = null
        level = 0f
    }

    fun release() {
        cancelTurn()
        scope.cancel()
    }

    fun fail(issue: CallProblem) {
        cancelTurn()
        problem = issue
        stage = CallStage.ERROR
    }

    fun toggleMute() {
        muted = !muted
        if (muted && stage in setOf(CallStage.LISTEN, CallStage.VOICE, CallStage.RECOGNIZE)) {
            cancelTurn()
            stage = CallStage.MUTED
        } else if (!muted && stage == CallStage.MUTED) start()
    }

    fun submit() {
        if (stage == CallStage.VOICE) media?.submit = true
    }

    fun interrupt() {
        val mine = awaiting
        cancelTurn()
        if (mine != null && mine == AppChat.streamingId && belongsHere()) AppChat.stop()
        awaiting = null
        if (!muted) start(coolDown = true) else stage = CallStage.MUTED
    }

    fun start(coolDown: Boolean = false) {
        if (!belongsHere() || VoiceCalls.current !== this) return
        if (AppChat.streamingId != null) {
            fail(CallProblem("请等待当前回答完成", "Wait for the current response"))
            return
        }
        cancelTurn()
        muted = false
        problem = null
        stage = CallStage.LISTEN
        caption = ""
        if (started == 0L) started = SystemClock.elapsedRealtime()
        val epoch = generation
        turn = scope.launch {
            try {
                if (coolDown) delay(230)
                var emptyResults = 0
                while (isActive && epoch == generation && belongsHere()) {
                    if (muted) { stage = CallStage.MUTED; return@launch }
                    val audio = mediaFactory(byok)
                    media = audio
                    stage = CallStage.LISTEN
                    val wave = audio.listen { voiced, strength ->
                        scope.launch {
                            if (generation == epoch && media === audio && stage in setOf(CallStage.LISTEN, CallStage.VOICE)) {
                                stage = if (voiced) CallStage.VOICE else CallStage.LISTEN
                                level = strength
                            }
                        }
                    }
                    ensureActive()
                    stage = CallStage.RECOGNIZE
                    level = 0f
                    val text = audio.transcribe(wave)
                    ensureActive()
                    if (epoch != generation || !belongsHere()) return@launch
                    if (text.isBlank()) {
                        if (++emptyResults >= 2) throw CallProblem("没有听清，请重试", "Speech was unclear. Try again")
                        continue
                    }
                    emptyResults = 0
                    caption = text
                    stage = CallStage.ANSWER
                    val sent = withTimeoutOrNull(5 * 60_000L) { answer(text, audio); true }
                    if (sent == null) throw CallProblem("本轮等待超时，请查看会话", "Response timed out. Check your chat")
                    awaiting = null
                    audio.cancel()
                    media = null
                    delay(240)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: CallProblem) {
                if (generation == epoch) fail(e)
            } catch (_: SecurityException) {
                if (generation == epoch) fail(CallProblem("需要麦克风权限", "Microphone permission required"))
            } catch (_: LinkageError) {
                if (generation == epoch) fail(CallProblem("设备暂不支持语音检测", "Voice detection unavailable"))
            } catch (_: Exception) {
                if (generation == epoch) fail(when (stage) {
                    CallStage.LISTEN, CallStage.VOICE -> CallProblem("麦克风不可用", "Microphone unavailable")
                    CallStage.RECOGNIZE -> CallProblem("转写失败，请检查网络后重试", "Transcription failed. Check your connection")
                    CallStage.READ -> CallProblem("朗读中断，可在会话中查看回答", "Audio interrupted. Your reply is in the chat")
                    else -> CallProblem("本轮未完成，请检查会话", "Turn incomplete. Check your chat")
                })
            }
        }
    }

    private suspend fun answer(text: String, audio: VoiceTurnMedia) {
        if (AppChat.streamingId != null || !belongsHere()) throw CallProblem("会话已切换", "Conversation changed")
        val previous = AppChat.activeSession()?.messages?.lastOrNull()?.id
        AppChat.send(text, SettingsStore.model, SettingsStore.thinking, SettingsStore.search)
        val id = AppChat.activeId ?: throw CallProblem("未能发送，请重试", "Could not send")
        sessionId = id
        awaiting = id
        VoiceCalls.claimReply(id)
        val sentences = SpokenSentences()
        var spoken = false
        while (true) {
            coroutineContext.ensureActive()
            if (!belongsHere()) { VoiceCalls.close(this); return }
            val writing = AppChat.streamingId == id
            val reply = AppChat.activeSession()?.messages?.lastOrNull()
                ?.takeIf { it.id != previous && it.role == Role.ASSISTANT }
            if (reply == null) {
                if (!writing) throw CallProblem("本轮未发送，请重试", "Could not send this turn")
                delay(75)
                continue
            }
            if (!writing && reply.status != MsgStatus.FINISHED) {
                throw CallProblem("生成中断，可在会话中查看", "Response interrupted. Check the chat")
            }
            val body = Archive.replyText(reply)
            val part = sentences.next(body, !writing)
            if (part != null) {
                val clean = ChatSanitize.sanitize(part).trim()
                if (clean.isNotEmpty()) {
                    caption = clean
                    stage = CallStage.READ
                    audio.speak(clean)
                    spoken = true
                }
                continue
            }
            if (!writing) {
                if (!spoken) throw CallProblem("本次回答没有可朗读的正文", "No text to read in this reply")
                return
            }
            stage = CallStage.ANSWER
            delay(90)
        }
    }
}
