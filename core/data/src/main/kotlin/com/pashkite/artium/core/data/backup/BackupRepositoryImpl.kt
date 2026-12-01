package com.pashkite.artium.core.data.backup

import androidx.room.withTransaction
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumStoragePaths
import com.pashkite.artium.core.model.AcquisitionMode
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BackupManifest
import com.pashkite.artium.core.model.BackupResult
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.RestoreConflictStrategy
import com.pashkite.artium.core.model.RestoreErrorCode
import com.pashkite.artium.core.model.RestorePreview
import com.pashkite.artium.core.model.RestoreResult
import com.pashkite.artium.core.model.RightsStatus
import com.pashkite.artium.core.model.repository.BackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupValidationException(
    val errorCode: RestoreErrorCode,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class BackupRepositoryImpl(
    private val database: ArtiumDatabase,
    private val storagePaths: ArtiumStoragePaths,
    private val clockProvider: ClockProvider,
    private val diskSpaceProvider: DiskSpaceProvider,
    private val appVersion: String = "1.0.0-rc2",
    private val preCommitHook: (suspend () -> Unit)? = null,
) : BackupRepository {

    override suspend fun createBackup(
        outputStream: OutputStream,
        includeTimelapse: Boolean,
    ): BackupResult = withContext(Dispatchers.IO) {
        try {
            val snapshot = database.withTransaction {
                val curriculumDao = database.curriculumDao()
                val projectDao = database.projectDao()
                val assetDao = database.assetDao()
                val practiceDao = database.practiceDao()
                val feedbackDao = database.feedbackDao()
                val boardDao = database.referenceBoardDao()

                DatabaseSnapshot(
                    schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
                    lessons = curriculumDao.getAllLessonsOnce(),
                    skills = curriculumDao.getAllSkillsOnce(),
                    exercises = curriculumDao.getAllExercisesOnce(),
                    attempts = curriculumDao.getAllAttemptsOnce(),
                    skillProgress = curriculumDao.getAllSkillProgressOnce(),
                    projects = projectDao.getAllOnce(),
                    assets = assetDao.getAllAssetsOnce(),
                    collections = assetDao.getAllCollectionsOnce(),
                    collectionAssets = assetDao.getAllCrossRefsOnce(),
                    sessions = practiceDao.getAllSessionsOnce(),
                    sessionItems = practiceDao.getAllSessionItemsOnce(),
                    feedbacks = feedbackDao.getAllOnce(),
                    studyEvents = curriculumDao.getAllStudyEventsOnce(),
                    referenceBoards = boardDao.getAllOnce(),
                )
            }

            val snapshotBytes = ArtiumJson.encodeToString(snapshot).encodeToByteArray()
            val entryChecksums = linkedMapOf<String, String>()
            entryChecksums[DB_SNAPSHOT_ENTRY] = sha256Hex(snapshotBytes)

            val filesToInclude = linkedMapOf<String, File>()
            collectDirectoryFiles(storagePaths.artworksDir, "files/artworks", filesToInclude)
            collectDirectoryFiles(storagePaths.trashDir, "files/trash", filesToInclude)

            // Only include allowed reusable/user-owned non-LINK asset files
            val allowedAssetPaths = snapshot.assets
                .filter { asset ->
                    asset.acquisitionMode != AcquisitionMode.LINK.name &&
                        (asset.rightsStatus == RightsStatus.VERIFIED_REUSABLE.name ||
                            asset.rightsStatus == RightsStatus.USER_OWNED.name)
                }
                .mapNotNull { it.localPath }
                .mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }
                .toSet()

            if (allowedAssetPaths.isNotEmpty() && storagePaths.assetsDir.exists()) {
                val assetsRootCanonical = storagePaths.assetsDir.canonicalPath
                storagePaths.assetsDir.walkTopDown().filter { it.isFile }.forEach { file ->
                    val canonical = runCatching { file.canonicalPath }.getOrNull()
                    if (canonical != null && canonical in allowedAssetPaths) {
                        val rel = file.canonicalPath.removePrefix(assetsRootCanonical)
                            .trimStart(File.separatorChar)
                            .replace(File.separatorChar, '/')
                        filesToInclude["files/assets/$rel"] = file
                    }
                }
            }

            if (includeTimelapse) {
                collectDirectoryFiles(storagePaths.timelapseDir, "files/timelapse", filesToInclude)
            }

            var totalUncompressedBytes = snapshotBytes.size.toLong()
            filesToInclude.forEach { (entryName, file) ->
                val (hash, size) = sha256AndSize(file)
                entryChecksums[entryName] = hash
                totalUncompressedBytes += size
            }

            val manifest = BackupManifest(
                formatVersion = 1,
                schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
                appVersion = appVersion,
                createdAtMs = clockProvider.nowMillis(),
                excludesSecrets = true,
                includesTimelapse = includeTimelapse,
                projectCount = snapshot.projects.size,
                assetCount = snapshot.assets.size,
                totalUncompressedBytes = totalUncompressedBytes,
                entryChecksums = entryChecksums,
            )
            val manifestBytes = ArtiumJson.encodeToString(manifest).encodeToByteArray()

            val countingOut = CountingOutputStream(outputStream)
            ZipOutputStream(countingOut).use { zos ->
                writeZipEntry(zos, MANIFEST_ENTRY, manifestBytes)
                writeZipEntry(zos, DB_SNAPSHOT_ENTRY, snapshotBytes)
                filesToInclude.forEach { (entryName, file) ->
                    writeZipFileEntry(zos, entryName, file)
                }
            }

            BackupResult.Success(
                manifest = manifest,
                archiveBytes = countingOut.bytesWritten,
            )
        } catch (t: Throwable) {
            BackupResult.Failure(
                message = t.message ?: "Backup failed",
                cause = t,
            )
        }
    }

    override suspend fun inspectBackup(inputStream: InputStream): Result<RestorePreview> =
        withContext(Dispatchers.IO) {
            val stagingDir = File(storagePaths.backupStagingDir, "inspect_${ArtiumId.newUuid()}")
            try {
                val validated = extractAndValidate(inputStream, stagingDir)
                val existingProjectIds = database.projectDao().getAllOnce().map { it.id }.toSet()
                val existingAssetIds = database.assetDao().getAllAssetsOnce().map { it.id }.toSet()

                val conflictingProjects = validated.snapshot.projects
                    .map { it.id }
                    .filterTo(mutableSetOf()) { it in existingProjectIds }
                val conflictingAssets = validated.snapshot.assets
                    .map { it.id }
                    .filterTo(mutableSetOf()) { it in existingAssetIds }

                val requiredBytes = validated.requiredBytes
                val availableBytes = diskSpaceProvider.availableBytes(storagePaths.filesRoot)

                Result.success(
                    RestorePreview(
                        manifest = validated.manifest,
                        incomingProjects = validated.snapshot.projects.size,
                        conflictingProjectIds = conflictingProjects,
                        incomingAssets = validated.snapshot.assets.size,
                        conflictingAssetIds = conflictingAssets,
                        requiredBytes = requiredBytes,
                        availableBytes = availableBytes,
                    )
                )
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                stagingDir.deleteRecursively()
            }
        }

    override suspend fun restoreBackup(
        inputStream: InputStream,
        strategy: RestoreConflictStrategy,
    ): RestoreResult = withContext(Dispatchers.IO) {
        val stagingDir = File(storagePaths.backupStagingDir, "restore_${ArtiumId.newUuid()}")
        val rollbackDir = File(storagePaths.backupStagingDir, "rollback_${ArtiumId.newUuid()}")
        var rollbackPrepared = false

        try {
            val validated = extractAndValidate(inputStream, stagingDir)

            // Snapshot live directories for atomic rollback
            snapshotLiveDirectories(rollbackDir)
            rollbackPrepared = true

            var restoredProjectsCount = 0
            var restoredAssetsCount = 0
            val remappedProjectIds = mutableMapOf<String, String>()

            database.withTransaction {
                when (strategy) {
                    RestoreConflictStrategy.REPLACE -> {
                        clearAllTablesInFkSafeOrder()
                        clearLiveDirectories()
                        copyStagedFilesToLive(stagingDir)
                        insertFullSnapshot(validated.snapshot)
                        restoredProjectsCount = validated.snapshot.projects.size
                        restoredAssetsCount = validated.snapshot.assets.size
                    }

                    RestoreConflictStrategy.MERGE_BY_ID -> {
                        val existingProjectIds = database.projectDao().getAllOnce().map { it.id }.toSet()
                        val existingAssetIds = database.assetDao().getAllAssetsOnce().map { it.id }.toSet()
                        val existingLessonIds = database.curriculumDao().getAllLessonsOnce().map { it.id }.toSet()
                        val existingSkillIds = database.curriculumDao().getAllSkillsOnce().map { it.id }.toSet()
                        val existingExerciseIds = database.curriculumDao().getAllExercisesOnce().map { it.id }.toSet()
                        val existingAttemptIds = database.curriculumDao().getAllAttemptsOnce().map { it.id }.toSet()
                        val existingProgressIds = database.curriculumDao().getAllSkillProgressOnce().map { it.skillId }.toSet()
                        val existingCollectionIds = database.assetDao().getAllCollectionsOnce().map { it.id }.toSet()
                        val existingSessionIds = database.practiceDao().getAllSessionsOnce().map { it.id }.toSet()
                        val existingSessionItemIds = database.practiceDao().getAllSessionItemsOnce().map { it.id }.toSet()
                        val existingFeedbackIds = database.feedbackDao().getAllOnce().map { it.id }.toSet()
                        val existingEventIds = database.curriculumDao().getAllStudyEventsOnce().map { it.id }.toSet()
                        val existingBoardIds = database.referenceBoardDao().getAllOnce().map { it.id }.toSet()

                        val newProjects = validated.snapshot.projects.filter { it.id !in existingProjectIds }
                        val newAssets = validated.snapshot.assets.filter { it.id !in existingAssetIds }

                        database.curriculumDao().upsertSkills(validated.snapshot.skills.filter { it.id !in existingSkillIds })
                        database.curriculumDao().upsertLessons(validated.snapshot.lessons.filter { it.id !in existingLessonIds })
                        database.curriculumDao().upsertExercises(validated.snapshot.exercises.filter { it.id !in existingExerciseIds })
                        database.projectDao().upsertAll(newProjects)
                        database.assetDao().upsertAssets(newAssets)
                        database.assetDao().upsertCollections(validated.snapshot.collections.filter { it.id !in existingCollectionIds })
                        database.assetDao().upsertCrossRefs(validated.snapshot.collectionAssets)
                        database.curriculumDao().upsertAttempts(validated.snapshot.attempts.filter { it.id !in existingAttemptIds })
                        database.curriculumDao().upsertSkillProgressList(validated.snapshot.skillProgress.filter { it.skillId !in existingProgressIds })
                        database.practiceDao().upsertSessions(validated.snapshot.sessions.filter { it.id !in existingSessionIds })
                        database.practiceDao().upsertSessionItems(validated.snapshot.sessionItems.filter { it.id !in existingSessionItemIds })
                        database.feedbackDao().upsertAll(validated.snapshot.feedbacks.filter { it.id !in existingFeedbackIds })
                        database.curriculumDao().upsertStudyEvents(validated.snapshot.studyEvents.filter { it.id !in existingEventIds })
                        database.referenceBoardDao().upsertAll(validated.snapshot.referenceBoards.filter { it.id !in existingBoardIds })

                        copyStagedFilesToLive(stagingDir, overwriteExisting = false)
                        restoredProjectsCount = newProjects.size
                        restoredAssetsCount = newAssets.size
                    }

                    RestoreConflictStrategy.KEEP_BOTH -> {
                        val existingProjectIds = database.projectDao().getAllOnce().map { it.id }.toSet()
                        val existingAssetIds = database.assetDao().getAllAssetsOnce().map { it.id }.toSet()
                        val existingAttemptIds = database.curriculumDao().getAllAttemptsOnce().map { it.id }.toSet()
                        val existingCollectionIds = database.assetDao().getAllCollectionsOnce().map { it.id }.toSet()
                        val existingSessionIds = database.practiceDao().getAllSessionsOnce().map { it.id }.toSet()
                        val existingSessionItemIds = database.practiceDao().getAllSessionItemsOnce().map { it.id }.toSet()
                        val existingFeedbackIds = database.feedbackDao().getAllOnce().map { it.id }.toSet()
                        val existingEventIds = database.curriculumDao().getAllStudyEventsOnce().map { it.id }.toSet()
                        val existingBoardIds = database.referenceBoardDao().getAllOnce().map { it.id }.toSet()
                        val existingSkillProgressById = database.curriculumDao().getAllSkillProgressOnce().associateBy { it.skillId }

                        val assetIdMap = mutableMapOf<String, String>()
                        val collectionIdMap = mutableMapOf<String, String>()
                        val sessionIdMap = mutableMapOf<String, String>()
                        val attemptIdMap = mutableMapOf<String, String>()

                        val remappedProjectFiles = mutableListOf<RemappedProjectFile>()
                        val remappedProjects = validated.snapshot.projects.map { project ->
                            if (project.id in existingProjectIds) {
                                val newId = ArtiumId.newUuid()
                                remappedProjectIds[project.id] = newId
                                val isTrashed = project.deletedAtMs != null
                                val newFilePath = remapFilePathForKeepBoth(project.filePath, newId, isTrashed)
                                if (project.filePath.isNotBlank() && newFilePath != project.filePath) {
                                    remappedProjectFiles += RemappedProjectFile(
                                        oldPath = project.filePath,
                                        newPath = newFilePath,
                                        isTrashed = isTrashed,
                                    )
                                }
                                project.copy(id = newId, filePath = newFilePath)
                            } else {
                                project
                            }
                        }

                        val remappedAssets = validated.snapshot.assets.map { asset ->
                            if (asset.id in existingAssetIds) {
                                val newId = ArtiumId.newUuid()
                                assetIdMap[asset.id] = newId
                                asset.copy(id = newId)
                            } else {
                                asset
                            }
                        }

                        val remappedCollections = validated.snapshot.collections.map { col ->
                            if (col.id in existingCollectionIds) {
                                val newId = ArtiumId.newUuid()
                                collectionIdMap[col.id] = newId
                                col.copy(id = newId)
                            } else {
                                col
                            }
                        }

                        val remappedCrossRefs = validated.snapshot.collectionAssets.map { ref ->
                            ref.copy(
                                collectionId = collectionIdMap[ref.collectionId] ?: ref.collectionId,
                                assetId = assetIdMap[ref.assetId] ?: ref.assetId,
                            )
                        }

                        val remappedAttempts = validated.snapshot.attempts.map { attempt ->
                            val newId = if (attempt.id in existingAttemptIds) {
                                ArtiumId.newUuid().also { attemptIdMap[attempt.id] = it }
                            } else {
                                attempt.id
                            }
                            attempt.copy(
                                id = newId,
                                projectId = attempt.projectId?.let { remappedProjectIds[it] ?: it },
                            )
                        }

                        val remappedSessions = validated.snapshot.sessions.map { session ->
                            if (session.id in existingSessionIds) {
                                val newId = ArtiumId.newUuid()
                                sessionIdMap[session.id] = newId
                                session.copy(id = newId)
                            } else {
                                session
                            }
                        }

                        val remappedSessionItems = validated.snapshot.sessionItems.map { item ->
                            item.copy(
                                id = if (item.id in existingSessionItemIds) ArtiumId.newUuid() else item.id,
                                sessionId = sessionIdMap[item.sessionId] ?: item.sessionId,
                                assetId = item.assetId?.let { assetIdMap[it] ?: it },
                                projectId = item.projectId?.let { remappedProjectIds[it] ?: it },
                            )
                        }

                        val remappedFeedbacks = validated.snapshot.feedbacks.map { fb ->
                            fb.copy(
                                id = if (fb.id in existingFeedbackIds) ArtiumId.newUuid() else fb.id,
                                attemptId = fb.attemptId?.let { attemptIdMap[it] ?: it },
                            )
                        }

                        val remappedEvents = validated.snapshot.studyEvents.map { ev ->
                            ev.copy(id = if (ev.id in existingEventIds) ArtiumId.newUuid() else ev.id)
                        }

                        val remappedBoards = validated.snapshot.referenceBoards.map { board ->
                            board.copy(
                                id = if (board.id in existingBoardIds) ArtiumId.newUuid() else board.id,
                                linkedProjectId = board.linkedProjectId?.let { remappedProjectIds[it] ?: it },
                            )
                        }

                        database.curriculumDao().upsertSkills(validated.snapshot.skills)
                        database.curriculumDao().upsertLessons(validated.snapshot.lessons)
                        database.curriculumDao().upsertExercises(validated.snapshot.exercises)
                        database.projectDao().upsertAll(remappedProjects)
                        database.assetDao().upsertAssets(remappedAssets)
                        database.assetDao().upsertCollections(remappedCollections)
                        database.assetDao().upsertCrossRefs(remappedCrossRefs)
                        database.curriculumDao().upsertAttempts(remappedAttempts)
                        val skillProgressToUpsert = validated.snapshot.skillProgress.filter { incoming ->
                            val existing = existingSkillProgressById[incoming.skillId]
                            existing == null || incoming.updatedAtMs > existing.updatedAtMs
                        }
                        database.curriculumDao().upsertSkillProgressList(skillProgressToUpsert)
                        database.practiceDao().upsertSessions(remappedSessions)
                        database.practiceDao().upsertSessionItems(remappedSessionItems)
                        database.feedbackDao().upsertAll(remappedFeedbacks)
                        database.curriculumDao().upsertStudyEvents(remappedEvents)
                        database.referenceBoardDao().upsertAll(remappedBoards)

                        copyStagedFilesToLive(stagingDir, overwriteExisting = false)
                        val canonicalStaging = stagingDir.canonicalPath + File.separator
                        remappedProjectFiles.forEach { remapped ->
                            val oldFileName = File(remapped.oldPath).name
                            if (oldFileName.isEmpty() || oldFileName == "." || oldFileName == ".." ||
                                oldFileName.contains('/') || oldFileName.contains('\\')
                            ) {
                                return@forEach
                            }
                            val primarySubdir = if (remapped.isTrashed) "files/trash" else "files/artworks"
                            val fallbackSubdir = if (remapped.isTrashed) "files/artworks" else "files/trash"
                            val stagedCandidate = File(stagingDir, "$primarySubdir/$oldFileName")
                                .takeIf { it.isFile && it.canonicalPath.startsWith(canonicalStaging) }
                                ?: File(stagingDir, "$fallbackSubdir/$oldFileName")
                                    .takeIf { it.isFile && it.canonicalPath.startsWith(canonicalStaging) }
                            if (stagedCandidate != null) {
                                val targetDir = if (remapped.isTrashed) storagePaths.trashDir else storagePaths.artworksDir
                                val canonicalTarget = targetDir.canonicalPath + File.separator
                                val dest = File(remapped.newPath)
                                if (!dest.canonicalPath.startsWith(canonicalTarget)) {
                                    throw BackupValidationException(
                                        RestoreErrorCode.ZIP_SLIP_DETECTED,
                                        "Remapped project file destination escapes protected directory: ${remapped.newPath}",
                                    )
                                }
                                dest.parentFile?.mkdirs()
                                stagedCandidate.copyTo(dest, overwrite = true)
                            }
                        }
                        restoredProjectsCount = remappedProjects.size
                        restoredAssetsCount = remappedAssets.size
                    }
                }

                // Optional fault-injection hook for atomic rollback verification
                preCommitHook?.invoke()
            }

            RestoreResult.Success(
                strategy = strategy,
                restoredProjects = restoredProjectsCount,
                restoredAssets = restoredAssetsCount,
                remappedProjectIds = remappedProjectIds,
            )
        } catch (e: BackupValidationException) {
            if (rollbackPrepared) {
                restoreLiveDirectories(rollbackDir)
            }
            RestoreResult.Failure(
                errorCode = e.errorCode,
                message = e.message,
                rolledBack = rollbackPrepared,
                cause = e,
            )
        } catch (t: Throwable) {
            if (rollbackPrepared) {
                restoreLiveDirectories(rollbackDir)
            }
            RestoreResult.Failure(
                errorCode = RestoreErrorCode.TRANSACTION_FAILED,
                message = t.message ?: "Restore transaction failed",
                rolledBack = rollbackPrepared,
                cause = t,
            )
        } finally {
            stagingDir.deleteRecursively()
            rollbackDir.deleteRecursively()
        }
    }

    private data class RemappedProjectFile(
        val oldPath: String,
        val newPath: String,
        val isTrashed: Boolean,
    )

    private data class ValidatedBackup(
        val manifest: BackupManifest,
        val snapshot: DatabaseSnapshot,
        val requiredBytes: Long,
    )

    private fun extractAndValidate(inputStream: InputStream, stagingDir: File): ValidatedBackup {
        stagingDir.mkdirs()
        val canonicalStaging = stagingDir.canonicalPath + File.separator

        var entryCount = 0
        var totalBytes = 0L
        val extractedFileEntries = linkedSetOf<String>()

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw BackupValidationException(
                        RestoreErrorCode.ARCHIVE_TOO_LARGE,
                        "Archive exceeds max entry limit ($MAX_ENTRIES)",
                    )
                }

                val entryName = entry.name
                if (entryName.startsWith("/") || entryName.startsWith("\\") || entryName.contains("..")) {
                    throw BackupValidationException(
                        RestoreErrorCode.ZIP_SLIP_DETECTED,
                        "Zip-slip path traversal detected: $entryName",
                    )
                }

                val destFile = File(stagingDir, entryName)
                val canonicalDest = destFile.canonicalPath
                if (!canonicalDest.startsWith(canonicalStaging)) {
                    throw BackupValidationException(
                        RestoreErrorCode.ZIP_SLIP_DETECTED,
                        "Zip-slip canonical path escape detected: $entryName",
                    )
                }

                if (entry.isDirectory) {
                    destFile.mkdirs()
                } else {
                    if (!extractedFileEntries.add(entryName)) {
                        throw BackupValidationException(
                            RestoreErrorCode.INVALID_ARCHIVE,
                            "Duplicate archive entry detected: $entryName",
                        )
                    }
                    destFile.parentFile?.mkdirs()
                    destFile.outputStream().use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw BackupValidationException(
                                    RestoreErrorCode.ARCHIVE_TOO_LARGE,
                                    "Archive exceeds max uncompressed size limit",
                                )
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val manifestFile = File(stagingDir, MANIFEST_ENTRY)
        if (!manifestFile.exists()) {
            throw BackupValidationException(
                RestoreErrorCode.MISSING_MANIFEST,
                "Backup archive is missing $MANIFEST_ENTRY",
            )
        }

        val manifest = runCatching {
            ArtiumJson.decodeFromString<BackupManifest>(manifestFile.readText())
        }.getOrElse {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Failed to parse $MANIFEST_ENTRY",
                it,
            )
        }

        if (manifest.schemaVersion <= 0) {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Invalid backup schema version: ${manifest.schemaVersion}",
            )
        }
        if (manifest.schemaVersion > ArtiumDatabase.CURRENT_SCHEMA_VERSION) {
            throw BackupValidationException(
                RestoreErrorCode.FUTURE_SCHEMA_UNSUPPORTED,
                "Backup schema version ${manifest.schemaVersion} is newer than supported version ${ArtiumDatabase.CURRENT_SCHEMA_VERSION}",
            )
        }

        if (manifest.totalUncompressedBytes < 0L) {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Invalid negative totalUncompressedBytes: ${manifest.totalUncompressedBytes}",
            )
        }
        val effectiveBytes = maxOf(totalBytes, manifest.totalUncompressedBytes)
        val availableBytes = diskSpaceProvider.availableBytes(storagePaths.filesRoot)
        if (effectiveBytes > Long.MAX_VALUE / 2L || availableBytes / 2L < effectiveBytes) {
            throw BackupValidationException(
                RestoreErrorCode.INSUFFICIENT_DISK_SPACE,
                "Insufficient disk space: required=${if (effectiveBytes > Long.MAX_VALUE / 2L) Long.MAX_VALUE else effectiveBytes * 2L}, available=$availableBytes",
            )
        }
        if (manifest.totalUncompressedBytes == 0L) {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Backup manifest totalUncompressedBytes must be > 0",
            )
        }
        val requiredBytes = effectiveBytes * 2L

        if (DB_SNAPSHOT_ENTRY !in manifest.entryChecksums) {
            throw BackupValidationException(
                RestoreErrorCode.CHECKSUM_MISMATCH,
                "Manifest entryChecksums is missing required entry $DB_SNAPSHOT_ENTRY",
            )
        }
        val extractedNonManifestEntries = extractedFileEntries - MANIFEST_ENTRY
        val unverifiedEntries = extractedNonManifestEntries - manifest.entryChecksums.keys
        if (unverifiedEntries.isNotEmpty()) {
            throw BackupValidationException(
                RestoreErrorCode.CHECKSUM_MISMATCH,
                "Archive contains unverified entries not listed in manifest: ${unverifiedEntries.joinToString()}",
            )
        }

        // Verify SHA-256 checksums for every entry in manifest
        manifest.entryChecksums.forEach { (entryName, expectedHash) ->
            val file = File(stagingDir, entryName)
            if (!file.exists() || !file.isFile || !file.canonicalPath.startsWith(canonicalStaging)) {
                throw BackupValidationException(
                    RestoreErrorCode.CHECKSUM_MISMATCH,
                    "Missing entry listed in manifest: $entryName",
                )
            }
            val (actualHash, _) = sha256AndSize(file)
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                throw BackupValidationException(
                    RestoreErrorCode.CHECKSUM_MISMATCH,
                    "Checksum mismatch for $entryName",
                )
            }
        }

        val snapshotFile = File(stagingDir, DB_SNAPSHOT_ENTRY)
        if (!snapshotFile.exists()) {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Backup archive is missing $DB_SNAPSHOT_ENTRY",
            )
        }

        val snapshot = runCatching {
            ArtiumJson.decodeFromString<DatabaseSnapshot>(snapshotFile.readText())
        }.getOrElse {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Failed to parse $DB_SNAPSHOT_ENTRY",
                it,
            )
        }

        if (snapshot.schemaVersion > ArtiumDatabase.CURRENT_SCHEMA_VERSION) {
            throw BackupValidationException(
                RestoreErrorCode.FUTURE_SCHEMA_UNSUPPORTED,
                "Snapshot schema version ${snapshot.schemaVersion} is newer than supported version ${ArtiumDatabase.CURRENT_SCHEMA_VERSION}",
            )
        }
        if (snapshot.schemaVersion <= 0 || snapshot.schemaVersion != manifest.schemaVersion) {
            throw BackupValidationException(
                RestoreErrorCode.INVALID_ARCHIVE,
                "Snapshot schema version (${snapshot.schemaVersion}) does not match manifest schema version (${manifest.schemaVersion})",
            )
        }

        return ValidatedBackup(
            manifest = manifest,
            snapshot = snapshot,
            requiredBytes = requiredBytes,
        )
    }

    private suspend fun clearAllTablesInFkSafeOrder() {
        database.feedbackDao().deleteAll()
        database.referenceBoardDao().deleteAll()
        database.practiceDao().deleteAllSessionItems()
        database.practiceDao().deleteAllSessions()
        database.assetDao().deleteAllCrossRefs()
        database.assetDao().deleteAllCollections()
        database.curriculumDao().deleteAllStudyEvents()
        database.curriculumDao().deleteAllSkillProgress()
        database.curriculumDao().deleteAllAttempts()
        database.curriculumDao().deleteAllExercises()
        database.curriculumDao().deleteAllLessons()
        database.curriculumDao().deleteAllSkills()
        database.assetDao().deleteAllAssets()
        database.projectDao().deleteAll()
    }

    private suspend fun insertFullSnapshot(snapshot: DatabaseSnapshot) {
        database.curriculumDao().upsertSkills(snapshot.skills)
        database.curriculumDao().upsertLessons(snapshot.lessons)
        database.curriculumDao().upsertExercises(snapshot.exercises)
        database.projectDao().upsertAll(snapshot.projects)
        database.assetDao().upsertAssets(snapshot.assets)
        database.assetDao().upsertCollections(snapshot.collections)
        database.assetDao().upsertCrossRefs(snapshot.collectionAssets)
        database.curriculumDao().upsertAttempts(snapshot.attempts)
        database.curriculumDao().upsertSkillProgressList(snapshot.skillProgress)
        database.practiceDao().upsertSessions(snapshot.sessions)
        database.practiceDao().upsertSessionItems(snapshot.sessionItems)
        database.feedbackDao().upsertAll(snapshot.feedbacks)
        database.curriculumDao().upsertStudyEvents(snapshot.studyEvents)
        database.referenceBoardDao().upsertAll(snapshot.referenceBoards)
    }

    private fun snapshotLiveDirectories(rollbackDir: File) {
        rollbackDir.mkdirs()
        copyDirContents(storagePaths.artworksDir, File(rollbackDir, "artworks"))
        copyDirContents(storagePaths.trashDir, File(rollbackDir, "trash"))
        copyDirContents(storagePaths.assetsDir, File(rollbackDir, "assets"))
        copyDirContents(storagePaths.timelapseDir, File(rollbackDir, "timelapse"))
    }

    private fun clearLiveDirectories() {
        listOf(
            storagePaths.artworksDir,
            storagePaths.trashDir,
            storagePaths.assetsDir,
            storagePaths.timelapseDir,
        ).forEach { dir ->
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun restoreLiveDirectories(rollbackDir: File) {
        clearLiveDirectories()
        copyDirContents(File(rollbackDir, "artworks"), storagePaths.artworksDir)
        copyDirContents(File(rollbackDir, "trash"), storagePaths.trashDir)
        copyDirContents(File(rollbackDir, "assets"), storagePaths.assetsDir)
        copyDirContents(File(rollbackDir, "timelapse"), storagePaths.timelapseDir)
    }

    private fun copyStagedFilesToLive(stagingDir: File, overwriteExisting: Boolean = true) {
        val filesRoot = File(stagingDir, "files")
        if (!filesRoot.exists()) return
        copyDirContents(File(filesRoot, "artworks"), storagePaths.artworksDir, overwriteExisting)
        copyDirContents(File(filesRoot, "trash"), storagePaths.trashDir, overwriteExisting)
        copyDirContents(File(filesRoot, "assets"), storagePaths.assetsDir, overwriteExisting)
        copyDirContents(File(filesRoot, "timelapse"), storagePaths.timelapseDir, overwriteExisting)
    }

    private fun copyDirContents(source: File, target: File, overwrite: Boolean = true) {
        if (!source.exists()) return
        target.mkdirs()
        source.walkTopDown().forEach { file ->
            val relative = file.relativeTo(source).path
            if (relative.isEmpty()) return@forEach
            val dest = File(target, relative)
            if (file.isDirectory) {
                dest.mkdirs()
            } else {
                dest.parentFile?.mkdirs()
                if (overwrite || !dest.exists()) {
                    file.copyTo(dest, overwrite = true)
                }
            }
        }
    }

    private fun collectDirectoryFiles(
        dir: File,
        prefix: String,
        target: MutableMap<String, File>,
    ) {
        if (!dir.exists()) return
        val canonicalRoot = dir.canonicalPath
        dir.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.canonicalPath.removePrefix(canonicalRoot)
                .trimStart(File.separatorChar)
                .replace(File.separatorChar, '/')
            target["$prefix/$rel"] = file
        }
    }

    private fun remapFilePathForKeepBoth(
        originalPath: String,
        newProjectId: String,
        isTrashed: Boolean,
    ): String {
        if (originalPath.isBlank()) return originalPath
        val targetDir = if (isTrashed) storagePaths.trashDir else storagePaths.artworksDir
        val rawExt = File(originalPath).extension
        val safeExt = rawExt.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() } }
        val newName = if (safeExt != null) "$newProjectId.$safeExt" else newProjectId
        val dest = File(targetDir, newName)
        val canonicalTarget = targetDir.canonicalPath + File.separator
        if (!dest.canonicalPath.startsWith(canonicalTarget)) {
            throw BackupValidationException(
                RestoreErrorCode.ZIP_SLIP_DETECTED,
                "Remapped project file path escapes protected directory: ${dest.canonicalPath}",
            )
        }
        return dest.absolutePath
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
    }

    private fun writeZipFileEntry(zos: ZipOutputStream, name: String, file: File) {
        zos.putNextEntry(ZipEntry(name))
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                zos.write(buffer, 0, read)
            }
        }
        zos.closeEntry()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun sha256AndSize(file: File): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                total += read
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return hex to total
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() = delegate.flush()
    }

    companion object {
        const val MANIFEST_ENTRY = "manifest.json"
        const val DB_SNAPSHOT_ENTRY = "db_snapshot.json"
        const val MAX_ENTRIES = 10_000
        const val MAX_UNCOMPRESSED_BYTES = 2L * 1024 * 1024 * 1024 // 2 GB
    }
}
