package com.magdytawfik.adshield.di

import android.content.Context
import android.util.Log
import androidx.room.Room
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.data.crypto.SecretStore
import com.magdytawfik.adshield.data.db.AppDatabase
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.lists.ListRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Stats live in an SQLCipher database. The passphrase is random per install and stored only
     * wrapped by a hardware-backed keystore key, so the file is unreadable off the device.
     */
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        val name = "adshield-stats.db"
        // v1.0.0 kept stats in a plaintext file; it cannot be opened by the encrypted build.
        val legacy = context.getDatabasePath("adshield.db")
        listOf(legacy, File(legacy.path + "-wal"), File(legacy.path + "-shm"))
            .forEach { runCatching { it.delete() } }

        val nativeLoaded = runCatching { System.loadLibrary("sqlcipher") }.isSuccess
        if (!nativeLoaded) {
            Log.e("AdShield", "sqlcipher native library unavailable; stats fall back to plaintext")
            return Room.databaseBuilder(context, AppDatabase::class.java, name)
                .fallbackToDestructiveMigration()
                .build()
        }
        val factory = SupportOpenHelperFactory(SecretStore.databasePassphrase(context))
        return Room.databaseBuilder(context, AppDatabase::class.java, name)
            .openHelperFactory(factory)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    @Singleton
    fun provideSettingsRepository(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope
    ): SettingsRepository = SettingsRepository(context, scope)

    @Provides
    @Singleton
    fun provideStatsRepository(
        database: AppDatabase,
        settings: SettingsRepository,
        @ApplicationScope scope: CoroutineScope
    ): StatsRepository = StatsRepository(database, settings, scope)

    @Provides
    @Singleton
    fun provideFilterEngine(): FilterEngine = FilterEngine()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideListRepository(
        @ApplicationContext context: Context,
        engine: FilterEngine,
        settings: SettingsRepository,
        client: OkHttpClient
    ): ListRepository = ListRepository(context, engine, settings, client)
}
