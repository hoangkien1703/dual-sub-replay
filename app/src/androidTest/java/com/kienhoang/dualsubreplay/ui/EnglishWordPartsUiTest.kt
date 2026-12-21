package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.EnglishWordParts
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The word card's Word parts section (spec docs/specs/2026-12-21-word-parts-on-word-card.md). */
class EnglishWordPartsUiTest {
    @get:Rule val compose = createComposeRule()

    @Before
    @After
    fun openAllSections() {
        val editor = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext).edit()
        WORD_CARD_SECTION_KEYS.forEach(editor::remove)
        editor.commit()
    }

    @Test
    fun aCommonEnglishWordShowsItsPartsAndTheirMeanings() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue(EnglishWordParts.awaitReady())
        val segment = SubtitleSegment(1, 1000, 3000, "Her unhappiness showed.", null)
        val unhappiness =
            LearningWordSelection(AnalyzedToken("unhappiness", 4, 15, PartOfSpeech.NOUN), "en", "es", null, segment, false)
        compose.setContent {
            DualSubTheme { WordLearningDialog(unhappiness, false, { "infelicidad" }, { _, _ -> }, {}, null, {}) }
        }
        compose.onNodeWithTag("word_parts_formula").assertTextEquals("un- + happy + -ness")
        compose.onNodeWithTag("word_part_0").assertTextContains("Prefix · not; the opposite of")
        compose.onNodeWithTag("word_part_1").assertTextContains("Base word")
        compose.onNodeWithTag("word_part_2").assertTextContains("Suffix", substring = true)
        compose.onNodeWithTag("word_parts_section").performScrollTo()
        saveUiEvidence("word-card-word-parts")
        // The heading folds the section away, and later cards remember it.
        compose.onNodeWithTag("word_parts_section_header").performClick()
        compose.onNodeWithTag("word_parts_formula").assertDoesNotExist()
    }

    @Test
    fun vietnameseMeaningsForVietnameseLearnersAndNoPartsInThePlayBuildOrForOtherWords() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue(EnglishWordParts.awaitReady())
        val impossible =
            LearningWordSelection(AnalyzedToken("impossible", 0, 10, PartOfSpeech.ADJECTIVE), "en", "vi", null, null, false)
        val playBuild = mutableStateOf(false)
        val shown = mutableStateOf(impossible)
        compose.setContent { DualSubTheme { Column { EnglishWordPartsSection(shown.value, playBuild = playBuild.value) } } }
        compose.onNodeWithTag("word_parts_formula").assertTextEquals("im- + possible")
        compose.onNodeWithTag("word_part_0").assertTextContains("không", substring = true)
        playBuild.value = true
        compose.onNodeWithTag("word_parts_section").assertDoesNotExist()
        playBuild.value = false
        shown.value = impossible.copy(token = AnalyzedToken("table", 0, 5, PartOfSpeech.NOUN))
        compose.onNodeWithTag("word_parts_section").assertDoesNotExist()
        shown.value = impossible.copy(wordLanguage = "es")
        compose.onNodeWithTag("word_parts_section").assertDoesNotExist()
    }
}
