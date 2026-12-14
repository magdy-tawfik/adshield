package com.magdytawfik.adshield.filter

/**
 * An immutable, fully compiled view of every enabled list.
 *
 * The VPN thread reads one of these through an [java.util.concurrent.atomic.AtomicReference]; an
 * update builds a whole new snapshot and swaps the reference in one step, so a DNS query never
 * sees a half-loaded list and blocking never pauses during an update.
 */
class FilterSnapshot private constructor(
    val lists: List<CompiledList>,
    private val blocked: DomainSet,
    private val exceptions: DomainSet,
    val builtAtMillis: Long
) {

    val blockedDomainCount: Int get() = blocked.size
    val ruleCount: Int get() = lists.sumOf { it.ruleCount }

    /** DNS-level decision that also honours a user whitelist entry for the host or a parent. */
    fun isBlocked(host: String, userWhitelist: DomainSet): Boolean {
        if (host.isEmpty()) return false
        if (userWhitelist.containsHost(host)) return false
        if (exceptions.containsHost(host)) return false
        return blocked.containsHost(host)
    }

    class Builder {
        private val lists = ArrayList<CompiledList>(8)

        fun addList(list: CompiledList): Builder {
            lists.add(list)
            return this
        }

        fun build(now: Long = System.currentTimeMillis()): FilterSnapshot {
            val blocked = DomainSet.merge(lists.map { it.blocked })
            val exceptions = DomainSet.merge(lists.map { it.exceptions })
            return FilterSnapshot(
                lists = lists.toList(),
                blocked = blocked,
                exceptions = exceptions,
                builtAtMillis = now
            )
        }
    }

    companion object {
        fun empty(): FilterSnapshot = Builder().build()
    }
}
