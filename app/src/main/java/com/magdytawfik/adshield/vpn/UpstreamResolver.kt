package com.magdytawfik.adshield.vpn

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
import android.util.LruCache

/**
 * Resolves the queries the filter lets through.
 *
 * Two transports: DNS over HTTPS (RFC 8484, POST with a wire-format body) as the default, and
 * plain UDP DNS as an alternative or fallback. Both sockets are opened through [protectSocket]
 * so the resolver's own traffic never loops back into the tun.
 */
class UpstreamResolver(
    private val protectSocket: (DatagramSocket) -> Boolean
) {

    enum class Mode { DOH, PLAIN }

    data class Settings(
        val mode: Mode = Mode.DOH,
        val plainServer: String = "1.1.1.1",
        val customServer: String? = null,
        val dohUrl: String = "https://cloudflare-dns.com/dns-query"
    )

    @Volatile
    var settings: Settings = Settings()

    private val bootstrap = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            // The DoH endpoint must not need DNS to be resolved; these IPs are hardcoded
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
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/dns-message".toMediaType()

    private val cache = LruCache<Int, Cached>(CACHE_ENTRIES)

    private class Cached(val payload: ByteArray, val expiresAtMillis: Long)

    /**
     * Returns the upstream response payload for [queryPayload], or null when every upstream
     * failed. Callers turn null into SERVFAIL so the client retries instead of hanging.
     */
    fun resolve(queryPayload: ByteArray, questionKey: Int): ByteArray? {
        val cached = cache.get(questionKey)
        if (cached != null && cached.expiresAtMillis > System.currentTimeMillis()) {
            return cached.payload
        }
        val current = settings
        val response = when (current.mode) {
            Mode.DOH -> dohResolve(queryPayload, current) ?: plainResolve(queryPayload, current)
            Mode.PLAIN -> plainResolve(queryPayload, current) ?: dohResolve(queryPayload, current)
        }
        if (response != null) {
            cache.put(questionKey, Cached(response, System.currentTimeMillis() + CACHE_TTL_MILLIS))
        }
        return response
    }

    private fun dohResolve(queryPayload: ByteArray, current: Settings): ByteArray? {
        val url = current.customServer?.takeIf { current.mode == Mode.DOH } ?: current.dohUrl
        var attempt = 0
        while (attempt < 2) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/dns-message")
                    .post(queryPayload.toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.bytes()
                        if (body != null && body.size >= 12) return body
                    }
                }
            } catch (io: IOException) {
                // fall through to the retry / next transport
            }
            attempt++
        }
        return null
    }

    private fun plainResolve(queryPayload: ByteArray, current: Settings): ByteArray? {
        val servers = linkedSetOf<String>()
        current.customServer?.takeIf { current.mode == Mode.PLAIN }?.let { servers.add(it) }
        servers.add(current.plainServer)
        servers.add("1.1.1.1")
        servers.add("8.8.8.8")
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
        const val TIMEOUT_SECONDS = 3L
        const val CACHE_ENTRIES = 2000
        const val CACHE_TTL_MILLIS = 60_000L
    }
}
