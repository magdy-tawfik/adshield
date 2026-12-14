package com.magdytawfik.adshield

import com.magdytawfik.adshield.filter.DomainSet
import com.magdytawfik.adshield.filter.FilterSnapshot
import com.magdytawfik.adshield.lists.ListParser
import com.magdytawfik.adshield.lists.ListSource
import com.magdytawfik.adshield.lists.ListSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the list *declarations* rather than the lists themselves.
 *
 * A source whose declared format is wrong parses to nothing, and the app then blocks less than it
 * says it does without any error. Peter Lowe's blocklist did exactly that until 1.5.0: the file is
 * adblock syntax (`||host^`) but was declared as a hosts file, so all 3,566 rules were rejected and
 * the list contributed zero domains. These tests read the real bundled assets the way the app does.
 */
class ListSourcesTest {

    private fun compiled(source: ListSource) = ListParser.parse(
        File("src/main/assets/lists/${source.bundledAsset}").bufferedReader(),
        source,
        0L
    ).compiled

    @Test
    fun everyBundledListYieldsDomains() {
        val thin = ListSources.all
            .filter { it.bundledAsset != null }
            .map { it.id to compiled(it).blocked.size }
            .filter { it.second < 100 }
        assertTrue("these bundled lists parse to almost nothing: $thin", thin.isEmpty())
    }

    @Test
    fun peterLoweIsReadAsAnAdblockList() {
        assertEquals(
            "peter_lowe ships `||host^` rules, so it must be parsed as ADBLOCK",
            ListSource.Format.ADBLOCK,
            ListSources.PETER_LOWE.format
        )
        val list = compiled(ListSources.PETER_LOWE)
        assertTrue("Peter Lowe yielded only ${list.blocked.size} domains", list.blocked.size > 2_000)
    }

    @Test
    fun theThreatFeedShipsOn() {
        assertTrue("the threat feed is the point of 1.5.0", ListSources.HAGEZI_TIF.enabledByDefault)
        assertTrue(ListSources.HAGEZI_TIF.id in ListSources.defaultEnabledIds)
        assertTrue(ListSources.HAGEZI_TIF.updatable)
        assertEquals(ListSource.Category.EXTENDED, ListSources.HAGEZI_TIF.category)
    }

    @Test
    fun bundledDefaultsStillBlockKnownPopUpNetworks() {
        val builder = FilterSnapshot.Builder()
        ListSources.all.filter { it.bundledAsset != null }.forEach { builder.addList(compiled(it)) }
        val snapshot = builder.build()
        val none = DomainSet.empty()
        for (host in listOf(
            "popcash.net",
            "propellerclick.com",
            "popmyads.com",
            "hilltopads.net",
            "mgid.com",
            "notix.io"
        )) {
            assertTrue("$host should be blocked by the bundled defaults", snapshot.isBlocked(host, none))
        }
    }
}
