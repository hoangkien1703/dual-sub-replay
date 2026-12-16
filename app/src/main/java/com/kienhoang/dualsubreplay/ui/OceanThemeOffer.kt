package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay

/*
 * New colors for new installs only (owner request 2026-12-15). Ocean and the "Match app theme"
 * subtitle box became the defaults in v1.11.0. Someone who set up the app before that keeps the deep
 * teal theme and box they had, and gets a one-time card offering Ocean: Try it, then Undo, or Not now.
 */

/** Set on the first start of a version with this check, so it runs once per install. */
internal const val COLOR_DEFAULTS_CHECKED_PREFERENCE = "color_defaults_checked"

/** [OCEAN_OFFER_PENDING] while the Ocean card waits, [OCEAN_OFFER_ANSWERED] after it; absent: never offered. */
internal const val OCEAN_OFFER_PREFERENCE = "ocean_theme_offer"

/** True when the deep teal box was kept by [keepColorsForEarlierInstall], not picked by the person. */
internal const val OCEAN_OFFER_KEPT_BOX_PREFERENCE = "ocean_theme_kept_box"

internal const val OCEAN_OFFER_PENDING = "pending"
internal const val OCEAN_OFFER_ANSWERED = "answered"

/** The theme and box everyone had before Ocean. */
internal val EARLIER_DEFAULT_THEME_KEY = AppColorThemeOption.DEEP_TEAL.key
internal val EARLIER_DEFAULT_BOX_KEY = SubtitleBoxBackgroundOption.DEEP_TEAL.key

internal const val OCEAN_OFFER_TAG = "ocean_offer"
internal const val OCEAN_OFFER_TRY_TAG = "ocean_offer_try"
internal const val OCEAN_OFFER_NOT_NOW_TAG = "ocean_offer_not_now"
internal const val OCEAN_OFFER_UNDO_TAG = "ocean_offer_undo"

/** How long Undo stays after Try it, as for a theme change in settings. */
private const val OCEAN_UNDO_MILLIS = 6_000L

/**
 * Runs once per install, before the first screen: an install that finished setup before this version
 * stores the colors it showed (deep teal) wherever nothing was picked, so nothing changes by itself,
 * and is offered Ocean unless it already uses it. A new install stores nothing and gets the defaults.
 */
internal fun keepColorsForEarlierInstall(preferences: SharedPreferences) {
    if (preferences.getBoolean(COLOR_DEFAULTS_CHECKED_PREFERENCE, false)) return
    val editor = preferences.edit().putBoolean(COLOR_DEFAULTS_CHECKED_PREFERENCE, true)
    if (preferences.getBoolean("onboarding_completed", false)) {
        val theme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null) ?: EARLIER_DEFAULT_THEME_KEY
        val keptBox = !preferences.contains(SUBTITLE_BOX_BACKGROUND_PREFERENCE)
        editor.putString(APP_COLOR_THEME_PREFERENCE, theme)
        if (keptBox) editor.putString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, EARLIER_DEFAULT_BOX_KEY)
        editor.putBoolean(OCEAN_OFFER_KEPT_BOX_PREFERENCE, keptBox)
        if (theme != AppColorThemeOption.OCEAN.key) editor.putString(OCEAN_OFFER_PREFERENCE, OCEAN_OFFER_PENDING)
    }
    editor.commit()
}

/** True while the Ocean card waits for Try it or Not now. */
internal fun oceanOfferPending(preferences: SharedPreferences): Boolean =
    preferences.getString(OCEAN_OFFER_PREFERENCE, null) == OCEAN_OFFER_PENDING &&
        storedAppColorTheme(preferences.getString(APP_COLOR_THEME_PREFERENCE, null)) != AppColorThemeOption.OCEAN

/** The stored theme and box before Try it, which Undo puts back. */
internal data class ColorsBeforeOcean(
    val theme: String?,
    val box: String?,
)

/**
 * Try it: Ocean, and the box that matches it when the box was only kept for this person (a box they
 * picked stays). Returns what Undo puts back. The card is answered either way, so it never comes back.
 */
internal fun tryOcean(preferences: SharedPreferences): ColorsBeforeOcean {
    val before =
        ColorsBeforeOcean(
            theme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null),
            box = preferences.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, null),
        )
    val editor =
        preferences
            .edit()
            .putString(OCEAN_OFFER_PREFERENCE, OCEAN_OFFER_ANSWERED)
            .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.OCEAN.key)
    val boxWasKept = preferences.getBoolean(OCEAN_OFFER_KEPT_BOX_PREFERENCE, false) && before.box == EARLIER_DEFAULT_BOX_KEY
    if (boxWasKept) editor.putString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, SubtitleBoxBackgroundOption.APP_THEME.key)
    editor.commit()
    return before
}

/** Undo after Try it: the theme and box from before, exactly. */
internal fun undoOcean(
    preferences: SharedPreferences,
    before: ColorsBeforeOcean,
) {
    preferences
        .edit()
        .apply {
            if (before.theme == null) remove(APP_COLOR_THEME_PREFERENCE) else putString(APP_COLOR_THEME_PREFERENCE, before.theme)
            if (before.box ==
                null
            ) {
                remove(SUBTITLE_BOX_BACKGROUND_PREFERENCE)
            } else {
                putString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, before.box)
            }
        }.commit()
}

/** Not now, or a theme picked in settings: the card is answered and never shows again. */
internal fun answerOceanOffer(preferences: SharedPreferences) {
    if (preferences.getString(OCEAN_OFFER_PREFERENCE, null) == OCEAN_OFFER_PENDING) {
        preferences.edit().putString(OCEAN_OFFER_PREFERENCE, OCEAN_OFFER_ANSWERED).apply()
    }
}

/** The Ocean card to show now: waiting for an answer, or after Try it with Undo. */
internal class OceanOffer(
    val switched: Boolean,
    val tryIt: () -> Unit,
    val notNow: () -> Unit,
    val undo: () -> Unit,
)

/**
 * The Ocean card's state. It waits while [othersShown] and shows only on the YouTube home page ([onHome]), then
 * stays until answered or for [HOME_CARD_SHOW_MS] (unanswered, it comes back after the app opens again). Undo
 * after Try it stays for a few seconds whatever else happens.
 */
@Composable
internal fun rememberOceanOffer(
    othersShown: Boolean,
    onHome: Boolean,
): OceanOffer? {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val pending by rememberStoredSetting(OCEAN_OFFER_PREFERENCE, APP_COLOR_THEME_PREFERENCE) { oceanOfferPending(it) }
    val visible = rememberHomeCardShows(ready = pending && !othersShown, onHome = onHome)
    var before by remember { mutableStateOf<ColorsBeforeOcean?>(null) }
    LaunchedEffect(before) {
        if (before != null) {
            delay(OCEAN_UNDO_MILLIS)
            before = null
        }
    }
    val undoFrom = before
    if (undoFrom == null && !(pending && visible)) return null
    return OceanOffer(
        switched = undoFrom != null,
        tryIt = { before = tryOcean(preferences) },
        notNow = { answerOceanOffer(preferences) },
        undo = {
            undoFrom?.let { undoOcean(preferences, it) }
            before = null
        },
    )
}

/** "There's a new Ocean theme" with Not now and Try it; after Try it, "Theme changed to Ocean" with Undo. */
@Composable
internal fun OceanOfferCard(offer: OceanOffer) {
    val ocean = stringResource(AppColorThemeOption.OCEAN.labelRes)
    val text = if (offer.switched) stringResource(R.string.settings_theme_changed, ocean) else stringResource(R.string.ocean_offer_text)
    NoticeCard(Icons.Default.Palette, text, OCEAN_OFFER_TAG) {
        if (offer.switched) {
            TextButton(onClick = offer.undo, modifier = Modifier.testTag(OCEAN_OFFER_UNDO_TAG)) {
                Text(stringResource(R.string.settings_colors_undo))
            }
        } else {
            TextButton(onClick = offer.notNow, modifier = Modifier.testTag(OCEAN_OFFER_NOT_NOW_TAG)) {
                Text(stringResource(R.string.updates_not_now))
            }
            TextButton(onClick = offer.tryIt, modifier = Modifier.testTag(OCEAN_OFFER_TRY_TAG)) {
                Text(stringResource(R.string.ocean_offer_try))
            }
        }
    }
}

/**
 * The card that waits until nothing else is shown: the one-time Ocean card (owner request 2026-12-15), else the
 * star or a milestone card (owner requests 2026-11-29), never on a TV. Both show only on the YouTube home page and
 * stay until tapped or for [HOME_CARD_SHOW_MS] (owner rule 2026-12-16): a star card left alone asks again later
 * (as Maybe later does), a milestone card left alone counts as seen.
 */
@Composable
internal fun rememberLastNoticeCard(
    onHome: Boolean,
    othersShown: Boolean,
): (@Composable () -> Unit)? {
    val ocean = rememberOceanOffer(othersShown = othersShown, onHome = onHome)
    val celebration = rememberLearningCelebration(enabled = !LocalTvLayout.current)
    val currentCelebration by rememberUpdatedState(celebration)
    val celebrationShows =
        rememberHomeCardShows(
            ready = celebration != null && ocean == null && !othersShown,
            onHome = onHome,
            key = celebration?.let(::celebrationKey),
        ) {
            when (val shown = currentCelebration) {
                is LearningCelebration.Star -> shown.onLater()
                is LearningCelebration.Milestone -> shown.onClose()
                null -> Unit
            }
        }
    return when {
        ocean != null -> {
            { OceanOfferCard(ocean) }
        }
        celebration != null && celebrationShows -> {
            { LearningCelebrationCard(celebration) }
        }
        else -> null
    }
}

/** Tells one celebration from the next; the star card's watched time changes while it shows, so it is left out. */
private fun celebrationKey(celebration: LearningCelebration): String =
    when (celebration) {
        is LearningCelebration.Star -> "star"
        is LearningCelebration.Milestone -> "milestone:${celebration.hours}"
    }
