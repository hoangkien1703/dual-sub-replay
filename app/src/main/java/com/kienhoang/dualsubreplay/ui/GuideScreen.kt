package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.DEFAULT_DAILY_GOAL_MINUTES
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.LOGO_CYAN
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.launch

private data class GuidePage(
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val imageRes: Int? = null,
    @StringRes val imageContentDescriptionRes: Int? = null,
    val imageAspectRatio: Float? = null,
)

/**
 * The first-launch guide. Its last page asks for a daily goal; [onFinish] receives the chosen minutes, or
 * null when the goal page's Skip is pressed. Skip on an earlier page jumps to the goal page.
 * [startOnGoal] opens on the goal page, for someone who finished the guide before the goal joined it.
 * [learning] and [native] are the languages of the lines in the replay page's picture.
 */
@Composable
internal fun GuideScreen(
    onFinish: (goalMinutes: Int?) -> Unit,
    startOnGoal: Boolean = false,
    scene: SetupScene? = null,
    sceneModifier: Modifier = Modifier,
    learning: String? = null,
    native: String? = null,
) {
    val pages = remember { guidePages() }
    val goalPage = pages.size
    val pagerState = rememberPagerState(initialPage = if (startOnGoal) goalPage else 0, pageCount = { pages.size + 1 })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == goalPage
    var goalMinutes by rememberSaveable { mutableIntStateOf(DEFAULT_DAILY_GOAL_MINUTES) }

    Surface(
        modifier = Modifier.fillMaxSize().testTag("guide_screen"),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            // The app draws edge to edge, so keep Skip and Next clear of the navigation bar (3-button bars are 48 dp).
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        if (isLastPage) {
                            onFinish(null)
                        } else {
                            scope.launch { pagerState.animateScrollToPage(goalPage) }
                        }
                    },
                    modifier = Modifier.tvButtonFocusRing().testTag(if (isLastPage) "daily_goal_skip" else "guide_skip"),
                ) {
                    Text(stringResource(R.string.onboarding_skip), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("guide_pager"),
            ) { pageIndex ->
                if (pageIndex == goalPage) {
                    DailyGoalPage(
                        minutes = goalMinutes,
                        onSelect = { goalMinutes = it },
                        modifier = Modifier.fillMaxSize().testTag("daily_goal_setup"),
                    )
                } else {
                    val scrollable = scene != null && !LocalTvLayout.current
                    val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
                    GuidePageContent(
                        page = pages[pageIndex],
                        scene = scene?.takeIf { pageIndex == 0 },
                        sceneModifier = sceneModifier,
                        modifier = Modifier.fillMaxSize().testTag("guide_page_$pageIndex").then(scroll),
                        picture = { GuideReplayPicture(learning, native, it) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            GuidePageIndicator(
                pageCount = pages.size + 1,
                currentPage = pagerState.currentPage,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    if (isLastPage) {
                        onFinish(goalMinutes)
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .tvStartFocus()
                    .tvButtonFocusRing()
                    .testTag(if (isLastPage) "guide_done" else "guide_next"),
            ) {
                Text(stringResource(if (isLastPage) R.string.onboarding_guide_get_started else R.string.onboarding_guide_next))
            }
        }
    }
}

@Composable
private fun GuidePageContent(
    page: GuidePage,
    scene: SetupScene?,
    sceneModifier: Modifier,
    modifier: Modifier = Modifier,
    picture: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val imageRes = page.imageRes
        val aspectRatio = page.imageAspectRatio
        if (aspectRatio != null) {
            // Let the scene grow past its usual ratio when large subtitles wrap.
            val flexible = scene != null && !LocalTvLayout.current
            val frame =
                Modifier
                    .then(
                        if (flexible) {
                            Modifier.fillMaxWidth()
                        } else {
                            // A short screen (a TV, or a phone once the navigation bar is kept clear) shrinks the
                            // picture to the space left, so the title and text below it stay on screen.
                            Modifier.weight(1f, fill = false).aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                        },
                    ).then(if (scene != null) sceneModifier else Modifier)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            Box(frame, contentAlignment = Alignment.BottomCenter) {
                if (flexible) Spacer(Modifier.fillMaxWidth().aspectRatio(aspectRatio))
                if (imageRes == null) {
                    picture(Modifier.matchParentSize())
                } else {
                    Image(
                        painter = painterResource(scene?.image ?: imageRes),
                        contentDescription = page.imageContentDescriptionRes?.let { stringResource(it) },
                        contentScale = ContentScale.Crop,
                        alignment = if (scene != null) Alignment.TopCenter else Alignment.Center,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                if (scene != null) SceneGreeting(scene)
            }
            Spacer(Modifier.height(28.dp))
        }
        Text(
            text = stringResource(page.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(page.bodyRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SceneGreeting(scene: SetupScene) {
    val original = welcomeGreeting(scene.learning)
    val translation = welcomeGreeting(scene.native)
    Column(
        Modifier
            .padding(12.dp)
            .background(Color.Black.copy(alpha = .82f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(original, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Color.White)
        if (translation != original) {
            Text(translation, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = LOGO_CYAN)
        }
    }
}

@Composable
private fun GuidePageIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (index == currentPage) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

private fun guidePages(): List<GuidePage> = listOf(
    GuidePage(
        titleRes = R.string.onboarding_guide_dual_subtitles_title,
        bodyRes = R.string.onboarding_guide_dual_subtitles_body,
        imageRes = R.drawable.guide_dual_subtitles,
        imageContentDescriptionRes = R.string.onboarding_guide_dual_subtitles_image,
        imageAspectRatio = 16f / 10f,
    ),
    GuidePage(
        titleRes = R.string.onboarding_guide_replay_title,
        bodyRes = R.string.onboarding_guide_replay_body,
        // No image: this page shows [GuideReplayPicture].
        imageAspectRatio = 3f / 4f,
    ),
)
