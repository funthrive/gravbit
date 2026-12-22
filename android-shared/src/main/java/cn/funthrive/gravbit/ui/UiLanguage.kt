package cn.funthrive.gravbit.ui

import java.util.Locale

/** Device-only UI preference. It never changes model payloads or account scopes. */
internal enum class UiLanguage(val value: String) {
    System("system"),
    Chinese("zh-CN"),
    English("en-US");

    fun effective(system: Locale): Locale = when (this) {
        Chinese -> SIMPLIFIED
        English -> Locale.US
        System -> if (system.language.equals("zh", ignoreCase = true)) SIMPLIFIED else Locale.US
    }

    companion object {
        private val SIMPLIFIED = Locale.forLanguageTag("zh-CN")

        fun fromStored(value: String?): UiLanguage =
            entries.firstOrNull { it.value == value } ?: System
    }
}
