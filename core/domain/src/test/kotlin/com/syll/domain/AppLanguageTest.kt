package com.syll.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun regionQualifiedTagsMatchTheirLanguage() {
        assertEquals(AppLanguage.VIETNAMESE, AppLanguage.fromLanguageTag("vi-VN"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en_GB"))
    }

    @Test
    fun portugueseAlwaysMapsToBrazil() {
        assertEquals(AppLanguage.PORTUGUESE_BRAZIL, AppLanguage.fromLanguageTag("pt-PT"))
    }

    @Test
    fun chineseTagsPickTheirScript() {
        for (tag in listOf("zh", "zh-CN", "zh-SG", "zh-Hans", "zh-Hans-CN")) {
            assertEquals(tag, AppLanguage.CHINESE_SIMPLIFIED, AppLanguage.fromLanguageTag(tag))
        }
        for (tag in listOf("zh-TW", "zh-HK", "zh-MO", "zh-Hant", "zh-Hant-TW")) {
            assertEquals(tag, AppLanguage.CHINESE_TRADITIONAL, AppLanguage.fromLanguageTag(tag))
        }
        assertEquals("zh-CN", AppLanguage.CHINESE_SIMPLIFIED.uiLocale)
    }

    @Test
    fun legacyIndonesianCodeIsAccepted() {
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.fromLanguageTag("in-ID"))
    }

    @Test
    fun deviceFallsBackToFirstKnownThenEnglish() {
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromPreferred(listOf("fr-FR", "ja-JP")))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromPreferred(listOf("fr-FR", "de-DE")))
    }
}
