package com.liuguang.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerProfileAndParserTest {
    @Test
    fun serverProfileIdentifiesGalleryAndGatesFeatures() {
        val gallery = ServerProfile(
            id = "gallery",
            name = "流光画廊",
            urls = listOf("https://jf.dqx99999.shop"),
            accessToken = "tok1",
            userId = "u1",
        )
        val other = ServerProfile(
            id = "srv2",
            name = "私人服",
            urls = listOf("https://emby.example.com:8920"),
            accessToken = "tok2",
            userId = "u2",
        )
        val withSubpath = ServerProfile(
            id = "srv3",
            name = "反代服",
            urls = listOf("https://nas.example.org/emby"),
            accessToken = "tok3",
            userId = "u3",
        )

        assertTrue(gallery.isGallery)
        assertFalse(other.isGallery)
        assertFalse(withSubpath.isGallery)

        assertTrue(GalleryFeatureGate.enableWatchParty(gallery))
        assertTrue(GalleryFeatureGate.enableLgHeaders(gallery))
        assertTrue(GalleryFeatureGate.enableDetailPlaybackPrefetch(gallery))
        assertTrue(GalleryFeatureGate.enablePublicInfoPrewarm(gallery))
        assertTrue(GalleryFeatureGate.enableResumePrefetchTrigger(gallery))
        assertTrue(GalleryFeatureGate.enableTelegramProfile(gallery))

        for (nonGallery in listOf(other, withSubpath, null)) {
            assertFalse(GalleryFeatureGate.enableWatchParty(nonGallery))
            assertFalse(GalleryFeatureGate.enableLgHeaders(nonGallery))
            assertFalse(GalleryFeatureGate.enableDetailPlaybackPrefetch(nonGallery))
            assertFalse(GalleryFeatureGate.enablePublicInfoPrewarm(nonGallery))
            assertFalse(GalleryFeatureGate.enableResumePrefetchTrigger(nonGallery))
            assertFalse(GalleryFeatureGate.enableTelegramProfile(nonGallery))
        }
    }

    @Test
    fun certTrustStorePinsPerServerAndRejectsChangedCert() {
        val store = ServerCertTrustStore()
        val fpA = "AA:BB:CC:11"
        val fpB = "DD:EE:FF:22"

        store.trust("emby1.example.com:8920", fpA)

        assertTrue(store.isTrusted("emby1.example.com:8920", fpA))
        // Different server host or port must NOT be trusted
        assertFalse(store.isTrusted("emby2.example.com:8920", fpA))
        assertFalse(store.isTrusted("emby1.example.com:8096", fpA))
        // Changed certificate on the same server must NOT be trusted
        assertFalse(store.isTrusted("emby1.example.com:8920", fpB))
    }

    @Test
    fun parsesBareUrlsWithPortsAndSubpaths() {
        val p1 = ServerUrlParser.parseClipboardText("https://emby.example.com")
        assertEquals("https://emby.example.com", p1.address)
        assertEquals("", p1.port)

        val p2 = ServerUrlParser.parseClipboardText("emby.example.com:8920")
        assertEquals("emby.example.com", p2.address)
        assertEquals("8920", p2.port)

        val p3 = ServerUrlParser.parseClipboardText("http://1.2.3.4:8096/emby")
        assertEquals("http://1.2.3.4/emby", p3.address)
        assertEquals("8096", p3.port)

        val p4 = ServerUrlParser.parseClipboardText("https://nas.demo.org:8443/emby/")
        assertEquals("https://nas.demo.org/emby", p4.address)
        assertEquals("8443", p4.port)
    }

    @Test
    fun parsesChineseAndEnglishShareTextsWithMultipleRoutes() {
        val share1 = """
            服务器地址：https://line1.demo.com:8920
            备用线路：https://line2.demo.com:8920
            用户名：alice
            密码：secret123
        """.trimIndent()
        val r1 = ServerUrlParser.parseClipboardText(share1)
        assertEquals("https://line1.demo.com", r1.address)
        assertEquals("8920", r1.port)
        assertEquals(listOf("https://line2.demo.com:8920"), r1.extraUrls)
        assertEquals("alice", r1.username)
        assertEquals("secret123", r1.password)

        val share2 = """
            线路1:emby-a.site.org
            线路2:emby-b.site.org
            端口:8096
            账号:bob01
            Password: p@ss99
        """.trimIndent()
        val r2 = ServerUrlParser.parseClipboardText(share2)
        assertEquals("emby-a.site.org", r2.address)
        assertEquals("8096", r2.port)
        assertEquals(listOf("https://emby-b.site.org:8096"), r2.extraUrls)
        assertEquals("bob01", r2.username)
        assertEquals("p@ss99", r2.password)

        val share3 = """
            Host: http://10.0.0.5:8096/emby
            Username: admin
            Pass: 123456
        """.trimIndent()
        val r3 = ServerUrlParser.parseClipboardText(share3)
        assertEquals("http://10.0.0.5/emby", r3.address)
        assertEquals("8096", r3.port)
        assertEquals("admin", r3.username)
        assertEquals("123456", r3.password)
    }

    @Test
    fun buildsCandidateUrlsAccordingToProtocolAndPortRules() {
        // Explicit https without port -> 443 (normalized without :443)
        assertEquals(
            listOf("https://emby.example.com"),
            ServerUrlParser.buildCandidateUrls("https://emby.example.com", ""),
        )
        // Explicit http without port -> 80 (normalized without :80)
        assertEquals(
            listOf("http://emby.example.com"),
            ServerUrlParser.buildCandidateUrls("http://emby.example.com", ""),
        )
        // No scheme, no port -> https + 443 only
        assertEquals(
            listOf("https://emby.example.com"),
            ServerUrlParser.buildCandidateUrls("emby.example.com", ""),
        )
        // No scheme, WITH port -> https first, then http
        assertEquals(
            listOf("https://emby.example.com:8920", "http://emby.example.com:8920"),
            ServerUrlParser.buildCandidateUrls("emby.example.com:8920", ""),
        )
        assertEquals(
            listOf("https://1.2.3.4:8096/emby", "http://1.2.3.4:8096/emby"),
            ServerUrlParser.buildCandidateUrls("1.2.3.4/emby", "8096"),
        )
        // Explicit http with subpath & port -> single candidate preserving subpath
        assertEquals(
            listOf("http://1.2.3.4:8096/emby"),
            ServerUrlParser.buildCandidateUrls("http://1.2.3.4/emby", "8096"),
        )
    }

    @Test
    fun routeSelectorPicksFastestRespectsLockAndFailsOver() = runBlocking(Dispatchers.Default) {
        val profile = ServerProfile(
            id = "multi",
            name = "多线服",
            urls = listOf("https://slow.example.com", "https://fast.example.com", "https://dead.example.com"),
            activeUrlIndex = 0,
        )
        assertTrue(ServerRouteSelector.shouldProbeRoutes(profile, nowMs = 1000L))

        val updated = ServerRouteSelector.probeAndSelectFastest(profile, nowMs = 1000L) { url ->
            when {
                url.contains("slow") -> 220L
                url.contains("fast") -> 45L
                else -> null
            }
        }
        assertEquals(1, updated.activeUrlIndex)
        assertEquals("https://fast.example.com", updated.activeUrl)
        assertEquals(45L, updated.activeUrlLatencyMs)

        // Within 30 minutes -> do not probe again
        assertFalse(ServerRouteSelector.shouldProbeRoutes(updated, nowMs = 1000L + 29L * 60L * 1000L))
        assertTrue(ServerRouteSelector.shouldProbeRoutes(updated, nowMs = 1000L + 30L * 60L * 1000L))

        // Failover advances to next route
        assertEquals(2, ServerRouteSelector.nextFailoverIndex(3, failedIndex = 1, lockedIndex = null))
        assertEquals(0, ServerRouteSelector.nextFailoverIndex(3, failedIndex = 2, lockedIndex = null))
        // Locked route disables auto failover and probing
        assertNull(ServerRouteSelector.nextFailoverIndex(3, failedIndex = 1, lockedIndex = 1))
        assertFalse(ServerRouteSelector.shouldProbeRoutes(updated.copy(lockedUrlIndex = 0), nowMs = 999_999_999L))
    }
}
