package com.cse489.landmarks.data.repository

import com.cse489.landmarks.data.local.LandmarkDao
import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.data.remote.LandmarksApi
import com.cse489.landmarks.data.remote.map
import com.cse489.landmarks.data.remote.safeApiCall
import com.cse489.landmarks.domain.toEntityOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale

/** Room is the single source of truth; the network only ever writes into it. */
class LandmarkRepository(
    private val api: LandmarksApi,
    private val dao: LandmarkDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val landmarks: Flow<List<LandmarkEntity>> = dao.observeActive()
    val deletedLandmarks: Flow<List<LandmarkEntity>> = dao.observeDeleted()

    private val refreshMutex = Mutex()

    suspend fun get(id: Long): LandmarkEntity? = dao.get(id)

    /** Fetches the server list and swaps the cache in a single transaction. */
    suspend fun refresh(): ApiResult<Unit> = refreshMutex.withLock {
        when (val result = safeApiCall { api.getLandmarks() }) {
            is ApiResult.Success -> {
                val rows = result.value.mapNotNull { it.toEntityOrNull() }.distinctBy { it.id }
                dao.replaceActive(rows)
                ApiResult.Success(Unit)
            }
            is ApiResult.Failure -> result
        }
    }

    suspend fun create(title: String, lat: Double, lon: Double, image: File): ApiResult<String> {
        val text = "text/plain".toMediaType()
        val part = MultipartBody.Part.createFormData(
            "image",
            image.name,
            image.asRequestBody("image/jpeg".toMediaType()),
        )
        val result = safeApiCall {
            api.createLandmark(
                title = title.toRequestBody(text),
                lat = String.format(Locale.US, "%.6f", lat).toRequestBody(text),
                lon = String.format(Locale.US, "%.6f", lon).toRequestBody(text),
                image = part,
            )
        }
        return when (result) {
            is ApiResult.Success -> {
                val id = result.value.id
                if (id.isNullOrBlank()) {
                    ApiResult.Failure(ApiError.Http(200, result.value.error ?: "Server did not return an id"))
                } else {
                    refresh()
                    ApiResult.Success(id)
                }
            }
            is ApiResult.Failure -> result
        }
    }

    /** Soft-deletes on the server, then hides the row locally (kept for "Recently deleted"). */
    suspend fun delete(id: Long): ApiResult<Unit> =
        safeApiCall { api.deleteLandmark(id) }.map { }.also {
            // 404 means it is already gone server-side; hide it locally as well.
            if (it is ApiResult.Success || (it is ApiResult.Failure && it.error is ApiError.NotFound)) {
                dao.markDeleted(id, clock())
            }
        }

    suspend fun restore(id: Long): ApiResult<Unit> {
        val result = safeApiCall { api.restoreLandmark(id) }.map { }
        if (result is ApiResult.Success) {
            dao.unmarkDeleted(id)
            refresh()
        }
        return result
    }
}
