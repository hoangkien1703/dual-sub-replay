package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleReadingGuidesTest {
    @Test
    fun alignsJapaneseKanjiAndSkipsOkurigana() {
        assertEquals(listOf(RubyGuide(0, 2, "ばしょ")), alignJapaneseRuby("場所", "ばしょ", 0))
        assertEquals(listOf(RubyGuide(4, 5, "い")), alignJapaneseRuby("行った", "いった", 4))
        assertEquals(listOf(RubyGuide(0, 1, "つか")), alignJapaneseRuby("使える", "つかえる", 0))
        assertEquals(
            listOf(RubyGuide(0, 1, "た"), RubyGuide(2, 3, "もの")),
            alignJapaneseRuby("食べ物", "たべもの", 0),
        )
        assertEquals(
            listOf(RubyGuide(2, 3, "ひ"), RubyGuide(4, 5, "こ")),
            alignJapaneseRuby("引っ越し", "ひっこし", 2),
        )
        assertEquals(listOf(RubyGuide(1, 2, "ちゃ")), alignJapaneseRuby("お茶", "おちゃ", 0))
        assertEquals(listOf(RubyGuide(0, 2, "ひとびと")), alignJapaneseRuby("人々", "ひとびと", 0))
        assertEquals(listOf(RubyGuide(0, 3, "いっかげつ")), alignJapaneseRuby("一ヶ月", "いっかげつ", 0))
    }

    @Test
    fun skipsKatakanaAndHiraganaOnlyMorphemes() {
        val morphemes =
            listOf(
                Morpheme("コーヒー", start = 0, pos = "名詞", reading = "コーヒー"),
                Morpheme("を", start = 4, pos = "助詞", reading = "ヲ"),
                Morpheme("飲ん", start = 5, pos = "動詞", baseForm = "飲む", reading = "ノン"),
                Morpheme("だ", start = 7, pos = "助動詞", reading = "ダ"),
            )
        assertEquals(listOf(RubyGuide(5, 6, "の")), japaneseRubyGuides(morphemes))
    }

    @Test
    fun extractsJapaneseFuriganaWithKuromojiAndContextReadings() {
        assertTrue(JapaneseMorphology.awaitReady())
        val line = "そして、実際にこの場所に行った時に使える日本語を紹介してくれています。"
        val guides = SubtitleReadingGuides.guides(line, "ja")
        val bySurface = guides.associate { line.substring(it.startIndex, it.endIndex) to it.reading }
        assertEquals("じっさい", bySurface["実際"])
        assertEquals("ばしょ", bySurface["場所"])
        assertEquals("い", bySurface["行"])
        assertEquals("とき", bySurface["時"])
        assertEquals("つか", bySurface["使"])
        assertEquals("しょうかい", bySurface["紹介"])
        assertTrue("Okurigana should not carry furigana: $bySurface", "った" !in bySurface && "える" !in bySurface)

        val snow = "雪が降ります"
        val snowBySurface = SubtitleReadingGuides.guides(snow, "ja").associate { snow.substring(it.startIndex, it.endIndex) to it.reading }
        assertEquals("ゆき", snowBySurface["雪"])
        assertEquals("ふ", snowBySurface["降"])
    }

    @Test
    fun extractsToneMarkedChinesePinyinForSimplifiedAndTraditional() {
        assertTrue(ChineseMorphology.awaitReady())
        val simplified = "我在银行工作了三年。"
        val guides = SubtitleReadingGuides.guides(simplified, "zh")
        val bySurface = guides.associate { simplified.substring(it.startIndex, it.endIndex) to it.reading }
        assertEquals("wǒ", bySurface["我"])
        assertEquals("zài", bySurface["在"])
        assertEquals("yínháng", bySurface["银行"])
        assertEquals("gōngzuò", bySurface["工作"])
        assertEquals("le", bySurface["了"])
        assertEquals("sānnián", bySurface["三年"])

        val traditional = "我們在學校學習。"
        val tradGuides = SubtitleReadingGuides.guides(traditional, "zh-TW")
        val tradBySurface = tradGuides.associate { traditional.substring(it.startIndex, it.endIndex) to it.reading }
        assertTrue(tradBySurface["學校"]?.isNotEmpty() == true)
        assertTrue(tradBySurface["學習"]?.isNotEmpty() == true)
    }

    @Test
    fun ignoresUnsupportedLanguagesAndSurvivesMemoryRelease() {
        assertTrue(SubtitleReadingGuides.guides("Hello world", "en").isEmpty())
        assertTrue(SubtitleReadingGuides.guides("Xin chào Nhật Bản", "vi").isEmpty())
        assertTrue(ChineseMorphology.awaitReady())
        val before = SubtitleReadingGuides.guides("今天天气很好", "zh")
        assertTrue(before.isNotEmpty())
        SubtitleReadingGuides.releaseMemory()
        assertEquals(before, SubtitleReadingGuides.guides("今天天气很好", "zh"))
    }
}
