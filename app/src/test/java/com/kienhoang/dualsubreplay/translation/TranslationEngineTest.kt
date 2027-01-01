package com.kienhoang.dualsubreplay.translation

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationEngineTest {
    @Test fun playUsesDeviceModelsEvenAfterRestore() {
        listOf(null, "unknown", "google_web", "on_device").forEach {
            assertEquals(TranslationEngine.ON_DEVICE, storedTranslationEngine(it, playStore = true))
        }
        assertEquals(
            TranslationLanguages.all.filter { it.onDevice || it.bergamotOnDevice },
            TranslationLanguages.choices(playStore = true, bergamotSupported = true),
        )
        assertEquals(
            TranslationLanguages.all.filter { it.onDevice },
            TranslationLanguages.choices(playStore = true, bergamotSupported = false),
        )
        assertEquals(TranslationLanguages.all, TranslationLanguages.choices(playStore = false))
        assertEquals(true, TranslationLanguages.availableTarget("az", playStore = true, bergamotSupported = true))
        assertEquals(false, TranslationLanguages.availableTarget("az", playStore = true, bergamotSupported = false))
        assertEquals(true, TranslationLanguages.availableTarget(TRADITIONAL_CHINESE, playStore = true, bergamotSupported = false))
        assertEquals(false, TranslationLanguages.availableTarget("kk", playStore = true, bergamotSupported = true))
        assertEquals(true, TranslationLanguages.availableTarget("kk", playStore = false))
        assertEquals(true, TranslationLanguages.availableTarget("vi", playStore = true))
    }

    @Test fun playHasNoMozillaEngineButKeepsTraditionalChinese() {
        assertEquals(false, BergamotNative.isSupported(playStore = true))
        assertEquals(true, BergamotNative.isSupported(playStore = false))
        val playLanguages =
            TranslationLanguages
                .choices(playStore = true, bergamotSupported = BergamotNative.isSupported(playStore = true))
                .map { it.code }
        assertEquals(60, playLanguages.size)
        assertEquals(true, TRADITIONAL_CHINESE in playLanguages)
        assertEquals(emptyList<String>(), playLanguages.filter { it in BERGAMOT_EXTRA_LANGUAGES })
    }

    @Test fun googleIsTheDefault() {
        assertEquals(TranslationEngine.GOOGLE_WEB, storedTranslationEngine(null))
        assertEquals(TranslationEngine.GOOGLE_WEB, storedTranslationEngine("unknown"))
        assertEquals(TranslationEngine.GOOGLE_WEB, storedTranslationEngine("google_web"))
    }

    @Test fun onDeviceStaysWhenChosen() {
        assertEquals(TranslationEngine.ON_DEVICE, storedTranslationEngine("on_device"))
    }

    @Test fun theSavedSettingsMakeUpOneTranslatorChoice() {
        val google = TranslationEngine.GOOGLE_WEB
        assertEquals(SubtitleTranslator.GOOGLE, subtitleTranslator(google, ai = false, aiOnly = true))
        assertEquals(SubtitleTranslator.AI_WITH_GOOGLE, subtitleTranslator(google, ai = true, aiOnly = false))
        assertEquals(SubtitleTranslator.AI_ONLY, subtitleTranslator(google, ai = true, aiOnly = true))
        assertEquals(SubtitleTranslator.ON_DEVICE, subtitleTranslator(TranslationEngine.ON_DEVICE, ai = true, aiOnly = true))
    }

    @Test fun everyChoiceSavesBackToItself() {
        SubtitleTranslator.entries.forEach { choice ->
            assertEquals(choice, subtitleTranslator(choice.engine, choice.usesAi, choice == SubtitleTranslator.AI_ONLY))
        }
    }
}
