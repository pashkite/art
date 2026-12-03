package com.pashkite.artium.core.data.repository

import com.pashkite.artium.core.data.local.ArtiumStoragePaths
import com.pashkite.artium.core.data.local.dao.ProjectDao
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.TimeUtils
import com.pashkite.artium.core.model.repository.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectRepositoryImpl @Inject constructor(
    private val projectDao: ProjectDao,
    private val storagePaths: ArtiumStoragePaths,
    private val clockProvider: ClockProvider,
) : ProjectRepository {

    override fun observeActiveProjects(): Flow<List<Project>> =
        projectDao.observeActiveProjects().map { list -> list.map { it.toDomain() } }

    override fun observeTrashedProjects(): Flow<List<Project>> =
        projectDao.observeTrashedProjects().map { list -> list.map { it.toDomain() } }

    override suspend fun getById(projectId: String): Project? =
        projectDao.getById(projectId)?.toDomain()

    override suspend fun upsert(project: Project) {
        projectDao.upsert(project.toEntity())
    }

    override suspend fun softDelete(projectId: String, deletedAtMs: Long) {
        projectDao.softDelete(projectId, deletedAtMs)
    }

    override suspend fun restoreFromTrash(projectId: String) {
        projectDao.restoreFromTrash(projectId, clockProvider.nowMillis())
    }

    override suspend fun permanentlyDelete(projectId: String) = withContext(Dispatchers.IO) {
        val existing = projectDao.getById(projectId)
        projectDao.deleteById(projectId)
        if (existing != null) {
            deleteFileIfProtectedArtwork(existing.filePath)
            deleteFileIfProtectedArtwork(timelapseGapsPath(existing.filePath))
            existing.thumbnailPath?.let { deleteFileIfProtectedArtwork(it) }
            existing.timelapseLogPath?.let { deleteFileIfInside(File(it), storagePaths.timelapseDir) }
        }
    }

    override suspend fun purgeExpiredTrash(nowMs: Long, retentionDays: Int): Int =
        withContext(Dispatchers.IO) {
            require(retentionDays >= 1) { "retentionDays must be >= 1" }
            val cutoffMs = nowMs - retentionDays.toLong() * TimeUtils.MILLIS_PER_DAY
            val expired = projectDao.getExpiredTrashedProjects(cutoffMs)
            expired.forEach { entity ->
                projectDao.deleteById(entity.id)
                deleteFileIfProtectedArtwork(entity.filePath)
                deleteFileIfProtectedArtwork(timelapseGapsPath(entity.filePath))
                entity.thumbnailPath?.let { deleteFileIfProtectedArtwork(it) }
                entity.timelapseLogPath?.let {
                    deleteFileIfInside(File(it), storagePaths.timelapseDir)
                }
            }
            expired.size
        }

    override suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val cacheDir = storagePaths.appCacheDir
        if (!cacheDir.exists()) return@withContext 0L
        val canonicalCache = runCatching { cacheDir.canonicalPath }.getOrNull() ?: return@withContext 0L
        val canonicalCachePrefix = canonicalCache + File.separator
        val canonicalArtworks = runCatching { storagePaths.artworksDir.canonicalPath }.getOrNull()
        val canonicalTrash = runCatching { storagePaths.trashDir.canonicalPath }.getOrNull()

        if (canonicalCache == canonicalArtworks ||
            canonicalCache == canonicalTrash ||
            storagePaths.isInsideProtectedArtworkDirs(cacheDir)
        ) {
            return@withContext 0L
        }

        var freedBytes = 0L
        cacheDir.walkBottomUp().forEach { file ->
            if (file != cacheDir) {
                val canonicalFile = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
                val isProtected = storagePaths.isInsideProtectedArtworkDirs(file) ||
                    canonicalFile == canonicalArtworks ||
                    canonicalFile == canonicalTrash ||
                    (canonicalArtworks != null && canonicalArtworks.startsWith(canonicalFile + File.separator)) ||
                    (canonicalTrash != null && canonicalTrash.startsWith(canonicalFile + File.separator))
                val escapesCache = !canonicalFile.startsWith(canonicalCachePrefix)
                if (isProtected || escapesCache) {
                    return@forEach
                }
                if (file.isFile) {
                    val size = file.length()
                    if (file.delete()) {
                        freedBytes += size
                    }
                } else if (file.isDirectory) {
                    file.delete()
                }
            }
        }
        freedBytes
    }

    /** Side file written by `TimelapseGapLog` (core:drawing) next to the artwork; same naming rule. */
    private fun timelapseGapsPath(artworkPath: String): String {
        if (artworkPath.isBlank()) return ""
        val f = File(artworkPath)
        return File(f.parentFile, f.nameWithoutExtension + ".timelapse-gaps.txt").path
    }

    private fun deleteFileIfProtectedArtwork(path: String) {
        if (path.isBlank()) return
        val file = File(path)
        if (file.exists() && storagePaths.isInsideProtectedArtworkDirs(file)) {
            file.deleteRecursively()
        }
    }

    private fun deleteFileIfInside(file: File, rootDir: File) {
        val canonicalTarget = runCatching { file.canonicalPath }.getOrNull() ?: return
        val canonicalRoot = runCatching { rootDir.canonicalPath + File.separator }.getOrNull() ?: return
        if (file.exists() && canonicalTarget.startsWith(canonicalRoot)) {
            file.deleteRecursively()
        }
    }
}
