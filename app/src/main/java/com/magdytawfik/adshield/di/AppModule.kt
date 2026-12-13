package com.magdytawfik.adshield.di

import android.content.Context
import androidx.room.Room
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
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
import okhttp3.OkHttpClient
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

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "adshield.db")
            .fallbackToDestructiveMigration()
            .build()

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
