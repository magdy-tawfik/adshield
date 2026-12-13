package com.magdytawfik.adshield.lists

import com.magdytawfik.adshield.filter.CompiledList
import com.magdytawfik.adshield.filter.CosmeticIndex
import com.magdytawfik.adshield.filter.DomainSet
import com.magdytawfik.adshield.filter.UrlRuleIndex
import java.io.BufferedReader

/**
 * Turns a hosts file or an adblock list into a [CompiledList].
 *
 * Domain rules become hashed domain sets, URL rules (`||host/path^`) go to the browser index, and
 * cosmetic rules (`##selector`) go to the cosmetic index. Everything else is counted and skipped.
 * The parser is deliberately strict about what it accepts, because a list that half-parses must
 * fail loudly rather than silently block less than the user expects.
 */
object ListParser {

    class Result(
        val compiled: CompiledList,
        val skippedLines: Int
    )

    fun parse(
        reader: BufferedReader,
        source: ListSource,
        updatedAtMillis: Long
    ): Result {
        val blocked = DomainSet.Builder(260_000)
        val exceptions = DomainSet.Builder(4_000)
        val cosmetic = CosmeticIndex.Builder()
        val urlRules = UrlRuleIndex.Builder()
        var ruleCount = 0
        var skipped = 0

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val first = line[0]
                if (first == '!') continue
                if (first == '[') continue
                if (first == '#') {
                    if (line.startsWith("##") || line.startsWith("#@#")) {
                        if (parseCosmetic(line, cosmetic)) ruleCount++
                    }
                    continue
                }
                val handled = when (source.format) {
                    ListSource.Format.HOSTS -> parseHostsLine(line, blocked)
                    ListSource.Format.ADBLOCK -> parseAdblockLine(line, blocked, exceptions, cosmetic, urlRules)
                }
                if (handled) ruleCount++ else skipped++
            }
        }

        val compiled = CompiledList(
            id = source.id,
            displayName = source.nameAr,
            blocked = blocked.build(),
            exceptions = exceptions.build(),
            cosmetic = cosmetic.build(),
            urlRules = urlRules.build(),
            ruleCount = ruleCount,
            updatedAtMillis = updatedAtMillis
        )
        return Result(compiled, skipped)
    }

    private fun parseHostsLine(line: String, blocked: DomainSet.Builder): Boolean {
        if (line.startsWith("#")) return false
        val parts = line.split(' ', '\t')
        if (parts.size >= 2) {
            val address = parts[0]
            val isSinkhole = address == "0.0.0.0" || address == "127.0.0.1" || address == "::1" ||
                address == "::" || address == "0"
            if (!isSinkhole) return false
            var added = false
            for (i in 1 until parts.size) {
                val candidate = parts[i].trim()
                if (candidate.isEmpty() || candidate == "#") break
                if (isInfrastructureName(candidate)) continue
                if (DomainSet.normalize(candidate) != null) {
                    blocked.add(candidate)
                    added = true
                }
            }
            return added
        }
        // Some lists are a bare domain per line.
        val candidate = parts[0]
        if (isInfrastructureName(candidate)) return false
        if (DomainSet.normalize(candidate) == null) return false
        blocked.add(candidate)
        return true
    }

    private fun parseAdblockLine(
        line: String,
        blocked: DomainSet.Builder,
        exceptions: DomainSet.Builder,
        cosmetic: CosmeticIndex.Builder,
        urlRules: UrlRuleIndex.Builder
    ): Boolean {
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#")) {
            return parseCosmetic(line, cosmetic)
        }
        val isException = line.startsWith("@@")
        val body = if (isException) line.substring(2) else line

        if (body.startsWith("||")) {
            val withoutPrefix = body.substring(2)
            val hostEnd = indexOfAny(withoutPrefix, '^', '/', '$', '|', '?')
            val host = if (hostEnd < 0) withoutPrefix else withoutPrefix.substring(0, hostEnd)
            if (host.isEmpty() || host.contains('*') || !host.contains('.')) return false
            val rest = if (hostEnd < 0) "" else withoutPrefix.substring(hostEnd)
            val hasOptions = rest.contains('$')
            val hasPath = rest.isNotEmpty() && (rest[0] == '/' ||
                (rest[0] == '^' && rest.length > 1 && rest[1] != '$'))
            if (DomainSet.normalize(host) == null) return false

            if (isException) {
                // A blanket domain exception only comes from a bare `@@||host^`. Rules that carry a
                // path or `$` options are scoped to a path, a request type or a source site, and
                // treating those as "allow this whole domain" is exactly how an ad blocker quietly
                // stops blocking (EasyList has `@@||doubleclick.net/ddm/$image,domain=...`).
                if (hasOptions) return false
                if (hasPath) {
                    val path = rest.trimStart('^').substringBefore('$').trimStart('/').substringBefore('^')
                    if (path.length >= 3) {
                        urlRules.add(host, path, true)
                        return true
                    }
                    return false
                }
                exceptions.add(host)
                return true
            }

            if (hasPath) {
                val path = rest.trimStart('^').substringBefore('$')
                if (path.isNotEmpty() && path.length >= 3) {
                    urlRules.add(host, path.trimStart('/').substringBefore('^'), false)
                    return true
                }
            }
            blocked.add(host)
            return true
        }

        if (body.startsWith("|http://") || body.startsWith("|https://")) {
            if (isException) return false
            val url = body.substring(1)
            val schemeEnd = url.indexOf("://")
            val hostStart = schemeEnd + 3
            val hostEnd = indexOfAny(url, '/', '^', '|', from = hostStart)
            if (hostStart >= url.length) return false
            val host = if (hostEnd < 0) url.substring(hostStart) else url.substring(hostStart, hostEnd)
            if (host.isEmpty() || host.contains('*') || !host.contains('.')) return false
            urlRules.add(host, "", false)
            return true
        }

        // Anything else (regex, plain paths, element hiding with #?#) is not usable here.
        return false
    }

    private fun parseCosmetic(line: String, cosmetic: CosmeticIndex.Builder): Boolean {
        val markerIndex = line.indexOf("##")
        if (markerIndex < 0) return false
        if (markerIndex > 0 && line[markerIndex - 1] == '#') return false // #@# exceptions
        val domainPart = line.substring(0, markerIndex)
        val selector = line.substring(markerIndex + 2).trim()
        if (selector.isEmpty()) return false
        if (selector.startsWith("^") || selector.contains("{") || selector.startsWith("+js")) return false
        val domains = if (domainPart.isEmpty()) {
            emptyList()
        } else {
            domainPart.split(',').map { it.trim().removePrefix("~") }.filter { it.isNotEmpty() }
        }
        if (domainPart.isNotEmpty() && domains.isEmpty()) return false
        cosmetic.add(domains, selector)
        return true
    }

    private fun isInfrastructureName(name: String): Boolean {
        val normalized = name.lowercase().trimEnd('.')
        return normalized in setOf(
            "localhost", "localhost.localdomain", "local", "broadcasthost",
            "ip6-localhost", "ip6-loopback", "ip6-allnodes", "ip6-allrouters",
            "0.0.0.0", "::1", "::"
        )
    }

    private fun indexOfAny(value: String, vararg chars: Char, from: Int = 0): Int {
        var i = from
        while (i < value.length) {
            if (value[i] in chars) return i
            i++
        }
        return -1
    }
}
