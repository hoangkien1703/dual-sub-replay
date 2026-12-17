package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleWord
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CaptionContrastTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun makeTheBackdropTransparentAndKeepReadableSubtitleText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = studyPreferences(context)
        val opacity = prefs.getInt(BOX_OPACITY, -1)
        val shadow = prefs.getBoolean(BOX_TEXT_SHADOW, false)
        val hadShadow = prefs.contains(BOX_TEXT_SHADOW)
        try {
            prefs
                .edit()
                .remove(BOX_OPACITY)
                .remove(BOX_TEXT_SHADOW)
                .commit()
            rule.setContent {
                DualSubTheme {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column(Modifier.fillMaxSize().systemBarsPadding()) {
                            val sky = Brush.linearGradient(listOf(Color(0xff2d5d78), Color(0xffcca974), Color(0xff285447)))
                            Box(Modifier.fillMaxWidth().height(190.dp).background(sky), contentAlignment = Alignment.Center) {
                                val line = "We reached the station before sunset."
                                val words = line.split(" ").mapIndexed { i, w -> SubtitleWord(w, i * 300L, i * 300L + 300) }
                                LearningSubtitleOverlay(
                                    LearningOverlayContent(line, "我们在日落前到达车站。", null, 3, words = words),
                                    1.12f,
                                    lockToVideo = true,
                                    position = 0.5f,
                                    onSettings = {},
                                    onClose = {},
                                )
                            }
                            Column(Modifier.padding(18.dp)) {
                                OverlayContrastSettings(prefs, DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY, null)
                            }
                        }
                    }
                }
            }
            saveUiEvidence("subtitle-box-default-opacity")
            val slider = rule.onNodeWithTag(BOX_OPACITY)
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(100f) }
            rule.runOnIdle { assertEquals(100, prefs.getInt(BOX_OPACITY, -1)) }
            rule.onNodeWithTag(BOX_TEXT_SHADOW).performClick()
            for (percent in listOf(75f, 50f, 25f, 0f)) {
                slider.performSemanticsAction(SemanticsActions.SetProgress) { it(percent) }
                rule.waitForIdle()
            }
            rule.runOnIdle {
                assertEquals(0, prefs.getInt(BOX_OPACITY, -1))
                assertTrue(prefs.getBoolean(BOX_TEXT_SHADOW, false))
            }
            rule.waitForIdle()
            saveUiEvidence("subtitle-box-transparent")
        } finally {
            val editor = prefs.edit()
            if (opacity < 0) editor.remove(BOX_OPACITY) else editor.putInt(BOX_OPACITY, opacity)
            if (hadShadow) editor.putBoolean(BOX_TEXT_SHADOW, shadow) else editor.remove(BOX_TEXT_SHADOW)
            editor.commit()
        }
    }
}
