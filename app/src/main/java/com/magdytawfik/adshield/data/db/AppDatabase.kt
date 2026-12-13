package com.magdytawfik.adshield.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BlockEventEntity::class,
        DailyStatsEntity::class,
        AppStatsEntity::class,
        HostStatsEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun statsDao(): StatsDao
}
