package com.kienhoang.dualsubreplay.ui

/**
 * Settings → Study tools → Play mode → Shadowing (owner pick 2026-12-08): when the learner's turn to
 * say a line ends, from the loudness of the microphone in short frames. Pure, so it is unit-tested.
 *
 * The first frames give the room's noise; speech is a few frames well above it. The turn ends after
 * a silence once the learner spoke, when nothing was said for a while, or at a limit that grows with
 * the line's length.
 */
internal class ShadowingTurnDetector(
    lineMs: Long,
    private val frameMs: Int = SHADOWING_FRAME_MS,
) {
    private val maxMs = shadowingMaxMs(lineMs)
    private var elapsedMs = 0L
    private var noiseSum = 0.0
    private var noiseFrames = 0
    private var loudRun = 0
    private var speechStartMs: Long? = null
    private var lastSpeechMs = 0L

    /** Where the learner started and stopped speaking, once they did. */
    val take: ShadowingTake?
        get() = speechStartMs?.let { start -> ShadowingTake(start, lastSpeechMs + frameMs) }

    /** Feeds one frame's loudness (RMS, 0 to 1) and says whether the turn goes on. */
    fun feed(level: Double): ShadowingStep {
        val frameStart = elapsedMs
        elapsedMs += frameMs
        if (frameStart < SHADOWING_NOISE_MS) {
            noiseSum += level
            noiseFrames++
            return ShadowingStep.LISTEN
        }
        val noise = if (noiseFrames == 0) 0.0 else noiseSum / noiseFrames
        val loud = level >= maxOf(noise * SHADOWING_SPEECH_OVER_NOISE, SHADOWING_MIN_SPEECH_LEVEL)
        loudRun = if (loud) loudRun + 1 else 0
        if (loud && speechStartMs == null && loudRun >= SHADOWING_SPEECH_FRAMES) {
            speechStartMs = frameStart - (SHADOWING_SPEECH_FRAMES - 1) * frameMs
        }
        if (loud && speechStartMs != null) lastSpeechMs = frameStart
        val spoke = speechStartMs != null
        return when {
            spoke && elapsedMs - (lastSpeechMs + frameMs) >= SHADOWING_END_SILENCE_MS -> ShadowingStep.SPOKE
            elapsedMs >= maxMs -> if (spoke) ShadowingStep.SPOKE else ShadowingStep.SILENT
            !spoke && elapsedMs >= SHADOWING_WAIT_FOR_SPEECH_MS -> ShadowingStep.SILENT
            else -> ShadowingStep.LISTEN
        }
    }
}

/** What [ShadowingTurnDetector.feed] says after a frame. */
internal enum class ShadowingStep {
    /** The turn goes on. */
    LISTEN,

    /** The learner spoke and stopped: play their voice back. */
    SPOKE,

    /** Nothing was said: the video goes on without a playback. */
    SILENT,
}

/** The part of the recording with the learner's voice, in ms from the start of the recording. */
internal data class ShadowingTake(
    val startMs: Long,
    val endMs: Long,
)

/** The longest turn for a line of [lineMs]: twice the line and a little more, within sensible bounds. */
internal fun shadowingMaxMs(lineMs: Long): Long =
    (lineMs.coerceAtLeast(0) * 2 + SHADOWING_EXTRA_MS).coerceIn(SHADOWING_MIN_TURN_MS, SHADOWING_MAX_TURN_MS)

/**
 * The samples of [take] to play back from a recording of [recordedSamples], with a little room
 * before and after the voice so its first and last sounds are not cut.
 */
internal fun shadowingPlaybackRange(
    take: ShadowingTake,
    recordedSamples: Int,
    sampleRate: Int = SHADOWING_SAMPLE_RATE,
): IntRange {
    val perMs = sampleRate / MS_PER_SECOND
    val start = ((take.startMs - SHADOWING_LEAD_MS).coerceAtLeast(0) * perMs).toInt().coerceAtMost(recordedSamples)
    val end = ((take.endMs + SHADOWING_TAIL_MS) * perMs).toInt().coerceAtMost(recordedSamples)
    return start until end
}

/**
 * How much louder to play the learner's voice: up to [SHADOWING_MAX_GAIN] times, so its loudest
 * sample reaches [SHADOWING_TARGET_PEAK] of full scale. A phone held away records quietly.
 */
internal fun shadowingGain(peak: Int): Float {
    if (peak <= 0) return 1f
    return (SHADOWING_TARGET_PEAK * Short.MAX_VALUE / peak).toFloat().coerceIn(1f, SHADOWING_MAX_GAIN)
}

/** The loudness (RMS, 0 to 1) of [count] 16-bit samples of [samples] from [from]. */
internal fun shadowingLevel(
    samples: ShortArray,
    from: Int,
    count: Int,
): Double {
    if (count <= 0) return 0.0
    var sum = 0.0
    for (index in from until from + count) {
        val value = samples[index] / Short.MAX_VALUE.toDouble()
        sum += value * value
    }
    return kotlin.math.sqrt(sum / count)
}

internal const val SHADOWING_SAMPLE_RATE = 16_000
internal const val SHADOWING_FRAME_MS = 30

/** The first part of the turn, used to hear the room's noise. */
internal const val SHADOWING_NOISE_MS = 210L

/** Speech is this many times louder than the room's noise ... */
private const val SHADOWING_SPEECH_OVER_NOISE = 3.0

/** ... and at least this loud. */
private const val SHADOWING_MIN_SPEECH_LEVEL = 0.012

/** This many loud frames in a row start speech, so a click or a cough does not. */
private const val SHADOWING_SPEECH_FRAMES = 3

/** A silence this long after speech ends the turn (pauses inside a sentence are shorter). */
internal const val SHADOWING_END_SILENCE_MS = 1_100L

/** With nothing said for this long, the video goes on. */
internal const val SHADOWING_WAIT_FOR_SPEECH_MS = 6_000L

private const val SHADOWING_EXTRA_MS = 2_500L
internal const val SHADOWING_MIN_TURN_MS = 4_000L
internal const val SHADOWING_MAX_TURN_MS = 20_000L
private const val SHADOWING_LEAD_MS = 200L
private const val SHADOWING_TAIL_MS = 250L
private const val SHADOWING_TARGET_PEAK = 0.8
private const val SHADOWING_MAX_GAIN = 4f
private const val MS_PER_SECOND = 1_000.0
