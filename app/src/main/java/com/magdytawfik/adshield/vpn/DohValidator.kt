package com.magdytawfik.adshield.vpn

import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Checks a DoH endpoint before the app agrees to use it.
 *
 * The rule is the same as everywhere else in the app: it has to answer a real DNS query over
 * HTTPS. A URL that resolves but returns an HTML page, an error, or nothing at all is rejected,
 * because saving it would silently break name resolution for every app on the phone.
 */
object DohValidator {

    sealed class Result {
        data class Ok(
            val endpoint: String,
            val millis: Long,
            val host: String,
            val addresses: List<String>
        ) : Result()
        data class Failed(val endpoint: String, val reason: String) : Result()
    }

    private const val PROBE_HOST = "example.com"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** True when the URL is an https URL with a host; the cheapest sanity check before a probe. */
    fun looksValid(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val hostPart = trimmed.removePrefix("https://").removePrefix("HTTPS://")
        val host = hostPart.substringBefore('/').substringBefore(':')
        return host.contains('.') && !host.contains(' ')
    }

    fun check(url: String): Result {
        val endpoint = url.trim()
        if (!looksValid(endpoint)) {
            return Result.Failed(endpoint, "العنوان لازم يبدأ بـ https:// ويكون فيه اسم سيرفر")
        }
        val query = DnsPackets.buildQuery(PROBE_HOST, DnsPackets.TYPE_A)
        val startedAt = System.currentTimeMillis()
        return try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody("application/dns-message".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.bytes()
                when {
                    !response.isSuccessful ->
                        Result.Failed(endpoint, "السيرفر رد بـ HTTP ${response.code}")
                    body == null || body.size < 12 ->
                        Result.Failed(endpoint, "الرد مش رد DNS صالح")
                    !DnsPackets.looksLikeAnswer(body, query) ->
                        Result.Failed(endpoint, "الرد مش رد DNS مطابق للسؤال")
                    else -> {
                        val host = endpoint.removePrefix("https://").removePrefix("HTTPS://")
                            .substringBefore('/').substringBefore(':')
                        val addresses = bootstrapAddresses(host).map { it.hostAddress ?: "" }
                            .filter { it.isNotBlank() }
                        DohBootstrap.remember(host, bootstrapAddresses(host))
                        Result.Ok(endpoint, System.currentTimeMillis() - startedAt, host, addresses)
                    }
                }
            }
        } catch (io: IOException) {
            Result.Failed(endpoint, "مش قادر أوصل للسيرفر: ${io.message ?: io.javaClass.simpleName}")
        } catch (error: Exception) {
            Result.Failed(endpoint, error.message ?: error.javaClass.simpleName)
        }
    }

    /** DoH needs the endpoint's own name resolved; the app resolves it through the system once. */
    fun bootstrapAddresses(host: String): List<InetAddress> = runCatching {
        Dns.SYSTEM.lookup(host)
    }.getOrDefault(emptyList())
}
