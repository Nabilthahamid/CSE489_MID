package com.cse489.landmarks.work

import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.data.local.VisitStatus
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStore(initial: List<VisitEntity>) : VisitStore {
    val rows = initial.associateBy { it.localId }.toMutableMap()
    var refreshCalls = 0

    override suspend fun queued() = rows.values.filter { it.status == VisitStatus.QUEUED }
    override suspend fun pending() = rows.values.filter { it.status == VisitStatus.PENDING }
    override suspend fun markPending(localId: Long, jobId: Long) {
        rows[localId] = rows.getValue(localId).copy(status = VisitStatus.PENDING, jobId = jobId)
    }
    override suspend fun markDone(localId: Long, distance: Double) {
        rows[localId] = rows.getValue(localId).copy(status = VisitStatus.DONE, distance = distance)
    }
    override suspend fun markFailed(localId: Long, message: String) {
        rows[localId] = rows.getValue(localId).copy(status = VisitStatus.FAILED, errorMessage = message)
    }
    override suspend fun recordTransientError(localId: Long): Int {
        val updated = rows.getValue(localId).let { it.copy(attempts = it.attempts + 1) }
        rows[localId] = updated
        return updated.attempts
    }
}

private class FakeRemote : VisitRemote {
    var submitResult: (VisitEntity) -> ApiResult<Long> = { ApiResult.Success(100L + it.localId) }
    var statusResult: (Long, Int) -> ApiResult<JobState> = { _, _ -> ApiResult.Success(JobState.Done(123.45)) }
    val submitted = mutableListOf<Long>()
    private val polls = HashMap<Long, Int>()

    override suspend fun submit(visit: VisitEntity): ApiResult<Long> {
        submitted += visit.localId
        return submitResult(visit)
    }

    override suspend fun jobStatus(jobId: Long): ApiResult<JobState> {
        val n = (polls[jobId] ?: 0) + 1
        polls[jobId] = n
        return statusResult(jobId, n)
    }

    fun pollCount(jobId: Long) = polls[jobId] ?: 0
}

private fun visit(id: Long, status: VisitStatus = VisitStatus.QUEUED, jobId: Long? = null) = VisitEntity(
    localId = id, landmarkId = 7, landmarkTitle = "Place $id", userLat = 23.7, userLon = 90.4,
    createdAt = id, status = status, jobId = jobId,
)

@OptIn(ExperimentalCoroutinesApi::class)
class VisitSyncEngineTest {
    private fun engine(store: FakeStore, remote: FakeRemote) =
        VisitSyncEngine(store, remote, onVisitCompleted = { store.refreshCalls++ }, pollIntervalMs = 3_000, maxPollRounds = 20)

    @Test fun submitsQueuedVisitAndStoresDistanceWhenJobIsDone() = runTest {
        val store = FakeStore(listOf(visit(1)))
        val remote = FakeRemote()
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.SUCCESS, outcome)
        val row = store.rows.getValue(1)
        assertEquals(VisitStatus.DONE, row.status)
        assertEquals(101L, row.jobId)
        assertEquals(123.45, row.distance!!, 0.0)
        assertEquals("landmarks refreshed once after completion", 1, store.refreshCalls)
    }

    @Test fun pollsUntilPendingJobFinishes() = runTest {
        val store = FakeStore(listOf(visit(1)))
        val remote = FakeRemote().apply {
            statusResult = { _, n -> if (n < 3) ApiResult.Success(JobState.Pending) else ApiResult.Success(JobState.Done(50.0)) }
        }
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.SUCCESS, outcome)
        assertEquals(3, remote.pollCount(101))
        assertEquals(VisitStatus.DONE, store.rows.getValue(1).status)
    }

    @Test fun neverFinishingJobTimesOutAndRequestsRetryWithoutLosingState() = runTest {
        val store = FakeStore(listOf(visit(1)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Success(JobState.Pending) } }
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.RETRY, outcome)
        assertEquals("still pending so the next run keeps polling it", VisitStatus.PENDING, store.rows.getValue(1).status)
        assertEquals(20, remote.pollCount(101))
        assertEquals(0, store.refreshCalls)
    }

    @Test fun offlineSubmitKeepsVisitQueuedAndRetries() = runTest {
        val store = FakeStore(listOf(visit(1), visit(2)))
        val remote = FakeRemote().apply { submitResult = { ApiResult.Failure(ApiError.Network("offline")) } }
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.RETRY, outcome)
        assertEquals(VisitStatus.QUEUED, store.rows.getValue(1).status)
        assertEquals(VisitStatus.QUEUED, store.rows.getValue(2).status)
        assertEquals("stops after first network failure", 1, remote.submitted.size)
    }

    @Test fun serverRejectionMarksFailedWithoutRetrying() = runTest {
        val store = FakeStore(listOf(visit(1)))
        val remote = FakeRemote().apply { submitResult = { ApiResult.Failure(ApiError.NotFound("landmark_not_found")) } }
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.SUCCESS, outcome)
        assertEquals(VisitStatus.FAILED, store.rows.getValue(1).status)
        assertNotNull(store.rows.getValue(1).errorMessage)
    }

    @Test fun invalidKeyOnPollMarksFailedAndStops() = runTest {
        val store = FakeStore(listOf(visit(1, VisitStatus.PENDING, jobId = 55)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Failure(ApiError.InvalidKey) } }
        val outcome = engine(store, remote).run()

        assertEquals(SyncOutcome.SUCCESS, outcome)
        assertEquals(VisitStatus.FAILED, store.rows.getValue(1).status)
        assertTrue(store.rows.getValue(1).errorMessage!!.contains("Invalid or expired API key"))
        assertEquals(1, remote.pollCount(55))
    }

    @Test fun jobNotFoundMarksFailed() = runTest {
        val store = FakeStore(listOf(visit(1, VisitStatus.PENDING, jobId = 9)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Failure(ApiError.NotFound("job_not_found")) } }
        engine(store, remote).run()
        assertEquals(VisitStatus.FAILED, store.rows.getValue(1).status)
    }

    @Test fun serverReportedFailureIsStoredWithMessage() = runTest {
        val store = FakeStore(listOf(visit(1, VisitStatus.PENDING, jobId = 9)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Success(JobState.Failed("landmark not found")) } }
        engine(store, remote).run()
        val row = store.rows.getValue(1)
        assertEquals(VisitStatus.FAILED, row.status)
        assertEquals("landmark not found", row.errorMessage)
    }

    @Test fun networkLossWhilePollingRetriesAndKeepsPending() = runTest {
        val store = FakeStore(listOf(visit(1, VisitStatus.PENDING, jobId = 9)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Failure(ApiError.Network()) } }
        val outcome = engine(store, remote).run()
        assertEquals(SyncOutcome.RETRY, outcome)
        assertEquals(VisitStatus.PENDING, store.rows.getValue(1).status)
    }

    @Test fun repeatedServerErrorsEventuallyFailInsteadOfRetryingForever() = runTest {
        val store = FakeStore(listOf(visit(1, VisitStatus.PENDING, jobId = 9)))
        val remote = FakeRemote().apply { statusResult = { _, _ -> ApiResult.Failure(ApiError.Http(500)) } }
        val outcome = engine(store, remote).run()
        assertEquals(SyncOutcome.SUCCESS, outcome)
        assertEquals(VisitStatus.FAILED, store.rows.getValue(1).status)
    }

    @Test fun processesMixedQueueIndependently() = runTest {
        val store = FakeStore(listOf(visit(1), visit(2, VisitStatus.PENDING, jobId = 77)))
        val remote = FakeRemote()
        engine(store, remote).run()
        assertEquals(VisitStatus.DONE, store.rows.getValue(1).status)
        assertEquals(VisitStatus.DONE, store.rows.getValue(2).status)
        assertEquals(listOf(1L), remote.submitted)
    }

    @Test fun nothingToDoIsASuccess() = runTest {
        val store = FakeStore(emptyList())
        assertEquals(SyncOutcome.SUCCESS, engine(store, FakeRemote()).run())
    }
}
