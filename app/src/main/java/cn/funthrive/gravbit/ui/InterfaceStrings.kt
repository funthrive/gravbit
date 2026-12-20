package cn.funthrive.gravbit.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.R
import java.util.Locale

private const val DEVICE_UI_PREFS = "interface_preferences_device"
private const val LANGUAGE_KEY = "language"

@Immutable
internal class InterfaceStrings(private val lookup: (Int, Array<out Any>) -> String) {
    constructor(resources: Resources) : this({ id, format ->
        if (format.isEmpty()) resources.getString(id) else resources.getString(id, *format)
    })

    fun text(@StringRes id: Int, vararg format: Any): String = lookup(id, format)
}

private data class LanguageScope(
    val preference: UiLanguage,
    val effective: Locale,
    val strings: InterfaceStrings,
    val select: (UiLanguage) -> Unit,
)

private val LanguageLocal = compositionLocalOf<LanguageScope?> { null }

@Composable
internal fun interfaceIsEnglish(): Boolean =
    (LanguageLocal.current?.effective ?: LocalConfiguration.current.locales[0])?.language != "zh"

/** Override only app labels. Keep the Activity, input connections and localized Android dialogs intact. */
@Composable
internal fun ProvideInterfaceLanguage(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val prefs = remember(context.applicationContext) {
        context.applicationContext.getSharedPreferences(DEVICE_UI_PREFS, Context.MODE_PRIVATE)
    }
    var selected by remember(prefs) { mutableStateOf(UiLanguage.fromStored(prefs.getString(LANGUAGE_KEY, null))) }
    val system = configuration.locales[0] ?: Locale.US
    val effective = selected.effective(system)
    val strings = remember(context, configuration, effective) {
        val translated = Configuration(configuration).apply { setLocales(LocaleList(effective)) }
        InterfaceStrings(context.createConfigurationContext(translated).resources)
    }
    val scope = LanguageScope(selected, effective, strings) { next ->
        if (selected != next) {
            selected = next
            prefs.edit().putString(LANGUAGE_KEY, next.value).apply()
        }
    }
    CompositionLocalProvider(LanguageLocal provides scope, content = content)
}

@Composable
internal fun interfaceStrings(): InterfaceStrings {
    val live = LanguageLocal.current?.strings
    if (live != null) return live
    // Resource-aware preview support when the screen is rendered without AppRoot.
    return InterfaceStrings(LocalContext.current.resources)
}

/** For exports rendered off the composition, use the same saved language without changing the Context. */
internal fun interfaceStrings(context: Context): InterfaceStrings {
    val prefs = context.applicationContext.getSharedPreferences(DEVICE_UI_PREFS, Context.MODE_PRIVATE)
    val selected = UiLanguage.fromStored(prefs.getString(LANGUAGE_KEY, null))
    val configuration = Configuration(context.resources.configuration)
    val system = configuration.locales[0] ?: Locale.US
    configuration.setLocales(LocaleList(selected.effective(system)))
    return InterfaceStrings(context.createConfigurationContext(configuration).resources)
}

@Composable
internal fun InterfaceLanguageMenu(modifier: Modifier = Modifier) {
    val scope = LanguageLocal.current ?: return
    var open by remember { mutableStateOf(false) }
    val strings = scope.strings
    fun name(choice: UiLanguage): String = when (choice) {
        UiLanguage.System -> strings.text(R.string.ui_language_system)
        UiLanguage.Chinese -> "简体中文"
        UiLanguage.English -> "English"
    }
    Box(modifier) {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(strings.text(R.string.ui_language_value, name(scope.preference)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            UiLanguage.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(name(choice)) },
                    onClick = {
                        open = false
                        scope.select(choice)
                    },
                )
            }
        }
    }
}
