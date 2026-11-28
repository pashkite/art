package com.pashkite.artium.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.ArtiumStoragePaths
import com.pashkite.artium.core.data.repository.ProjectRepositoryImpl
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.TimeUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectTrashAndCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: ArtiumDatabase
    private lateinit var storagePaths: ArtiumStoragePaths
    private lateinit var repo: ProjectRepositoryImpl
    private var nowMs: Long = 1_700_000_000_000L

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
        val clock = object : ClockProvider {
            override fun nowMillis(): Long = nowMs
            override fun zoneId(): ZoneId = ZoneId.of("UTC")
        }
        repo = ProjectRepositoryImpl(db.projectDao(), storagePaths, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun softDelete_restore_30DayPurge_andCacheClearIsolation() = runTest {
        val activeFile = File(storagePaths.artworksDir, "active.artium").apply { writeText("active-data") }
        val recentTrashFile = File(storagePaths.artworksDir, "recent.artium").apply { writeText("recent-trash") }
        val expiredTrashFile = File(storagePaths.artworksDir, "expired.artium").apply { writeText("expired-trash") }
        val cacheFile = File(storagePaths.appCacheDir, "thumb_cache.bin").apply { writeBytes(ByteArray(1024) { 7 }) }

        val activeProject = Project(
            id = "p-active",
            name = "활성 작품",
            type = ProjectType.FREE_DRAWING,
            widthPx = 2048,
            heightPx = 2048,
            filePath = activeFile.absolutePath,
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
        )
        val recentTrashedProject = activeProject.copy(
            id = "p-recent-trash",
            name = "29일 전 삭제 작품",
            filePath = recentTrashFile.absolutePath,
        )
        val expiredTrashedProject = activeProject.copy(
            id = "p-expired-trash",
            name = "31일 전 삭제 작품",
            filePath = expiredTrashFile.absolutePath,
        )

        repo.upsert(activeProject)
        repo.upsert(recentTrashedProject)
        repo.upsert(expiredTrashedProject)

        // Soft delete
        repo.softDelete(recentTrashedProject.id, nowMs - 29L * TimeUtils.MILLIS_PER_DAY)
        repo.softDelete(expiredTrashedProject.id, nowMs - 31L * TimeUtils.MILLIS_PER_DAY)

        assertThat(repo.observeActiveProjects().first().map { it.id }).containsExactly("p-active")
        assertThat(repo.observeTrashedProjects().first().map { it.id })
            .containsExactly("p-recent-trash", "p-expired-trash")

        // clearCache() must ONLY delete appCacheDir and NEVER delete artworks or trash!
        val freed = repo.clearCache()
        assertThat(freed).isEqualTo(1024L)
        assertThat(cacheFile.exists()).isFalse()
        assertThat(activeFile.exists()).isTrue()
        assertThat(recentTrashFile.exists()).isTrue()
        assertThat(expiredTrashFile.exists()).isTrue()

        // purgeExpiredTrash() removes >30-day items only
        val purgedCount = repo.purgeExpiredTrash(nowMs = nowMs, retentionDays = 30)
        assertThat(purgedCount).isEqualTo(1)
        assertThat(repo.getById("p-expired-trash")).isNull()
        assertThat(expiredTrashFile.exists()).isFalse()
        assertThat(repo.getById("p-recent-trash")).isNotNull()
        assertThat(recentTrashFile.exists()).isTrue()

        // restoreFromTrash() moves item back to active list
        repo.restoreFromTrash("p-recent-trash")
        assertThat(repo.observeActiveProjects().first().map { it.id })
            .containsExactly("p-active", "p-recent-trash")
        assertThat(repo.observeTrashedProjects().first()).isEmpty()
    }

    @Test
    fun clearCache_neverDeletesProtectedArtworkWhenCacheOverlapsOrContainsSymlink() = runTest {
        val protectedArtwork = File(storagePaths.artworksDir, "precious.artium").apply {
            writeText("precious-artwork-content")
        }
        val normalCacheFile = File(storagePaths.appCacheDir, "preview.tmp").apply {
            writeBytes(ByteArray(512) { 3 })
        }
        val symlinkInCache = File(storagePaths.appCacheDir, "linked_artwork.artium").toPath()
        Files.createSymbolicLink(symlinkInCache, protectedArtwork.toPath())

        val freed = repo.clearCache()
        assertThat(freed).isEqualTo(512L)
        assertThat(normalCacheFile.exists()).isFalse()
        assertThat(protectedArtwork.exists()).isTrue()
        assertThat(protectedArtwork.readText()).isEqualTo("precious-artwork-content")

        // Also verify overlapping root configuration never deletes protected artwork directory
        val overlappingPaths = ArtiumStoragePaths(
            filesRoot = storagePaths.filesRoot,
            cacheRoot = storagePaths.filesRoot,
            noBackupRoot = storagePaths.noBackupRoot,
        )
        val clock = object : ClockProvider {
            override fun nowMillis(): Long = nowMs
            override fun zoneId(): ZoneId = ZoneId.of("UTC")
        }
        val overlappingRepo = ProjectRepositoryImpl(db.projectDao(), overlappingPaths, clock)
        assertThat(overlappingRepo.clearCache()).isEqualTo(0L)
        assertThat(protectedArtwork.exists()).isTrue()
        assertThat(protectedArtwork.readText()).isEqualTo("precious-artwork-content")
    }
}
