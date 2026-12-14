package com.magdytawfik.adshield.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.magdytawfik.adshield.MainActivity
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.filter.FilterEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.random.Random

/**
 * The local DNS sinkhole.
 *
 * The tunnel claims two fake DNS addresses and routes nothing else, so every DNS query the device
 * makes arrives here as a UDP or TCP packet on port 53. A blocked name is answered locally with
 * 0.0.0.0 / :: (or NXDOMAIN for other record types); everything else is forwarded to the upstream
 * resolver and written back into the tunnel. No traffic is proxied through a remote server and the
 * tunnel cannot see anything but DNS questions.
 */
@AndroidEntryPoint
class AdShieldVpnService : VpnService() {

    @Inject
    lateinit var engine: FilterEngine

    @Inject
    lateinit var stats: StatsRepository

    @Inject
    lateinit var settings: SettingsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writeLock = Any()
    private val resolverPool = Executors.newFixedThreadPool(RESOLVER_THREADS)
    private val tcpSessions = ConcurrentHashMap<Long, TcpSession>()

    private var tunInterface: ParcelFileDescriptor? = null
    private var output: FileOutputStream? = null
    private var readerThread: Thread? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var running = false

    @Volatile
    private var blockedSinceNotification = 0

    private lateinit var resolver: UpstreamResolver
    private lateinit var uidResolver: UidResolver

    private class TcpSession(val serverIsn: Long) {
        var acknowledged = false
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
        uidResolver = UidResolver(this)
        resolver = UpstreamResolver(
            protectSocket = { socket -> protect(socket) },
            onUpstreamFailure = { message -> VpnStatus.setResolverFailure(message) }
        )
        applyUpstreamSettings()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel(revoked = false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                stopTunnel(revoked = false)
                startTunnel()
                return START_STICKY
            }
            else -> {
                ensureForeground()
                applyUpstreamSettings()
                startTunnel()
                return START_STICKY
            }
        }
    }

    private fun applyUpstreamSettings() {
        val current = settings.current
        current.customDohUrl
            .takeIf { it.isNotBlank() && current.customDohAddresses.isNotBlank() }
            ?.let { url ->
                val host = url.removePrefix("https://").removePrefix("HTTPS://")
                    .substringBefore('/').substringBefore(':')
                DohBootstrap.prime(host, current.customDohAddresses.split(','))
            }
        resolver.settings = UpstreamResolver.Settings(
            allowPlaintextFallback = current.allowPlainDns,
            customDohUrl = current.customDohUrl.takeIf { it.isNotBlank() }
        )
    }

    private fun ensureForeground() {
        val notification: Notification = Notifications.ongoing(this, stats.todayBlocked.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                Notifications.ID_ONGOING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(Notifications.ID_ONGOING, notification)
        }
    }

    private fun startTunnel() {
        if (running) return
        VpnStatus.set(VpnStatus.State.CONNECTING)
        ProtectionControl.notifyStateChanged(this)
        val current = settings.current
        val builder = Builder()
            .setSession("AdShield")
            .setMtu(MTU)
            .setBlocking(true)
            .addAddress(TUN_IPV4_ADDRESS, 24)
            .addAddress(TUN_IPV6_ADDRESS, 64)
            .addDnsServer(DNS_IPV4)
            .addDnsServer(DNS_IPV6)
            .addRoute(DNS_IPV4, 32)
            .addRoute(DNS_IPV6, 128)
            .setConfigureIntent(configureIntent())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val selected = current.splitPackages
        if (current.splitMode == com.magdytawfik.adshield.data.AppSettings.SPLIT_ONLY) {
            // Only the chosen apps go through the tunnel. AdShield itself is not added, so its own
            // resolver traffic can never loop back into the tunnel.
            for (packageName in selected) {
                runCatching { builder.addAllowedApplication(packageName) }
            }
        } else {
            for (packageName in selected) {
                runCatching { builder.addDisallowedApplication(packageName) }
            }
            runCatching { builder.addDisallowedApplication(this.packageName) }
        }

        val descriptor = try {
            builder.establish()
        } catch (error: Exception) {
            null
        }
        if (descriptor == null) {
            VpnStatus.set(VpnStatus.State.ERROR, getString(R.string.vpn_error_permission))
            Notifications.stopped(this, revoked = false)
            return
        }

        tunInterface = descriptor
        output = FileOutputStream(descriptor.fileDescriptor)
        running = true
        blockedSinceNotification = 0
        VpnStatus.set(VpnStatus.State.RUNNING)
        ProtectionControl.notifyStateChanged(this)
        registerNetworkCallback()
        readerThread = Thread({ readLoop(descriptor) }, "adshield-dns").apply {
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    private fun configureIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun readLoop(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET_SIZE)
        var failures = 0
        while (running) {
            val length = try {
                input.read(buffer)
            } catch (error: IOException) {
                if (!running) break
                -1
            }
            if (length <= 0) {
                if (!running) break
                failures++
                if (failures > MAX_READ_FAILURES) {
                    VpnStatus.set(VpnStatus.State.ERROR, getString(R.string.vpn_error_read))
                    break
                }
                continue
            }
            failures = 0
            try {
                handlePacket(buffer, length)
            } catch (error: Exception) {
                // A malformed packet must never take the tunnel down.
            }
        }
    }

    private fun handlePacket(buffer: ByteArray, length: Int) {
        val inbound = DnsPackets.parseInbound(buffer, length) ?: return
        if (inbound.destPort != DNS_PORT) return
        if (inbound.protocol == DnsPackets.PROTO_TCP) {
            handleTcp(inbound)
            return
        }
        val question = DnsPackets.parseDns(inbound.dnsPayload) ?: return
        val host = question.name
        if (host.isEmpty()) return
        val blocked = engine.isBlocked(host)
        val packageName = uidResolver.packageForQuery(
            DnsPackets.PROTO_UDP,
            inbound.sourceAddress,
            inbound.sourcePort,
            inbound.destAddress,
            inbound.destPort
        )
        record(host, packageName, blocked)
        if (blocked) {
            val response = DnsPackets.buildSinkholeResponse(question)
            writePacket(DnsPackets.buildUdpResponse(inbound, response))
            return
        }
        val cacheKey = question.name.hashCode() * 31 + question.type
        val queryPayload = inbound.dnsPayload
        resolverPool.execute {
            val upstream = resolver.resolve(queryPayload, cacheKey)
                ?: DnsPackets.buildServfailResponse(question)
            writePacket(DnsPackets.buildUdpResponse(inbound, upstream))
        }
    }

    /**
     * A deliberately small TCP/53 path: handshake, one length-prefixed query, response, close.
     * DNS over TCP is a fallback for truncated answers, so there is no retransmission handling.
     */
    private fun handleTcp(inbound: DnsPackets.Inbound) {
        val key = sessionKey(inbound)
        if (inbound.isTcpSyn) {
            val serverIsn = Random.nextLong() and 0xFFFFFFFFL
            tcpSessions[key] = TcpSession(serverIsn)
            writePacket(
                DnsPackets.buildTcpSegment(
                    inbound,
                    sequence = serverIsn,
                    acknowledgement = inbound.tcpSeq + 1,
                    flags = DnsPackets.FLAG_SYN or DnsPackets.FLAG_ACK,
                    dnsPayload = ByteArray(0)
                )
            )
            return
        }
        val session = tcpSessions[key]
        if (inbound.isTcpFin) {
            if (session != null) {
                writePacket(
                    DnsPackets.buildTcpSegment(
                        inbound,
                        sequence = inbound.tcpAck,
                        acknowledgement = inbound.tcpSeq + 1,
                        flags = DnsPackets.FLAG_FIN or DnsPackets.FLAG_ACK,
                        dnsPayload = ByteArray(0)
                    )
                )
                tcpSessions.remove(key)
            }
            return
        }
        if (session == null || !inbound.hasTcpPayload || inbound.dnsPayload.size < 2) return
        val declaredLength = DnsPackets.readU16(inbound.dnsPayload, 0)
        if (declaredLength == 0 || inbound.dnsPayload.size < declaredLength + 2) return
        val queryPayload = inbound.dnsPayload.copyOfRange(2, declaredLength + 2)
        val question = DnsPackets.parseDns(queryPayload) ?: return
        val blocked = engine.isBlocked(question.name)
        val packageName = uidResolver.packageForQuery(
            DnsPackets.PROTO_TCP,
            inbound.sourceAddress,
            inbound.sourcePort,
            inbound.destAddress,
            inbound.destPort
        )
        record(question.name, packageName, blocked)
        val cacheKey = question.name.hashCode() * 31 + question.type
        resolverPool.execute {
            val answer = if (blocked) {
                DnsPackets.buildSinkholeResponse(question)
            } else {
                resolver.resolve(queryPayload, cacheKey) ?: DnsPackets.buildServfailResponse(question)
            }
            val framed = ByteArray(answer.size + 2)
            DnsPackets.writeU16(framed, 0, answer.size)
            System.arraycopy(answer, 0, framed, 2, answer.size)
            writePacket(
                DnsPackets.buildTcpSegment(
                    inbound,
                    sequence = session.serverIsn + 1,
                    acknowledgement = inbound.tcpSeq + inbound.dnsPayload.size.toLong(),
                    flags = DnsPackets.FLAG_PSH or DnsPackets.FLAG_ACK,
                    dnsPayload = framed
                )
            )
        }
    }

    private fun sessionKey(inbound: DnsPackets.Inbound): Long {
        var hash = inbound.sourcePort.toLong()
        for (byte in inbound.sourceAddress) hash = hash * 31 + byte
        return hash
    }

    private fun record(host: String, packageName: String?, blocked: Boolean) {
        stats.record(host, packageName, StatsRepository.Source.VPN, blocked)
        VpnStatus.recordQuery(blocked, host)
        if (blocked) {
            blockedSinceNotification++
            if (blockedSinceNotification >= NOTIFICATION_REFRESH_EVERY) {
                blockedSinceNotification = 0
                ensureForeground()
            }
        }
    }

    private fun writePacket(packet: ByteArray) {
        val stream = output ?: return
        synchronized(writeLock) {
            runCatching { stream.write(packet) }
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching { setUnderlyingNetworks(arrayOf(network)) }
            }

            override fun onLost(network: Network) {
                runCatching { setUnderlyingNetworks(null) }
            }
        }
        networkCallback = callback
        runCatching { manager.registerDefaultNetworkCallback(callback) }
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        networkCallback = null
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    override fun onRevoke() {
        // Another VPN took over, or the system withdrew consent. Stop cleanly and tell the user.
        stopTunnel(revoked = true)
        stopSelf()
        super.onRevoke()
    }

    private fun stopTunnel(revoked: Boolean) {
        if (!running && tunInterface == null) {
            VpnStatus.set(VpnStatus.State.STOPPED)
            ProtectionControl.notifyStateChanged(this)
            return
        }
        running = false
        unregisterNetworkCallback()
        runCatching { readerThread?.join(500) }
        readerThread = null
        runCatching { output?.close() }
        output = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        tcpSessions.clear()
        resolver.clearCache()
        VpnStatus.set(VpnStatus.State.STOPPED)
        ProtectionControl.notifyStateChanged(this)
        if (revoked) {
            Notifications.stopped(this, revoked = true)
        }
        serviceScope.launch { settings.setProtectionEnabled(false) }
    }

    override fun onDestroy() {
        running = false
        runCatching { tunInterface?.close() }
        tunInterface = null
        resolverPool.shutdownNow()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.magdytawfik.adshield.action.START"
        const val ACTION_STOP = "com.magdytawfik.adshield.action.STOP"
        const val ACTION_RESTART = "com.magdytawfik.adshield.action.RESTART"

        const val DNS_IPV4 = "10.111.222.2"
        const val DNS_IPV6 = "fd00:111:222::2"
        private const val TUN_IPV4_ADDRESS = "10.111.222.1"
        private const val TUN_IPV6_ADDRESS = "fd00:111:222::1"
        private const val MTU = 1500
        private const val DNS_PORT = 53
        private const val MAX_PACKET_SIZE = 32767
        private const val MAX_READ_FAILURES = 20
        private const val RESOLVER_THREADS = 4
        private const val NOTIFICATION_REFRESH_EVERY = 25
    }
}
