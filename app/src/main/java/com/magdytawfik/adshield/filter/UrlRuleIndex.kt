package com.magdytawfik.adshield.filter

/**
 * A compiled adblock URL rule (`||host/path^`, `|http://host/`, `@@||host^` exceptions).
 *
 * Only rules that name a host are kept. Cosmetic rules live in [CosmeticIndex] and plain
 * domain rules collapse into [DomainSet], so this index only handles the URL-level leftovers
 * that matter inside the built-in browser.
 */
class UrlRule(val host: String, val pathFragment: String, val isException: Boolean) {

    fun matches(urlHost: String, fullUrl: String): Boolean {
        if (!hostMatches(urlHost)) return false
        if (pathFragment.isEmpty()) return true
        return fullUrl.contains(pathFragment, ignoreCase = true)
    }

    private fun hostMatches(urlHost: String): Boolean {
        if (urlHost == host) return true
        return urlHost.endsWith(".$host")
    }
}

/**
 * Host-indexed lookup for URL rules. Every rule is registered under the exact host it names,
 * and a request checks the host and each of its parent domains, so a rule for `example.com`
 * still matches `ads.example.com` without scanning the whole rule list.
 */
class UrlRuleIndex private constructor(
    private val byHost: Map<String, List<UrlRule>>
) {

    /**
     * Returns true when the URL should be blocked: at least one blocking rule matches and no
     * exception rule does.
     */
    fun shouldBlock(urlHost: String, fullUrl: String): Boolean {
        if (byHost.isEmpty() || urlHost.isEmpty()) return false
        var blocked = false
        var start = 0
        while (start < urlHost.length) {
            val rules = byHost[urlHost.substring(start)]
            if (rules != null) {
                for (rule in rules) {
                    if (!rule.matches(urlHost, fullUrl)) continue
                    if (rule.isException) return false
                    blocked = true
                }
            }
            val dot = urlHost.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
        return blocked
    }

    fun ruleCount(): Int = byHost.values.sumOf { it.size }

    /** Feeds every rule of this index into another builder, used when merging lists. */
    fun mergeInto(target: Builder) {
        for ((_, rules) in byHost) {
            for (rule in rules) target.add(rule.host, rule.pathFragment, rule.isException)
        }
    }

    class Builder {
        private val map = HashMap<String, MutableList<UrlRule>>()

        fun add(host: String, pathFragment: String, isException: Boolean) {
            val normalized = DomainSet.normalize(host) ?: return
            val list = map.getOrPut(normalized) { ArrayList(2) }
            if (list.size >= MAX_RULES_PER_HOST) return
            list.add(UrlRule(normalized, pathFragment, isException))
        }

        fun build(): UrlRuleIndex = UrlRuleIndex(map)

        private companion object {
            const val MAX_RULES_PER_HOST = 64
        }
    }

    companion object {
        fun empty(): UrlRuleIndex = UrlRuleIndex(emptyMap())
    }
}
