package com.magdytawfik.adshield.vpn

import android.util.LruCache
import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Resolves the queries the filter lets through.
 *
 * Encrypted only. Every query goes out as DNS over HTTPS (RFC 8484, POST with a wire-format body):
 * Cloudflare first, Google as an encrypted failover. There is no automatic plaintext fallback --
 * the UDP path runs only when the user turns on the explicit opt-in setting, and never on its own.
 */
class UpstreamResolver(
    private val protectSocket: (DatagramSocket) -> Boolean
) {

    data class Settings(
        val allowPlaintextFallback: Boolean = false,
        val plaintextServer: String = "1.1.1.1"
    )

    @Volatile
    var settings: Settings = Settings()

    /** Where the last successful answer came from, for the diagnostics line in settings. */
    @Volatile
    var lastTransport: String = TRANSPORT_NONE
        private set

    private val bootstrap = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            // The DoH endpoints must not need DNS to be resolved: these are the published
            // bootstrap addresses for cloudflare-dns.com and dns.google.
            return when (hostname) {
                "cloudflare-dns.com" -> listOf(
                    InetAddress.getByAddress(hostname, byteArrayOf(1, 1, 1, 1)),
                    InetAddress.getByAddress(hostname, byteArrayOf(1, 0, 0, 1))
                )
                "dns.google" -> listOf(
                    InetAddress.getByAddress(hostname, byteArrayOf(8, 8, 8, 8)),
                    InetAddress.getByAddress(hostname, byteArrayOf(8, 8, 4, 4))
                )
                else -> Dns.SYSTEM.lookup(hostname)
            }
        }
    }

    private val client = OkHttpClient.Builder()
        .dns(bootstrap)
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .followSslRedirects(false)
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val dnsMessage = "application/dns-message".toMediaType()

    private val cache = LruCache<Int, Cached>(CACHE_ENTRIES)

    private class Cached(val payload: ByteArray, val expiresAtMillis: Long)

    /**
     * Returns the upstream response payload for [queryPayload], or null when every encrypted
     * upstream failed. Callers turn null into SERVFAIL so the client retries instead of hanging.
     */
    fun resolve(queryPayload: ByteArray, questionKey: Int): ByteArray? {
        val cached = cache.get(questionKey)
        if (cached != null && cached.expiresAtMillis > System.currentTimeMillis()) {
            return cached.payload
        }
        var response: ByteArray? = null
        for (endpoint in DOH_ENDPOINTS) {
            response = dohQuery(endpoint, queryPayload)
            if (response != null) {
                lastTransport = "DoH"
                break
            }
        }
        if (response == null && settings.allowPlaintextFallback) {
            response = plaintextResolve(queryPayload, settings)
            if (response != null) lastTransport = "DNS عادي (اختيار المستخدم)"
        }
        if (response != null) {
            cache.put(questionKey, Cached(response, System.currentTimeMillis() + CACHE_TTL_MILLIS))
        }
        return response
    }

    private fun dohQuery(url: String, queryPayload: ByteArray): ByteArray? {
        var attempt = 0
        while (attempt < 2) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-message")
                    .post(queryPayload.toRequestBody(dnsMessage))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.bytes()
                        if (body != null && body.size >= 12) return body
                    }
                }
            } catch (io: IOException) {
                // try again, then let the caller move to the next encrypted endpoint
            }
            attempt++
        }
        return null
    }

    private fun plaintextResolve(queryPayload: ByteArray, current: Settings): ByteArray? {
        val servers = linkedSetOf(current.plaintextServer, "1.1.1.1", "8.8.8.8")
        for (server in servers) {
            val response = queryPlain(server, queryPayload)
            if (response != null) return response
        }
        return null
    }

    private fun queryPlain(server: String, queryPayload: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        try {
            val address = InetAddress.getByName(server)
            socket = DatagramSocket()
            if (!protectSocket(socket)) {
                socket.close()
                return null
            }
            socket.soTimeout = (TIMEOUT_SECONDS * 1000).toInt()
            socket.send(DatagramPacket(queryPayload, queryPayload.size, address, 53))
            val buffer = ByteArray(4096)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            return buffer.copyOf(packet.length)
        } catch (timeout: SocketTimeoutException) {
            return null
        } catch (io: IOException) {
            return null
        } finally {
            socket?.close()
        }
    }

    fun clearCache() {
        cache.evictAll()
    }

    private companion object {
        const val TRANSPORT_NONE = "—"
        const val TIMEOUT_SECONDS = 3L
        const val CACHE_ENTRIES = 2000
        const val CACHE_TTL_MILLIS = 60_000L
        val DOH_ENDPOINTS = listOf(
            "https://cloudflare-dns.com/dns-query",
            "https://dns.google/dns-query"
        )
    }
}
