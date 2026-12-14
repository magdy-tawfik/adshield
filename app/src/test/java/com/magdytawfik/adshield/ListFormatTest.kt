package com.magdytawfik.adshield

import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.filter.FilterSnapshot
import com.magdytawfik.adshield.lists.ListParser
import com.magdytawfik.adshield.lists.ListSources
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.StringReader

/**
 * The list formats the app actually ships or downloads, checked line by line against the real
 * files, not against a description of them.
 */
class ListFormatTest {

    private fun parse(source: com.magdytawfik.adshield.lists.ListSource, content: String) =
        ListParser.parse(BufferedReader(StringReader(content)), source, 0L).compiled

    private fun engineOf(vararg files: Pair<String, com.magdytawfik.adshield.lists.ListSource>): FilterEngine {
        val builder = FilterSnapshot.Builder()
        for ((path, source) in files) {
            val asset = File(path)
            assertTrue("$path is missing", asset.exists())
            builder.addList(ListParser.parse(asset.bufferedReader(), source, 0L).compiled)
        }
        val engine = FilterEngine()
        engine.swap(builder.build())
        return engine
    }

    @Test
    fun bundledAdultListBlocksAdultSitesAndLeavesNormalSitesAlone() {
        val engine = engineOf("src/main/assets/lists/adult.txt" to ListSources.ADULT)

        val adult = listOf(
            "pornhub.com",
            "www.pornhub.com",
            "xvideos.com",
            "xnxx.com",
            "xhamster.com",
            "redtube.com",
            "youporn.com",
            "chaturbate.com",
            "stripchat.com",
            "livejasmin.com",
            "onlyfans.com"
        )
        for (host in adult) {
            assertTrue("adult list should block $host", engine.isBlocked(host))
        }

        val normal = listOf(
            "wikipedia.org",
            "google.com",
            "youtube.com",
            "github.com",
            "whatsapp.com",
            "instagram.com",
            "tiktok.com",
            "netflix.com",
            "amazon.com",
            "reddit.com"
        )
        for (host in normal) {
            assertFalse("adult list must not block $host", engine.isBlocked(host))
        }
        assertTrue("adult list looks too small: ${engine.stats().blockedDomains}", engine.stats().blockedDomains > 50_000)
    }

    @Test
    fun adultListIsSeparateFromTheAdLists() {
        val adsOnly = engineOf("src/main/assets/lists/mobile_sdk.txt" to ListSources.MOBILE_SDK)
        assertTrue(adsOnly.isBlocked("googleads.g.doubleclick.net"))
        assertFalse("the ad lists should not be carrying adult domains", adsOnly.isBlocked("pornhub.com"))
    }

    @Test
    fun hageziAdblockFormatParses() {
        // HaGeZi publishes "[Adblock Plus]" as the first line and ||host^ rules after it.
        val list = parse(
            ListSources.HAGEZI_PRO_PLUS,
            """
            [Adblock Plus]
            ! Title: HaGeZi's Multi PRO++
            ||doubleclick.net^
            ||tracker.example.net^
            @@||safe.doubleclick.net^
            ||example.org/path^
            """.trimIndent()
        )
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("googleads.g.doubleclick.net"))
        assertTrue(engine.isBlocked("cdn.tracker.example.net"))
        assertFalse(engine.isBlocked("safe.doubleclick.net"))
        assertTrue("expected at least 2 domains, got ${list.domainCount}", list.domainCount >= 2)
    }

    @Test
    fun oisdWildcardFormatParses() {
        // oisd big ships "*.domain" lines, which must become plain blocked domains.
        val list = parse(
            ListSources.OISD_BIG,
            """
            # Title: oisd big
            *.doubleclick.net
            *.applovin.com
            wikipedia.org
            """.trimIndent()
        )
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("ads.doubleclick.net"))
        assertTrue(engine.isBlocked("api.applovin.com"))
        assertTrue(engine.isBlocked("wikipedia.org"))
        assertFalse(engine.isBlocked("example.org"))
    }

    @Test
    fun oneHostsFormatSkipsItsInfrastructureLines() {
        // 1Hosts Xtra starts with loopback/multicast housekeeping lines.
        val list = parse(
            ListSources.ONEHOSTS_XTRA,
            """
            # Title: 1Hosts (Xtra)
            127.0.0.1 localhost
            127.0.0.1 localhost.localdomain
            127.0.0.1 local
            255.255.255.255 broadcasthost
            ::1 localhost
            ::1 ip6-localhost
            ::1 ip6-loopback
            fe80::1%lo0 localhost
            ff00::0 ip6-localnet
            0.0.0.0 doubleclick.net
            0.0.0.0 ads.example.com
            """.trimIndent()
        )
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())

        assertTrue(engine.isBlocked("doubleclick.net"))
        assertTrue(engine.isBlocked("x.ads.example.com"))
        assertFalse("localhost must never be blocked", engine.isBlocked("localhost"))
        assertFalse(engine.isBlocked("broadcasthost"))
        assertFalse(engine.isBlocked("local"))
    }

    @Test
    fun whitelistRescuesABrokenSiteImmediately() {
        // The escape hatch: a site the big lists block opens again the moment it is whitelisted.
        val list = parse(
            ListSources.HAGEZI_PRO_PLUS,
            """
            ||bank.example^
            ||shop.example^
            """.trimIndent()
        )
        val builder = FilterSnapshot.Builder()
        builder.addList(list)
        val engine = FilterEngine()
        engine.swap(builder.build())
        assertTrue(engine.isBlocked("www.bank.example"))

        engine.setUserWhitelist(listOf("bank.example"))
        assertFalse(engine.isBlocked("www.bank.example"))
        assertTrue("other domains stay blocked", engine.isBlocked("shop.example"))
    }
    @Test
    fun trackerListsBlockAnalyticsForEveryAppAndLeaveRealSitesAlone() {
        val engine = engineOf(
            "src/main/assets/lists/easyprivacy.txt" to ListSources.EASYPRIVACY,
            "src/main/assets/lists/peterlowe.txt" to ListSources.PETER_LOWE,
            "src/main/assets/lists/shadowwhisperer.txt" to ListSources.SHADOWWHISPERER
        )

        val trackers = listOf(
            "google-analytics.com",
            "www.google-analytics.com",
            "ssl.google-analytics.com",
            "scorecardresearch.com",
            "hotjar.com",
            "mixpanel.com",
            "segment.io",
            "amplitude.com",
            "branch.io",
            "appsflyer.com",
            "adjust.com",
            "kochava.com",
            "newrelic.com",
            "crashlytics.com"
        )
        for (host in trackers) {
            assertTrue("tracker lists should block $host", engine.isBlocked(host))
        }

        val normal = listOf(
            "google.com",
            "youtube.com",
            "wikipedia.org",
            "github.com",
            "whatsapp.com",
            "netflix.com",
            "amazon.com",
            "cloudflare.com",
            "instagram.com",
            "tiktok.com",
            "reddit.com"
        )
        for (host in normal) {
            assertFalse("tracker lists must not block $host", engine.isBlocked(host))
        }
        assertTrue("tracker lists look too small: ${engine.stats().blockedDomains}", engine.stats().blockedDomains > 100_000)
    }

    @Test
    fun aListedParentDomainBlocksEverySubdomainItCovers() {
        // This is the behaviour the big wildcard lists depend on: oisd and 1Hosts publish
        // `*.domain`, and a tracker on a random subdomain still has to be caught.
        val engine = engineOf("src/main/assets/lists/peterlowe.txt" to ListSources.PETER_LOWE)
        val parent = "google-analytics.com"
        assertTrue(engine.isBlocked(parent))
        assertTrue(engine.isBlocked("ssl.$parent"))
        assertTrue(engine.isBlocked("a.b.c.$parent"))
    }

    @Test
    fun aScopedExceptionNeverUnblocksAWholeDomain() {
        val list = ListParser.parse(
            BufferedReader(
                StringReader(
                    """
                    ||doubleclick.net^
                    @@||doubleclick.net/ddm/${'$'}image,domain=example.com
                    @@||doubleclick.net^${'$'}third-party
                    ||applovin.com^${'$'}third-party
                    ||example.com/banner/*
                    """.trimIndent()
                )
            ),
            ListSources.EASYLIST,
            0L
        ).compiled
        val engine = FilterEngine()
        engine.swap(FilterSnapshot.Builder().addList(list).build())

        assertTrue(
            "a path- or option-scoped exception must not allow the domain",
            engine.isBlocked("doubleclick.net")
        )
        assertTrue("a third-party ad server is still an ad server", engine.isBlocked("api.applovin.com"))
        assertFalse("a path-scoped block says nothing about the whole domain", engine.isBlocked("example.com"))
    }

    @Test
    fun annoyanceListsBlockPopupAndRedirectDomainsAndLeaveRealSitesAlone() {
        val engine = engineOf(
            "src/main/assets/lists/popup_hosts.txt" to ListSources.ANNOY_POPUP,
            "src/main/assets/lists/fanboy_annoyance.txt" to ListSources.ANNOY_FANBOY
        )

        // Pop-up networks and push-notification vendors, i.e. the domains that open windows or
        // bounce the user somewhere else.
        val annoying = listOf(
            "popcash.net",
            "propellerclick.com",
            "adfractal.com",
            "popmyads.com",
            "hilltopads.net",
            "mgid.com",
            "runative-syndicate.com",
            "notix.io",
            "sendpulse.com"
        )
        for (host in annoying) {
            assertTrue("annoyance lists should block $host", engine.isBlocked(host))
        }

        val normal = listOf(
            "google.com",
            "youtube.com",
            "wikipedia.org",
            "github.com",
            "whatsapp.com",
            "netflix.com",
            "amazon.com",
            "reddit.com"
        )
        for (host in normal) {
            assertFalse("annoyance lists must not block $host", engine.isBlocked(host))
        }
        assertTrue(
            "the annoyance lists look too small: ${engine.stats().blockedDomains}",
            engine.stats().blockedDomains > 1_500
        )
    }

    @Test
    fun anAnnoyanceListCannotUnblockADomainAnAdListBlocks() {
        // Fanboy's and AdGuard's annoyance lists carry whole-domain exceptions (ikea.com,
        // cdn.flowplayer.com, ...) that exist to protect their own cosmetic rules. We do not run
        // cosmetic rules, so those exceptions must not reach the global exception set: a list
        // added to reduce noise must never loosen an ad or tracker block.
        val adList = ListParser.parse(
            BufferedReader(StringReader("||doubleclick.net^\n||ikea-ads.example^\n")),
            ListSources.ADGUARD_DNS,
            0L
        ).compiled
        val annoyances = ListParser.parse(
            BufferedReader(
                StringReader(
                    """
                    ||popcash.net^
                    @@||doubleclick.net^
                    @@||ikea-ads.example^
                    """.trimIndent()
                )
            ),
            ListSources.ANNOY_FANBOY,
            0L
        ).compiled

        assertTrue("an annoyances list must not add whole-domain exceptions", annoyances.exceptions.size == 0)

        val engine = FilterEngine()
        engine.swap(FilterSnapshot.Builder().addList(adList).addList(annoyances).build())
        assertTrue("the ad block must survive the annoyance exception", engine.isBlocked("doubleclick.net"))
        assertTrue("the ad block must survive the annoyance exception", engine.isBlocked("ikea-ads.example"))
        assertTrue("the annoyance list still blocks its own domains", engine.isBlocked("popcash.net"))
    }

    @Test
    fun deviceTrackerListsBlockTheirOwnDomainsAndLeaveRealSitesAlone() {
        // The phone-maker tracker lists are small and bundled, so they are checked one by one
        // against the files that actually ship.
        for (source in listOf(
            ListSources.TRACK_XIAOMI,
            ListSources.TRACK_SAMSUNG,
            ListSources.TRACK_OPPO,
            ListSources.TRACK_HUAWEI
        )) {
            val asset = File("src/main/assets/lists/${source.bundledAsset}")
            assertTrue("${source.bundledAsset} is missing", asset.exists())
            val engine = engineOf(asset.path to source)
            assertTrue(
                "${source.id} looks too small: ${engine.stats().blockedDomains}",
                engine.stats().blockedDomains > 100
            )

            val sample = asset.readLines()
                .map { it.trim() }
                .first { it.startsWith("||") }
                .removePrefix("||")
                .substringBefore('^')
                .substringBefore('/')
            assertTrue("$sample from ${source.id} should be blocked", engine.isBlocked(sample))

            for (host in listOf("google.com", "wikipedia.org", "whatsapp.com", "github.com")) {
                assertFalse("${source.id} must not block $host", engine.isBlocked(host))
            }
        }
    }

}
