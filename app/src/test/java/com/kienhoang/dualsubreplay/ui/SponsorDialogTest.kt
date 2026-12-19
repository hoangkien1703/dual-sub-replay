package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SponsorDialogTest {
    @Test fun tierUrlsReuseSponsorUrlConstant() {
        val base = sponsorUrl
        assertNotNull(base)
        assertEquals(base, sponsorTierUrl())
        assertEquals("$base?frequency=recurring&amount=3", sponsorTierUrl(3))
        assertEquals("$base?frequency=recurring&amount=5", sponsorTierUrl(5))
        assertEquals("$base?frequency=recurring&amount=10", sponsorTierUrl(10))
    }
}
