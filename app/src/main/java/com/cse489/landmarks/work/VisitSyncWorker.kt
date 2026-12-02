package com.cse489.landmarks.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cse489.landmarks.ServiceLocator
import com.cse489.landmarks.domain.VisitScheduler
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

/** Thin WorkManager shell around [VisitSyncEngine]. All logic lives in the engine. */
class VisitSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val engine = ServiceLocator.get(applicationContext).visitSyncEngine
        return when (engine.run()) {
            SyncOutcome.SUCCESS -> Result.success()
            SyncOutcome.RETRY -> Result.retry() // exponential backoff configured in the request
        }
    }

    companion object {
        const val UNIQUE_NAME = "visit-sync"
    }
}

class WorkManagerVisitScheduler(context: Context) : VisitScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun enqueue(replace: Boolean) {
        val request = OneTimeWorkRequestBuilder<VisitSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            VisitSyncWorker.UNIQUE_NAME,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** UI hint only (e.g. "Syncing..."). The Room rows remain the source of truth. */
    fun workInfos(): Flow<List<WorkInfo>> = workManager.getWorkInfosForUniqueWorkFlow(VisitSyncWorker.UNIQUE_NAME)
}
