package com.kienhoang.dualsubreplay.translation

import com.google.mlkit.nl.translate.TranslateLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationLanguagesTest {
    @Test
    fun exposesUniqueLanguageCodes() {
        assertTrue(TranslationLanguages.all.size > 50)
        assertEquals(
            TranslationLanguages.all.size,
            TranslationLanguages.all
                .map { it.code }
                .distinct()
                .size,
        )
        assertEquals("Vietnamese", TranslationLanguages.displayName("vi-VN"))
        assertEquals("Hebrew", TranslationLanguages.displayName("iw"))
    }

    @Test
    fun onDeviceFlagsMatchMlKitTraditionalChineseAndBergamot() {
        val expectedUniversal = TranslateLanguage.getAllLanguages().toSet() + TRADITIONAL_CHINESE
        assertEquals(
            expectedUniversal,
            TranslationLanguages.all
                .filter { it.onDevice }
                .map { it.code }
                .toSet(),
        )
        assertEquals(
            BERGAMOT_EXTRA_LANGUAGES,
            TranslationLanguages.all
                .filter { it.bergamotOnDevice }
                .map { it.code }
                .toSet(),
        )
        // 59 ML Kit + Traditional Chinese + 6 Mozilla Bergamot = 66 offline languages on 64-bit devices.
        assertEquals(66, TranslationLanguages.choices(playStore = true, bergamotSupported = true).size)
        // 32-bit devices gracefully fall back to ML Kit + Traditional Chinese = 60 offline languages.
        assertEquals(60, TranslationLanguages.choices(playStore = true, bergamotSupported = false).size)
    }

    @Test
    fun simplifiedAndTraditionalChineseAreSeparateEntries() {
        assertEquals("Chinese (Simplified)", TranslationLanguages.displayName("zh"))
        assertEquals("Chinese (Traditional)", TranslationLanguages.displayName(TRADITIONAL_CHINESE))
        // An earlier pick of "Chinese" (zh) stays Simplified.
        listOf("zh", "zh-CN", "zh-SG", "zh-Hans", "zh-Hans-HK", "ZH-cn").forEach { code ->
            assertEquals(code, "zh", TranslationLanguages.targetCode(code))
            assertEquals(code, "zh", TranslationLanguages.find(code)?.code)
        }
        listOf("zh-TW", "zh-HK", "zh-MO", "zh-Hant", "zh-Hant-TW", "zh_TW", "zh-hant").forEach { code ->
            assertEquals(code, TRADITIONAL_CHINESE, TranslationLanguages.targetCode(code))
            assertEquals(code, TRADITIONAL_CHINESE, TranslationLanguages.find(code)?.code)
        }
        // Captions and the learning language still use the base language.
        assertEquals("zh", TranslationLanguages.normalize("zh-TW"))
        assertEquals("en", TranslationLanguages.targetCode("en-US"))
        assertEquals("he", TranslationLanguages.targetCode("iw"))
    }

    @Test
    fun traditionalChineseTranslatesOnDeviceAndOnlineInItsOwnScript() {
        assertTrue(TranslationLanguages.hasOnDeviceModel("zh"))
        assertTrue(TranslationLanguages.hasOnDeviceModel(TRADITIONAL_CHINESE, bergamotSupported = false))
        assertTrue(TranslationLanguages.hasOnDeviceModel("zh-Hant", bergamotSupported = false))
        assertEquals("zh-CN", googleLanguageCode("zh"))
        assertEquals("zh-TW", googleLanguageCode(TRADITIONAL_CHINESE))
        assertEquals("zh-Hans", TranslationLanguages.youTubeTranslationCode("zh"))
        assertEquals("zh-Hant", TranslationLanguages.youTubeTranslationCode(TRADITIONAL_CHINESE))
        assertEquals("vi", TranslationLanguages.youTubeTranslationCode("vi"))
        assertEquals("Simplified Chinese", TranslationLanguages.englishTargetName("zh"))
        assertEquals("Traditional Chinese", TranslationLanguages.englishTargetName(TRADITIONAL_CHINESE))
        assertEquals("Vietnamese", TranslationLanguages.englishTargetName("vi"))
    }

    @Test
    fun findsChineseByTheNamesPeopleUse() {
        assertEquals("zh", TranslationLanguages.findByName("Chinese")?.code)
        assertEquals("zh", TranslationLanguages.findByName("simplified chinese")?.code)
        assertEquals("zh", TranslationLanguages.findByName("Chinese (Simplified)")?.code)
        assertEquals(TRADITIONAL_CHINESE, TranslationLanguages.findByName(" Traditional Chinese ")?.code)
        assertEquals(TRADITIONAL_CHINESE, TranslationLanguages.findByName("Chinese (Traditional)")?.code)
        assertEquals("vi", TranslationLanguages.findByName("Vietnamese")?.code)
    }

    @Test
    fun bergamotExtraLanguagesAreOnDeviceOn64BitAndOnlineOnlyLanguagesRemainOnline() {
        assertTrue(TranslationLanguages.isSupported("az"))
        assertTrue(TranslationLanguages.hasOnDeviceModel("az", bergamotSupported = true))
        assertFalse(TranslationLanguages.hasOnDeviceModel("az", bergamotSupported = false))
        assertTrue(TranslationLanguages.hasOnDeviceModel("tr", bergamotSupported = false))
        assertTrue(TranslationLanguages.isSupported("kk"))
        assertFalse(TranslationLanguages.hasOnDeviceModel("kk", bergamotSupported = true))
        assertEquals("Azerbaijani", TranslationLanguages.displayName("az-Latn"))
        assertEquals("az", googleLanguageCode("az"))
    }
}
