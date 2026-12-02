package com.cse489.landmarks.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/** The single faculty-provided script api.php, routed by the `action` query parameter. */
interface LandmarksApi {

    @GET("api.php?action=get_landmarks")
    suspend fun getLandmarks(): Response<List<LandmarkDto>>

    /** Must be multipart/form-data, otherwise $_FILES is empty server-side. */
    @Multipart
    @POST("api.php?action=create_landmark")
    suspend fun createLandmark(
        @Part("title") title: RequestBody,
        @Part("lat") lat: RequestBody,
        @Part("lon") lon: RequestBody,
        @Part image: MultipartBody.Part,
    ): Response<CreateLandmarkResponse>

    @FormUrlEncoded
    @POST("api.php?action=delete_landmark")
    suspend fun deleteLandmark(@Field("id") id: Long): Response<StatusResponse>

    @FormUrlEncoded
    @POST("api.php?action=restore_landmark")
    suspend fun restoreLandmark(@Field("id") id: Long): Response<StatusResponse>

    @POST("api.php?action=visit_landmark")
    suspend fun visitLandmark(@Body body: VisitRequest): Response<VisitJobResponse>

    @GET("api.php?action=get_job_status")
    suspend fun getJobStatus(@Query("job_id") jobId: Long): Response<JobStatusResponse>
}
