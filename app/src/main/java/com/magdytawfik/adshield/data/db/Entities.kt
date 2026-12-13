package com.magdytawfik.adshield.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One resolved decision: a blocked or allowed host, with where the request came from. */
@Entity(
    tableName = "block_events",
    indices = [Index("timestamp"), Index("host"), Index("packageName")]
)
data class BlockEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val host: String,
    val packageName: String?,
    val source: String,
    val action: String
)

/** Per-day totals, kept even when the detailed log is off. */
@Entity(tableName = "daily_stats")
data class DailyStatsEntity(
    @PrimaryKey val day: String,
    val blockedCount: Int,
    val allowedCount: Int
)

/** Per-app blocked counts. This is what tells the user which app is leaking ads. */
@Entity(tableName = "app_stats")
data class AppStatsEntity(
    @PrimaryKey val packageName: String,
    val blockedCount: Int
)

@Entity(tableName = "host_stats")
data class HostStatsEntity(
    @PrimaryKey val host: String,
    val blockedCount: Int
)
