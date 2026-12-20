package cn.funthrive.gravbit.ui

import android.content.Context
import android.util.Base64
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import cn.funthrive.gravbit.IncomingShares
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.ImageUploader
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.CookieStore
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.AvatarCache
import cn.funthrive.gravbit.net.Config
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Meta
import cn.funthrive.gravbit.net.Notices
import cn.funthrive.gravbit.net.Presence
import cn.funthrive.gravbit.net.Sync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 页面路由（M3：聊天域待接入；注册/找回/账户/隐私已落地） */
sealed interface Screen {
    data object Loading : Screen
    data object Login : Screen
    data object Register : Screen
    data object ForgotReset : Screen
    data object Home : Screen
    data object ByokSetup : Screen
    data object Account : Screen
    data object Membership : Screen
    data object UsageStats : Screen
    data object Privacy : Screen
    data object Settings : Screen
    data object Search : Screen
    data object DataControls : Screen
    data object ImportTutorial : Screen
    data class SharePreview(val requestId: Long) : Screen
}

/** 会话状态单例：登录闭环 + 账户域；网络调用全部走 IO 协程 */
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
    var me by mutableStateOf<Api.Me?>(null)

    /** 登录页顶部一次性提示（如「密码已重置，请用新密码登录」），登录成功后清空 */
    var loginNotice by mutableStateOf<String?>(null)

    @Volatile var booted = false
        private set

    private lateinit var appContext: Context
    private var authTransition: Job? = null
    private var accountExit: Job? = null
    private val cookieLock = Any()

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
        stopAccountSync()
        me = null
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
        me = null
        resetTo(Screen.ByokSetup)
    }

    fun init(cookieStore: CookieStore, context: Context) {
        if (::cookies.isInitialized) return
        appContext = context.applicationContext
        cookies = cookieStore
        Http.onSetCookie = { raw ->
            synchronized(cookieLock) {
                cookies.update(raw)
                Http.authCookie = cookies.sessionCookie
            }
        }
        launchAuthTransition {
            booted = true
            if (ByokStore.isByok && ByokStore.hasKey) openByok()
            else resetTo(Screen.ByokSetup)
        }
    }

    private fun authPrefs() = appContext.getSharedPreferences("gravbit_auth", Context.MODE_PRIVATE)

    /** 仅用于匹配已验证过的本地历史。Cookie 的签名仍由服务器验证。 */
    private fun cachedAccount(cookie: String, lastUid: String?): String? {
        if (lastUid.isNullOrBlank() || lastUid == "guest" || lastUid == "byok" ||
            !cookie.startsWith("cb_sess=")) return null
        val value = cookie.removePrefix("cb_sess=")
        val separator = value.indexOf('.')
        if (separator <= 0 || separator == value.lastIndex || separator != value.lastIndexOf('.')) return null
        val cookieUid = runCatching {
            val payload = Base64.decode(value.substring(0, separator), Base64.URL_SAFE)
            val data = JSONObject(payload.toString(Charsets.UTF_8))
            data.optString("aid").takeIf { data.optLong("exp") > System.currentTimeMillis() }
        }.getOrNull()
        return lastUid.takeIf { it == cookieUid }
    }

    private suspend fun switchChatScope(account: String): Boolean {
        if (!AppChat.switchAccount(account)) return false
        withContext(Dispatchers.IO) { SettingsStore.switchScope(account) }
        ImageUploader.clear()
        return true
    }

    private suspend fun stopAccountSync() {
        if (Sync.canReadAccountHistory) {
            Sync.pauseAndWait()
            withContext(Dispatchers.IO) { Sync.reset() }
        }
    }

    private fun resumeAccountSync() {
        Sync.onLogin()
        AppChat.syncImmediately()
        AppChat.startSyncLoop()
    }

    private suspend fun clearCurrentCookie(expected: String?): Boolean = withContext(Dispatchers.IO) {
        synchronized(cookieLock) {
            val current = cookies.sessionCookie
            if (current != null && current != expected) return@synchronized false
            cookies.clear()
            Http.authCookie = null
            authPrefs().edit().remove("last_uid").apply()
            true
        }
    }

    /** 侧栏展示名：nickname 优先、缺省邮箱前缀（属主定案：方便核对账户身份） */
    val displayName: String get() = Api.displayName(me)

    private suspend fun validate(cookie: String, allowCached: Boolean) = coroutineScope {
        val verification = async(Dispatchers.IO) { Api.me(cookie) }
        val localUid = if (allowCached) withContext(Dispatchers.IO) {
            cachedAccount(cookie, authPrefs().getString("last_uid", null))
        } else null
        val restored = if (localUid != null && cookies.sessionCookie == cookie && switchChatScope(localUid) &&
            cookies.sessionCookie == cookie) {
            val verified = if (verification.isCompleted) verification.await() else null
            val stillMatches = when (verified) {
                is Api.Result.Ok -> verified.data.id == localUid
                is Api.Result.Err -> verified.status != 401
                null -> true
            }
            if (stillMatches) {
                resetTo(Screen.Home)
                localUid
            } else null
        } else null

        val result = verification.await()
        if (ByokStore.isByok) return@coroutineScope
        val currentCookie = cookies.sessionCookie
        if (currentCookie != cookie) {
            if (currentCookie == null) expire(null)
            return@coroutineScope
        }
        when (result) {
                is Api.Result.Ok -> {
                    val uid = result.data.id
                    if (restored != uid) {
                        resetTo(Screen.Loading)
                        stopAccountSync()
                        if (!switchChatScope(uid) || cookies.sessionCookie != cookie) return@coroutineScope
                    }
                    me = result.data
                    if (restored != uid) resetTo(Screen.Home)
                    resumeAccountSync()
                    Meta.load(force = true)
                    Config.load()
                    AvatarCache.refresh()
                    Presence.onVisible()
                    Notices.refresh(appContext)
                    BalanceCaps.refresh()
                    withContext(Dispatchers.IO) {
                        synchronized(cookieLock) {
                            if (cookies.sessionCookie == cookie) authPrefs().edit().putString("last_uid", uid).apply()
                        }
                    }
                }
                is Api.Result.Err -> when {
                    result.status == 401 -> expire(cookie)
                    restored != null -> resumeAccountSync()
                    else -> {
                        loginNotice = "暂时无法验证会话，请稍后重试"
                        resetTo(Screen.Login)
                    }
                }
        }
        Unit
    }

    /** 登录接口已持久化 Cookie，验证当前会话后绑定账号。 */
    fun onLoginSuccess() = launchAuthTransition {
        loginNotice = null
        val cookie = cookies.sessionCookie ?: return@launchAuthTransition
        stopAccountSync()
        validate(cookie, allowCached = false)
    }

    /** 退出：服务端登出 + 清本地 cookie；R32：删除该账号本地历史/设置，登出无残留 */
    fun logout() = launchAuthTransition {
        endAccountSession(currentUid(), notifyServer = true)
    }

    /** 服务端已确认注销。两处入口共用本地清理，避免再次发送登出请求。 */
    fun completeAccountDeletion(uid: String?) = launchAuthTransition {
        val deletingUid = uid ?: currentUid()
        if (ByokStore.isByok || currentUid() != deletingUid) return@launchAuthTransition
        endAccountSession(deletingUid, notifyServer = false, notice = "账户已注销")
    }

    private suspend fun endAccountSession(uid: String?, notifyServer: Boolean, notice: String? = null) {
        accountExit = kotlinx.coroutines.currentCoroutineContext()[Job]
        val cookie = cookies.sessionCookie
        resetTo(Screen.Loading)
        stopAccountSync()
        if (notifyServer && cookie != null) withContext(Dispatchers.IO) { Api.logout(cookie) }
        if (!clearCurrentCookie(cookie)) return
        clearAccount(uid)
        finishLogout(notice)
    }

    /** 会话过期（子页面 401）：清本地凭据回登录页 */
    fun handleAuthExpired() {
        val cookie = cookies.sessionCookie
        scope.launch(Dispatchers.Main.immediate) {
            if (accountExit?.isActive == true) return@launch
            launchAuthTransition { expire(cookie) }
        }
    }

    private suspend fun expire(cookie: String?) {
        if (ByokStore.isByok || cookies.sessionCookie != cookie) return
        resetTo(Screen.Loading)
        stopAccountSync()
        if (clearCurrentCookie(cookie)) finishLogout()
    }

    private fun currentUid(): String? = me?.id ?: AppChat.accountScope.takeUnless { it == "guest" || it == "byok" }

    private suspend fun clearAccount(uid: String?) {
        if (uid == null) return
        AppChat.clearAccount(uid)
        withContext(Dispatchers.IO) { SettingsStore.clearScope(uid) }
    }

    private suspend fun finishLogout(notice: String? = null) {
        me = null
        AvatarCache.clear()
        BalanceCaps.clearForByok()
        MemberCaps.reset()
        loginNotice = notice
        if (switchChatScope("guest")) resetTo(Screen.Login)
    }
}

@Composable
fun AppRoot() {
    val shareMessageSelection = remember(AppChat.accountScope) {
        mutableStateOf<ShareMessageSelection?>(null)
    }
    val incomingShare = IncomingShares.next
    val canOpenShare = AppChat.accountScope != "guest" && when (Session.screen) {
        Screen.Loading, Screen.Login, Screen.Register, Screen.ForgotReset, Screen.ByokSetup -> false
        else -> true
    }
    androidx.compose.runtime.LaunchedEffect(incomingShare, canOpenShare) {
        if (incomingShare != null && canOpenShare && IncomingShares.next === incomingShare) {
            shareMessageSelection.value = null
            ShareRequest.clear()
            AppChat.enterNewChat()
            Session.resetTo(Screen.Home)
        }
    }
    // 外层 Surface 吃 colorScheme.background：深浅主题窗口底色始终正确（XML 主题只管窗口形态）
    Surface(modifier = Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        androidx.compose.runtime.LaunchedEffect(Session.screen) {
            if (Session.screen != Screen.Home && Session.screen !is Screen.SharePreview) {
                shareMessageSelection.value = null
            }
            if (Session.instantNav) {
                androidx.compose.runtime.withFrameNanos { }
                Session.consumeInstantNav()
            }
        }
        androidx.compose.animation.AnimatedContent(
            targetState = Session.screen,
            transitionSpec = {
                if (Session.instantNav || initialState == Screen.Loading) {
                    androidx.compose.animation.EnterTransition.None togetherWith
                        androidx.compose.animation.ExitTransition.None
                } else {
                    val dir = if (Session.navBack) -1 else 1
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) +
                        androidx.compose.animation.slideInHorizontally { dir * it / 16 }) togetherWith
                        (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                            androidx.compose.animation.slideOutHorizontally { -dir * it / 16 })
                }
            },
            label = "nav",
        ) { scr ->
            when (scr) {
                Screen.Loading -> LoadingScreen()
                Screen.Login, Screen.Register, Screen.ForgotReset, Screen.ByokSetup -> ByokSetupScreen()
                Screen.Home -> ChatScreen(shareMessageSelection)
                Screen.Account, Screen.Membership, Screen.UsageStats, Screen.Settings -> SettingsScreen()
                Screen.Privacy -> PrivacyScreen()
                Screen.Search -> SearchScreen()
                Screen.DataControls -> DataControlsScreen()
                Screen.ImportTutorial -> ImportTutorialScreen()
                is Screen.SharePreview -> SharePreviewScreen(scr.requestId) {
                    ShareRequest.closeFull(scr.requestId)
                    Session.navigateBack(Screen.Home)
                }
            }
        }
        GravitToastHost()
        // #107 单一根 BackHandler：键盘 → BackStack 浮层 → 页面 → 桌面（moveTaskToBack，不 finish）
        val backCtx = androidx.compose.ui.platform.LocalContext.current
        val backView = androidx.compose.ui.platform.LocalView.current
        androidx.activity.compose.BackHandler(enabled = true) {
            val activity = run {
                var c: android.content.Context? = backCtx
                while (c is android.content.ContextWrapper) {
                    if (c is android.app.Activity) return@run c
                    c = c.baseContext
                }
                c as? android.app.Activity
            }
            val imeVisible = runCatching {
                androidx.core.view.ViewCompat.getRootWindowInsets(backView)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            }.getOrDefault(false)
            if (imeVisible && activity != null) {
                androidx.core.view.WindowInsetsControllerCompat(activity.window, backView)
                    .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                return@BackHandler
            }
            if (BackStack.handle()) return@BackHandler
            val backScreen = Session.screen
            when (backScreen) {
                Screen.Home, Screen.Login, Screen.Loading, Screen.ByokSetup -> activity?.moveTaskToBack(true)
                Screen.Account -> Session.navigateBack(Screen.Home)
                Screen.Membership -> Session.navigateBack(Screen.Account)
                Screen.UsageStats -> Session.navigateBack(Screen.Account)
                Screen.Privacy -> Session.navigateBack(Screen.Account)
                Screen.Settings -> Session.navigateBack(Screen.Home)
                Screen.Search -> Session.navigateBack(Screen.Home)
                Screen.DataControls -> Session.navigateBack(Screen.Settings)
                Screen.ImportTutorial -> Session.navigateBack(Screen.DataControls)
                Screen.Register, Screen.ForgotReset -> Session.navigateBack(Screen.ByokSetup)
                is Screen.SharePreview -> {
                    ShareRequest.closeFull(backScreen.requestId)
                    Session.navigateBack(Screen.Home)
                }
            }
        }
        }
    }
}
