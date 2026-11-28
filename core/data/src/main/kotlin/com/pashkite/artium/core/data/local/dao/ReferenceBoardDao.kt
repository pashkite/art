package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.ReferenceBoardEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReferenceBoardDao {
    @Query("SELECT * FROM reference_boards ORDER BY updatedAtMs DESC")
    fun observeBoards(): Flow<List<ReferenceBoardEntity>>

    @Query("SELECT * FROM reference_boards WHERE linkedProjectId = :projectId ORDER BY updatedAtMs DESC")
    fun observeBoardsForProject(projectId: String): Flow<List<ReferenceBoardEntity>>

    @Query("SELECT * FROM reference_boards WHERE id = :boardId")
    suspend fun getById(boardId: String): ReferenceBoardEntity?

    @Upsert
    suspend fun upsert(board: ReferenceBoardEntity)

    @Upsert
    suspend fun upsertAll(boards: List<ReferenceBoardEntity>)

    @Query("DELETE FROM reference_boards WHERE id = :boardId")
    suspend fun deleteById(boardId: String)

    @Query("SELECT * FROM reference_boards")
    suspend fun getAllOnce(): List<ReferenceBoardEntity>

    @Query("DELETE FROM reference_boards")
    suspend fun deleteAll()
}
