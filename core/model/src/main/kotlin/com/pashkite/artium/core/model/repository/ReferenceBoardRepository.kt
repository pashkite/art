package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.ReferenceBoard
import kotlinx.coroutines.flow.Flow

interface ReferenceBoardRepository {
    fun observeBoards(): Flow<List<ReferenceBoard>>
    fun observeBoardsForProject(projectId: String): Flow<List<ReferenceBoard>>
    suspend fun getById(boardId: String): ReferenceBoard?
    suspend fun upsert(board: ReferenceBoard)
    suspend fun delete(boardId: String)
}
