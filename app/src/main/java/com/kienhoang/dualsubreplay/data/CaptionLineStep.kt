package com.kienhoang.dualsubreplay.data

/**
 * A build's own step for a track's caption lines, before [SubtitleMerger] makes subtitles of them.
 * `captionLineStep` in src/github and src/play returns null: no build in this repository has one
 * (docs/specs/2026-12-23-caption-line-hook.md).
 */
internal interface CaptionLineStep {
    /** Runs off the main thread while captions load, so it has to be quick; [stopped] when another video opened. */
    fun prepare(
        languageCode: String,
        generated: Boolean,
        cues: List<RawCaptionCue>,
        positionMs: Long,
        stopped: () -> Boolean,
    ): PreparedCaptionLines
}

/** The lines to use now, and [finish] when more work is left for after the captions are on screen. */
internal class PreparedCaptionLines(
    val cues: List<RawCaptionCue>,
    val finish: FinishCaptionLines? = null,
)

/** Started on the main thread and cancelled by the next load; `reload` loads the open video's captions again. */
internal fun interface FinishCaptionLines {
    suspend fun run(
        positionMs: () -> Long,
        reload: () -> Unit,
    )
}
