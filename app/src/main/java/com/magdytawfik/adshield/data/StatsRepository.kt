package com.magdytawfik.adshield.data

import com.magdytawfik.adshield.data.db.AppDatabase
import com.magdytawfik.adshield.data.db.BlockEventEntity
import com.magdytawfik.adshield.data.db.DailyStatsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records blocking decisions without ever touching disk on the hot path.
 *
 * The VPN loop calls [record] for every query; events land in a bounded channel and a single
 * writer coroutine flushes them in batches (100 events or every 5 seconds). Losing an event when
 * the channel is full is preferable to stalling DNS resolution.
 */
class StatsRepository(
    private val database: AppDatabase,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope
) {

    enum class Source { VPN, BROWSER }

    private data class PendingEvent(
        val timestamp: Long,
        val host: String,
        val packageName: String?,
        val source: Source,
        val blocked: Boolean
    )

    private val channel = Channel<PendingEvent>(capacity = 2000, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private val todayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val _todayBlocked = MutableStateFlow(0)
    val todayBlocked: StateFlow<Int> = _todayBlocked.asStateFlow()

    private val _liveBlocked = MutableStateFlow(0L)
    val liveBlocked: StateFlow<Long> = _liveBlocked.asStateFlow()

    init {
        scope.launch {
            _todayBlocked.value = database.statsDao().blockedOnDay(today())
        }
        scope.launch { writerLoop() }
        scope.launch { retentionLoop() }
    }

    /** Called from the VPN thread; must stay allocation-light and never suspend. */
    fun record(host: String, packageName: String?, source: Source, blocked: Boolean) {
        if (!blocked) {
            if (!settings.current.detailedLog) return
        }
        channel.trySend(PendingEvent(System.currentTimeMillis(), host, packageName, source, blocked))
        if (blocked) {
            _liveBlocked.value += 1
            _todayBlocked.value += 1
        }
    }

    private suspend fun writerLoop() {
        val batch = ArrayList<PendingEvent>(128)
        while (scope.isActive) {
            val first = runCatching { channel.receive() }.getOrNull() ?: continue
            batch.add(first)
            val deadline = System.currentTimeMillis() + FLUSH_INTERVAL_MILLIS
            while (batch.size < FLUSH_SIZE) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                val next = kotlinx.coroutines.withTimeoutOrNull(remaining) { channel.receive() }
                if (next == null) break
                batch.add(next)
            }
            flush(batch)
            batch.clear()
        }
    }

    private suspend fun flush(batch: List<PendingEvent>) {
        if (batch.isEmpty()) return
        val dao = database.statsDao()
        val day = today()
        var blockedToday = 0
        var allowedToday = 0
        val events = ArrayList<BlockEventEntity>(batch.size)
        val appCounts = HashMap<String, Int>()
        val hostCounts = HashMap<String, Int>()
        for (event in batch) {
            if (event.blocked) blockedToday++ else allowedToday++
            if (settings.current.detailedLog) {
                events.add(
                    BlockEventEntity(
                        timestamp = event.timestamp,
                        host = event.host,
                        packageName = event.packageName,
                        source = event.source.name,
                        action = if (event.blocked) ACTION_BLOCKED else ACTION_ALLOWED
                    )
                )
            }
            if (event.blocked) {
                event.packageName?.let { appCounts[it] = (appCounts[it] ?: 0) + 1 }
                hostCounts[event.host] = (hostCounts[event.host] ?: 0) + 1
            }
        }
        runCatching {
            dao.bumpDay(day, blockedToday, allowedToday)
            for ((pkg, count) in appCounts) dao.bumpApp(pkg, count)
            for ((host, count) in hostCounts) dao.bumpHost(host, count)
            if (events.isNotEmpty()) dao.insertEvents(events)
        }
    }

    private suspend fun retentionLoop() {
        while (scope.isActive) {
            delay(RETENTION_CHECK_MILLIS)
            val days = settings.current.retentionDays
            val cutoff = System.currentTimeMillis() - days.toLong() * 86_400_000L
            runCatching { database.statsDao().deleteEventsBefore(cutoff) }
        }
    }

    suspend fun refreshToday() {
        _todayBlocked.value = database.statsDao().blockedOnDay(today())
    }

    suspend fun blockedToday(): Int = database.statsDao().blockedOnDay(today())

    suspend fun blockedThisWeek(): Int = database.statsDao().blockedSince(daysAgo(7))

    suspend fun blockedTotal(): Int = database.statsDao().blockedTotal()

    suspend fun dailySeries(days: Int): List<DailyStatsEntity> =
        database.statsDao().dailySeries(daysAgo(days))

    fun topApps(limit: Int = 10) = database.statsDao().topApps(limit)

    fun topHosts(limit: Int = 10) = database.statsDao().topHosts(limit)

    fun recentEvents(limit: Int = 200) = database.statsDao().recentEvents(limit)

    fun recentBlocked(limit: Int = 200) = database.statsDao().recentEventsByAction(ACTION_BLOCKED, limit)

    fun searchEvents(query: String, limit: Int = 200) = database.statsDao().searchEvents(query, limit)

    suspend fun clearAll() {
        val dao = database.statsDao()
        dao.clearEvents()
        dao.clearDaily()
        dao.clearApps()
        dao.clearHosts()
        _todayBlocked.value = 0
        _liveBlocked.value = 0
    }

    private fun today(): String = todayFormatter.format(Date())

    private fun daysAgo(days: Int): String =
        todayFormatter.format(Date(System.currentTimeMillis() - days.toLong() * 86_400_000L))

    companion object {
        const val ACTION_BLOCKED = "BLOCKED"
        const val ACTION_ALLOWED = "ALLOWED"
        private const val FLUSH_SIZE = 100
        private const val FLUSH_INTERVAL_MILLIS = 5_000L
        private const val RETENTION_CHECK_MILLIS = 3_600_000L
    }
}
