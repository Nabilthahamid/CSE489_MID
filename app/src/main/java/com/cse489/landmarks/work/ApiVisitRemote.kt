package com.cse489.landmarks.work

import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.ApiResult
import com.cse489.landmarks.data.remote.LandmarksApi
import com.cse489.landmarks.data.remote.VisitRequest
import com.cse489.landmarks.data.remote.safeApiCall

class ApiVisitRemote(private val api: LandmarksApi) : VisitRemote {

    override suspend fun submit(visit: VisitEntity): ApiResult<Long> =
        when (val r = safeApiCall { api.visitLandmark(VisitRequest(visit.landmarkId, visit.userLat, visit.userLon)) }) {
            is ApiResult.Success -> r.value.jobId?.let { ApiResult.Success(it) }
                ?: ApiResult.Failure(ApiError.Malformed("visit response had no job_id"))
            is ApiResult.Failure -> r
        }

    override suspend fun jobStatus(jobId: Long): ApiResult<JobState> =
        when (val r = safeApiCall { api.getJobStatus(jobId) }) {
            is ApiResult.Success -> when (r.value.status?.lowercase()) {
                "pending", "processing", "queued", "running" -> ApiResult.Success(JobState.Pending)
                "done" -> r.value.distance?.let { ApiResult.Success(JobState.Done(it)) }
                    ?: ApiResult.Failure(ApiError.Malformed("done job without distance"))
                "failed" -> ApiResult.Success(JobState.Failed(r.value.error ?: "Visit failed on the server"))
                else -> ApiResult.Failure(ApiError.Malformed("unknown job status: ${r.value.status}"))
            }
            is ApiResult.Failure -> r
        }
}
