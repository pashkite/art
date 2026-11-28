package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.Feedback
import com.pashkite.artium.core.model.FeedbackDecision
import kotlinx.coroutines.flow.Flow

interface FeedbackRepository {
    fun observeFeedbackForAttempt(attemptId: String): Flow<List<Feedback>>
    suspend fun saveFeedback(feedback: Feedback)
    suspend fun updateDecision(feedbackId: String, decision: FeedbackDecision)
    suspend fun deleteFeedback(feedbackId: String)
    suspend fun countAiRequestsInRange(startMs: Long, endMs: Long): Int
}
