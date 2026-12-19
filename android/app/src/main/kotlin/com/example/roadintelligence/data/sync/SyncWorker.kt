package com.example.roadintelligence.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.roadintelligence.data.local.RoadDatabase
import com.example.roadintelligence.data.remote.ApiClientFactory

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val WORK_NAME = "RoadEventSyncWork"
        const val KEY_BASE_URL = "api_base_url"

        fun scheduleSync(
            context: Context,
            baseUrl: String,
            wifiOnly: Boolean = false
        ) {
            val networkConstraint = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkConstraint)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                workRequest
            )
        }
    }

    override suspend fun doWork(): Result {
        val db = RoadDatabase(applicationContext)
        val baseUrl = inputData.getString(KEY_BASE_URL) ?: "http://10.0.2.2:8000"

        val syncManager = RoadEventSyncManager(
            database = db,
            apiProvider = { ApiClientFactory.create(baseUrl) }
        )

        return try {
            val result = syncManager.syncPendingEvents()
            if (result.failed > 0 && result.successful == 0) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
