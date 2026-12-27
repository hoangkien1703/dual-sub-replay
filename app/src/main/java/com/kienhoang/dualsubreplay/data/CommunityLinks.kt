package com.kienhoang.dualsubreplay.data

internal const val PLAY_SOURCE_URL = "https://github.com/$UPDATE_REPOSITORY/tree/main/app/src"
internal const val PLAY_PRIVACY_URL = "${PROJECT_SITE_URL}privacy/"
internal const val PLAY_PRIVACY_DOMAIN_URL = "https://linamiapp.com/privacy/"
internal const val COMMUNITY_INVITE = "https://discord.gg/qgcYvwvEw6"

internal fun projectShareUrl(playBuild: Boolean = IS_PLAY_BUILD): String = if (playBuild) PLAY_STORE_PAGE_URL else PROJECT_SITE_URL

/** Check cached and built-in buttons too. Keep the exact Play list in sync with tools/messages.py. */
internal fun messageDestination(
    url: String,
    playBuild: Boolean = IS_PLAY_BUILD,
): String? {
    if (!playBuild) return url.takeIf(::isAllowedMessageLink)
    return when (url) {
        "${PROJECT_SITE_URL}discord/", "https://linamiapp.com/discord/" -> COMMUNITY_INVITE
        COMMUNITY_INVITE, PLAY_SOURCE_URL, PLAY_PRIVACY_URL, PLAY_PRIVACY_DOMAIN_URL, PLAY_STORE_PAGE_URL,
        PLAY_TEST_JOIN_URL, PLAY_TEST_GROUP_URL, PLAY_TEST_DISCUSSION_URL,
        -> url
        else -> null
    }
}
