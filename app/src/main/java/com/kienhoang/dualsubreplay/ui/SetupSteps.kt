package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable

/** The first-launch steps, in order: languages, then the short guide (its last page asks for a daily goal). */
internal enum class SetupStep { LANGUAGES, GUIDE }

/** The first-launch step still to do, or null once all are done and the player shows. */
internal fun setupStep(
    onboardingCompleted: Boolean,
    guideCompleted: Boolean,
    dailyGoalPromptCompleted: Boolean,
): SetupStep? =
    when {
        !onboardingCompleted -> SetupStep.LANGUAGES
        !guideCompleted || !dailyGoalPromptCompleted -> SetupStep.GUIDE
        else -> null
    }

/**
 * The first-launch steps, each sliding in from the side as the one before finishes
 * (spec docs/specs/2026-12-07-motion-and-practice-polish.md). A planned "Get started / I already have an
 * account" screen ([accounts plan](docs/specs/2026-12-07-accounts-and-sync-plan.md)) joins as the first step.
 */
@Composable
internal fun SetupFlow(
    step: SetupStep,
    onLanguages: (nativeLanguage: String, learningLanguage: String) -> Unit,
    onSkipLanguages: (nativeLanguage: String?) -> Unit,
    guideCompleted: Boolean,
    initialNativeLanguage: String? = null,
    onGuideDone: (goalMinutes: Int?) -> Unit,
) {
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            (
                slideInHorizontally(
                    tween(SETUP_STEP_MILLIS),
                ) { it / SETUP_STEP_SHIFT_DIVISOR } + fadeIn(tween(SETUP_STEP_MILLIS))
            ) togetherWith
                fadeOut(tween(SETUP_STEP_MILLIS / 2))
        },
        label = "setup_step",
    ) { shown ->
        when (shown) {
            SetupStep.LANGUAGES ->
                LanguageSetupScreen(
                    onComplete = onLanguages,
                    onSkip = onSkipLanguages,
                    initialNativeLanguage = initialNativeLanguage,
                )
            // Someone who finished the guide before the goal joined it sees only the goal page.
            SetupStep.GUIDE -> GuideScreen(onFinish = onGuideDone, startOnGoal = guideCompleted)
        }
    }
}

private const val SETUP_STEP_MILLIS = 280
private const val SETUP_STEP_SHIFT_DIVISOR = 4
