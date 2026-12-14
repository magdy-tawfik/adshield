package com.magdytawfik.adshield

import com.magdytawfik.adshield.filter.DomainSet
import com.magdytawfik.adshield.filter.FilterSnapshot
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.filter.CompiledList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {

    private fun compiled(
        id: String,
        blocked: List<String>,
        exceptions: List<String> = emptyList()
    ): CompiledList = CompiledList(
        id = id,
        displayName = id,
        blocked = DomainSet.of(blocked),
        exceptions = DomainSet.of(exceptions),
        ruleCount = blocked.size + exceptions.size,
        updatedAtMillis = 0L
    )

    private fun engineWith(vararg lists: CompiledList): FilterEngine {
        val builder = FilterSnapshot.Builder()
        lists.forEach { builder.addList(it) }
        val engine = FilterEngine()
        engine.swap(builder.build())
        return engine
    }

    @Test
    fun exactDomainIsBlocked() {
        val engine = engineWith(compiled("test", listOf("doubleclick.net")))
        assertTrue(engine.isBlocked("doubleclick.net"))
    }

    @Test
    fun subdomainOfBlockedDomainIsBlocked() {
        val engine = engineWith(compiled("test", listOf("doubleclick.net")))
        assertTrue(engine.isBlocked("googleads.g.doubleclick.net"))
        assertTrue(engine.isBlocked("ads.tracker.doubleclick.net"))
    }

    @Test
    fun parentDomainIsNotBlockedByChildRule() {
        val engine = engineWith(compiled("test", listOf("ads.example.com")))
        assertFalse(engine.isBlocked("example.com"))
        assertFalse(engine.isBlocked("other.example.com"))
        assertTrue(engine.isBlocked("x.ads.example.com"))
    }

    @Test
    fun unrelatedDomainIsAllowed() {
        val engine = engineWith(compiled("test", listOf("doubleclick.net")))
        assertFalse(engine.isBlocked("wikipedia.org"))
        assertFalse(engine.isBlocked(""))
    }

    @Test
    fun listExceptionOverridesBlock() {
        val engine = engineWith(
            compiled("test", listOf("example.com"), exceptions = listOf("safe.example.com"))
        )
        assertTrue(engine.isBlocked("ads.example.com"))
        assertFalse(engine.isBlocked("safe.example.com"))
        assertFalse(engine.isBlocked("api.safe.example.com"))
    }

    @Test
    fun userWhitelistOverridesEverything() {
        val engine = engineWith(compiled("test", listOf("bank.com", "doubleclick.net")))
        engine.setUserWhitelist(listOf("bank.com"))
        assertFalse(engine.isBlocked("bank.com"))
        assertFalse(engine.isBlocked("online.bank.com"))
        assertTrue(engine.isBlocked("doubleclick.net"))
    }

    @Test
    fun hostNormalisationHandlesCaseDotsAndUrls() {
        val engine = engineWith(compiled("test", listOf("doubleclick.net")))
        assertTrue(engine.isBlocked("  GOOGLEADS.G.DoubleClick.NET.  "))
        assertFalse(engine.isBlocked("https://ads.doubleclick.net/path?x=1"))
    }

    @Test
    fun snapshotMergesEveryEnabledList() {
        val engine = engineWith(
            compiled("a", listOf("ads.one.com")),
            compiled("b", listOf("ads.two.com"))
        )
        assertTrue(engine.isBlocked("x.ads.one.com"))
        assertTrue(engine.isBlocked("x.ads.two.com"))
        assertEquals(2, engine.stats().blockedDomains)
    }

    @Test
    fun swappingSnapshotNeverLeavesHalfLoadedState() {
        val engine = engineWith(compiled("first", listOf("a.example.com")))
        val builder = FilterSnapshot.Builder()
        builder.addList(compiled("second", listOf("b.example.com")))
        engine.swap(builder.build())
        assertFalse(engine.isBlocked("a.example.com"))
        assertTrue(engine.isBlocked("b.example.com"))
    }
}
