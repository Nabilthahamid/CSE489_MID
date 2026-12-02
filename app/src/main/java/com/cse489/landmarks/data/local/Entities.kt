package com.cse489.landmarks.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "landmarks")
data class LandmarkEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val lat: Double,
    val lon: Double,
    /** Relative server path (e.g. "uploads/1.jpg"); may be blank. */
    val imagePath: String?,
    val visitCount: Int,
    val avgDistance: Double?,
    val score: Double,
    /** Soft-deleted through the API. Kept locally so it can be restored. */
    val deletedLocally: Boolean = false,
    val deletedAt: Long? = null,
)

enum class VisitStatus {
    /** Stored locally, not yet sent to the server (e.g. made offline). */
    QUEUED,

    /** Server accepted it and returned a job_id; waiting for the job to finish. */
    PENDING,
    DONE,
    FAILED,
}

@Entity(tableName = "visits")
data class VisitEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val landmarkId: Long,
    /** Denormalized so Activity still works after the landmark disappears. */
    val landmarkTitle: String,
    val userLat: Double,
    val userLon: Double,
    val createdAt: Long,
    val status: VisitStatus = VisitStatus.QUEUED,
    val jobId: Long? = null,
    /** Meters, set when the job completes. */
    val distance: Double? = null,
    val errorMessage: String? = null,
    /** Count of transient server errors, so a broken job cannot be retried forever. */
    val attempts: Int = 0,
)
