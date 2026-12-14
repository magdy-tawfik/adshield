package com.magdytawfik.adshield.vpn

import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps the address of a custom DoH endpoint's own host.
 *
 * This matters because the phone's DNS now points at this app: if the resolver had to look up its
 * own endpoint through the system resolver, that lookup would come straight back to the resolver
 * and go round in circles. The settings screen resolves the host once, before saving, and stores
 * what it found.
 */
object DohBootstrap {

    private val cache = ConcurrentHashMap<String, List<InetAddress>>()

    fun prime(host: String, addresses: List<String>) {
        val parsed = addresses.mapNotNull { text ->
            runCatching { InetAddress.getByName(text.trim()) }.getOrNull()
        }
        if (parsed.isNotEmpty()) cache[host] = parsed
    }

    fun remember(host: String, addresses: List<InetAddress>) {
        if (addresses.isNotEmpty()) cache[host] = addresses
    }

    fun lookup(host: String): List<InetAddress>? = cache[host]

    fun clear() = cache.clear()
}
