package cn.funthrive.gravbit.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import cn.funthrive.gravbit.data.CookieStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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

    var booted = false
        private set

    private lateinit var appContext: android.content.Context

    /** BYOK 进入聊天（契约 §5.3：mode=byok 全程零 gate 请求，含 config/meta/sync） */
    fun enterByokMode() {
        me = null
        BalanceCaps.clearForByok()
        // R32（#041-①）：BYOK 与平台历史/设置完全分开
        cn.funthrive.gravbit.chat.AppChat.switchAccount("byok")
        cn.funthrive.gravbit.data.SettingsStore.switchScope("byok")
        cn.funthrive.gravbit.chat.ImageUploader.clear()
        resetTo(Screen.Home)
    }

    fun exitByokMode() {
        cn.funthrive.gravbit.data.ByokStore.exit()
        cn.funthrive.gravbit.chat.AppChat.clearAccount("byok")
        cn.funthrive.gravbit.chat.AppChat.switchAccount("guest")
        cn.funthrive.gravbit.data.SettingsStore.switchScope("guest")
        cn.funthrive.gravbit.chat.ImageUploader.clear()
        me = null
        resetTo(Screen.Login)
    }

    fun init(cookieStore: CookieStore, context: android.content.Context) {
        if (booted) return
        appContext = context.applicationContext
        cookies = cookieStore
        // 自管 Cookie（java.net.CookieManager 的 RFC2965 引号改写会导致服务端 401，见 CookieStore）
        cookies.load()
        Http.onSetCookie = { raw ->
            cookies.update(raw)
            Http.authCookie = cookies.sessionCookie
        }
        Http.authCookie = cookies.sessionCookie
        booted = true
        boot()
    }

    private fun syncCookieToHttp() {
        Http.authCookie = cookies.sessionCookie
    }

    /** 启动：BYOK 模式零 gate 请求直入聊天；平台模式有 cookie 先校验，无 cookie 直接登录页 */
    private fun boot() {
        if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey) {
            enterByokMode()
            return
        }
        if (!cookies.hasSession()) {
            resetTo(Screen.Login)
            return
        }
        validate()
    }

    /** 侧栏展示名：nickname 优先、缺省邮箱前缀（属主定案：方便核对账户身份） */
    val displayName: String get() = cn.funthrive.gravbit.net.Api.displayName(me)

    /** GET /api/v1/me：成功进主界面；401/失败清会话回登录页 */
    fun validate() {
        scope.launch {
            when (val r = Api.me()) {
                is Api.Result.Ok -> {
                    me = r.data
                    // R32（#041-①）：切到该账号独立历史/设置（服务器为准）
                    cn.funthrive.gravbit.chat.AppChat.switchAccount(r.data.id)
                    cn.funthrive.gravbit.data.SettingsStore.switchScope(r.data.id)
                    cn.funthrive.gravbit.chat.ImageUploader.clear()
                    cn.funthrive.gravbit.net.Sync.onLogin()
                    appContext.getSharedPreferences("gravbit_auth", android.content.Context.MODE_PRIVATE)
                        .edit().putString("last_uid", r.data.id).apply()
                    cn.funthrive.gravbit.net.Meta.load(force = true)
                    cn.funthrive.gravbit.net.Config.load()
                    cn.funthrive.gravbit.net.AvatarCache.refresh()
                    resetTo(Screen.Home)
                    // 登录/会话恢复：立即拉一次（失败 2s 重试一次），不等 30s tick
                    cn.funthrive.gravbit.chat.AppChat.syncImmediately()
                    cn.funthrive.gravbit.chat.AppChat.startSyncLoop()
                }
                else -> {
                    // R38（#050-①）：只有 401 才清会话；断网/5xx 保留 cookie 进主页（离线可用）
                    val unauthorized = (r as? Api.Result.Err)?.status == 401
                    me = null
                    if (unauthorized) {
                        cookies.clear()
                        syncCookieToHttp()
                        cn.funthrive.gravbit.net.Sync.reset()
                        resetTo(Screen.Login)
                    } else {
                        val lastUid = appContext.getSharedPreferences("gravbit_auth", android.content.Context.MODE_PRIVATE)
                            .getString("last_uid", null)
                        android.util.Log.d("GravbitBoot", "validate offline, keep session lastUid=$lastUid")
                        if (!lastUid.isNullOrBlank()) {
                            cn.funthrive.gravbit.chat.AppChat.switchAccount(lastUid)
                            cn.funthrive.gravbit.data.SettingsStore.switchScope(lastUid)
                            cn.funthrive.gravbit.net.Sync.onLogin()
                            cn.funthrive.gravbit.chat.AppChat.syncImmediately()
                            cn.funthrive.gravbit.chat.AppChat.startSyncLoop()
                        }
                        resetTo(Screen.Home)
                    }
                }
            }
        }
    }

    /** 登录成功：持久化 cookie，刷新 me，进主界面 */
    fun onLoginSuccess() {
        cn.funthrive.gravbit.net.Meta.load(force = true)
        cookies.persist()
        syncCookieToHttp()
        loginNotice = null
        cn.funthrive.gravbit.net.Notices.refresh(appContext)
        BalanceCaps.refresh()
        cn.funthrive.gravbit.net.Presence.onVisible()
        validate()
    }

    /** 退出：服务端登出 + 清本地 cookie；R32：删除该账号本地历史/设置，登出无残留 */
    fun logout() {
        scope.launch {
            val uid = me?.id ?: cn.funthrive.gravbit.chat.AppChat.accountScope.takeUnless {
                it == "guest" || it == "byok"
            }
            try {
                Api.logout()
            } catch (_: Exception) {
            }
            if (uid != null) {
                cn.funthrive.gravbit.chat.AppChat.clearAccount(uid)
                cn.funthrive.gravbit.data.SettingsStore.clearScope(uid)
            }
            cn.funthrive.gravbit.net.Sync.reset()
            cn.funthrive.gravbit.data.SettingsStore.switchScope("guest")
            cn.funthrive.gravbit.chat.AppChat.switchAccount("guest")
            cn.funthrive.gravbit.chat.ImageUploader.clear()
            me = null
            cookies.clear()
            syncCookieToHttp()
            cn.funthrive.gravbit.net.AvatarCache.clear()
            resetTo(Screen.Login)
        }
    }

    /** 服务端已确认注销。两处入口共用本地清理，避免再次发送登出请求。 */
    fun completeAccountDeletion(uid: String?) {
        scope.launch(Dispatchers.Main.immediate) {
            val auth = appContext.getSharedPreferences("gravbit_auth", android.content.Context.MODE_PRIVATE)
            fun currentUid() = me?.id ?: auth.getString("last_uid", null)
            if (cn.funthrive.gravbit.data.ByokStore.isByok) return@launch
            val deletingUid = uid ?: currentUid()
            if (currentUid() != deletingUid) return@launch
            cn.funthrive.gravbit.net.Sync.pauseAndWait()
            if (cn.funthrive.gravbit.data.ByokStore.isByok || currentUid() != deletingUid) return@launch
            cookies.clear()
            syncCookieToHttp()
            cn.funthrive.gravbit.net.Sync.reset()
            if (deletingUid != null) {
                cn.funthrive.gravbit.chat.AppChat.clearAccount(deletingUid)
                cn.funthrive.gravbit.data.SettingsStore.clearScope(deletingUid)
            }
            auth.edit().remove("last_uid").apply()
            cn.funthrive.gravbit.chat.AppChat.switchAccount("guest")
            cn.funthrive.gravbit.data.SettingsStore.switchScope("guest")
            cn.funthrive.gravbit.chat.ImageUploader.clear()
            cn.funthrive.gravbit.net.AvatarCache.clear()
            BalanceCaps.clearForByok()
            MemberCaps.reset()
            me = null
            loginNotice = "账户已注销"
            resetTo(Screen.Login)
        }
    }

    /** 会话过期（子页面 401）：清本地凭据回登录页 */
    fun handleAuthExpired() {
        scope.launch {
            me = null
            cookies.clear()
            syncCookieToHttp()
            cn.funthrive.gravbit.net.Sync.reset()
            cn.funthrive.gravbit.chat.AppChat.switchAccount("guest")
            resetTo(Screen.Login)
        }
    }
}

@Composable
fun AppRoot() {
    val shareMessageSelection = remember(Session.me?.id, cn.funthrive.gravbit.data.ByokStore.isByok) {
        mutableStateOf<ShareMessageSelection?>(null)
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
                if (Session.instantNav) {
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
                Screen.Login -> LoginScreen()
                Screen.Register -> RegisterScreen()
                Screen.ForgotReset -> ForgotResetScreen()
                Screen.Home -> ChatScreen(shareMessageSelection)
                Screen.Account -> AccountScreen()
                Screen.Membership -> MembershipScreen()
                Screen.UsageStats -> UsageStatsScreen()
                Screen.Privacy -> PrivacyScreen()
                Screen.Settings -> SettingsScreen()
                Screen.Search -> SearchScreen()
                Screen.DataControls -> DataControlsScreen()
                Screen.ImportTutorial -> ImportTutorialScreen()
                is Screen.SharePreview -> SharePreviewScreen(scr.requestId) {
                    ShareRequest.closeFull(scr.requestId)
                    Session.navigateBack(Screen.Home)
                }
                Screen.ByokSetup -> ByokSetupScreen()
            }
        }
        // 全局更新对话框：启动/回前台/红点均可触发，不依赖账户页
        UpdaterDialogHost()
        // R14：全局 Toast（子页如数据控制/导入教程也需要可见）
        GravitToastHost()
        // R24（令 #024-A）：公告/更新说明一次性弹窗（队列一条一弹）
        NoticeDialogHost()
        // #107 更新弹窗属于“选择器/弹窗”层
        BackLayer("updater", 40) {
            if (UpdaterPrompt.visible) {
                UpdaterPrompt.hide()
                true
            } else false
        }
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
                Screen.Home, Screen.Login, Screen.Loading -> activity?.moveTaskToBack(true)
                Screen.Account -> Session.navigateBack(Screen.Home)
                Screen.Membership -> Session.navigateBack(Screen.Account)
                Screen.UsageStats -> Session.navigateBack(Screen.Account)
                Screen.Privacy -> Session.navigateBack(Screen.Account)
                Screen.Settings -> Session.navigateBack(Screen.Home)
                Screen.Search -> Session.navigateBack(Screen.Home)
                Screen.DataControls -> Session.navigateBack(Screen.Settings)
                Screen.ImportTutorial -> Session.navigateBack(Screen.DataControls)
                Screen.Register, Screen.ForgotReset, Screen.ByokSetup -> Session.navigateBack(Screen.Login)
                is Screen.SharePreview -> {
                    ShareRequest.closeFull(backScreen.requestId)
                    Session.navigateBack(Screen.Home)
                }
            }
        }
        }
    }
}
