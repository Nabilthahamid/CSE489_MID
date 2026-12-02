package com.cse489.landmarks.work

import com.cse489.landmarks.data.local.VisitDao
import com.cse489.landmarks.data.local.VisitEntity

class RoomVisitStore(private val dao: VisitDao) : VisitStore {
    override suspend fun queued(): List<VisitEntity> = dao.queued()
    override suspend fun pending(): List<VisitEntity> = dao.pending()
    override suspend fun markPending(localId: Long, jobId: Long) = dao.markPending(localId, jobId)
    override suspend fun markDone(localId: Long, distance: Double) = dao.markDone(localId, distance)
    override suspend fun markFailed(localId: Long, message: String) = dao.markFailed(localId, message)
    override suspend fun recordTransientError(localId: Long): Int {
        dao.bumpAttempts(localId)
        return dao.attempts(localId) ?: 0
    }
}
