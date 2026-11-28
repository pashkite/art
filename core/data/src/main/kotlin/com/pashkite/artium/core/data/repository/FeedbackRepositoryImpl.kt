package com.pashkite.artium.core.data.repository

import com.pashkite.artium.core.data.local.dao.FeedbackDao
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.Feedback
import com.pashkite.artium.core.model.FeedbackDecision
import com.pashkite.artium.core.model.repository.FeedbackRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FeedbackRepositoryImpl @Inject constructor(
    private val feedbackDao: FeedbackDao,
    private val clockProvider: ClockProvider,
) : FeedbackRepository {

    override fun observeFeedbackForAttempt(attemptId: String): Flow<List<Feedback>> =
        feedbackDao.observeFeedbackForAttempt(attemptId).map { list -> list.map { it.toDomain() } }

    override suspend fun saveFeedback(feedback: Feedback) {
        feedbackDao.upsert(feedback.toEntity())
    }

    override suspend fun updateDecision(feedbackId: String, decision: FeedbackDecision) {
        feedbackDao.updateDecision(feedbackId, decision.name, clockProvider.nowMillis())
    }

    override suspend fun deleteFeedback(feedbackId: String) {
        feedbackDao.deleteById(feedbackId)
    }

    override suspend fun countAiRequestsInRange(startMs: Long, endMs: Long): Int =
        feedbackDao.countAiRequestsInRange(startMs, endMs)
}
