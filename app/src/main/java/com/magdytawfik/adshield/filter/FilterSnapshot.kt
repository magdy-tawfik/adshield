package com.magdytawfik.adshield.filter

/**
 * An immutable, fully compiled view of every enabled list plus the browser-only rule sets.
 *
 * The VPN thread and the WebView client both read one of these through an [java.util.concurrent.atomic.AtomicReference];
 * an update builds a whole new snapshot and swaps the reference in one step, so a query never
 * sees a half-loaded list and blocking never pauses during an update.
 */
class FilterSnapshot private constructor(
    val lists: List<CompiledList>,
    private val blocked: DomainSet,
    private val exceptions: DomainSet,
    private val cosmetic: CosmeticIndex,
    private val urlRules: UrlRuleIndex,
    val builtAtMillis: Long
) {

    val blockedDomainCount: Int get() = blocked.size
    val ruleCount: Int get() = lists.sumOf { it.ruleCount }

    /** True when the host, or any of its parent domains, is on a list and not excepted. */
    fun isBlocked(host: String): Boolean {
        if (host.isEmpty()) return false
        if (exceptions.containsHost(host)) return false
        return blocked.containsHost(host)
    }

    /** DNS-level decision that also honours a user whitelist entry for the host or a parent. */
    fun isBlocked(host: String, userWhitelist: DomainSet): Boolean {
        if (host.isEmpty()) return false
        if (userWhitelist.containsHost(host)) return false
        if (exceptions.containsHost(host)) return false
        return blocked.containsHost(host)
    }

    fun shouldBlockUrl(urlHost: String, fullUrl: String): Boolean =
        urlRules.shouldBlock(urlHost.lowercase(), fullUrl)

    fun cosmeticCss(host: String): String = cosmetic.cssFor(host)

    fun cosmeticRuleCount(): Int = cosmetic.ruleCount()

    fun urlRuleCount(): Int = urlRules.ruleCount()

    class Builder {
        private val lists = ArrayList<CompiledList>(8)

        fun addList(list: CompiledList): Builder {
            lists.add(list)
            return this
        }

        fun build(now: Long = System.currentTimeMillis()): FilterSnapshot {
            val blocked = DomainSet.merge(lists.map { it.blocked })
            val exceptions = DomainSet.merge(lists.map { it.exceptions })
            val cosmeticBuilder = CosmeticIndex.Builder()
            val urlBuilder = UrlRuleIndex.Builder()
            for (list in lists) {
                list.cosmetic.mergeInto(cosmeticBuilder)
                list.urlRules.mergeInto(urlBuilder)
            }
            return FilterSnapshot(
                lists = lists.toList(),
                blocked = blocked,
                exceptions = exceptions,
                cosmetic = cosmeticBuilder.build(),
                urlRules = urlBuilder.build(),
                builtAtMillis = now
            )
        }
    }

    companion object {
        fun empty(): FilterSnapshot = Builder().build()
    }
}
