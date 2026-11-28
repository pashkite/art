package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.SessionEntity
import com.pashkite.artium.core.data.local.entity.SessionItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PracticeDao {
    @Upsert
    suspend fun upsertSession(session: SessionEntity)

    @Upsert
    suspend fun upsertSessions(sessions: List<SessionEntity>)

    @Query("SELECT * FROM sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: String): SessionEntity?

    @Query(
        """
        SELECT * FROM sessions
        WHERE status IN ('IN_PROGRESS', 'PAUSED')
        ORDER BY updatedAtMs DESC
        LIMIT 1
        """
    )
    suspend fun getLatestActiveSession(): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Upsert
    suspend fun upsertSessionItem(item: SessionItemEntity)

    @Upsert
    suspend fun upsertSessionItems(items: List<SessionItemEntity>)

    @Query("SELECT * FROM session_items WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    fun observeSessionItems(sessionId: String): Flow<List<SessionItemEntity>>

    @Query("SELECT * FROM sessions")
    suspend fun getAllSessionsOnce(): List<SessionEntity>

    @Query("SELECT * FROM session_items")
    suspend fun getAllSessionItemsOnce(): List<SessionItemEntity>

    @Query("DELETE FROM session_items")
    suspend fun deleteAllSessionItems()

    @Query("DELETE FROM sessions")
    suspend fun deleteAllSessions()
}
