package com.cse489.landmarks.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LandmarkDto(
    @Serializable(with = LenientLong::class) val id: Long? = null,
    @Serializable(with = LenientString::class) val title: String? = null,
    @Serializable(with = LenientDouble::class) val lat: Double? = null,
    @Serializable(with = LenientDouble::class) val lon: Double? = null,
    @Serializable(with = LenientString::class) val image: String? = null,
    @SerialName("is_active") @Serializable(with = LenientInt::class) val isActive: Int? = 1,
    @SerialName("visit_count") @Serializable(with = LenientInt::class) val visitCount: Int? = 0,
    @SerialName("avg_distance") @Serializable(with = LenientDouble::class) val avgDistance: Double? = null,
    @Serializable(with = LenientDouble::class) val score: Double? = null,
)

/** create_landmark returns {"id":"11"}; the id is a STRING. */
@Serializable
data class CreateLandmarkResponse(
    @Serializable(with = LenientString::class) val id: String? = null,
    @Serializable(with = LenientString::class) val error: String? = null,
)

/** delete_landmark -> {"status":"deleted"}, restore_landmark -> {"status":"restored"} */
@Serializable
data class StatusResponse(
    @Serializable(with = LenientString::class) val status: String? = null,
    @Serializable(with = LenientString::class) val error: String? = null,
)

@Serializable
data class VisitRequest(
    @SerialName("landmark_id") val landmarkId: Long,
    @SerialName("user_lat") val userLat: Double,
    @SerialName("user_lon") val userLon: Double,
)

@Serializable
data class VisitJobResponse(
    @SerialName("job_id") @Serializable(with = LenientLong::class) val jobId: Long? = null,
    @Serializable(with = LenientString::class) val status: String? = null,
)

@Serializable
data class JobStatusResponse(
    @SerialName("job_id") @Serializable(with = LenientLong::class) val jobId: Long? = null,
    @Serializable(with = LenientString::class) val status: String? = null,
    @Serializable(with = LenientDouble::class) val distance: Double? = null,
    @Serializable(with = LenientString::class) val error: String? = null,
)

@Serializable
data class ErrorBody(
    @Serializable(with = LenientString::class) val error: String? = null,
)
