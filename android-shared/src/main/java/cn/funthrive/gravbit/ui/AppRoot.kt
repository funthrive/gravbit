package cn.funthrive.gravbit.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import cn.funthrive.gravbit.BuildConfig
import cn.funthrive.gravbit.IncomingShares
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.data.ByokStore

internal val localHistoryOnly: Boolean get() = ByokStore.isByok && !ByokStore.hasKey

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

@Composable
fun AppRoot() {
    val shareMessageSelection = remember(AppChat.accountScope) {
        mutableStateOf<ShareMessageSelection?>(null)
    }
    val incomingShare = IncomingShares.next
    val canOpenShare = !localHistoryOnly && AppChat.accountScope != "guest" && when (Session.screen) {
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
                Screen.Home -> ChatScreen(shareMessageSelection)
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
                Screen.Login, Screen.Register, Screen.ForgotReset,
                Screen.Account, Screen.Membership, Screen.UsageStats -> Edition.destination(scr)
            }
        }
        GravitToastHost()
        Edition.overlays()
        VoiceCallLayer()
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
                Screen.Register, Screen.ForgotReset -> Session.navigateBack(Screen.Login)
                Screen.ByokSetup -> when {
                    ByokStore.isByok && !Session.byokOpenFailed -> Session.navigateBack(Screen.Home)
                    BuildConfig.STANDALONE -> activity?.moveTaskToBack(true)
                    else -> Session.navigateBack(Screen.Login)
                }
                is Screen.SharePreview -> {
                    ShareRequest.closeFull(backScreen.requestId)
                    Session.navigateBack(Screen.Home)
                }
            }
        }
        }
    }
}
