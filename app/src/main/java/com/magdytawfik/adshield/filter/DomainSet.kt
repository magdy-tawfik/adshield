package com.magdytawfik.adshield.filter

/**
 * An immutable set of domain names that matches a host against itself and every parent domain.
 *
 * Domains are stored as sorted 64-bit hashes, so the whole set lives in a single LongArray and
 * costs no per-entry objects. `ads.tracker.example.com` is blocked when any of
 * `ads.tracker.example.com`, `tracker.example.com`, `example.com` or `com` is in the set.
 *
 * A 64-bit hash collision would only ever cause an extra block, never a missed one, and at the
 * sizes we carry (hundreds of thousands of rules) the odds are negligible.
 */
class DomainSet private constructor(
    private val hashes: LongArray,
    private val bloom: BloomFilter,
    val size: Int
) {

    fun containsHost(host: String): Boolean {
        if (host.isEmpty()) return false
        var start = 0
        while (start < host.length) {
            val candidateHash = BloomFilter.hash(host.substring(start))
            if (bloom.mightContain(candidateHash) && binarySearch(candidateHash)) return true
            val dot = host.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
        return false
    }

    fun containsDomain(domain: String): Boolean = containsHost(domain)

    /** Raw sorted hashes, so several sets can be merged without keeping the original strings. */
    fun rawHashes(): LongArray = hashes

    private fun binarySearch(target: Long): Boolean {
        var low = 0
        var high = hashes.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = hashes[mid]
            when {
                value < target -> low = mid + 1
                value > target -> high = mid - 1
                else -> return true
            }
        }
        return false
    }

    class Builder(expected: Int) {
        private var values = LongArray(expected.coerceAtLeast(16))
        private var count = 0

        fun add(domain: String) {
            val normalized = normalize(domain) ?: return
            if (count == values.size) {
                val bigger = LongArray(values.size * 2)
                System.arraycopy(values, 0, bigger, 0, values.size)
                values = bigger
            }
            values[count++] = BloomFilter.hash(normalized)
        }

        fun build(): DomainSet {
            val sorted = values.copyOf(count)
            sorted.sort()
            var unique = 0
            var i = 0
            while (i < sorted.size) {
                if (i == 0 || sorted[i] != sorted[i - 1]) {
                    sorted[unique++] = sorted[i]
                }
                i++
            }
            val final = if (unique == sorted.size) sorted else sorted.copyOf(unique)
            val bloomBuilder = BloomFilter.Builder(final.size)
            for (h in final) bloomBuilder.add(h)
            return DomainSet(final, bloomBuilder.build(), final.size)
        }
    }

    companion object {
        /** Lowercases, trims whitespace and dots. Returns null for anything that is not a host. */
        fun normalize(raw: String): String? {
            var value = raw.trim().lowercase()
            if (value.isEmpty()) return null
            if (value.startsWith("*.")) value = value.substring(2)
            if (value.startsWith("||")) value = value.substring(2)
            if (value.endsWith("^")) value = value.dropLast(1)
            value = value.trimEnd('.')
            if (value.isEmpty() || value.length > 253) return null
            var i = 0
            while (i < value.length) {
                val c = value[i]
                val ok = c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '-' || c == '_'
                if (!ok) return null
                i++
            }
            if (!value.contains('.')) return null
            return value
        }

        /** Merges already-compiled sets into one, without touching domain strings. */
        fun merge(sets: Collection<DomainSet>): DomainSet {
            var total = 0
            for (set in sets) total += set.hashes.size
            if (total == 0) return empty()
            val combined = LongArray(total)
            var offset = 0
            for (set in sets) {
                System.arraycopy(set.hashes, 0, combined, offset, set.hashes.size)
                offset += set.hashes.size
            }
            combined.sort()
            var unique = 0
            var i = 0
            while (i < combined.size) {
                if (i == 0 || combined[i] != combined[i - 1]) combined[unique++] = combined[i]
                i++
            }
            val final = if (unique == combined.size) combined else combined.copyOf(unique)
            val bloomBuilder = BloomFilter.Builder(final.size)
            for (h in final) bloomBuilder.add(h)
            return DomainSet(final, bloomBuilder.build(), final.size)
        }

        fun empty(): DomainSet = Builder(16).build()

        fun of(domains: Collection<String>): DomainSet {
            val builder = Builder(domains.size)
            for (domain in domains) builder.add(domain)
            return builder.build()
        }
    }
}
