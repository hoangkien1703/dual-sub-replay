package com.kienhoang.dualsubreplay.data

/** Sends a Bilibili video to [bilibili] and a YouTube video to [youtube] (Bilibili beta, 2026-11-17). */
internal class SiteCaptionProvider(
    private val youtube: CaptionProvider,
    private val bilibili: CaptionProvider,
) : CaptionProvider {
    override suspend fun fetch(
        videoId: String,
        preferredLanguages: List<String>,
        learningLanguage: String?,
        preferredTrack: String?,
    ): CaptionTrackResult {
        val provider = if (VideoKeys.isBilibili(videoId)) bilibili else youtube
        return provider.fetch(videoId, preferredLanguages, learningLanguage, preferredTrack)
    }
}

/** GitHub build: routes Bilibili beta videos to [BilibiliCaptionProvider] using WebView cookies. */
internal fun createSiteCaptionProvider(
    youtube: CaptionProvider,
    cookies: (String) -> String?,
): CaptionProvider = SiteCaptionProvider(youtube = youtube, bilibili = BilibiliCaptionProvider.withCookies(cookies))
