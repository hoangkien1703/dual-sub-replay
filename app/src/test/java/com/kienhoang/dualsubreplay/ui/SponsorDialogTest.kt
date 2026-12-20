package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SponsorDialogTest {
    @Test fun tierLinksUseGitHubsOwnTierCheckoutLinks() {
        val base = sponsorUrl
        assertNotNull(base)
        assertEquals(base, sponsorTierUrl())
        // GitHub ignores an amount on the Sponsors page; its tier buttons link by tier id.
        assertEquals("$base/sponsorships?tier_id=696682", sponsorTierUrl(SponsorTier.SUPPORTER))
        assertEquals("$base/sponsorships?tier_id=696683", sponsorTierUrl(SponsorTier.LEARNER))
        assertEquals("$base/sponsorships?tier_id=696684", sponsorTierUrl(SponsorTier.CHAMPION))
    }

    @Test fun tiersAreThreeFiveAndTenWithFiveSelectedFirst() {
        assertEquals(listOf(3, 5, 10), SPONSOR_TIERS_USD)
        assertEquals(5, DEFAULT_SPONSOR_TIER.amountUsd)
        val tierIds = SponsorTier.entries.map { it.tierId }
        assertEquals(tierIds.size, tierIds.distinct().size)
    }

    @Test fun giveOnceOpensTheOneTimeTab() {
        assertEquals("$sponsorUrl?frequency=one-time", sponsorOneTimeUrl())
    }
}
