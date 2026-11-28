package com.pashkite.artium.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.backup.BackupRepositoryImpl
import com.pashkite.artium.core.data.backup.DiskSpaceProvider
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumStoragePaths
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
}
