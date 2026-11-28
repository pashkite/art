package com.pashkite.artium.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.backup.BackupRepositoryImpl
import com.pashkite.artium.core.data.backup.DatabaseSnapshot
import com.pashkite.artium.core.data.backup.DiskSpaceProvider
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumStoragePaths
import com.pashkite.artium.core.data.local.entity.ProjectEntity
import com.pashkite.artium.core.data.local.entity.SkillEntity
import com.pashkite.artium.core.data.local.entity.SkillProgressEntity
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.data.security.JvmAesGcmSecretCipher
import com.pashkite.artium.core.data.security.SecretStoreImpl
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BackupManifest
import com.pashkite.artium.core.model.BackupResult
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.RestoreConflictStrategy
import com.pashkite.artium.core.model.RestoreErrorCode
import com.pashkite.artium.core.model.RestoreResult
import com.pashkite.artium.core.model.SecretKey
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: ArtiumDatabase
    private lateinit var storagePaths: ArtiumStoragePaths
    private var availableDiskBytes: Long = 100L * 1024 * 1024

    private val clock = object : ClockProvider {
        override fun nowMillis(): Long = 1_700_000_000_000L
        override fun zoneId(): ZoneId = ZoneId.of("UTC")
    }

    private val diskSpaceProvider = object : DiskSpaceProvider {
        override fun availableBytes(path: File): Long = availableDiskBytes
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ArtiumDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storagePaths = ArtiumStoragePaths(
            filesRoot = tempFolder.newFolder("files"),
            cacheRoot = tempFolder.newFolder("cache"),
            noBackupRoot = tempFolder.newFolder("nobackup"),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createRepo(preCommitHook: (suspend () -> Unit)? = null): BackupRepositoryImpl =
        BackupRepositoryImpl(
            database = db,
            storagePaths = storagePaths,
            clockProvider = clock,
            diskSpaceProvider = diskSpaceProvider,
            preCommitHook = preCommitHook,
        )

    private suspend fun seedProject(id: String, name: String, content: String): Pair<Project, File> {
        val file = File(storagePaths.artworksDir, "$id.artium").apply { writeText(content) }
        val project = Project(
            id = id,
            name = name,
            type = ProjectType.FREE_DRAWING,
            widthPx = 2048,
            heightPx = 2048,
            filePath = file.absolutePath,
            createdAtMs = 1000L,
            updatedAtMs = 2000L,
        )
        db.projectDao().upsert(project.toEntity())
        return project to file
    }

    @Test
    fun createBackup_excludesSecrets_andContainsValidManifestAndChecksums() = runTest {
        val secretStore = SecretStoreImpl(storagePaths.secretsFile, JvmAesGcmSecretCipher())
        secretStore.putSecret(SecretKey.AI_PROVIDER_API_KEY, "sk-never-export-this")
        seedProject("proj-1", "작품 A", "artwork-bytes-A")

        val out = ByteArrayOutputStream()
        val result = createRepo().createBackup(out)
        assertThat(result).isInstanceOf(BackupResult.Success::class.java)
        val success = result as BackupResult.Success
        assertThat(success.manifest.schemaVersion).isEqualTo(1)
        assertThat(success.manifest.excludesSecrets).isTrue()
        assertThat(success.manifest.projectCount).isEqualTo(1)

        // Inspect raw ZIP entries to guarantee secrets are completely absent
        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames += entry.name
                val content = zis.readBytes().decodeToString()
                assertThat(content).doesNotContain("sk-never-export-this")
                entry = zis.nextEntry
            }
        }
        assertThat(entryNames).contains(BackupRepositoryImpl.MANIFEST_ENTRY)
        assertThat(entryNames).contains(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY)
        assertThat(entryNames).contains("files/artworks/proj-1.artium")
        assertThat(entryNames.none { it.contains("secret", ignoreCase = true) }).isTrue()
    }

    @Test
    fun restoreStrategies_keepBoth_mergeById_andReplace_workCorrectly() = runTest {
        // Create backup containing proj-1 ("백업 작품 1") and proj-2 ("백업 작품 2")
        seedProject("proj-1", "백업 작품 1", "backup-content-1")
        seedProject("proj-2", "백업 작품 2", "backup-content-2")
        val backupBytes = ByteArrayOutputStream().also { out ->
            assertThat(createRepo().createBackup(out)).isInstanceOf(BackupResult.Success::class.java)
        }.toByteArray()

        // Mutate live state: modify proj-1, delete proj-2, add proj-live
        db.projectDao().deleteAll()
        storagePaths.artworksDir.listFiles()?.forEach { it.deleteRecursively() }
        seedProject("proj-1", "현재 작품 1", "live-content-1")
        seedProject("proj-live", "현재 전용 작품", "live-only")

        // Preview detects conflict on proj-1
        val preview = createRepo().inspectBackup(ByteArrayInputStream(backupBytes)).getOrThrow()
        assertThat(preview.conflictingProjectIds).containsExactly("proj-1")
        assertThat(preview.incomingProjects).isEqualTo(2)

        // 1. MERGE_BY_ID: keeps existing proj-1 and proj-live, adds proj-2
        val mergeResult = createRepo().restoreBackup(
            ByteArrayInputStream(backupBytes),
            RestoreConflictStrategy.MERGE_BY_ID,
        )
        assertThat(mergeResult).isInstanceOf(RestoreResult.Success::class.java)
        assertThat(db.projectDao().getById("proj-1")?.name).isEqualTo("현재 작품 1")
        assertThat(db.projectDao().getById("proj-2")?.name).isEqualTo("백업 작품 2")
        assertThat(db.projectDao().getById("proj-live")?.name).isEqualTo("현재 전용 작품")

        // 2. KEEP_BOTH: remaps conflicting proj-1 & proj-2 to new UUIDs, preserving existing rows
        val keepBothResult = createRepo().restoreBackup(
            ByteArrayInputStream(backupBytes),
            RestoreConflictStrategy.KEEP_BOTH,
        )
        assertThat(keepBothResult).isInstanceOf(RestoreResult.Success::class.java)
        val keepSuccess = keepBothResult as RestoreResult.Success
        assertThat(keepSuccess.remappedProjectIds).containsKey("proj-1")
        assertThat(db.projectDao().getAllOnce()).hasSize(5) // 3 existing + 2 remapped copies

        // 3. REPLACE: replaces entire live DB and files with backup snapshot
        val replaceResult = createRepo().restoreBackup(
            ByteArrayInputStream(backupBytes),
            RestoreConflictStrategy.REPLACE,
        )
        assertThat(replaceResult).isInstanceOf(RestoreResult.Success::class.java)
        val allAfterReplace = db.projectDao().getAllOnce()
        assertThat(allAfterReplace.map { it.id }).containsExactly("proj-1", "proj-2")
        assertThat(db.projectDao().getById("proj-1")?.name).isEqualTo("백업 작품 1")
    }

    @Test
    fun securityAndFailureCases_zipSlip_checksumMismatch_futureSchema_lowDisk_andAtomicRollback() = runTest {
        // Seed live data and create a valid backup first
        val (_, liveFile) = seedProject("proj-live", "원본 작품", "original-live-bytes")
        val validBackupBytes = ByteArrayOutputStream().also { out ->
            assertThat(createRepo().createBackup(out)).isInstanceOf(BackupResult.Success::class.java)
        }.toByteArray()

        // 1. Zip-slip archive rejected
        val zipSlipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../../evil.txt"))
                zos.write("pwned".encodeToByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val zipSlipRes = createRepo().restoreBackup(ByteArrayInputStream(zipSlipBytes), RestoreConflictStrategy.REPLACE)
        assertThat(zipSlipRes).isInstanceOf(RestoreResult.Failure::class.java)
        assertThat((zipSlipRes as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.ZIP_SLIP_DETECTED)

        // 2. Future schemaVersion rejected
        val futureSchemaBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                val futureManifest = BackupManifest(
                    schemaVersion = 999,
                    appVersion = "9.9.9",
                    createdAtMs = 1000L,
                    projectCount = 0,
                    assetCount = 0,
                    totalUncompressedBytes = 10L,
                    entryChecksums = emptyMap(),
                )
                zos.putNextEntry(ZipEntry(BackupRepositoryImpl.MANIFEST_ENTRY))
                zos.write(ArtiumJson.encodeToString(futureManifest).encodeToByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val futureRes = createRepo().restoreBackup(ByteArrayInputStream(futureSchemaBytes), RestoreConflictStrategy.REPLACE)
        assertThat((futureRes as RestoreResult.Failure).errorCode)
            .isEqualTo(RestoreErrorCode.FUTURE_SCHEMA_UNSUPPORTED)

        // 3. Tampered checksum rejected
        val tamperedBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                ZipInputStream(ByteArrayInputStream(validBackupBytes)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val data = zis.readBytes()
                        zos.putNextEntry(ZipEntry(entry.name))
                        if (entry.name == BackupRepositoryImpl.DB_SNAPSHOT_ENTRY) {
                            zos.write(data + " ".encodeToByteArray()) // tamper
                        } else {
                            zos.write(data)
                        }
                        zos.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        }.toByteArray()
        val tamperRes = createRepo().restoreBackup(ByteArrayInputStream(tamperedBytes), RestoreConflictStrategy.REPLACE)
        assertThat((tamperRes as RestoreResult.Failure).errorCode)
            .isEqualTo(RestoreErrorCode.CHECKSUM_MISMATCH)

        // 4. Low disk space rejected
        availableDiskBytes = 1L
        val lowDiskRes = createRepo().restoreBackup(ByteArrayInputStream(validBackupBytes), RestoreConflictStrategy.REPLACE)
        assertThat((lowDiskRes as RestoreResult.Failure).errorCode)
            .isEqualTo(RestoreErrorCode.INSUFFICIENT_DISK_SPACE)
        availableDiskBytes = 100L * 1024 * 1024

        // 5. Mid-restore fault injection triggers full atomic rollback of DB & files
        // Modify live project so we can prove REPLACE rolled back cleanly
        liveFile.writeText("updated-live-bytes-before-crash")
        db.projectDao().upsert(
            Project(
                id = "proj-before-crash",
                name = "충돌 전 유지되어야 할 작품",
                type = ProjectType.FREE_DRAWING,
                widthPx = 1024,
                heightPx = 1024,
                filePath = liveFile.absolutePath,
                createdAtMs = 5000L,
                updatedAtMs = 5000L,
            ).toEntity(),
        )

        val failingRepo = createRepo(preCommitHook = { throw IllegalStateException("Simulated disk/commit crash") })
        val rollbackRes = failingRepo.restoreBackup(
            ByteArrayInputStream(validBackupBytes),
            RestoreConflictStrategy.REPLACE,
        )
        assertThat(rollbackRes).isInstanceOf(RestoreResult.Failure::class.java)
        val failure = rollbackRes as RestoreResult.Failure
        assertThat(failure.errorCode).isEqualTo(RestoreErrorCode.TRANSACTION_FAILED)
        assertThat(failure.rolledBack).isTrue()

        // Verify DB and artwork file were 100% rolled back to pre-restore state
        assertThat(db.projectDao().getById("proj-before-crash")).isNotNull()
        assertThat(liveFile.exists()).isTrue()
        assertThat(liveFile.readText()).isEqualTo("updated-live-bytes-before-crash")
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun buildCustomZip(manifest: BackupManifest, entries: Map<String, ByteArray>): ByteArray =
        ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry(BackupRepositoryImpl.MANIFEST_ENTRY))
                zos.write(ArtiumJson.encodeToString(manifest).encodeToByteArray())
                zos.closeEntry()
                entries.forEach { (name, data) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
            }
        }.toByteArray()

    @Test
    fun keepBoth_confinesUntrustedProjectFilePathsToProtectedDirs() = runTest {
        seedProject("proj-conflict", "기존 활성 작품", "existing-active")
        val existingTrashFile = File(storagePaths.trashDir, "proj-trash-conflict.artium").apply {
            writeText("existing-trash")
        }
        db.projectDao().upsert(
            ProjectEntity(
                id = "proj-trash-conflict",
                name = "기존 휴지통 작품",
                type = ProjectType.FREE_DRAWING.name,
                widthPx = 1024,
                heightPx = 1024,
                dpi = 300,
                filePath = existingTrashFile.absolutePath,
                thumbnailPath = null,
                timelapseEnabled = true,
                timelapseLogPath = null,
                tagsJson = "[]",
                tagsText = "",
                createdAtMs = 1000L,
                updatedAtMs = 1200L,
                deletedAtMs = 1500L,
            ),
        )

        val escapeDir = tempFolder.newFolder("escape_target")
        val activePayload = "payload-active".encodeToByteArray()
        val trashPayload = "payload-trash".encodeToByteArray()
        val snapshot = DatabaseSnapshot(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            projects = listOf(
                ProjectEntity(
                    id = "proj-conflict",
                    name = "외부 경로 활성 작품",
                    type = ProjectType.FREE_DRAWING.name,
                    widthPx = 1024,
                    heightPx = 1024,
                    dpi = 300,
                    filePath = File(escapeDir, "evil.artium").absolutePath,
                    thumbnailPath = null,
                    timelapseEnabled = true,
                    timelapseLogPath = null,
                    tagsJson = "[]",
                    tagsText = "",
                    createdAtMs = 1000L,
                    updatedAtMs = 2000L,
                    deletedAtMs = null,
                ),
                ProjectEntity(
                    id = "proj-trash-conflict",
                    name = "외부 경로 휴지통 작품",
                    type = ProjectType.FREE_DRAWING.name,
                    widthPx = 1024,
                    heightPx = 1024,
                    dpi = 300,
                    filePath = File(storagePaths.noBackupRoot, "payload.artium").absolutePath,
                    thumbnailPath = null,
                    timelapseEnabled = true,
                    timelapseLogPath = null,
                    tagsJson = "[]",
                    tagsText = "",
                    createdAtMs = 1000L,
                    updatedAtMs = 2000L,
                    deletedAtMs = 1500L,
                ),
            ),
        )
        val snapshotBytes = ArtiumJson.encodeToString(snapshot).encodeToByteArray()
        val entries = linkedMapOf(
            BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to snapshotBytes,
            "files/artworks/evil.artium" to activePayload,
            "files/trash/payload.artium" to trashPayload,
        )
        val manifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 2,
            assetCount = 0,
            totalUncompressedBytes = entries.values.sumOf { it.size.toLong() },
            entryChecksums = entries.mapValues { (_, bytes) -> sha256Hex(bytes) },
        )
        val zipBytes = buildCustomZip(manifest, entries)

        val result = createRepo().restoreBackup(
            ByteArrayInputStream(zipBytes),
            RestoreConflictStrategy.KEEP_BOTH,
        )
        assertThat(result).isInstanceOf(RestoreResult.Success::class.java)
        val success = result as RestoreResult.Success

        // Untrusted escape targets must remain untouched
        assertThat(escapeDir.listFiles().orEmpty()).isEmpty()
        assertThat(storagePaths.noBackupRoot.listFiles().orEmpty().filter { it.extension == "artium" }).isEmpty()

        val remappedActiveId = success.remappedProjectIds["proj-conflict"]!!
        val remappedTrashId = success.remappedProjectIds["proj-trash-conflict"]!!
        val remappedActive = db.projectDao().getById(remappedActiveId)!!
        val remappedTrash = db.projectDao().getById(remappedTrashId)!!

        val activeDest = File(remappedActive.filePath)
        val trashDest = File(remappedTrash.filePath)
        assertThat(activeDest.canonicalPath).startsWith(storagePaths.artworksDir.canonicalPath + File.separator)
        assertThat(trashDest.canonicalPath).startsWith(storagePaths.trashDir.canonicalPath + File.separator)
        assertThat(activeDest.readText()).isEqualTo("payload-active")
        assertThat(trashDest.readText()).isEqualTo("payload-trash")
    }

    @Test
    fun restoreBackup_rejectsEmptyChecksums_andUnverifiedExtraFiles() = runTest {
        val snapshotBytes = ArtiumJson.encodeToString(
            DatabaseSnapshot(schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION),
        ).encodeToByteArray()

        // Subcase A: empty entryChecksums must be rejected with CHECKSUM_MISMATCH
        val evilPayload = "unverified-evil".encodeToByteArray()
        val emptyChecksumManifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = (snapshotBytes.size + evilPayload.size).toLong(),
            entryChecksums = emptyMap(),
        )
        val emptyChecksumZip = buildCustomZip(
            emptyChecksumManifest,
            linkedMapOf(
                BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to snapshotBytes,
                "files/artworks/evil.artium" to evilPayload,
            ),
        )
        val resA = createRepo().restoreBackup(
            ByteArrayInputStream(emptyChecksumZip),
            RestoreConflictStrategy.REPLACE,
        )
        assertThat(resA).isInstanceOf(RestoreResult.Failure::class.java)
        assertThat((resA as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.CHECKSUM_MISMATCH)
        assertThat(File(storagePaths.artworksDir, "evil.artium").exists()).isFalse()

        // Subcase B: db_snapshot.json hashed, but extra files/artworks/unverified.artium omitted from entryChecksums
        val extraPayload = "extra-unverified".encodeToByteArray()
        val partialChecksumManifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = (snapshotBytes.size + extraPayload.size).toLong(),
            entryChecksums = mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to sha256Hex(snapshotBytes)),
        )
        val partialChecksumZip = buildCustomZip(
            partialChecksumManifest,
            linkedMapOf(
                BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to snapshotBytes,
                "files/artworks/unverified.artium" to extraPayload,
            ),
        )
        val resB = createRepo().restoreBackup(
            ByteArrayInputStream(partialChecksumZip),
            RestoreConflictStrategy.REPLACE,
        )
        assertThat(resB).isInstanceOf(RestoreResult.Failure::class.java)
        assertThat((resB as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.CHECKSUM_MISMATCH)
        assertThat(File(storagePaths.artworksDir, "unverified.artium").exists()).isFalse()
    }

    @Test
    fun restoreBackup_rejectsInvalidUncompressedBytes_andMismatchedOrFutureSnapshotSchema() = runTest {
        val validSnapshotBytes = ArtiumJson.encodeToString(
            DatabaseSnapshot(schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION),
        ).encodeToByteArray()
        val validChecksums = mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to sha256Hex(validSnapshotBytes))

        // Subcase A: totalUncompressedBytes = 0L with availableDiskBytes = 1L -> INSUFFICIENT_DISK_SPACE
        val zeroBytesManifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = 0L,
            entryChecksums = validChecksums,
        )
        val zeroBytesZip = buildCustomZip(
            zeroBytesManifest,
            mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to validSnapshotBytes),
        )
        availableDiskBytes = 1L
        val resA = createRepo().restoreBackup(ByteArrayInputStream(zeroBytesZip), RestoreConflictStrategy.REPLACE)
        assertThat((resA as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.INSUFFICIENT_DISK_SPACE)

        // Subcase B: totalUncompressedBytes = 0L with ample disk -> INVALID_ARCHIVE
        availableDiskBytes = 100L * 1024 * 1024
        val resB = createRepo().restoreBackup(ByteArrayInputStream(zeroBytesZip), RestoreConflictStrategy.REPLACE)
        assertThat((resB as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.INVALID_ARCHIVE)

        // Subcase C: totalUncompressedBytes = Long.MAX_VALUE -> INSUFFICIENT_DISK_SPACE (no Long overflow)
        val overflowManifest = zeroBytesManifest.copy(totalUncompressedBytes = Long.MAX_VALUE)
        val overflowZip = buildCustomZip(
            overflowManifest,
            mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to validSnapshotBytes),
        )
        val resC = createRepo().restoreBackup(ByteArrayInputStream(overflowZip), RestoreConflictStrategy.REPLACE)
        assertThat((resC as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.INSUFFICIENT_DISK_SPACE)

        // Subcase D: manifest.schemaVersion = 1, snapshot.schemaVersion = 99 -> FUTURE_SCHEMA_UNSUPPORTED
        val futureSnapBytes = ArtiumJson.encodeToString(
            DatabaseSnapshot(schemaVersion = 99),
        ).encodeToByteArray()
        val futureSnapManifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = futureSnapBytes.size.toLong(),
            entryChecksums = mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to sha256Hex(futureSnapBytes)),
        )
        val futureSnapZip = buildCustomZip(
            futureSnapManifest,
            mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to futureSnapBytes),
        )
        val resD = createRepo().restoreBackup(ByteArrayInputStream(futureSnapZip), RestoreConflictStrategy.REPLACE)
        assertThat((resD as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.FUTURE_SCHEMA_UNSUPPORTED)

        // Subcase E: manifest.schemaVersion = 1, snapshot.schemaVersion = 0 -> INVALID_ARCHIVE
        val zeroSnapBytes = ArtiumJson.encodeToString(
            DatabaseSnapshot(schemaVersion = 0),
        ).encodeToByteArray()
        val zeroSnapManifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 2000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = zeroSnapBytes.size.toLong(),
            entryChecksums = mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to sha256Hex(zeroSnapBytes)),
        )
        val zeroSnapZip = buildCustomZip(
            zeroSnapManifest,
            mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to zeroSnapBytes),
        )
        val resE = createRepo().restoreBackup(ByteArrayInputStream(zeroSnapZip), RestoreConflictStrategy.REPLACE)
        assertThat((resE as RestoreResult.Failure).errorCode).isEqualTo(RestoreErrorCode.INVALID_ARCHIVE)
    }

    @Test
    fun keepBoth_preservesNewerLocalSkillProgress() = runTest {
        val skill = SkillEntity(
            id = "SK-01",
            name = "직선 제어",
            category = "FOUNDATION",
            description = "기초 선",
        )
        val newerLocalProgress = SkillProgressEntity(
            skillId = "SK-01",
            level = "PROFICIENT",
            attemptCount = 10,
            lastPracticedAtMs = 5000L,
            reviewDueAtMs = 9000L,
            intervalDays = 7,
            updatedAtMs = 5000L,
        )
        db.curriculumDao().upsertSkills(listOf(skill))
        db.curriculumDao().upsertSkillProgressList(listOf(newerLocalProgress))

        val olderBackupProgress = SkillProgressEntity(
            skillId = "SK-01",
            level = "NOVICE",
            attemptCount = 1,
            lastPracticedAtMs = 1000L,
            reviewDueAtMs = 2000L,
            intervalDays = 1,
            updatedAtMs = 1000L,
        )
        val snapshotBytes = ArtiumJson.encodeToString(
            DatabaseSnapshot(
                schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
                skills = listOf(skill),
                skillProgress = listOf(olderBackupProgress),
            ),
        ).encodeToByteArray()
        val manifest = BackupManifest(
            schemaVersion = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0-rc",
            createdAtMs = 1000L,
            projectCount = 0,
            assetCount = 0,
            totalUncompressedBytes = snapshotBytes.size.toLong(),
            entryChecksums = mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to sha256Hex(snapshotBytes)),
        )
        val backupZip = buildCustomZip(
            manifest,
            mapOf(BackupRepositoryImpl.DB_SNAPSHOT_ENTRY to snapshotBytes),
        )

        val result = createRepo().restoreBackup(
            ByteArrayInputStream(backupZip),
            RestoreConflictStrategy.KEEP_BOTH,
        )
        assertThat(result).isInstanceOf(RestoreResult.Success::class.java)

        val preserved = db.curriculumDao().getAllSkillProgressOnce().single { it.skillId == "SK-01" }
        assertThat(preserved.level).isEqualTo("PROFICIENT")
        assertThat(preserved.attemptCount).isEqualTo(10)
        assertThat(preserved.updatedAtMs).isEqualTo(5000L)
    }
}
