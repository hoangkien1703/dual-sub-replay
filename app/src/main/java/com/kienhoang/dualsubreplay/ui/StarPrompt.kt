package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.ImmersionRepository
import com.kienhoang.dualsubreplay.data.LEARNING_SINCE_MIN_MS
import com.kienhoang.dualsubreplay.data.MILESTONE_SEEN_PREFERENCE
import com.kienhoang.dualsubreplay.data.PROJECT_SITE_URL
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_ASKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_DONE_PREFERENCE
import com.kienhoang.dualsubreplay.data.STAR_PROMPT_DUE_PREFERENCE
import com.kienhoang.dualsubreplay.data.StarPromptMemory
import com.kienhoang.dualsubreplay.data.dueMilestone
import com.kienhoang.dualsubreplay.data.firstMilestoneSeen
import com.kienhoang.dualsubreplay.data.firstStarPromptDue
import com.kienhoang.dualsubreplay.data.starPromptCalm
import com.kienhoang.dualsubreplay.data.starPromptDue
import com.kienhoang.dualsubreplay.data.starPromptLater
import com.kienhoang.dualsubreplay.data.starPromptLearningSince
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.brandBackground
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Reads and keeps when the star card is due, whether Maybe later was used, whether it is finished, and
 * the highest milestone already celebrated.
 */
internal class StarPromptController(
    private val preferences: SharedPreferences,
) {
    var memory by mutableStateOf(read())
        private set

    var milestoneSeen by mutableIntStateOf(preferences.getInt(MILESTONE_SEEN_PREFERENCE, -1))
        private set

    private fun read() =
        StarPromptMemory(
            dueMs = preferences.getLong(STAR_PROMPT_DUE_PREFERENCE, -1),
            asks = preferences.getInt(STAR_PROMPT_ASKS_PREFERENCE, 0),
            done = preferences.getBoolean(STAR_PROMPT_DONE_PREFERENCE, false),
        )

    private fun save(next: StarPromptMemory) {
        memory = next
        preferences.edit {
            putLong(STAR_PROMPT_DUE_PREFERENCE, next.dueMs)
            putInt(STAR_PROMPT_ASKS_PREFERENCE, next.asks)
            putBoolean(STAR_PROMPT_DONE_PREFERENCE, next.done)
        }
    }

    /** The first time this version runs: when the star card becomes due, and which milestones are already passed. */
    fun start(
        totalMs: Long,
        updatedFromOlderVersion: Boolean,
    ) {
        if (memory.dueMs < 0 && !memory.done) save(memory.copy(dueMs = firstStarPromptDue(totalMs, updatedFromOlderVersion)))
        if (milestoneSeen < 0) seeMilestone(firstMilestoneSeen(totalMs))
    }

    fun later(totalMs: Long) = save(starPromptLater(memory, totalMs))

    fun finish() = save(memory.copy(done = true))

    fun seeMilestone(hours: Int) {
        milestoneSeen = hours
        preferences.edit { putInt(MILESTONE_SEEN_PREFERENCE, hours) }
    }
}

/** A card to show now with its actions: the one-time star card or a watched-hours milestone. */
internal sealed interface LearningCelebration {
    val learningSince: String?

    class Star(
        val totalMs: Long,
        override val learningSince: String?,
        val onStar: () -> Unit,
        val onShare: () -> Unit,
        val onLater: () -> Unit,
    ) : LearningCelebration

    class Milestone(
        val hours: Int,
        override val learningSince: String?,
        val onShare: () -> Unit,
        val onClose: () -> Unit,
    ) : LearningCelebration
}

/**
 * The star card or a milestone card when one is due and the moment is calm (no video page, or the video
 * ended), else null; the star card goes first. Star on GitHub and Share with a friend finish the star card
 * for good; Maybe later asks once more 5 watched hours later. A milestone shows once.
 */
@Composable
internal fun rememberLearningCelebration(enabled: Boolean): LearningCelebration? {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val controller = remember(preferences) { StarPromptController(preferences) }
    val repository = remember(context) { ImmersionRepository.get(context) }
    val days by repository.days.collectAsState()
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(repository) {
        runCatching { repository.refresh() }
        controller.start(repository.days.value.sumOf { it.ms }, updatedFromOlderVersion(context))
        loaded = true
    }
    // Until the first value arrives the moment is not calm, so a card can never flash over a video.
    val calm by remember { WebVideoBridge.playback.map(::starPromptCalm).distinctUntilChanged() }.collectAsState(initial = false)
    val totalMs = remember(days) { days.sumOf { it.ms } }
    val locale = LocalConfiguration.current.locales[0]
    val longEnough = totalMs >= LEARNING_SINCE_MIN_MS
    val since =
        remember(context, locale, longEnough) {
            starPromptLearningSince(firstInstallTime(context), System.currentTimeMillis(), ZoneId.systemDefault(), totalMs)
                ?.let { learningSinceText(it, locale) }
        }
    if (!enabled || !loaded || !calm) return null
    if (starPromptDue(controller.memory, totalMs)) {
        return LearningCelebration.Star(
            totalMs = totalMs,
            learningSince = since,
            onStar = {
                controller.finish()
                openInBrowser(context, PROJECT_REPOSITORY_URL)
            },
            onShare = {
                controller.finish()
                shareTheApp(context)
            },
            onLater = { controller.later(totalMs) },
        )
    }
    val milestone = dueMilestone(totalMs, controller.milestoneSeen) ?: return null
    return LearningCelebration.Milestone(
        hours = milestone,
        learningSince = since,
        onShare = {
            controller.seeMilestone(milestone)
            shareMilestone(context, milestone)
        },
        onClose = { controller.seeMilestone(milestone) },
    )
}

/** The card for [celebration]: the star card or a milestone card. */
@Composable
internal fun LearningCelebrationCard(celebration: LearningCelebration) {
    when (celebration) {
        is LearningCelebration.Star ->
            StarPromptCard(
                totalMs = celebration.totalMs,
                learningSince = celebration.learningSince,
                onStar = celebration.onStar,
                onShare = celebration.onShare,
                onLater = celebration.onLater,
            )
        is LearningCelebration.Milestone ->
            MilestoneCard(
                hours = celebration.hours,
                learningSince = celebration.learningSince,
                onShare = celebration.onShare,
                onClose = celebration.onClose,
            )
    }
}

/** True when this install came from an update rather than a fresh install. */
internal fun updatedFromOlderVersion(context: Context): Boolean =
    runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

internal fun firstInstallTime(context: Context): Long =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrDefault(0L)

/** "October 2026" in the interface language. */
internal fun learningSinceText(
    month: YearMonth,
    locale: Locale,
): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMyyyy")
    val date = java.util.Date.from(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant())
    return SimpleDateFormat(pattern, locale).format(date)
}

/** The Android share sheet with a short line about the app and the website link. */
internal fun shareTheApp(context: Context) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.star_prompt_share_text, PROJECT_SITE_URL))
    try {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.star_prompt_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        // Nothing on this phone can share text; the card closes anyway.
    }
}

/**
 * The card itself: the watched time large, a warm line on why a star helps, then Star on GitHub, Share
 * with a friend and Maybe later.
 */
@Composable
internal fun StarPromptCard(
    totalMs: Long,
    learningSince: String?,
    onStar: () -> Unit,
    onShare: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("star_prompt"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).brandBackground(brandColors(), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.star_prompt_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (learningSince != null) {
                        Text(
                            stringResource(R.string.star_prompt_since, learningSince),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("star_prompt_since"),
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                immersionDurationText(totalMs),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("star_prompt_time"),
            )
            Text(
                stringResource(R.string.star_prompt_time_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.star_prompt_message), style = MaterialTheme.typography.bodyMedium)
            // The reason for the ask sits on its own, right above the button it explains.
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.star_prompt_why),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag("star_prompt_why"),
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onStar, modifier = Modifier.fillMaxWidth().testTag("star_prompt_star")) {
                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.star_prompt_star))
            }
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f).testTag("star_prompt_share")) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.star_prompt_share), textAlign = TextAlign.Center)
                }
                TextButton(onClick = onLater, modifier = Modifier.testTag("star_prompt_later")) {
                    Text(stringResource(R.string.star_prompt_later), textAlign = TextAlign.Center)
                }
            }
        }
    }
}
