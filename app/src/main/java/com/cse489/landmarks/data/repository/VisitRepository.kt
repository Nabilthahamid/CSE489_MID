package com.cse489.landmarks.data.repository

import com.cse489.landmarks.data.local.LandmarkEntity
import com.cse489.landmarks.data.local.VisitDao
import com.cse489.landmarks.data.local.VisitEntity
import com.cse489.landmarks.domain.VisitScheduler
import kotlinx.coroutines.flow.Flow

class VisitRepository(
    private val dao: VisitDao,
    private val scheduler: VisitScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val recentVisits: Flow<List<VisitEntity>> = dao.observeRecent()
    val openCount: Flow<Int> = dao.observeOpenCount()

    /**
     * Records the visit locally (status QUEUED) and hands it to the WorkManager sync job.
     * Works offline: the worker only runs once the network is available.
     */
    suspend fun queueVisit(landmark: LandmarkEntity, userLat: Double, userLon: Double): Long {
        val id = dao.insert(
            VisitEntity(
                landmarkId = landmark.id,
                landmarkTitle = landmark.title,
                userLat = userLat,
                userLon = userLon,
                createdAt = clock(),
            ),
        )
        scheduler.enqueue(replace = true)
        return id
    }

    suspend fun retry(localId: Long) {
        dao.requeue(localId)
        scheduler.enqueue(replace = true)
    }

    /** Called on app start / reconnect: make sure leftover work is scheduled (survives process death). */
    suspend fun ensureSyncScheduled() {
        if (dao.openCount() > 0) scheduler.enqueue(replace = false)
    }
}
