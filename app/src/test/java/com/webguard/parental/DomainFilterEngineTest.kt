package com.webguard.parental

import com.webguard.parental.data.DomainFilterEngine
import com.webguard.parental.data.FilterConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainFilterEngineTest {

    @Test
    fun zeroTrustBlocksEverythingByDefaultIncludingGoogleYouTubeTwitterAndUnknownSites() {
        val cfg = FilterConfig() // Default is Zero-Trust (blockAllWebMode = true)
        assertTrue(DomainFilterEngine.evaluate("google.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.google.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.google.co.uk", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("youtube.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("youtu.be", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("r1---sn.googlevideo.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("twitter.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("x.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("api.x.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("random-unapproved-site.org", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("dns.google", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("cloudflare-dns.com", cfg).blocked)
    }

    @Test
    fun zeroTrustAllowsOnlyExplicitlyApprovedSitesAndAuthorizedPopularSites() {
        val cfg = FilterConfig(
            blockAllWebMode = true,
            allowedDomains = setOf("khanacademy.org", "school.edu"),
            authorizedPopularSiteIds = setOf(DomainFilterEngine.SITE_WIKI_PORTALS)
        )
        assertFalse(DomainFilterEngine.evaluate("khanacademy.org", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("www.khanacademy.org", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("portal.school.edu", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("en.wikipedia.org", cfg).blocked)
        // Everything else stays blocked
        assertTrue(DomainFilterEngine.evaluate("twitter.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("x.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.google.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.youtube.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("example.com", cfg).blocked)
    }

    @Test
    fun blocklistModeRespectsIndividualPopularSiteTogglesAndCustomBlocked() {
        val ids = DomainFilterEngine.DEFAULT_BLOCKED_SITE_IDS.toMutableSet()
        ids.remove(DomainFilterEngine.SITE_YOUTUBE)
        val cfg = FilterConfig(
            blockAllWebMode = false,
            blockedPopularSiteIds = ids,
            activeCustomBlockedDomains = setOf("netflix.com")
        )
        assertTrue(DomainFilterEngine.evaluate("www.google.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("x.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.netflix.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("www.youtube.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("notgoogle.com", cfg).blocked)
    }

    @Test
    fun keepsEssentialAndroidConnectivityAndWifiTextingOpenWhenEnabled() {
        val cfg = FilterConfig(blockAllWebMode = true, allowEssentialAndroid = true)
        assertFalse(DomainFilterEngine.evaluate("connectivitycheck.gstatic.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("clients3.google.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("mtalk.google.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("acs.jibe.google.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("rcs.telephony.goog", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("instantmessaging-pa.googleapis.com", cfg).blocked)
        assertFalse(DomainFilterEngine.evaluate("epdg.epc.mnc260.mcc310.pub.3gppnetwork.org", cfg).blocked)
        // But browsing Google, YouTube, and Twitter/X stays blocked!
        assertTrue(DomainFilterEngine.evaluate("www.google.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("www.youtube.com", cfg).blocked)
        assertTrue(DomainFilterEngine.evaluate("x.com", cfg).blocked)
    }

    @Test
    fun normalizeDomainStripsSchemePathPortAndCase() {
        assertTrue(DomainFilterEngine.normalizeDomain("  HTTPS://WWW.YouTube.COM:443/watch?v=123 ") == "www.youtube.com")
        assertTrue(DomainFilterEngine.normalizeDomain("*.Google.com.") == "google.com")
    }
}
