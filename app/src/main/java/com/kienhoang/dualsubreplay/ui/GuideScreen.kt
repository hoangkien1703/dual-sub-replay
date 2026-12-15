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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.DEFAULT_DAILY_GOAL_MINUTES
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.launch

private data class GuidePage(
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int,
    val imageRes: Int? = null,
    @StringRes val imageContentDescriptionRes: Int? = null,
    val imageAspectRatio: Float? = null,
    val imageCropFromTop: Boolean = false,
)

/**
 * The first-launch guide. Its last page asks for a daily goal; [onFinish] receives the chosen minutes, or
 * null when the goal page's Skip is pressed. Skip on an earlier page jumps to the goal page.
 * [startOnGoal] opens on the goal page, for someone who finished the guide before the goal joined it.
 */
@Composable
fun GuideScreen(
    onFinish: (goalMinutes: Int?) -> Unit,
    startOnGoal: Boolean = false,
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
            modifier = Modifier
                .fillMaxSize()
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
                    GuidePageContent(
                        page = pages[pageIndex],
                        modifier = Modifier.fillMaxSize().testTag("guide_page_$pageIndex"),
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
private fun GuidePageContent(page: GuidePage, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val imageRes = page.imageRes
        val aspectRatio = page.imageAspectRatio
        if (imageRes != null && aspectRatio != null) {
            Image(
                painter = painterResource(imageRes),
                contentDescription = page.imageContentDescriptionRes?.let { stringResource(it) },
                contentScale = ContentScale.Crop,
                alignment = if (page.imageCropFromTop) Alignment.TopCenter else Alignment.Center,
                // A TV screen is short: the picture shrinks to the space left, so the buttons stay on screen.
                modifier = Modifier
                    .then(
                        if (LocalTvLayout.current) {
                            Modifier.weight(1f, fill = false).aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                        } else {
                            Modifier.fillMaxWidth().aspectRatio(aspectRatio)
                        },
                    ).clip(RoundedCornerShape(20.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            )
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
        imageRes = R.drawable.guide_caption_panel,
        imageContentDescriptionRes = R.string.onboarding_guide_replay_image,
        imageAspectRatio = 3f / 4f,
        imageCropFromTop = true,
    ),
)
