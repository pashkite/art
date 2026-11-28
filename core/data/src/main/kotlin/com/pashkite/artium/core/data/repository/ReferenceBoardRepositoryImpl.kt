package com.pashkite.artium.core.data.repository

import com.pashkite.artium.core.data.local.dao.ReferenceBoardDao
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.ReferenceBoard
import com.pashkite.artium.core.model.repository.ReferenceBoardRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReferenceBoardRepositoryImpl @Inject constructor(
    private val referenceBoardDao: ReferenceBoardDao,
) : ReferenceBoardRepository {

    override fun observeBoards(): Flow<List<ReferenceBoard>> =
        referenceBoardDao.observeBoards().map { list -> list.map { it.toDomain() } }

    override fun observeBoardsForProject(projectId: String): Flow<List<ReferenceBoard>> =
        referenceBoardDao.observeBoardsForProject(projectId).map { list -> list.map { it.toDomain() } }

    override suspend fun getById(boardId: String): ReferenceBoard? =
        referenceBoardDao.getById(boardId)?.toDomain()

    override suspend fun upsert(board: ReferenceBoard) {
        referenceBoardDao.upsert(board.toEntity())
    }

    override suspend fun delete(boardId: String) {
        referenceBoardDao.deleteById(boardId)
    }
}
