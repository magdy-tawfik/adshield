package com.magdytawfik.adshield

import com.magdytawfik.adshield.filter.DomainSet
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.filter.FilterSnapshot
import com.magdytawfik.adshield.lists.ListParser
import com.magdytawfik.adshield.lists.ListSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.StringReader

class ListParserTest {

    private fun parse(source: ListSources.() -> com.magdytawfik.adshield.lists.ListSource, content: String) =
        ListParser.parse(
            BufferedReader(StringReader(content)),
            ListSources.source(),
            0L
        ).compiled

    private fun hostsList(content: String) = parse({ ListSources.STEVEN_BLACK }, content)

    private fun adblockList(content: String) = parse({ ListSources.EASYLIST }, content)

    @Test
    fun hostsFileEntriesBecomeBlockedDomains() {
        val list = hostsList(
            """
            # comment
            0.0.0.0 ads.example.com
            127.0.0.1 tracker.example.net
            ::1 ipv6.example.org
            0.0.0.0 0.0.0.0
            0.0.0.0 localhost
            """.trimIndent()
        )
        val engine = FilterEngine()
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("ads.example.com"))
        assertTrue(engine.isBlocked("x.tracker.example.net"))
        assertTrue(engine.isBlocked("ipv6.example.org"))
        assertFalse(engine.isBlocked("localhost"))
        assertEquals(3, list.domainCount)
    }

    @Test
    fun adblockDomainRulesAndExceptionsAreParsed() {
        val list = adblockList(
            """
            ! comment
            ||doubleclick.net^
            ||applovin.com^${'$'}third-party
            @@||safe.doubleclick.net^
            ||example.com/banner/*
            ##.ad-slot
            example.com##.sponsored
            /regex-rule/
            """.trimIndent()
        )
        val engine = FilterEngine()
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("googleads.g.doubleclick.net"))
        assertTrue(engine.isBlocked("api.applovin.com"))
        assertFalse(engine.isBlocked("safe.doubleclick.net"))
        assertEquals(2, list.domainCount)
        assertTrue(engine.cosmeticCss("news.example.com").contains(".ad-slot"))
        assertTrue(engine.cosmeticCss("example.com").contains(".sponsored"))
    }

    @Test
    fun malformedLinesAreSkippedNotThrown() {
        val list = hostsList(
            """
            not-a-domain
            0.0.0.0
            |||broken
            0.0.0.0 good.example.com
            """.trimIndent()
        )
        assertEquals(1, list.domainCount)
    }

    @Test
    fun bundledMobileSdkListBlocksEveryMajorAdNetwork() {
        // Read the list that actually ships in the APK, then run the real engine over it.
        val asset = File("src/main/assets/lists/mobile_sdk.txt")
        assertTrue("bundled mobile ad-SDK list is missing", asset.exists())
        val list = ListParser.parse(
            asset.bufferedReader(),
            ListSources.MOBILE_SDK,
            0L
        ).compiled
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())

        val mustBeBlocked = listOf(
            "googleads.g.doubleclick.net",
            "pubads.g.doubleclick.net",
            "pagead2.googlesyndication.com",
            "unityads.unity3d.com",
            "ads.unity3d.com",
            "sdk.ironsrc.com",
            "is-gateway.ironsrc.com",
            "auction.ironsrc.com",
            "api.applovin.com",
            "auctionsdk.applovin.com",
            "ads.vungle.com",
            "api.vungle.com",
            "ads.liftoff.io",
            "hkg1.mintegral.com",
            "cdn-adn.mintegral.com",
            "api.pangle.io",
            "api16-access-sg.pangle.io",
            "live.chartboost.com",
            "ads.chartboost.com",
            "api.inmobi.com",
            "imp.ads.inmobi.com",
            "an.facebook.com",
            "ads.mopub.com",
            "req.startappservice.com",
            "ads.smaato.net",
            "ws.tapjoyads.com",
            "ads.adcolony.com",
            "c.amazon-adsystem.com",
            "api.fyber.com",
            "ad.moloco.com",
            "ads.yandex.net"
        )
        for (host in mustBeBlocked) {
            assertTrue("expected $host to be blocked by the bundled list", engine.isBlocked(host))
        }

        // Core platform hosts must stay reachable, otherwise apps break.
        val mustStayAllowed = listOf(
            "graph.facebook.com",
            "www.google.com",
            "www.gstatic.com",
            "api.whatsapp.com",
            "play.googleapis.com"
        )
        for (host in mustStayAllowed) {
            assertFalse("$host must not be blocked", engine.isBlocked(host))
        }
    }

    @Test
    fun domainNormalisationRejectsJunk() {
        assertEquals("ads.example.com", DomainSet.normalize("  ADS.Example.COM. "))
        assertEquals("example.com", DomainSet.normalize("||example.com^"))
        assertEquals("example.com", DomainSet.normalize("*.example.com"))
        assertEquals(null, DomainSet.normalize(""))
        assertEquals(null, DomainSet.normalize("localhost"))
        assertEquals(null, DomainSet.normalize("bad domain"))
    }

    @Test
    fun scopedExceptionsDoNotDisableWholeDomainBlocking() {
        // EasyList carries rules like @@||doubleclick.net/ddm/$image,domain=aetv.com.
        // Treating those as "allow doubleclick.net" is how a blocker silently stops blocking.
        val list = adblockList(
            """
            ||doubleclick.net^
            @@||doubleclick.net/ddm/${'$'}image,domain=aetv.com|history.com
            @@||doubleclick.net/clk;${'$'}popup,domain=play.google.com
            @@||bare-allowed.example^
            """.trimIndent()
        )
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("doubleclick.net"))
        assertTrue(engine.isBlocked("googleads.g.doubleclick.net"))
        assertFalse(engine.isBlocked("bare-allowed.example"))
        assertEquals(1, list.exceptions.size)
    }

    @Test
    fun shippedListsBlockRealAdDomainsAndLeaveNormalSitesAlone() {
        val mapping = mapOf(
            "adguard.txt" to ListSources.ADGUARD_DNS,
            "easylist.txt" to ListSources.EASYLIST,
            "easyprivacy.txt" to ListSources.EASYPRIVACY,
            "stevenblack.txt" to ListSources.STEVEN_BLACK,
            "adguard_mobile.txt" to ListSources.ADGUARD_MOBILE,
            "mobile_sdk.txt" to ListSources.MOBILE_SDK
        )
        val builder = FilterSnapshot.Builder()
        for ((file, source) in mapping) {
            val asset = File("src/main/assets/lists/$file")
            assertTrue("$file missing", asset.exists())
            builder.addList(ListParser.parse(asset.bufferedReader(), source, 0L).compiled)
        }
        val engine = FilterEngine()
        engine.swap(builder.build())

        val blocked = listOf(
            "doubleclick.net",
            "googleads.g.doubleclick.net",
            "pubads.g.doubleclick.net",
            "pagead2.googlesyndication.com",
            "ads.vungle.com",
            "api.applovin.com",
            "sdk.ironsrc.com",
            "is-gateway.ironsrc.com",
            "api.pangle.io",
            "hkg1.mintegral.com",
            "ads.chartboost.com",
            "api.inmobi.com",
            "unityads.unity3d.com",
            "an.facebook.com"
        )
        for (host in blocked) {
            assertTrue("shipped lists should block $host", engine.isBlocked(host))
        }

        val allowed = listOf(
            "wikipedia.org",
            "github.com",
            "api.whatsapp.com",
            "graph.facebook.com",
            "www.google.com",
            "play.googleapis.com",
            "api.github.com"
        )
        for (host in allowed) {
            assertFalse("shipped lists must not block $host", engine.isBlocked(host))
        }
        println("shipped lists: ${engine.stats().blockedDomains} domains, ${engine.stats().rules} rules")
    }
}
