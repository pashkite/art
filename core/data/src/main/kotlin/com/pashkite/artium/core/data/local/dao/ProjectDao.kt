package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.ProjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects WHERE deletedAtMs IS NULL ORDER BY updatedAtMs DESC")
    fun observeActiveProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE deletedAtMs IS NOT NULL ORDER BY deletedAtMs DESC")
    fun observeTrashedProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :projectId")
    suspend fun getById(projectId: String): ProjectEntity?

    @Upsert
    suspend fun upsert(project: ProjectEntity)

    @Upsert
    suspend fun upsertAll(projects: List<ProjectEntity>)

    @Query("UPDATE projects SET deletedAtMs = :deletedAtMs, updatedAtMs = :deletedAtMs WHERE id = :projectId")
    suspend fun softDelete(projectId: String, deletedAtMs: Long)

    @Query("UPDATE projects SET deletedAtMs = NULL, updatedAtMs = :updatedAtMs WHERE id = :projectId")
    suspend fun restoreFromTrash(projectId: String, updatedAtMs: Long)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteById(projectId: String)

    @Query("SELECT * FROM projects WHERE deletedAtMs IS NOT NULL AND deletedAtMs <= :cutoffMs")
    suspend fun getExpiredTrashedProjects(cutoffMs: Long): List<ProjectEntity>

    @Query("SELECT * FROM projects")
    suspend fun getAllOnce(): List<ProjectEntity>

    @Query("DELETE FROM projects")
    suspend fun deleteAll()
}
