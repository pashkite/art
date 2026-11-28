package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.FeedbackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FeedbackDao {
    @Query("SELECT * FROM feedbacks WHERE attemptId = :attemptId ORDER BY createdAtMs DESC")
    fun observeFeedbackForAttempt(attemptId: String): Flow<List<FeedbackEntity>>

    @Upsert
    suspend fun upsert(feedback: FeedbackEntity)

    @Upsert
    suspend fun upsertAll(feedbacks: List<FeedbackEntity>)

    @Query("UPDATE feedbacks SET decision = :decision, updatedAtMs = :updatedAtMs WHERE id = :feedbackId")
    suspend fun updateDecision(feedbackId: String, decision: String, updatedAtMs: Long)

    @Query("DELETE FROM feedbacks WHERE id = :feedbackId")
    suspend fun deleteById(feedbackId: String)

    @Query(
        """
        SELECT COUNT(*) FROM feedbacks
        WHERE isAiGenerated = 1 AND createdAtMs >= :startMs AND createdAtMs <= :endMs
        """
    )
    suspend fun countAiRequestsInRange(startMs: Long, endMs: Long): Int

    @Query("SELECT * FROM feedbacks")
    suspend fun getAllOnce(): List<FeedbackEntity>

    @Query("DELETE FROM feedbacks")
    suspend fun deleteAll()
}
