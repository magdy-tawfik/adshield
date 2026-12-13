package com.magdytawfik.adshield.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import java.net.InetSocketAddress

/**
 * Maps a DNS query back to the app that made it.
 *
 * The tun device does not report a UID, so on Android 10+ we ask the connection manager for the
 * owner of the (protocol, source, destination) tuple. Older releases have no equivalent API that
 * is readable by an app, so those queries are attributed to `null` and the UI says so instead of
 * inventing an app name.
 */
class UidResolver(private val context: Context) {

    private val cache = object : LinkedHashMap<Long, CacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CacheEntry>?): Boolean = size > 256
    }

    private data class CacheEntry(val uid: Int, val expiresAt: Long)

    private val packageCache = HashMap<Int, String?>()

    fun packageForQuery(
        protocol: Int,
        sourceAddress: ByteArray,
        sourcePort: Int,
        destAddress: ByteArray,
        destPort: Int
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val uid = uidFor(protocol, sourceAddress, sourcePort, destAddress, destPort) ?: return null
        return packageCache.getOrPut(uid) {
            val packages = context.packageManager.getPackagesForUid(uid)
            packages?.firstOrNull()
        }
    }

    private fun uidFor(
        protocol: Int,
        sourceAddress: ByteArray,
        sourcePort: Int,
        destAddress: ByteArray,
        destPort: Int
    ): Int? {
        val key = (sourcePort.toLong() shl 32) or (destPort.toLong() shl 16) or protocol.toLong()
        val now = System.currentTimeMillis()
        val cached = cache[key]
        if (cached != null && cached.expiresAt > now) return cached.uid
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val uid = try {
            manager.getConnectionOwnerUid(
                protocol,
                InetSocketAddress(addressOf(sourceAddress), sourcePort),
                InetSocketAddress(addressOf(destAddress), destPort)
            )
        } catch (error: Exception) {
            -1
        }
        if (uid < 0) return null
        cache[key] = CacheEntry(uid, now + CACHE_TTL_MILLIS)
        return uid
    }

    private fun addressOf(bytes: ByteArray): java.net.InetAddress = java.net.InetAddress.getByAddress(bytes)

    fun labelFor(packageName: String?): String? {
        if (packageName == null) return null
        return try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (error: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    private companion object {
        const val CACHE_TTL_MILLIS = 20_000L
    }
}
