package cn.funthrive.gravbit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.ComposerStore
import cn.funthrive.gravbit.data.CookieStore
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.ui.AppRoot
import cn.funthrive.gravbit.ui.Session
import cn.funthrive.gravbit.ui.ProvideInterfaceLanguage
import cn.funthrive.gravbit.ui.theme.GravbitTheme
import java.io.File

/** Standalone client: no account validation, updates, presence, or notices on startup. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ByokStore.init(this)
        AppChat.init(filesDir)
        SettingsStore.init(this)
        val languagePrefs = getSharedPreferences("interface_preferences_device", MODE_PRIVATE)
        if (!languagePrefs.contains("language")) {
            getSharedPreferences("gravbit_byok_ui_v1", MODE_PRIVATE).getString("language", null)?.let {
                languagePrefs.edit().putString("language", it).apply()
            }
        }
        ComposerStore.init(this)
        Session.init(CookieStore(File(filesDir, "cookies.dat")), this)
        if (savedInstanceState == null) IncomingShares.receive(this, intent)
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("byok-local-fixture", false) == true) {
            AppChat.useLocalFixtureOnNextSend()
        }
        setContent {
            val darkTheme = when (SettingsStore.themePreference) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            GravbitTheme(darkTheme = darkTheme) { ProvideInterfaceLanguage { AppRoot() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        IncomingShares.receive(this, intent)
    }

    override fun onStart() {
        super.onStart()
        LifecycleGrace.onForeground()
        AppChat.checkForegroundStream()
    }

    override fun onStop() {
        super.onStop()
        AppChat.pauseForegroundStreamCheck()
        LifecycleGrace.onBackground()
    }
}
