package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Rule
import org.junit.Test
import java.io.File

class NovelReaderUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun tapTranslation() {
        compose.onNodeWithTag("novel_toggle").performTouchInput { click() }
        // detectTapGestures defers a single tap until the double tap window closes.
        compose.mainClock.advanceTimeBy(650)
        compose.waitForIdle()
    }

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
                Surface { NovelReader(NovelPage(NovelBook(lines.keys.toList())), study, "Chapter 1", 0, {}, null, null, {}) }
            }
        }
        compose.onNodeWithText(lines.keys.first()).assertIsDisplayed()
        tapTranslation()
        compose.onNodeWithText(lines.values.first()).assertIsDisplayed()
        compose.onNodeWithText(lines.keys.first()).assertDoesNotExist()
        compose.onNodeWithTag("novel_BOTH").performScrollTo().performClick()
        compose.onNodeWithText(lines.keys.first()).assertIsDisplayed()
        compose.onNodeWithText(lines.values.first()).assertIsDisplayed()
        saveUiEvidence("explore-novel-bilingual")
        val preferences =
            InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences(
                "dual_sub_preferences",
                Context.MODE_PRIVATE,
            )
        val original = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
        try {
            compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
            compose.waitForIdle()
            saveUiEvidence("explore-novel-bilingual-light")
        } finally {
            compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, original).commit() }
        }
        tapTranslation()
        compose.onNodeWithText(lines.values.first()).assertDoesNotExist()
    }

    @Test
    fun aSidewaysPhotoIsReadUpright() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "sideways.jpg")
        try {
            val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val read = context.uprightImage(Uri.fromFile(file))
            org.junit.Assert.assertEquals(40 to 80, read.width to read.height)
        } finally {
            file.delete()
        }
    }

    @Test
    fun imageOverlayLeavesOriginalBitmapAlone() {
        val bitmap = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888)
        val page = NovelPage(NovelBook(listOf("Lake")), bitmap, listOf(Rect(30, 30, 330, 110)))
        val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, rows -> rows.map { "Hồ" } }, {})
        compose.setContent {
            DualSubTheme {
                val scope = rememberCoroutineScope()
                val study = remember { NovelStudy(WebBrowserSession(actions, scope, "en", "vi") {}, NovelOptions()) }
                NovelReader(page, study, "Page 1", 0, {}, null, null, {})
            }
        }
        tapTranslation()
        compose.onAllNodesWithText("Hồ").onFirst().assertIsDisplayed()
        tapTranslation()
        compose.onNodeWithText("Hồ").assertDoesNotExist()
        org.junit.Assert.assertEquals(0, bitmap.getPixel(40, 40))
    }
}
