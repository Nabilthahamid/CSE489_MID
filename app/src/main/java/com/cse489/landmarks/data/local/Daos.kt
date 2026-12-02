package com.cse489.landmarks.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LandmarkDao {
    @Query("SELECT * FROM landmarks WHERE deletedLocally = 0")
    fun observeActive(): Flow<List<LandmarkEntity>>

    @Query("SELECT * FROM landmarks WHERE deletedLocally = 1 ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<LandmarkEntity>>

    @Query("SELECT * FROM landmarks WHERE id = :id")
    suspend fun get(id: Long): LandmarkEntity?

    @Query("DELETE FROM landmarks WHERE deletedLocally = 0")
    suspend fun deleteAllActive()

    @Upsert
    suspend fun upsertAll(items: List<LandmarkEntity>)

    /** Replaces the cache atomically; locally soft-deleted rows survive for "Recently deleted". */
    @Transaction
    suspend fun replaceActive(items: List<LandmarkEntity>) {
        deleteAllActive()
        upsertAll(items)
    }

    @Query("UPDATE landmarks SET deletedLocally = 1, deletedAt = :at WHERE id = :id")
    suspend fun markDeleted(id: Long, at: Long)

    @Query("UPDATE landmarks SET deletedLocally = 0, deletedAt = NULL WHERE id = :id")
    suspend fun unmarkDeleted(id: Long)
}

@Dao
interface VisitDao {
    @Query("SELECT * FROM visits ORDER BY createdAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<VisitEntity>>

    @Query("SELECT COUNT(*) FROM visits WHERE status IN ('QUEUED','PENDING')")
    fun observeOpenCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM visits WHERE status IN ('QUEUED','PENDING')")
    suspend fun openCount(): Int

    @Insert
    suspend fun insert(visit: VisitEntity): Long

    @Query("SELECT * FROM visits WHERE status = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun queued(): List<VisitEntity>

    @Query("SELECT * FROM visits WHERE status = 'PENDING' ORDER BY createdAt ASC")
    suspend fun pending(): List<VisitEntity>

    @Query("UPDATE visits SET status = 'PENDING', jobId = :jobId, errorMessage = NULL WHERE localId = :id")
    suspend fun markPending(id: Long, jobId: Long)

    @Query("UPDATE visits SET status = 'DONE', distance = :distance, errorMessage = NULL WHERE localId = :id")
    suspend fun markDone(id: Long, distance: Double)

    @Query("UPDATE visits SET status = 'FAILED', errorMessage = :message WHERE localId = :id")
    suspend fun markFailed(id: Long, message: String)

    @Query("UPDATE visits SET attempts = attempts + 1 WHERE localId = :id")
    suspend fun bumpAttempts(id: Long)

    @Query("SELECT attempts FROM visits WHERE localId = :id")
    suspend fun attempts(id: Long): Int?

    @Query("UPDATE visits SET status = 'QUEUED', jobId = NULL, errorMessage = NULL, attempts = 0 WHERE localId = :id AND status = 'FAILED'")
    suspend fun requeue(id: Long)
}
