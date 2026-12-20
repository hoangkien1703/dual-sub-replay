package com.kienhoang.dualsubreplay.data

/** The repository whose GitHub releases the GitHub build updates from (owner request 2026-10-20). */
internal const val UPDATE_REPOSITORY = "hoangkien1703/dual-sub-replay"
internal const val UPDATE_RELEASES_PAGE_URL = "https://github.com/$UPDATE_REPOSITORY/releases"
internal const val UPDATE_PREVIEW_PAGE_URL = "$UPDATE_RELEASES_PAGE_URL/tag/preview"
internal const val OFFICIAL_APPLICATION_ID = "com.kienhoang.dualsubreplay"

/** No release APK is near this; a bigger download is refused. */
internal const val MAX_UPDATE_BYTES = 150L * 1024 * 1024

/** Where this copy of the app finds newer versions of itself. */
internal sealed interface UpdateChannel {
    /** The signed app from GitHub releases. */
    data object Official : UpdateChannel

    /** A PR preview build: newer builds of the same PR on the rolling `preview` release. */
    data class Preview(
        val pullRequest: Int,
        val build: Int,
    ) : UpdateChannel

    /** The Google Play build ([IS_PLAY_BUILD]): Play updates it, so it never downloads or installs a version itself. */
    data object GooglePlay : UpdateChannel

    /** A locally built copy, signed with another key: it cannot update itself. */
    data object None : UpdateChannel

    /**
     * A device that cannot run ARM apps (owner pick 2026-11-08): release APKs carry ARM libraries
     * only, so it keeps the version it has instead of downloading one that would not install.
     */
    data object UnsupportedDevice : UpdateChannel
}

/** Release APKs carry ARM libraries only; Intel Chromebooks and emulators run them through ARM translation and list ARM too. */
internal fun canRunReleaseApk(supportedAbis: List<String>): Boolean = supportedAbis.any { it.startsWith("arm") }

private val PREVIEW_VERSION = Regex("""-pr(\d+)-build(\d+)$""")

internal fun updateChannelFor(
    applicationId: String,
    debuggable: Boolean,
    versionName: String,
    supportedAbis: List<String> = listOf("arm64-v8a"),
    playStore: Boolean = IS_PLAY_BUILD,
): UpdateChannel {
    if (playStore) return UpdateChannel.GooglePlay
    if (applicationId == OFFICIAL_APPLICATION_ID && !debuggable) {
        return if (canRunReleaseApk(supportedAbis)) UpdateChannel.Official else UpdateChannel.UnsupportedDevice
    }
    val preview = PREVIEW_VERSION.find(versionName)
    if (applicationId == "$OFFICIAL_APPLICATION_ID.preview" && preview != null) {
        return UpdateChannel.Preview(preview.groupValues[1].toInt(), preview.groupValues[2].toInt())
    }
    return UpdateChannel.None
}

/**
 * A small download that turns the installed APK into the new one (owner pick 2026-11-08,
 * docs/specs/2026-11-08-smaller-app-updates.md): about 3 MB instead of the whole 40 MB, because the
 * native libraries and data files keep their bytes between versions. `tools/apk_patch.py` makes it.
 * The rebuilt APK must still have the release's SHA-256, so a patch can never make anything else.
 */
internal data class UpdatePatch(
    val downloadUrl: String,
    /** Lowercase hex of the patch file itself. */
    val sha256: String,
    val sizeBytes: Long,
    /**
     * 1 sends each changed file whole; 2 also patches inside changed files and is about half the
     * size (owner pick 2026-12-20, docs/specs/2026-12-20-finer-update-patches.md).
     */
    val format: Int = 1,
)

/** A newer version, as GitHub lists it. */
internal data class AppUpdate(
    val versionName: String,
    val downloadUrl: String,
    /** Lowercase hex, from GitHub's asset digest; null when the release lists none. */
    val sha256: String?,
    /** The official release's `.sha256` file, used when the asset has no digest. */
    val checksumUrl: String?,
    val sizeBytes: Long,
    /** The release page, with what changed. */
    val pageUrl: String,
    /** The installed version is older than the latest security fix (a `security:critical` release). */
    val critical: Boolean = false,
    /** That security fix's version code while [critical]; a newer fix is announced afresh. */
    val securityFixCode: Long = 0,
    /** A small download that turns the installed APK into this version; null downloads the whole APK. */
    val patch: UpdatePatch? = null,
    /** The format 1 patch to try when [patch] is a format 2 patch this phone cannot rebuild. */
    val fallbackPatch: UpdatePatch? = null,
) {
    /** The same update without its format 2 patch, for a phone that could not rebuild one before. */
    fun withoutFinePatch(): AppUpdate = if (patch?.format == 2) copy(patch = fallbackPatch, fallbackPatch = null) else this

    /** What Update downloads when the patch works. */
    val downloadBytes: Long get() = patch?.sizeBytes ?: sizeBytes
}

/** Compares the numbers of two versions like `v1.7.1` or `1.7.2-pr3-build9`; the rest is ignored. */
internal fun compareVersions(
    first: String,
    second: String,
): Int {
    val a = versionNumbers(first)
    val b = versionNumbers(second)
    for (index in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(index) { 0 }.compareTo(b.getOrElse(index) { 0 })
        if (difference != 0) return difference
    }
    return 0
}

private fun versionNumbers(version: String): List<Int> =
    version
        .trim()
        .removePrefix("v")
        .substringBefore('-')
        .split('.')
        .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
