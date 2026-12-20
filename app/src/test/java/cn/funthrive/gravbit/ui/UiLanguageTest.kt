package cn.funthrive.gravbit.ui

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class UiLanguageTest {
    @Test fun systemPrefersSimplifiedChineseForChineseLocalesAndEnglishOtherwise() {
        listOf("zh-CN", "zh-HK", "zh-Hant-TW", "zh-Hans-SG").forEach {
            assertEquals("zh-CN", UiLanguage.System.effective(Locale.forLanguageTag(it)).toLanguageTag())
        }
        listOf("fr-FR", "ms-MY", "en-GB", "ar", "und").forEach {
            assertEquals("en-US", UiLanguage.System.effective(Locale.forLanguageTag(it)).toLanguageTag())
        }
    }

    @Test fun explicitDeviceChoiceBeatsSystemAndCorruptValuesFallBack() {
        assertEquals(UiLanguage.System, UiLanguage.fromStored(null))
        assertEquals(UiLanguage.System, UiLanguage.fromStored("invalid"))
        assertEquals("zh-CN", UiLanguage.fromStored("zh-CN").effective(Locale.US).toLanguageTag())
        assertEquals("en-US", UiLanguage.fromStored("en-US").effective(Locale.CHINA).toLanguageTag())
    }
}
