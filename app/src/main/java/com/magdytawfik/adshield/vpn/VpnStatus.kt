package com.magdytawfik.adshield.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one place the UI learns what the tunnel is doing.
 *
 * A [android.net.VpnService] cannot be bound like a normal service without extra plumbing, and the
 * UI only needs a status plus a couple of counters, so the service publishes them here and every
 * screen reads the same flow.
 */
object VpnStatus {

    enum class State { STOPPED, CONNECTING, RUNNING, ERROR }

    data class Snapshot(
        val state: State = State.STOPPED,
        val message: String? = null,
        val since: Long = 0L,
        val queriesTotal: Long = 0L,
        val queriesBlocked: Long = 0L,
        val lastBlockedHost: String? = null,
        /** Set when the encrypted resolver could not be reached; names the endpoint. */
        val resolverFailure: String? = null
    )

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    fun set(state: State, message: String? = null) {
        val current = _snapshot.value
        _snapshot.value = current.copy(
            state = state,
            message = message,
            since = if (state == State.RUNNING && current.state != State.RUNNING) System.currentTimeMillis() else current.since
        )
    }

    fun recordQuery(blocked: Boolean, host: String?) {
        val current = _snapshot.value
        _snapshot.value = current.copy(
            queriesTotal = current.queriesTotal + 1,
            queriesBlocked = if (blocked) current.queriesBlocked + 1 else current.queriesBlocked,
            lastBlockedHost = if (blocked) host ?: current.lastBlockedHost else current.lastBlockedHost
        )
    }

    fun setResolverFailure(message: String?) {
        val current = _snapshot.value
        if (current.resolverFailure == message) return
        _snapshot.value = current.copy(resolverFailure = message)
    }

    fun resetCounters() {
        _snapshot.value = _snapshot.value.copy(queriesTotal = 0, queriesBlocked = 0, lastBlockedHost = null)
    }
}
