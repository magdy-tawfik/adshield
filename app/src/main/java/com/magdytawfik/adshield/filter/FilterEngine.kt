package com.magdytawfik.adshield.filter

import java.util.concurrent.atomic.AtomicReference

/**
 * The single read path for every blocking decision in the app.
 *
 * The VPN thread asks [isBlocked] for every DNS query, so this object is deliberately
 * allocation-light on the hot path: one atomic read, one whitelist check and one hash-set lookup.
 * Updates arrive as whole [FilterSnapshot] objects through [swap], which means a list update can
 * never expose a partially built index.
 */
class FilterEngine {

    private val snapshotRef = AtomicReference(FilterSnapshot.empty())
    private val userWhitelistRef = AtomicReference(DomainSet.empty())

    fun current(): FilterSnapshot = snapshotRef.get()

    fun swap(snapshot: FilterSnapshot) {
        snapshotRef.set(snapshot)
    }

    fun setUserWhitelist(domains: Collection<String>) {
        userWhitelistRef.set(DomainSet.of(domains))
    }

    fun userWhitelist(): DomainSet = userWhitelistRef.get()

    fun isBlocked(host: String): Boolean {
        val normalized = normalizeHost(host) ?: return false
        return snapshotRef.get().isBlocked(normalized, userWhitelistRef.get())
    }

    fun stats(): EngineStats {
        val snapshot = snapshotRef.get()
        return EngineStats(
            blockedDomains = snapshot.blockedDomainCount,
            lists = snapshot.lists.size,
            rules = snapshot.ruleCount,
            builtAtMillis = snapshot.builtAtMillis
        )
    }

    data class EngineStats(
        val blockedDomains: Int,
        val lists: Int,
        val rules: Int,
        val builtAtMillis: Long
    )

    companion object {
        /** Lowercases, trims and drops a trailing dot; returns null for empty or malformed hosts. */
        fun normalizeHost(raw: String): String? {
            var value = raw.trim().lowercase()
            if (value.isEmpty()) return null
            value = value.trimEnd('.')
            if (value.isEmpty() || value.length > 253) return null
            return value
        }
    }
}
