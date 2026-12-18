package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/** The links at the bottom of the drawer go to the project's own places. */
class DrawerFooterLinksTest {
    @Test
    fun discordLinkIsTheServersPermanentInvite() {
        // The invite was made never to expire and with no use limit; a vanity or channel URL would need a new review.
        assertTrue(DISCORD_INVITE_URL.matches(Regex("https://discord\\.gg/[A-Za-z0-9]+")))
    }

    @Test
    fun githubLinkStaysOnTheProjectRepository() {
        assertTrue(repositoryUrl(playBuild = true) == "$PROJECT_REPOSITORY_URL/tree/main/app/src")
        assertTrue(repositoryUrl(playBuild = false) == PROJECT_REPOSITORY_URL)
        assertTrue(PROJECT_REPOSITORY_URL == "https://github.com/hoangkien1703/dual-sub-replay")
    }
}
