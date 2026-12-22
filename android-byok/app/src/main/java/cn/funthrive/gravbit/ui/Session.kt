package cn.funthrive.gravbit.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.ImageUploader
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.CookieStore
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Session {
    lateinit var cookies: CookieStore
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var screen by mutableStateOf<Screen>(Screen.Loading)

    /** 最近一次页面切换是否返回：驱动进入/返回相反方向的转场 */
    var navBack by mutableStateOf(false)
        private set
    /** #163：一次性无动画导航（抽屉头像→Account），避免 Home 曝光一帧。 */
    var instantNav by mutableStateOf(false)
        private set

    /** R6-7 一页面原则：真返回栈。navigate=压栈进入；navigateBack=回到来源页（无来源=回退默认）；
     *  回根（Home/Login）一律 resetTo 清栈，杜绝"返回跳回无关页"。 */
    private val navStack = ArrayDeque<Screen>()

    fun navigate(to: Screen) {
        BlockSelectState.close()
        if (screen != to) {
            navBack = false
            navStack.addLast(screen)
            screen = to
        }
    }

    /** 一次性 snap 导航：不播放 AnimatedContent 转场；返回栈仍保留来源页。 */
    fun navigateInstant(to: Screen) {
        BlockSelectState.close()
        if (screen == to) return
        navBack = false
        navStack.addLast(screen)
        instantNav = true
        screen = to
    }

    fun consumeInstantNav() {
        instantNav = false
    }

    fun navigateBack(fallback: Screen) {
        BlockSelectState.close()
        navBack = true
        screen = if (navStack.isNotEmpty()) navStack.removeLast() else fallback
    }

    fun resetTo(to: Screen) {
        BlockSelectState.close()
        navBack = false
        navStack.clear()
        screen = to
    }
    val me: Api.Me? = null
    val displayName: String get() = "BYOK"
    @Volatile var booted = false
        private set

    private var authTransition: Job? = null
    private fun launchAuthTransition(block: suspend () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) {
            authTransition?.cancel()
            authTransition = coroutineContext[Job]
            block()
        }
    }

    /** BYOK 进入聊天（契约 §5.3：mode=byok 全程零 gate 请求，含 config/meta/sync） */
    var byokOpening by mutableStateOf(false)
        private set
    var byokOpenFailed by mutableStateOf(false)
        private set

    fun enterByokMode() {
        if (byokOpening) return
        launchAuthTransition { openByok() }
    }

    private suspend fun openByok() {
        BalanceCaps.clearForByok()
        byokOpening = true
        byokOpenFailed = false
        try {
            if (switchChatScope("byok")) {
                resetTo(Screen.Home)
            } else {
                byokOpenFailed = true
                resetTo(Screen.ByokSetup)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: java.io.IOException) {
            byokOpenFailed = true
            resetTo(Screen.ByokSetup)
        } catch (_: IllegalStateException) {
            byokOpenFailed = true
            resetTo(Screen.ByokSetup)
        } finally {
            byokOpening = false
        }
    }

    fun exitByokMode() = launchAuthTransition {
        resetTo(Screen.Loading)
        // Stop while still in BYOK mode; do not delete the account-scoped local store.
        AppChat.stop()
        if (!withContext(Dispatchers.IO) { ByokStore.exit() }) {
            GravitToast.show("Could not remove the saved key. Try again. / 无法移除已保存的 Key，请重试。")
            resetTo(Screen.Home)
            return@launchAuthTransition
        }
        resetTo(Screen.ByokSetup)
    }

    @Suppress("UNUSED_PARAMETER")
    fun init(cookieStore: CookieStore, context: Context) {
        if (::cookies.isInitialized) return
        cookies = cookieStore
        launchAuthTransition {
            booted = true
            if (ByokStore.isByok) openByok() else resetTo(Screen.ByokSetup)
        }
    }

    fun logout() = exitByokMode()
    fun handleAuthExpired() = Unit
    fun completeAccountDeletion(uid: String?) = Unit

    private suspend fun switchChatScope(account: String): Boolean {
        if (!AppChat.switchAccount(account)) return false
        withContext(Dispatchers.IO) { SettingsStore.switchScope(account) }
        ImageUploader.clear()
        return true
    }
}
