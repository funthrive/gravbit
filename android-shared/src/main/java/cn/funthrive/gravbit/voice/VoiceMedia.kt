package cn.funthrive.gravbit.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.SystemClock
import cn.funthrive.gravbit.BuildConfig
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.ByokTransport
import cn.funthrive.gravbit.net.Http
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class CallProblem(val zh: String, val en: String) : IOException(en)

internal interface VoiceTurnMedia {
    var submit: Boolean
    suspend fun listen(onMeter: (Boolean, Float) -> Unit): ByteArray
    suspend fun transcribe(wav: ByteArray): String
    suspend fun speak(text: String)
    fun cancel()
}

/** Resources belong to one turn. No files, system volume changes or background microphone. */
internal class VoiceMedia(private val byok: Boolean) : VoiceTurnMedia {
    private val cancelled = AtomicBoolean()
    private val connection = AtomicReference<HttpURLConnection?>()
    private val track = AtomicReference<AudioTrack?>()
    @Volatile override var submit = false

    override fun cancel() {
        if (!cancelled.compareAndSet(false, true)) return
        val output = track.getAndSet(null)
        val request = connection.getAndSet(null)
        if (output != null || request != null) {
            Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext) {
                runCatching { output?.pause(); output?.flush() }
                runCatching { request?.disconnect() }
            }
        }
    }

    private fun checkLive() {
        if (cancelled.get() || ByokStore.isByok != byok) throw CancellationException()
    }

    @SuppressLint("MissingPermission")
    override suspend fun listen(onMeter: (Boolean, Float) -> Unit): ByteArray = withContext(Dispatchers.IO) {
        checkLive()
        val rate = VoiceSegments.RATE
        val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum < 0) throw CallProblem("设备不支持此录音格式", "Microphone format unavailable")
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 2, 6400),
        )
        var aec: AcousticEchoCanceler? = null
        var noise: NoiseSuppressor? = null
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw CallProblem("麦克风不可用", "Microphone unavailable")
            aec = runCatching { AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
            noise = runCatching { NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
            WebRtcDetector().use { vad ->
                val clips = VoiceSegments()
                val frame = ShortArray(VoiceSegments.FRAME)
                val started = SystemClock.elapsedRealtime()
                var count = 0
                var lastMeter = 0L
                var lastFrame = started
                checkLive()
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw CallProblem("麦克风被占用", "Microphone is busy")
                }
                while (true) {
                    coroutineContext.ensureActive()
                    checkLive()
                    val now = SystemClock.elapsedRealtime()
                    if (!clips.speaking && now - started > 45000) throw CallProblem("长时间没有说话，已暂停", "Paused after silence")
                    if (submit) {
                        submit = false
                        clips.finish()?.let { return@withContext it }
                    }
                    val n = recorder.read(frame, count, frame.size - count, AudioRecord.READ_NON_BLOCKING)
                    if (n < 0 || now - lastFrame > 4000) throw CallProblem("录音中断，请重试", "Recording interrupted")
                    if (n == 0) { delay(8); continue }
                    lastFrame = now
                    count += n
                    if (count != frame.size) continue
                    count = 0
                    val clip = clips.accept(frame, vad.isSpeech(frame))
                    if (clip != null) return@withContext clip
                    if (now - lastMeter >= 65) {
                        onMeter(clips.speaking, clips.level)
                        lastMeter = now
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Capture ended unexpectedly")
        } finally {
            runCatching { recorder.stop() }
            runCatching { aec?.release() }
            runCatching { noise?.release() }
            recorder.release()
        }
    }

    private suspend fun <T> post(tool: String, body: ByteArray, type: String,
                                 read: suspend (HttpURLConnection) -> T): T = withContext(Dispatchers.IO) {
        checkLive()
        require(tool == "asr" || tool == "tts")
        if (BuildConfig.STANDALONE && !byok) throw CallProblem("请设置 API Key", "Add an API key")
        val url = URL((if (byok) ByokStore.OFFICIAL_BASE else Http.BASE) + "/v1/tools/" + tool)
        val c = url.openConnection() as HttpURLConnection
        connection.set(c)
        try {
            checkLive()
            c.instanceFollowRedirects = false
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 35000
            c.doOutput = true
            c.setFixedLengthStreamingMode(body.size)
            c.setRequestProperty("Content-Type", type)
            if (byok) {
                ByokTransport.pin(c)
                val key = ByokStore.activeRequestKey { !cancelled.get() }
                    ?: throw CallProblem("请设置 API Key", "Add an API key")
                c.setRequestProperty("Authorization", "Bearer $key")
            } else {
                val cookie = Http.authCookie?.takeIf { it.isNotBlank() }
                    ?: throw CallProblem("请重新登录", "Sign in again")
                c.setRequestProperty("Cookie", cookie)
                c.setRequestProperty("X-Client", Http.CLIENT_ANDROID)
                c.setRequestProperty("X-Client-Version", Http.clientVersion)
            }
            coroutineContext.ensureActive()
            checkLive()
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            if (code !in 200..299) {
                c.errorStream?.close()
                throw when (code) {
                    401, 403 -> CallProblem("请检查账号或 API Key", "Check your account or API key")
                    402 -> CallProblem("语音服务余额不足", "Insufficient balance for voice")
                    429 -> CallProblem("语音服务繁忙，请稍后重试", "Voice is busy. Try again later")
                    else -> CallProblem("语音服务暂时不可用", "Voice service unavailable")
                }
            }
            checkLive()
            read(c)
        } finally {
            connection.compareAndSet(c, null)
            c.disconnect()
        }
    }

    override suspend fun transcribe(wav: ByteArray): String {
        val boundary = "voice-" + java.util.UUID.randomUUID()
        val prefix = "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n"
        val payload = prefix.toByteArray() + wav + "\r\n--$boundary--\r\n".toByteArray()
        return post("asr", payload, "multipart/form-data; boundary=$boundary") { c ->
            val raw = c.inputStream.bufferedReader().use { it.readText() }
            JSONObject(raw).getString("text").trim()
        }
    }

    override suspend fun speak(text: String) {
        val payload = JSONObject().put("text", text).put("voice_id", "stella")
            .put("format", "pcm").put("filter_markdown", true).toString().toByteArray()
        post("tts", payload, "application/json") { c ->
            if (c.contentType?.contains("json", ignoreCase = true) == true) {
                throw CallProblem("语音合成失败", "Unable to synthesize speech")
            }
            val rate = 24000
            val minimum = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val output = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(minimum, 9600))
                .build()
            track.set(output)
            try {
                checkLive()
                output.play()
                var frames = 0
                c.inputStream.use { input ->
                    val bytes = ByteArray(8192)
                    var carry = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        checkLive()
                        val got = input.read(bytes, carry, bytes.size - carry)
                        if (got < 0) break
                        val total = got + carry
                        var pos = 0
                        val end = total - total % 2
                        var moved = SystemClock.elapsedRealtime()
                        while (pos < end) {
                            coroutineContext.ensureActive()
                            checkLive()
                            val n = output.write(bytes, pos, end - pos, AudioTrack.WRITE_NON_BLOCKING)
                            if (n < 0 || SystemClock.elapsedRealtime() - moved > 4000) {
                                throw CallProblem("音频播放中断", "Audio playback interrupted")
                            }
                            if (n == 0) { delay(9); continue }
                            pos += n
                            frames += n / 2
                            moved = SystemClock.elapsedRealtime()
                        }
                        carry = total - end
                        if (carry == 1) bytes[0] = bytes[end]
                    }
                }
                if (frames == 0) throw CallProblem("没有可朗读的音频", "No playable audio")
                val timeout = SystemClock.elapsedRealtime() + 4000
                while (output.playbackHeadPosition < frames && SystemClock.elapsedRealtime() < timeout) {
                    checkLive()
                    delay(18)
                }
            } finally {
                track.compareAndSet(output, null)
                runCatching { output.pause(); output.flush() }
                output.release()
            }
        }
    }
}
