package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import kotlinx.coroutines.flow.Flow

interface PracticeRepository {
    suspend fun upsertSession(session: PracticeSession)
    suspend fun getSession(sessionId: String): PracticeSession?
    suspend fun getLatestActiveSession(): PracticeSession?
    fun observeSessions(): Flow<List<PracticeSession>>
    suspend fun upsertSessionItem(item: PracticeSessionItem)
    fun observeSessionItems(sessionId: String): Flow<List<PracticeSessionItem>>
}
