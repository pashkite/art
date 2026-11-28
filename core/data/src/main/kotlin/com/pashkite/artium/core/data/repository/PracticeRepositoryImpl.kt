package com.pashkite.artium.core.data.repository

import com.pashkite.artium.core.data.local.dao.PracticeDao
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import com.pashkite.artium.core.model.repository.PracticeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PracticeRepositoryImpl @Inject constructor(
    private val practiceDao: PracticeDao,
) : PracticeRepository {

    override suspend fun upsertSession(session: PracticeSession) {
        practiceDao.upsertSession(session.toEntity())
    }

    override suspend fun getSession(sessionId: String): PracticeSession? =
        practiceDao.getSessionById(sessionId)?.toDomain()

    override suspend fun getLatestActiveSession(): PracticeSession? =
        practiceDao.getLatestActiveSession()?.toDomain()

    override fun observeSessions(): Flow<List<PracticeSession>> =
        practiceDao.observeSessions().map { list -> list.map { it.toDomain() } }

    override suspend fun upsertSessionItem(item: PracticeSessionItem) {
        practiceDao.upsertSessionItem(item.toEntity())
    }

    override fun observeSessionItems(sessionId: String): Flow<List<PracticeSessionItem>> =
        practiceDao.observeSessionItems(sessionId).map { list -> list.map { it.toDomain() } }
}
