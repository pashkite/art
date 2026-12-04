package com.pashkite.artium.feature.settings

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.BackupManifest
import com.pashkite.artium.core.model.BackupResult
import com.pashkite.artium.core.model.RestoreConflictStrategy
import com.pashkite.artium.core.model.RestorePreview
import com.pashkite.artium.core.model.RestoreResult
import com.pashkite.artium.core.model.repository.BackupRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
class DriveBackupTest {

    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** Writes a recognisable payload, or fails when asked to. */
    private class FakeBackups(var fail: Boolean = false) : BackupRepository {
        var calls = 0
        override suspend fun createBackup(outputStream: OutputStream, includeTimelapse: Boolean): BackupResult {
            calls++
            if (fail) return BackupResult.Failure("디스크 오류")
            val bytes = "ZIP-$calls".toByteArray()
            outputStream.write(bytes)
            return BackupResult.Success(
                BackupManifest(schemaVersion = 1, appVersion = "t", createdAtMs = 0L, projectCount = 2, assetCount = 0, totalUncompressedBytes = 0L, entryChecksums = emptyMap()),
                bytes.size.toLong(),
            )
        }
        override suspend fun inspectBackup(inputStream: InputStream): Result<RestorePreview> = Result.failure(UnsupportedOperationException())
        override suspend fun restoreBackup(inputStream: InputStream, strategy: RestoreConflictStrategy): RestoreResult =
            throw UnsupportedOperationException()
    }

    @Test
    fun linkStore_roundTrips_andDecidesWhenAutoBackupIsDue() {
        val store = DriveBackupStore(File(ctx.filesDir, "t_link.txt"))
        assertThat(store.load().isLinked).isFalse()
        store.save(DriveBackupLink(uri = "content://x/y", autoBackup = true, lastBackupAtMs = 1000L, lastError = "a\nb"))
        val l = store.load()
        assertThat(l.uri).isEqualTo("content://x/y")
        assertThat(l.lastError).isEqualTo("a b")
        assertThat(l.isAutoBackupDue(1000L + DriveBackupLink.AUTO_INTERVAL_MS - 1)).isFalse()
        assertThat(l.isAutoBackupDue(1000L + DriveBackupLink.AUTO_INTERVAL_MS)).isTrue()
        assertThat(l.copy(autoBackup = false).isAutoBackupDue(Long.MAX_VALUE)).isFalse()
        assertThat(DriveBackupLink(uri = null).isAutoBackupDue(Long.MAX_VALUE)).isFalse()
    }

    @Test
    fun backupOverwritesTheLinkedFile_recordsTheTime_andOnlyRunsWhenDue() = runTest {
        val target = File(ctx.cacheDir, "drive_backup.zip").apply { writeText("OLD-AND-LONGER-CONTENT") }
        val store = DriveBackupStore.forContext(ctx)
        store.save(DriveBackupLink(uri = Uri.fromFile(target).toString()))
        val repo = FakeBackups()
        // Stands in for the Drive provider: "wt" opens the file truncated.
        val open: (Uri) -> java.io.OutputStream? = { u -> java.io.FileOutputStream(File(u.path!!), false) }

        val msg = DriveBackupRunner.backupNow(ctx, repo, nowMs = 5_000L, openOutput = open)
        assertThat(msg).contains("구글 드라이브에 백업했습니다")
        assertThat(target.readText()).isEqualTo("ZIP-1") // truncated, not appended
        assertThat(store.load().lastBackupAtMs).isEqualTo(5_000L)

        // Not due yet: nothing runs.
        assertThat(DriveBackupRunner.backupIfDue(ctx, repo, nowMs = 5_000L + 1000L, openOutput = open)).isNull()
        assertThat(repo.calls).isEqualTo(1)
        // Due: runs again.
        assertThat(DriveBackupRunner.backupIfDue(ctx, repo, nowMs = 5_000L + DriveBackupLink.AUTO_INTERVAL_MS, openOutput = open)).isNotNull()
        assertThat(target.readText()).isEqualTo("ZIP-2")

        // A failure is reported and kept, and the last good time stays.
        repo.fail = true
        val failMsg = DriveBackupRunner.backupNow(ctx, repo, nowMs = 9_999_999L, openOutput = open)
        assertThat(failMsg).contains("실패")
        assertThat(store.load().lastError).isEqualTo("디스크 오류")
        assertThat(store.load().lastBackupAtMs).isEqualTo(5_000L + DriveBackupLink.AUTO_INTERVAL_MS)
    }

    @Test
    fun backupWithoutALink_saysSo() = runTest {
        DriveBackupStore.forContext(ctx).save(DriveBackupLink(uri = null))
        assertThat(DriveBackupRunner.backupNow(ctx, FakeBackups())).contains("연결되어 있지 않습니다")
    }
}
