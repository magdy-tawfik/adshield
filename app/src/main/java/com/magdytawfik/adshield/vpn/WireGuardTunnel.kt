package com.magdytawfik.adshield.vpn

import android.content.Context
import com.wireguard.android.backend.Backend
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * VPN mode: a WireGuard tunnel to an endpoint the user brings.
 *
 * Nothing is bundled and no endpoint is chosen for the user. The config text is parsed by the
 * WireGuard library itself, so a config that does not parse never reaches the tunnel. Keys are
 * never logged, never shown and never included in [Snapshot.summary]: only the peer endpoint and
 * the number of local addresses are safe to put on screen.
 */
object WireGuardTunnel {

    enum class State { DOWN, CONNECTING, UP, ERROR }

    data class Snapshot(
        val state: State = State.DOWN,
        val message: String? = null,
        /** Endpoint and address count only. Never a key, never the private part. */
        val summary: String? = null
    )

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private var backend: Backend? = null
    private var tunnel: AppTunnel? = null
    private var appContext: Context? = null

    /**
     * Null when the text is a usable WireGuard config, otherwise a short reason.
     *
     * The parser's own message is deliberately not passed through: it quotes the offending line,
     * and the offending line is usually a key. The reason is chosen from the exception type only,
     * so a paste can never come back on screen or into a crash report.
     */
    fun validate(configText: String): String? {
        if (configText.isBlank()) return "الإعداد فاضي"
        return try {
            Config.parse(configText.trim().reader().buffered())
            null
        } catch (error: com.wireguard.config.BadConfigException) {
            when (error.reason) {
                com.wireguard.config.BadConfigException.Reason.MISSING_SECTION ->
                    "الإعداد ناقص: لازم يكون فيه [Interface] و[Peer]"
                com.wireguard.config.BadConfigException.Reason.INVALID_KEY ->
                    "فيه مفتاح مش صالح في الإعداد"
                com.wireguard.config.BadConfigException.Reason.INVALID_VALUE ->
                    "فيه قيمة مش صالحة في الإعداد"
                else -> "صيغة الإعداد مش مفهومة"
            }
        } catch (error: Exception) {
            "صيغة الإعداد مش مفهومة"
        }
    }

    fun summarize(configText: String): String? = try {
        val config = Config.parse(configText.trim().reader().buffered())
        val endpoint = config.peers.firstOrNull()?.endpoint?.orElse(null)?.toString() ?: "?"
        "الطرف الآخر: $endpoint · عناوين محلية: ${config.`interface`.addresses.size}"
    } catch (error: Exception) {
        null
    }

    suspend fun connect(context: Context, configText: String): Boolean = withContext(Dispatchers.IO) {
        _snapshot.value = Snapshot(State.CONNECTING, summary = summarize(configText))
        appContext = context.applicationContext
        try {
            val config = Config.parse(configText.trim().reader().buffered())
            val activeBackend = backend ?: GoBackend(context.applicationContext).also { backend = it }
            val activeTunnel = tunnel ?: AppTunnel().also { tunnel = it }
            activeBackend.setState(activeTunnel, Tunnel.State.UP, config)
            _snapshot.value = Snapshot(State.UP, summary = summarize(configText))
            true
        } catch (error: Exception) {
            _snapshot.value = Snapshot(
                State.ERROR,
                message = error.message ?: "التونيل ما اشتغلش",
                summary = summarize(configText)
            )
            false
        }
    }

    /**
     * Waits, bounded, until the tunnel is really down and the library reports no running tunnels.
     * The VPN slot is single, so the local filter cannot start until this is true; assuming a
     * sleep was enough is what made the switch back unreliable.
     */
    suspend fun awaitDown(timeoutMs: Long = 10_000): Boolean = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val names = runCatching { backend?.runningTunnelNames ?: emptySet<String>() }
                .getOrDefault(emptySet())
            val state = runCatching { tunnel?.let { backend?.getState(it) } }.getOrNull()
            if (names.isEmpty() && (state == null || state == Tunnel.State.DOWN)) return@withContext true
            Thread.sleep(200)
        }
        false
    }

    /** Whether real traffic has crossed yet. "Up" is the library's claim; this is evidence. */
    enum class Traffic { NONE_YET, FLOWING, UNKNOWN }

    fun traffic(): Traffic = try {
        val activeBackend = backend
        val activeTunnel = tunnel
        if (activeBackend == null || activeTunnel == null) {
            Traffic.UNKNOWN
        } else {
            val stats = activeBackend.getStatistics(activeTunnel)
            when {
                stats == null -> Traffic.UNKNOWN
                stats.totalRx() > 0 -> Traffic.FLOWING
                else -> Traffic.NONE_YET
            }
        }
    } catch (error: Exception) {
        Traffic.UNKNOWN
    }

    /** What the tunnel thinks it is doing, for a failure report. Contains no config material. */
    fun diagnostics(): String {
        val names = runCatching { backend?.runningTunnelNames?.joinToString(",") }.getOrNull() ?: "?"
        val state = runCatching { tunnel?.let { backend?.getState(it)?.name } }.getOrNull() ?: "?"
        val stats = runCatching {
            val b = backend
            val t = tunnel
            if (b == null || t == null) null else b.getStatistics(t)
        }.getOrNull()
        val rx = stats?.totalRx() ?: -1L
        val tx = stats?.totalTx() ?: -1L
        return "wgState=${_snapshot.value.state} backend=$state running=$names tx=$tx rx=$rx"
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        try {
            val activeBackend = backend
            val activeTunnel = tunnel
            if (activeBackend != null && activeTunnel != null) {
                activeBackend.setState(activeTunnel, Tunnel.State.DOWN, null)
            }
        } catch (error: Exception) {
            // Already down, or the service was taken away by the system: nothing to undo.
        }
        // The library keeps its own VpnService alive after the tunnel goes down, and Android has a
        // single VPN slot, so the local filter cannot take it back until that service is gone.
        // Stopping it by class is the only handle the library exposes for this.
        runCatching {
            val serviceClass = Class.forName("com.wireguard.android.backend.GoBackend\$VpnService")
            appContext?.stopService(android.content.Intent(appContext, serviceClass))
        }
        _snapshot.value = Snapshot(State.DOWN, summary = _snapshot.value.summary)
    }

    class AppTunnel(private val name: String = "adshield-vpn") : Tunnel {
        @Volatile
        var state: Tunnel.State = Tunnel.State.DOWN
            private set

        override fun getName(): String = name

        override fun onStateChange(newState: Tunnel.State) {
            state = newState
        }
    }
}
