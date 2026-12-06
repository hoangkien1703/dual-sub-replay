package com.kienhoang.dualsubreplay.data

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Pure-math FSRS-5 spaced-repetition scheduler (open-spaced-repetition default 19 weights, MIT,
 * zero external dependencies). Mirrored verbatim in `browser-extension/data/vocabulary.js`.
 */
internal data class FsrsState(
    val stability: Double,
    val difficulty: Double,
    val reps: Int,
    val lapses: Int,
    val lastReviewAt: Long,
)

internal data class FsrsReviewResult(
    val state: FsrsState,
    val intervalMs: Long,
    val dueAt: Long,
)

internal object FsrsScheduler {
    /** Default FSRS-5 19 parameters (open-spaced-repetition). */
    private val WEIGHTS =
        doubleArrayOf(
            0.40255,
            1.18385,
            3.173,
            15.69105,
            7.1949,
            0.5345,
            1.4604,
            0.0046,
            1.54575,
            0.1192,
            1.01925,
            1.9395,
            0.11,
            0.29605,
            2.2698,
            0.2315,
            2.9898,
            0.51655,
            0.6621,
        )

    internal const val DESIRED_RETENTION = 0.9
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0
    internal const val MIN_DIFFICULTY = 1.0
    internal const val MAX_DIFFICULTY = 10.0
    internal const val MIN_STABILITY = 0.1
    private const val DEFAULT_LEGACY_DIFFICULTY = 5.0
    internal const val AGAIN_INTERVAL_MS = 600_000L
    internal const val MAX_INTERVAL_DAYS = 3650L

    /** Schedules [word] for [rating] at [now] ms, seeding legacy cards from [SavedWord.intervalMs]. */
    fun review(
        word: SavedWord,
        rating: ReviewRating,
        now: Long,
    ): FsrsReviewResult {
        val grade = gradeOf(rating)
        val existing = existingState(word)
        return if (existing == null) {
            scheduleFirstReview(grade, now)
        } else {
            scheduleSubsequentReview(existing, word.intervalMs, grade, now)
        }
    }

    /** Seeds FSRS state for a card with existing FSRS metadata or a legacy interval >= 1 day. */
    internal fun existingState(word: SavedWord): FsrsState? {
        val stability = word.fsrsStability
        val difficulty = word.fsrsDifficulty
        if (stability != null && difficulty != null && stability.isFinite() && stability > 0.0 && difficulty.isFinite()) {
            return FsrsState(
                stability = stability.coerceAtLeast(MIN_STABILITY),
                difficulty = difficulty.coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY),
                reps = word.fsrsReps.coerceAtLeast(0),
                lapses = word.fsrsLapses.coerceAtLeast(0),
                lastReviewAt = word.fsrsLastReviewAt.coerceAtLeast(0L),
            )
        }
        if (word.intervalMs >= DAY_MS) {
            val seedStability = (word.intervalMs.toDouble() / DAY_MS).coerceIn(MIN_STABILITY, MAX_INTERVAL_DAYS.toDouble())
            val inferredLastReview = if (word.dueAt > word.intervalMs) word.dueAt - word.intervalMs else 0L
            return FsrsState(
                stability = seedStability,
                difficulty = DEFAULT_LEGACY_DIFFICULTY,
                reps = 1,
                lapses = 0,
                lastReviewAt = inferredLastReview,
            )
        }
        return null
    }

    private fun scheduleFirstReview(
        grade: Int,
        now: Long,
    ): FsrsReviewResult {
        val stability = initialStability(grade)
        val difficulty = initialDifficulty(grade)
        val intervalMs = intervalFor(stability, grade)
        val state =
            FsrsState(
                stability = stability,
                difficulty = difficulty,
                reps = 1,
                lapses = if (grade == 1) 1 else 0,
                lastReviewAt = now,
            )
        return FsrsReviewResult(state = state, intervalMs = intervalMs, dueAt = now + intervalMs)
    }

    private fun scheduleSubsequentReview(
        previous: FsrsState,
        previousIntervalMs: Long,
        grade: Int,
        now: Long,
    ): FsrsReviewResult {
        val elapsedDays =
            if (previous.lastReviewAt > 0L) {
                max(0.0, (now - previous.lastReviewAt).toDouble() / DAY_MS)
            } else {
                max(0.0, previousIntervalMs.toDouble() / DAY_MS)
            }
        val retrievability = forgettingCurve(elapsedDays, previous.stability)
        val nextD = nextDifficulty(previous.difficulty, grade)
        val nextS =
            when {
                elapsedDays < 1.0 -> shortTermStability(previous.stability, grade)
                grade == 1 -> nextForgetStability(previous.difficulty, previous.stability, retrievability)
                else -> nextRecallStability(previous.difficulty, previous.stability, retrievability, grade)
            }
        val intervalMs = intervalFor(nextS, grade)
        val state =
            FsrsState(
                stability = nextS,
                difficulty = nextD,
                reps = previous.reps + 1,
                lapses = if (grade == 1) previous.lapses + 1 else previous.lapses,
                lastReviewAt = now,
            )
        return FsrsReviewResult(state = state, intervalMs = intervalMs, dueAt = now + intervalMs)
    }

    internal fun initialStability(grade: Int): Double = max(MIN_STABILITY, WEIGHTS[grade - 1])

    internal fun initialDifficulty(grade: Int): Double =
        (WEIGHTS[4] - exp(WEIGHTS[5] * (grade - 1)) + 1.0).coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY)

    internal fun forgettingCurve(
        elapsedDays: Double,
        stability: Double,
    ): Double = (1.0 + FACTOR * elapsedDays / stability).pow(DECAY)

    internal fun nextDifficulty(
        difficulty: Double,
        grade: Int,
    ): Double {
        val delta = -WEIGHTS[6] * (grade - 3)
        val damped = difficulty + delta * (10.0 - difficulty) / 9.0
        val meanReverted = WEIGHTS[7] * initialDifficulty(4) + (1.0 - WEIGHTS[7]) * damped
        return meanReverted.coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY)
    }

    internal fun shortTermStability(
        stability: Double,
        grade: Int,
    ): Double = max(MIN_STABILITY, stability * exp(WEIGHTS[17] * (grade - 3 + WEIGHTS[18])))

    internal fun nextRecallStability(
        difficulty: Double,
        stability: Double,
        retrievability: Double,
        grade: Int,
    ): Double {
        val hardPenalty = if (grade == 2) WEIGHTS[15] else 1.0
        val easyBonus = if (grade == 4) WEIGHTS[16] else 1.0
        val growth =
            exp(WEIGHTS[8]) *
                (11.0 - difficulty) *
                stability.pow(-WEIGHTS[9]) *
                (exp(WEIGHTS[10] * (1.0 - retrievability)) - 1.0) *
                hardPenalty *
                easyBonus
        return max(MIN_STABILITY, stability * (1.0 + growth))
    }

    internal fun nextForgetStability(
        difficulty: Double,
        stability: Double,
        retrievability: Double,
    ): Double {
        val computed =
            WEIGHTS[11] *
                difficulty.pow(-WEIGHTS[12]) *
                ((stability + 1.0).pow(WEIGHTS[13]) - 1.0) *
                exp(WEIGHTS[14] * (1.0 - retrievability))
        return max(MIN_STABILITY, min(stability, computed))
    }

    internal fun nextIntervalDays(stability: Double): Long {
        val raw = stability / FACTOR * (DESIRED_RETENTION.pow(1.0 / DECAY) - 1.0)
        return raw.roundToLong().coerceIn(1L, MAX_INTERVAL_DAYS)
    }

    private fun intervalFor(
        stability: Double,
        grade: Int,
    ): Long = if (grade == 1) AGAIN_INTERVAL_MS else nextIntervalDays(stability) * DAY_MS

    private fun gradeOf(rating: ReviewRating): Int =
        when (rating) {
            ReviewRating.AGAIN -> 1
            ReviewRating.HARD -> 2
            ReviewRating.GOOD -> 3
            ReviewRating.EASY -> 4
        }
}
