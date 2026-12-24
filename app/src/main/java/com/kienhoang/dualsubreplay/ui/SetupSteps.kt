package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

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

/** A local scene supplied only by the cinematic welcome. */
internal data class SetupScene(
    val image: Int,
    val learning: String,
    val native: String,
)

@Composable
internal fun SetupFlow(
    step: SetupStep,
    onLanguages: (nativeLanguage: String, learningLanguage: String) -> Unit,
    onSkipLanguages: (nativeLanguage: String?) -> Unit,
    guideCompleted: Boolean,
    initialNativeLanguage: String? = null,
    scene: SetupScene? = null,
    learning: String? = null,
    native: String? = null,
    onGuideDone: (goalMinutes: Int?) -> Unit,
) {
    val content: @Composable (SharedTransitionScope?) -> Unit = { shared ->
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
            val tile =
                shared?.run {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState("setup_scene"),
                        animatedVisibilityScope = this@AnimatedContent,
                    )
                }
            when (shown) {
                SetupStep.LANGUAGES ->
                    LanguageSetupScreen(
                        continuedLogo = tile,
                        onComplete = onLanguages,
                        onSkip = onSkipLanguages,
                        initialNativeLanguage = initialNativeLanguage,
                    )
                // Someone who finished the guide before the goal joined it sees only the goal page.
                SetupStep.GUIDE ->
                    GuideScreen(
                        onFinish = onGuideDone,
                        startOnGoal = guideCompleted,
                        scene = scene,
                        sceneModifier = tile ?: Modifier,
                        learning = learning,
                        native = native,
                    )
            }
        }
    }
    if (scene == null) {
        content(null)
    } else {
        // Keep the window behind the fading pages from flashing through during the handoff.
        SharedTransitionLayout(Modifier.background(MaterialTheme.colorScheme.background)) { content(this) }
    }
}

private const val SETUP_STEP_MILLIS = 280
private const val SETUP_STEP_SHIFT_DIVISOR = 4
