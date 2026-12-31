package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Rule
import org.junit.Test

class NovelReaderUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun toggleAndReadBothLanguages() {
        val lines =
            mapOf(
                "A quiet harbor" to "Bến cảng yên tĩnh",
                "The last boat left at dawn." to "Chiếc thuyền cuối cùng rời bến lúc bình minh.",
                "Only a few lanterns remained." to "Chỉ còn lại vài ngọn đèn lồng.",
            )
        val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, rows -> rows.map(lines::get) }, {})
        compose.setContent {
            DualSubTheme {
                val scope = rememberCoroutineScope()
                val study = remember { NovelStudy(WebBrowserSession(actions, scope, "en", "vi") {}, NovelOptions()) }
                NovelReader(NovelPage(NovelBook(lines.keys.toList())), study, "Chapter 1", 0, {}, null, null, {})
            }
        }
        compose.onNodeWithText(lines.keys.first()).assertIsDisplayed()
        compose.onNodeWithTag("novel_toggle").performClick()
        compose.onNodeWithText(lines.values.first()).assertIsDisplayed()
        compose.onNodeWithText(lines.keys.first()).assertDoesNotExist()
        compose.onNodeWithTag("novel_BOTH").performScrollTo().performClick()
        compose.onNodeWithText(lines.keys.first()).assertIsDisplayed()
        compose.onNodeWithText(lines.values.first()).assertIsDisplayed()
        saveUiEvidence("explore-novel-bilingual")
        compose.onNodeWithTag("novel_toggle").performClick()
        compose.onNodeWithText(lines.values.first()).assertDoesNotExist()
    }
}
