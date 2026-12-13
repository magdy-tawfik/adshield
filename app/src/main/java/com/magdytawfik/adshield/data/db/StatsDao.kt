package com.magdytawfik.adshield.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StatsDao {

    @Insert
    suspend fun insertEvents(events: List<BlockEventEntity>)

    @Query(
        "INSERT INTO daily_stats(day, blockedCount, allowedCount) VALUES(:day, :blocked, :allowed) " +
            "ON CONFLICT(day) DO UPDATE SET blockedCount = blockedCount + :blocked, " +
            "allowedCount = allowedCount + :allowed"
    )
    suspend fun bumpDay(day: String, blocked: Int, allowed: Int)

    @Query(
        "INSERT INTO app_stats(packageName, blockedCount) VALUES(:packageName, :blocked) " +
            "ON CONFLICT(packageName) DO UPDATE SET blockedCount = blockedCount + :blocked"
    )
    suspend fun bumpApp(packageName: String, blocked: Int)

    @Query(
        "INSERT INTO host_stats(host, blockedCount) VALUES(:host, :blocked) " +
            "ON CONFLICT(host) DO UPDATE SET blockedCount = blockedCount + :blocked"
    )
    suspend fun bumpHost(host: String, blocked: Int)

    @Query("SELECT COALESCE(SUM(blockedCount), 0) FROM daily_stats WHERE day = :day")
    suspend fun blockedOnDay(day: String): Int

    @Query("SELECT COALESCE(SUM(blockedCount), 0) FROM daily_stats WHERE day >= :sinceDay")
    suspend fun blockedSince(sinceDay: String): Int

    @Query("SELECT COALESCE(SUM(blockedCount), 0) FROM daily_stats")
    suspend fun blockedTotal(): Int

    @Query("SELECT day, blockedCount, allowedCount FROM daily_stats WHERE day >= :sinceDay ORDER BY day ASC")
    suspend fun dailySeries(sinceDay: String): List<DailyStatsEntity>

    @Query("SELECT * FROM app_stats WHERE blockedCount > 0 ORDER BY blockedCount DESC LIMIT :limit")
    fun topApps(limit: Int): Flow<List<AppStatsEntity>>

    @Query("SELECT * FROM host_stats WHERE blockedCount > 0 ORDER BY blockedCount DESC LIMIT :limit")
    fun topHosts(limit: Int): Flow<List<HostStatsEntity>>

    @Query("SELECT * FROM block_events ORDER BY timestamp DESC LIMIT :limit")
    fun recentEvents(limit: Int): Flow<List<BlockEventEntity>>

    @Query("SELECT * FROM block_events WHERE action = :action ORDER BY timestamp DESC LIMIT :limit")
    fun recentEventsByAction(action: String, limit: Int): Flow<List<BlockEventEntity>>

    @Query(
        "SELECT * FROM block_events WHERE host LIKE '%' || :query || '%' OR " +
            "(packageName IS NOT NULL AND packageName LIKE '%' || :query || '%') " +
            "ORDER BY timestamp DESC LIMIT :limit"
    )
    fun searchEvents(query: String, limit: Int): Flow<List<BlockEventEntity>>

    @Query("DELETE FROM block_events WHERE timestamp < :cutoff")
    suspend fun deleteEventsBefore(cutoff: Long)

    @Query("DELETE FROM block_events")
    suspend fun clearEvents()

    @Query("DELETE FROM daily_stats")
    suspend fun clearDaily()

    @Query("DELETE FROM app_stats")
    suspend fun clearApps()

    @Query("DELETE FROM host_stats")
    suspend fun clearHosts()

    @Query("SELECT COUNT(*) FROM block_events")
    suspend fun eventCount(): Int
}
