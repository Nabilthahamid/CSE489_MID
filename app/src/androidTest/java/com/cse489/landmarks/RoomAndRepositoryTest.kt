package com.cse489.landmarks

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cse489.landmarks.data.local.AppDatabase
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.data.local.VisitStatus
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.data.remote.CreateLandmarkResponse
import com.cse489.landmarks.data.remote.JobStatusResponse
import com.cse489.landmarks.data.remote.LandmarkDto
import com.cse489.landmarks.data.remote.LandmarksApi
import com.cse489.landmarks.data.remote.StatusResponse
import com.cse489.landmarks.data.remote.VisitJobResponse
import com.cse489.landmarks.data.remote.VisitRequest
import com.cse489.landmarks.data.repository.LandmarkRepository
import com.cse489.landmarks.data.repository.VisitRepository
import com.cse489.landmarks.domain.VisitScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File

private class FakeApi : LandmarksApi {
    var landmarks: Response<List<LandmarkDto>> = Response.success(emptyList())
    var deleteResponse: Response<StatusResponse> = Response.success(StatusResponse("deleted"))
    var restoreResponse: Response<StatusResponse> = Response.success(StatusResponse("restored"))
    var createResponse: Response<CreateLandmarkResponse> = Response.success(CreateLandmarkResponse("11"))
    var getLandmarksThrows: Throwable? = null
    var createCalls = 0

    override suspend fun getLandmarks(): Response<List<LandmarkDto>> {
        getLandmarksThrows?.let { throw it }
        return landmarks
    }
    override suspend fun createLandmark(
        title: RequestBody, lat: RequestBody, lon: RequestBody, image: MultipartBody.Part,
    ): Response<CreateLandmarkResponse> {
        createCalls++
        return createResponse
    }
    override suspend fun deleteLandmark(id: Long) = deleteResponse
    override suspend fun restoreLandmark(id: Long) = restoreResponse
    override suspend fun visitLandmark(body: VisitRequest): Response<VisitJobResponse> = Response.success(VisitJobResponse(1, "pending"))
    override suspend fun getJobStatus(jobId: Long): Response<JobStatusResponse> = Response.success(JobStatusResponse(jobId, "pending"))
}

private class RecordingScheduler : VisitScheduler {
    val calls = mutableListOf<Boolean>()
    override fun enqueue(replace: Boolean) {
        calls += replace
    }
}

private fun dto(id: Long, title: String = "L$id", score: Double = id.toDouble()) =
    LandmarkDto(id = id, title = title, lat = 23.0, lon = 90.0, image = "uploads/$id.jpg", score = score)

private fun <T> errorBody(code: Int, json: String): Response<T> = Response.error(code, json.toResponseBody())

@RunWith(AndroidJUnit4::class)
class RoomAndRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var api: FakeApi
    private lateinit var repo: LandmarkRepository
    private lateinit var scheduler: RecordingScheduler
    private lateinit var visits: VisitRepository

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        api = FakeApi()
        repo = LandmarkRepository(api, db.landmarkDao(), clock = { 1_000L })
        scheduler = RecordingScheduler()
        visits = VisitRepository(db.visitDao(), scheduler, clock = { 5_000L })
    }

    @After fun tearDown() = db.close()

    private fun landmark(id: Long, deleted: Boolean = false) =
        LandmarkEntity(id, "L$id", 1.0, 2.0, null, 0, null, id.toDouble(), deletedLocally = deleted)

    // ---- Landmark DAO / refresh -------------------------------------------------------------

    @Test fun refreshStoresServerLandmarks() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1), dto(2)))
        assertTrue(repo.refresh() is ApiResult.Success)
        assertEquals(listOf(1L, 2L), repo.landmarks.first().map { it.id }.sorted())
    }

    @Test fun refreshReplacesCacheAndDropsVanishedRows() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1), dto(2)))
        repo.refresh()
        api.landmarks = Response.success(listOf(dto(2, "Renamed"), dto(3)))
        repo.refresh()
        val rows = repo.landmarks.first().associateBy { it.id }
        assertEquals(setOf(2L, 3L), rows.keys)
        assertEquals("Renamed", rows.getValue(2).title)
    }

    @Test fun refreshSkipsInactiveAndBrokenRows() = runBlocking {
        api.landmarks = Response.success(
            listOf(dto(1), LandmarkDto(id = 2, lat = 1.0, lon = 1.0, isActive = 0), LandmarkDto(id = null, lat = 1.0, lon = 1.0), dto(1)),
        )
        repo.refresh()
        assertEquals(listOf(1L), repo.landmarks.first().map { it.id })
    }

    @Test fun refreshKeepsLocallyDeletedRows() = runBlocking {
        db.landmarkDao().upsertAll(listOf(landmark(9, deleted = true)))
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        assertEquals(listOf(1L), repo.landmarks.first().map { it.id })
        assertEquals(listOf(9L), repo.deletedLandmarks.first().map { it.id })
    }

    @Test fun failedRefreshLeavesCacheUntouched() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        api.getLandmarksThrows = java.io.IOException("offline")
        val result = repo.refresh()
        assertTrue((result as ApiResult.Failure).error is ApiError.Network)
        assertEquals(listOf(1L), repo.landmarks.first().map { it.id })
    }

    @Test fun refreshMapsHttp403ToInvalidKey() = runBlocking {
        api.landmarks = errorBody(403, """{"error":"invalid_or_expired_key"}""")
        val result = repo.refresh() as ApiResult.Failure
        assertEquals(ApiError.InvalidKey, result.error)
    }

    @Test fun refreshMapsServerErrorToHttpError() = runBlocking {
        api.landmarks = errorBody(500, "oops")
        val result = repo.refresh() as ApiResult.Failure
        assertTrue(result.error is ApiError.Http && (result.error as ApiError.Http).code == 500)
    }

    @Test fun refreshMapsMalformedBody() = runBlocking {
        api.getLandmarksThrows = kotlinx.serialization.SerializationException("bad json")
        val result = repo.refresh() as ApiResult.Failure
        assertTrue(result.error is ApiError.Malformed)
    }

    // ---- Delete / restore -------------------------------------------------------------------

    @Test fun deleteHidesLandmarkAndKeepsItForRestore() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1), dto(2)))
        repo.refresh()
        assertTrue(repo.delete(1) is ApiResult.Success)
        assertEquals(listOf(2L), repo.landmarks.first().map { it.id })
        assertEquals(listOf(1L), repo.deletedLandmarks.first().map { it.id })
        assertEquals(1_000L, repo.get(1)!!.deletedAt)
    }

    @Test fun failedDeleteKeepsLandmarkVisible() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        api.deleteResponse = errorBody(500, "x")
        assertTrue(repo.delete(1) is ApiResult.Failure)
        assertEquals(listOf(1L), repo.landmarks.first().map { it.id })
    }

    @Test fun deleteOfAlreadyMissingLandmarkStillHidesIt() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        api.deleteResponse = errorBody(404, """{"error":"landmark_not_found"}""")
        repo.delete(1)
        assertTrue(repo.landmarks.first().isEmpty())
    }

    @Test fun restoreBringsLandmarkBack() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        repo.delete(1)
        api.landmarks = Response.success(listOf(dto(1)))
        assertTrue(repo.restore(1) is ApiResult.Success)
        assertEquals(listOf(1L), repo.landmarks.first().map { it.id })
        assertTrue(repo.deletedLandmarks.first().isEmpty())
    }

    @Test fun failedRestoreKeepsItInRecentlyDeleted() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        repo.delete(1)
        api.restoreResponse = errorBody(403, """{"error":"invalid_or_expired_key"}""")
        val r = repo.restore(1) as ApiResult.Failure
        assertEquals(ApiError.InvalidKey, r.error)
        assertEquals(listOf(1L), repo.deletedLandmarks.first().map { it.id })
    }

    // ---- Create -----------------------------------------------------------------------------

    private fun tempImage(): File = File.createTempFile("img", ".jpg").apply { writeBytes(ByteArray(10)) }

    @Test fun createReturnsStringIdAndRefreshesCache() = runBlocking {
        api.landmarks = Response.success(listOf(dto(11)))
        val result = repo.create("New", 23.1, 90.2, tempImage())
        assertEquals("11", (result as ApiResult.Success).value)
        assertEquals(listOf(11L), repo.landmarks.first().map { it.id })
    }

    @Test fun createWithoutIdIsReportedAsFailure() = runBlocking {
        api.createResponse = Response.success(CreateLandmarkResponse(id = null, error = "no file"))
        assertTrue(repo.create("New", 1.0, 1.0, tempImage()) is ApiResult.Failure)
    }

    @Test fun createServerErrorIsReported() = runBlocking {
        api.createResponse = errorBody(400, """{"error":"missing_fields"}""")
        val r = repo.create("New", 1.0, 1.0, tempImage()) as ApiResult.Failure
        assertTrue(r.error is ApiError.Http)
    }

    // ---- Visits / queue ---------------------------------------------------------------------

    private suspend fun queueOne(id: Long = 1): Long {
        val l = LandmarkEntity(id, "Place $id", 23.0, 90.0, null, 0, null, 1.0)
        return visits.queueVisit(l, 23.7, 90.4)
    }

    @Test fun queueVisitStoresQueuedRowWithDenormalizedTitleAndSchedulesWork() = runBlocking {
        val id = queueOne()
        val row = db.visitDao().queued().single()
        assertEquals(id, row.localId)
        assertEquals(VisitStatus.QUEUED, row.status)
        assertEquals("Place 1", row.landmarkTitle)
        assertEquals(5_000L, row.createdAt)
        assertEquals(listOf(true), scheduler.calls)
    }

    @Test fun recentVisitsAreNewestFirst() = runBlocking {
        val dao = db.visitDao()
        dao.insert(VisitEntity(landmarkId = 1, landmarkTitle = "old", userLat = 0.0, userLon = 0.0, createdAt = 1))
        dao.insert(VisitEntity(landmarkId = 1, landmarkTitle = "new", userLat = 0.0, userLon = 0.0, createdAt = 2))
        assertEquals(listOf("new", "old"), visits.recentVisits.first().map { it.landmarkTitle })
    }

    @Test fun visitSurvivesLandmarkDisappearing() = runBlocking {
        api.landmarks = Response.success(listOf(dto(1)))
        repo.refresh()
        queueOne(1)
        api.landmarks = Response.success(emptyList())
        repo.refresh()
        assertEquals("Place 1", visits.recentVisits.first().single().landmarkTitle)
    }

    @Test fun statusTransitionsPersist() = runBlocking {
        val dao = db.visitDao()
        val id = queueOne()
        dao.markPending(id, 42)
        assertEquals(42L, dao.pending().single().jobId)
        dao.markDone(id, 123.45)
        val done = visits.recentVisits.first().single()
        assertEquals(VisitStatus.DONE, done.status)
        assertEquals(123.45, done.distance!!, 0.0)
        assertTrue(dao.pending().isEmpty())
    }

    @Test fun failedVisitCanBeRetried() = runBlocking {
        val dao = db.visitDao()
        val id = queueOne()
        dao.markPending(id, 7)
        dao.markFailed(id, "boom")
        scheduler.calls.clear()
        visits.retry(id)
        val row = dao.queued().single()
        assertNull(row.jobId)
        assertNull(row.errorMessage)
        assertEquals(listOf(true), scheduler.calls)
    }

    @Test fun retryDoesNotTouchNonFailedVisits() = runBlocking {
        val dao = db.visitDao()
        val id = queueOne()
        dao.markPending(id, 7)
        dao.requeue(id)
        assertEquals(VisitStatus.PENDING, dao.pending().single().status)
    }

    @Test fun openCountTracksQueuedAndPending() = runBlocking {
        val dao = db.visitDao()
        val a = queueOne(1)
        val b = queueOne(2)
        assertEquals(2, dao.openCount())
        dao.markDone(a, 1.0)
        dao.markFailed(b, "x")
        assertEquals(0, dao.openCount())
        assertEquals(0, visits.openCount.first())
    }

    @Test fun ensureSyncScheduledOnlyWhenWorkIsOpen() = runBlocking {
        visits.ensureSyncScheduled()
        assertTrue(scheduler.calls.isEmpty())
        queueOne()
        scheduler.calls.clear()
        visits.ensureSyncScheduled()
        assertEquals(listOf(false), scheduler.calls) // KEEP policy, not replace
    }

    @Test fun transientErrorCounterIncrements() = runBlocking {
        val dao = db.visitDao()
        val id = queueOne()
        dao.bumpAttempts(id)
        dao.bumpAttempts(id)
        assertEquals(2, dao.attempts(id))
        assertNotNull(dao.queued().single())
    }
}
