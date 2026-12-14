package com.magdytawfik.adshield.lists

import com.magdytawfik.adshield.filter.CompiledList
import com.magdytawfik.adshield.filter.DomainSet
import java.io.BufferedReader

/**
 * Turns a hosts file or an adblock list into a [CompiledList].
 *
 * Only domain-level rules are used: `0.0.0.0 host`, a bare `host`, `*.host`, `||host^`, and a bare
 * `@@||host^` exception. A block carrying `$options` still blocks its host, because DNS has no
 * request context to narrow it with. A path-scoped block is dropped, and a scoped exception is
 * never allowed to become a whole-domain exception -- that is how a blocker quietly stops
 * blocking. The parser is strict on purpose: a list that half-parses must fail loudly rather than
 * silently block less than the user expects.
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
        val blocked = DomainSet.Builder(300_000)
        val exceptions = DomainSet.Builder(4_000)
        var ruleCount = 0
        var skipped = 0

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val first = line[0]
                if (first == '!' || first == '[' || first == '#') continue
                val handled = when (source.format) {
                    ListSource.Format.HOSTS -> parseHostsLine(line, blocked)
                    ListSource.Format.ADBLOCK -> parseAdblockLine(line, blocked, exceptions, source.mayUnblockDomains)
                }
                if (handled) ruleCount++ else skipped++
            }
        }

        val compiled = CompiledList(
            id = source.id,
            displayName = source.nameAr,
            blocked = blocked.build(),
            exceptions = exceptions.build(),
            ruleCount = ruleCount,
            updatedAtMillis = updatedAtMillis
        )
        return Result(compiled, skipped)
    }

    private fun parseHostsLine(line: String, blocked: DomainSet.Builder): Boolean {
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
        // Some lists (oisd's wildcard files, for example) are one domain or *.domain per line.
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
        mayUnblockDomains: Boolean
    ): Boolean {
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#")) return false
        val isException = line.startsWith("@@")
        val body = if (isException) line.substring(2) else line
        if (!body.startsWith("||")) return false

        val withoutPrefix = body.substring(2)
        val hostEnd = indexOfAny(withoutPrefix, '^', '/', '$', '|', '?')
        val host = if (hostEnd < 0) withoutPrefix else withoutPrefix.substring(0, hostEnd)
        if (host.isEmpty() || host.contains('*') || !host.contains('.')) return false
        if (DomainSet.normalize(host) == null) return false
        val rest = if (hostEnd < 0) "" else withoutPrefix.substring(hostEnd)
        val hasOptions = rest.contains('$')
        val hasPath = rest.isNotEmpty() && (rest[0] == '/' ||
            (rest[0] == '^' && rest.length > 1 && rest[1] != '$'))

        if (isException) {
            // A blanket exception only comes from a bare `@@||host^`. Anything with a path or
            // `$` options is scoped to a path, a request type or a source site, and treating it as
            // "allow this whole domain" is exactly how a blocker quietly stops blocking
            // (EasyList has `@@||doubleclick.net/ddm/$image,domain=...`).
            if (hasOptions || hasPath) return false
            // Lists that exist to reduce noise or filter content cannot cancel ad and tracker
            // blocks: their exceptions are there to protect their own cosmetic rules.
            if (!mayUnblockDomains) return false
            exceptions.add(host)
            return true
        }

        // A path-scoped block says nothing about the whole domain, so it is dropped.
        if (hasPath) return false
        // A `$third-party` or type-scoped block still names a domain that only serves ads, and DNS
        // has no request context to narrow it with. Blocking the host is what every DNS blocker
        // does, and skipping these rules would lose real coverage: AdGuard's mobile ad-server
        // section is written almost entirely this way.
        blocked.add(host)
        return true
    }

    private fun isInfrastructureName(name: String): Boolean {
        val normalized = name.lowercase().trimEnd('.')
        return normalized in setOf(
            "localhost", "localhost.localdomain", "local", "broadcasthost",
            "ip6-localhost", "ip6-loopback", "ip6-allnodes", "ip6-allrouters",
            "ip6-localnet", "ip6-mcastprefix", "0.0.0.0", "::1", "::"
        )
    }

    private fun indexOfAny(value: String, vararg chars: Char): Int {
        var i = 0
        while (i < value.length) {
            if (value[i] in chars) return i
            i++
        }
        return -1
    }
}
