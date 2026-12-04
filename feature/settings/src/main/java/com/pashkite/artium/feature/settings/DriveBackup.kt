package com.pashkite.artium.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pashkite.artium.core.model.BackupResult
import com.pashkite.artium.core.model.repository.BackupRepository
import java.io.File

/**
 * Where the Google Drive backup goes and when it last ran.
 *
 * The link is a file the user picks in Google Drive through Android's file picker (Storage Access
 * Framework, provided by the Google Drive app). The app keeps a persistable read/write permission to
 * that one file and overwrites it with a fresh backup ZIP. No Google account sign-in, API key or
 * server is involved in the app itself; the Drive app uploads the file.
 */
data class DriveBackupLink(
    val uri: String?,
    val autoBackup: Boolean = true,
    val lastBackupAtMs: Long = 0L,
    val lastError: String? = null,
) {
    val isLinked: Boolean get() = uri != null

    /** Automatic backup is due when linked, enabled and the last one is older than [intervalMs]. */
    fun isAutoBackupDue(nowMs: Long, intervalMs: Long = AUTO_INTERVAL_MS): Boolean =
        isLinked && autoBackup && nowMs - lastBackupAtMs >= intervalMs

    companion object {
        /** At most one automatic backup every 6 hours (when the app goes to the background). */
        const val AUTO_INTERVAL_MS: Long = 6L * 60 * 60 * 1000
    }
}

/** Stores [DriveBackupLink] as a few lines in app-private storage. */
class DriveBackupStore(private val file: File) {
    fun load(): DriveBackupLink {
        if (!file.exists()) return DriveBackupLink(uri = null)
        val map = file.readLines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()
        return DriveBackupLink(
            uri = map["uri"]?.takeIf { it.isNotBlank() },
            autoBackup = map["auto"]?.toBooleanStrictOrNull() ?: true,
            lastBackupAtMs = map["last"]?.toLongOrNull() ?: 0L,
            lastError = map["error"]?.takeIf { it.isNotBlank() },
        )
    }

    fun save(link: DriveBackupLink) {
        file.parentFile?.mkdirs()
        val text = buildString {
            appendLine("uri=${link.uri.orEmpty()}")
            appendLine("auto=${link.autoBackup}")
            appendLine("last=${link.lastBackupAtMs}")
            appendLine("error=${link.lastError.orEmpty().replace('\n', ' ')}")
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        fun forContext(context: Context) = DriveBackupStore(File(context.filesDir, "drive_backup_link.txt"))
    }
}

object DriveBackupRunner {
    /** Keeps read/write access to the picked Drive file across restarts. */
    fun takePermission(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
    }

    /**
     * Writes a full backup ZIP over the linked Drive file ("wt" = truncate) and records the result.
     * Returns a Korean status message.
     */
    suspend fun backupNow(
        context: Context,
        backupRepository: BackupRepository,
        nowMs: Long = System.currentTimeMillis(),
        openOutput: (Uri) -> java.io.OutputStream? = { context.contentResolver.openOutputStream(it, "wt") },
    ): String {
        val store = DriveBackupStore.forContext(context)
        val link = store.load()
        val uri = link.uri?.let(Uri::parse) ?: return "구글 드라이브 백업 파일이 연결되어 있지 않습니다."
        val result = runCatching {
            openOutput(uri)?.use { out ->
                backupRepository.createBackup(out, includeTimelapse = false)
            } ?: error("드라이브 파일을 열 수 없습니다. 연결을 다시 해 주세요.")
        }
        val msg: String
        val updated = when (val r = result.getOrNull()) {
            is BackupResult.Success -> {
                msg = "구글 드라이브에 백업했습니다 (프로젝트 ${r.manifest.projectCount}건, ${r.archiveBytes / 1024}KB). 드라이브 앱이 인터넷 연결 시 올립니다."
                link.copy(lastBackupAtMs = nowMs, lastError = null)
            }
            is BackupResult.Failure -> {
                msg = "드라이브 백업 실패: ${r.message}"
                link.copy(lastError = r.message)
            }
            null -> {
                val e = result.exceptionOrNull()?.message ?: "알 수 없는 오류"
                msg = "드라이브 백업 실패: $e"
                link.copy(lastError = e)
            }
        }
        store.save(updated)
        return msg
    }

    /** Runs a backup if the automatic one is due; returns null when nothing was done. */
    suspend fun backupIfDue(
        context: Context,
        backupRepository: BackupRepository,
        nowMs: Long = System.currentTimeMillis(),
        openOutput: (Uri) -> java.io.OutputStream? = { context.contentResolver.openOutputStream(it, "wt") },
    ): String? {
        val link = DriveBackupStore.forContext(context).load()
        if (!link.isAutoBackupDue(nowMs)) return null
        return backupNow(context, backupRepository, nowMs, openOutput)
    }
}
