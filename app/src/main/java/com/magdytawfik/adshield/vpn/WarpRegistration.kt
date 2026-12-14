package com.magdytawfik.adshield.vpn

import com.wireguard.crypto.KeyPair
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Registers one anonymous WARP identity per install and turns it into a WireGuard profile.
 *
 * This is the same two pieces wgcf does: a device registration against Cloudflare's client API and
 * a WireGuard config built from the answer. It is done in Kotlin rather than by shipping a profile
 * because a baked profile would be one identity shared by every install, a credential inside the
 * APK, and revocable for everyone at once.
 *
 * What this is not: it is not a supported public API. Cloudflare publishes it for their own client,
 * the version string changes over time (a stale version is rejected, not ignored), and they can
 * rate-limit or block it. So a failure here has to be a clear message, never a retry loop.
 */
object WarpRegistration {

    /** The version the client API answers today; a stale value returns 401. Verified 2026-12-14. */
    const val API_VERSION = "v0a5641"
    const val CLIENT_VERSION = "a-6.38.9-5641"
    const val USER_AGENT = "1.1.1.1/6.38.9-5641 (Android 16.0.0)"
    const val API_URL = "https://api.cloudflareclient.com/$API_VERSION/reg"
    const val ENDPOINT_FALLBACK = "engage.cloudflareclient.com:2408"

    data class WarpProfile(
        val privateKey: String,
        val addressV4: String,
        val addressV6: String?,
        val peerPublicKey: String,
        val endpoint: String,
        val dnsV4: String = "1.1.1.1",
        val dnsV6: String = "2606:4700:4700::1111"
    ) {
        /** The WireGuard config text the tunnel library parses. */
        fun toWireGuardConfig(): String = buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = $privateKey")
            append(if (addressV6 != null) "Address = $addressV4/32, $addressV6/128" else "Address = $addressV4/32")
            appendLine()
            appendLine("DNS = $dnsV4, $dnsV6")
            appendLine("MTU = 1280")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = $peerPublicKey")
            appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
            appendLine("Endpoint = $endpoint")
        }
    }

    sealed interface Outcome {
        data class Registered(val profile: WarpProfile) : Outcome
        data class Failed(val message: String, val httpCode: Int = 0) : Outcome
    }

    private val jsonType = "application/json; charset=UTF-8".toMediaType()

    private fun tos(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    /** One attempt. The caller decides what to show; there is deliberately no retry here. */
    fun register(
        client: OkHttpClient = defaultClient(),
        deviceModel: String = "Android",
        keyPair: KeyPair = KeyPair()
    ): Outcome {
        val publicKey = keyPair.publicKey.toBase64()
        val body = JSONObject()
            .put("key", publicKey)
            .put("install_id", "")
            .put("fcm_token", "")
            .put("tos", tos())
            .put("model", deviceModel)
            .put("serial_number", "")
            .put("locale", "en_US")
            .put("type", "Android")
            .put("warp_enabled", true)
            .toString()

        val request = Request.Builder()
            .url(API_URL)
            .header("User-Agent", USER_AGENT)
            .header("CF-Client-Version", CLIENT_VERSION)
            .post(body.toRequestBody(jsonType))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Outcome.Failed(describe(response.code), response.code)
                }
                val profile = parse(text, keyPair.privateKey.toBase64())
                    ?: return Outcome.Failed("رد غير مفهوم من الخدمة", response.code)
                Outcome.Registered(profile)
            }
        } catch (error: Exception) {
            Outcome.Failed(error.message ?: "فشل الاتصال بالخدمة")
        }
    }

    /**
     * Pulls the profile out of a registration response. Kept separate from the request so it can be
     * tested against a real recorded answer instead of a live call.
     */
    fun parse(json: String, privateKey: String): WarpProfile? = try {
        val config = JSONObject(json).getJSONObject("config")
        val addresses = config.getJSONObject("interface").getJSONObject("addresses")
        val peer = config.getJSONArray("peers").getJSONObject(0)
        val endpoint = peer.optJSONObject("endpoint")
        WarpProfile(
            privateKey = privateKey,
            addressV4 = addresses.getString("v4"),
            addressV6 = addresses.optString("v6").takeIf { it.isNotBlank() },
            peerPublicKey = peer.getString("public_key"),
            endpoint = endpoint?.optString("host").orEmpty().ifBlank { ENDPOINT_FALLBACK }
        )
    } catch (error: Exception) {
        null
    }

    private fun describe(code: Int): String = when (code) {
        401, 403 -> "الخدمة رفضت التسجيل (رمز $code). غالباً نسخة العميل اتغيرت."
        429 -> "الخدمة رافضة الطلبات دلوقتي (429). استنى شوية وجرّب تاني."
        else -> "التسجيل فشل (رمز $code)."
    }

    private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
}
