package com.cse489.landmarks.work

import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.data.remote.isTransient
import com.cse489.landmarks.data.remote.userMessage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Remote operations the engine needs. Implemented over Retrofit in production, faked in tests. */
interface VisitRemote {
    suspend fun submit(visit: VisitEntity): ApiResult<Long>
    suspend fun jobStatus(jobId: Long): ApiResult<JobState>
}

sealed interface JobState {
    data object Pending : JobState
    data class Done(val distance: Double) : JobState
    data class Failed(val message: String) : JobState
}

/** Persistence the engine needs. Room rows are the truth; the engine only mutates them through this. */
interface VisitStore {
    suspend fun queued(): List<VisitEntity>
    suspend fun pending(): List<VisitEntity>
    suspend fun markPending(localId: Long, jobId: Long)
    suspend fun markDone(localId: Long, distance: Double)
    suspend fun markFailed(localId: Long, message: String)

    /** Records a transient server error and returns the new total for that visit. */
    suspend fun recordTransientError(localId: Long): Int
}

enum class SyncOutcome { SUCCESS, RETRY }

/**
 * The one background mechanism: (a) POST every QUEUED visit and store its job_id as PENDING,
 * then (b) poll every PENDING job until it resolves. Pure Kotlin + coroutines so it is unit-testable.
 */
class VisitSyncEngine(
    private val store: VisitStore,
    private val remote: VisitRemote,
    private val onVisitCompleted: suspend () -> Unit,
    private val pollIntervalMs: Long = 3_000,
    private val maxPollRounds: Int = 20, // 20 * 3 s = ~60 s, then ask WorkManager to retry
    private val maxTransientErrors: Int = 5,
) {
    suspend fun run(): SyncOutcome {
        var needsRetry = false

        // (a) submit queued visits ------------------------------------------------------------
        for (visit in store.queued()) {
            val result = remote.submit(visit)
            // NonCancellable: if WorkManager replaces this run, never lose a job_id the server already issued.
            withContext(NonCancellable) {
                when (result) {
                    is ApiResult.Success -> store.markPending(visit.localId, result.value)
                    is ApiResult.Failure -> when (val e = result.error) {
                        is ApiError.Network -> needsRetry = true
                        else -> if (e.isTransient) {
                            if (store.recordTransientError(visit.localId) >= maxTransientErrors) {
                                store.markFailed(visit.localId, e.userMessage())
                            } else {
                                needsRetry = true
                            }
                        } else {
                            store.markFailed(visit.localId, e.userMessage())
                        }
                    }
                }
            }
            if (needsRetry && result is ApiResult.Failure && result.error is ApiError.Network) break // offline: stop early
        }

        // (b) poll pending jobs ---------------------------------------------------------------
        var anyCompleted = false
        var round = 0
        while (true) {
            val pending = store.pending()
            if (pending.isEmpty()) break

            var stillPending = false
            var networkDown = false
            for (visit in pending) {
                val jobId = visit.jobId
                if (jobId == null) {
                    store.markFailed(visit.localId, "Missing job id")
                    continue
                }
                when (val result = remote.jobStatus(jobId)) {
                    is ApiResult.Success -> when (val state = result.value) {
                        JobState.Pending -> stillPending = true
                        is JobState.Done -> {
                            store.markDone(visit.localId, state.distance)
                            anyCompleted = true
                        }
                        is JobState.Failed -> {
                            store.markFailed(visit.localId, state.message)
                            anyCompleted = true
                        }
                    }
                    is ApiResult.Failure -> {
                        val e = result.error
                        when {
                            e is ApiError.Network -> networkDown = true
                            e.isTransient -> {
                                if (store.recordTransientError(visit.localId) >= maxTransientErrors) {
                                    store.markFailed(visit.localId, e.userMessage())
                                } else {
                                    stillPending = true
                                }
                            }
                            // 404 job_not_found, 403 bad key, other 4xx: permanent -> FAILED, no endless retries
                            else -> store.markFailed(visit.localId, e.userMessage())
                        }
                    }
                }
            }
            if (networkDown) {
                needsRetry = true
                break
            }
            if (!stillPending) break
            if (++round >= maxPollRounds) {
                needsRetry = true
                break
            }
            delay(pollIntervalMs)
        }

        // Scores on the server change after visits resolve, so refresh the cache.
        if (anyCompleted) runCatching { onVisitCompleted() }

        return if (needsRetry) SyncOutcome.RETRY else SyncOutcome.SUCCESS
    }
}
