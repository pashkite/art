package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.Project
import kotlinx.coroutines.flow.Flow

interface ProjectRepository {
    fun observeActiveProjects(): Flow<List<Project>>
    fun observeTrashedProjects(): Flow<List<Project>>
    suspend fun getById(projectId: String): Project?
    suspend fun upsert(project: Project)
    suspend fun softDelete(projectId: String, deletedAtMs: Long)
    suspend fun restoreFromTrash(projectId: String)
    suspend fun permanentlyDelete(projectId: String)
    suspend fun purgeExpiredTrash(nowMs: Long, retentionDays: Int = 30): Int

    /**
     * Clears ONLY temporary app cache files and returns freed bytes.
     * MUST NEVER delete artworks, trashed projects, or user database records.
     */
    suspend fun clearCache(): Long
}
