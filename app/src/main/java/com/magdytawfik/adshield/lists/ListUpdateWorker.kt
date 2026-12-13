package com.magdytawfik.adshield.lists

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Refreshes the blocklists on the schedule the user picked.
 *
 * A failed download is not an error state: the previous list stays in place and the worker asks
 * WorkManager to retry later with backoff.
 */
class ListUpdateWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerEntryPoint {
        fun listRepository(): ListRepository
    }

    override suspend fun doWork(): Result {
        val repository = EntryPointAccessors.fromApplication(
            applicationContext,
            WorkerEntryPoint::class.java
        ).listRepository()
        val outcome = runCatching { repository.refreshAll() }.getOrNull() ?: return Result.retry()
        return if (outcome.updated.isNotEmpty() || outcome.unchanged.isNotEmpty()) {
            Result.success()
        } else {
            Result.retry()
        }
    }
}
