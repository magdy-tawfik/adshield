package com.magdytawfik.adshield.filter

/**
 * Cosmetic filtering: the `##selector` rules from EasyList that hide ad containers that are
 * served from the page's own domain and therefore never hit the DNS filter.
 *
 * Rules are indexed by the domain they apply to. Generic rules (no domain) apply everywhere and
 * are capped, because injecting 20k selectors into every page would cost more than it hides.
 */
class CosmeticIndex private constructor(
    private val generic: List<String>,
    private val byDomain: Map<String, List<String>>
) {

    /** Selectors that apply to [host]: the generic set plus every domain-specific match. */
    fun selectorsFor(host: String): List<String> {
        val out = ArrayList<String>(generic.size + 16)
        out.addAll(generic)
        if (byDomain.isEmpty() || host.isEmpty()) return out
        var start = 0
        while (start < host.length) {
            byDomain[host.substring(start)]?.let { out.addAll(it) }
            val dot = host.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
        return out
    }

    /** A ready-to-inject stylesheet for [host], or an empty string when nothing applies. */
    fun cssFor(host: String): String {
        val selectors = selectorsFor(host)
        if (selectors.isEmpty()) return ""
        val builder = StringBuilder(selectors.size * 32)
        for (selector in selectors) {
            builder.append(selector).append("{display:none!important}\n")
        }
        return builder.toString()
    }

    fun ruleCount(): Int = generic.size + byDomain.values.sumOf { it.size }

    /** Feeds every rule of this index into another builder, used when merging lists. */
    fun mergeInto(target: Builder) {
        for (selector in generic) target.add(emptyList(), selector)
        for ((domain, selectors) in byDomain) {
            for (selector in selectors) target.add(listOf(domain), selector)
        }
    }

    class Builder {
        private val generic = ArrayList<String>(512)
        private val byDomain = HashMap<String, MutableList<String>>()

        fun add(domains: List<String>, selector: String) {
            if (selector.isBlank() || selector.length > MAX_SELECTOR_LENGTH) return
            if (domains.isEmpty()) {
                if (generic.size < MAX_GENERIC) generic.add(selector)
                return
            }
            for (domain in domains) {
                val normalized = DomainSet.normalize(domain) ?: continue
                val list = byDomain.getOrPut(normalized) { ArrayList(8) }
                if (list.size < MAX_PER_DOMAIN) list.add(selector)
            }
        }

        fun build(): CosmeticIndex = CosmeticIndex(generic.toList(), byDomain)

        private companion object {
            const val MAX_GENERIC = 4000
            const val MAX_PER_DOMAIN = 400
            const val MAX_SELECTOR_LENGTH = 300
        }
    }

    companion object {
        fun empty(): CosmeticIndex = CosmeticIndex(emptyList(), emptyMap())
    }
}
