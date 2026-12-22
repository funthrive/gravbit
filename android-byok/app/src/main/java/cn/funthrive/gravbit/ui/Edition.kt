package cn.funthrive.gravbit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.ui.icons.IconLine

internal object Edition {
    const val updateAvailable = false
    fun openUpdate() = Unit

    @Composable
    fun destination(screen: Screen) {
        when (screen) {
            Screen.Login, Screen.Register, Screen.ForgotReset -> ByokSetupScreen()
            else -> SettingsScreen()
        }
    }

    @Composable
    fun overlays() = Unit

    @Composable
    fun about(versionText: String, status: () -> Unit) {
        SettingRow(if (interfaceIsEnglish()) "Local version" else "本地版本",
            value = versionText, icon = { IconLine.IcInfo() })
        SettingRow(interfaceStrings().text(R.string.ui_status), icon = { IconLine.IcGlobe() }, onClick = status)
    }

    @Composable
    fun support() {
        val ctx = LocalContext.current
        val english = interfaceIsEnglish()
        SettingRow(if (english) "Help and updates" else "帮助与更新", icon = { IconLine.IcHelp() }) {
            runCatching {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://github.com/funthrive/gravbit/releases")))
            }.onFailure { GravitToast.show(if (english) "No browser available" else "没有可用的浏览器") }
        }
    }
}
