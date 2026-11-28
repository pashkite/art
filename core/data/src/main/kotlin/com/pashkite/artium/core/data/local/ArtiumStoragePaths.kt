package com.pashkite.artium.core.data.local

import android.content.Context
import java.io.File

/**
 * Isolated storage directory layout ensuring:
 * 1. Cache clearing ONLY touches [appCacheDir] and NEVER deletes artworks or trash.
 * 2. Timelapse files live in [timelapseDir] separately from artworks (STUDIO_SPEC T03).
 * 3. Secrets live in [secretsFile] inside noBackupFilesDir and are NEVER backed up.
 */
class ArtiumStoragePaths(
    val filesRoot: File,
    val cacheRoot: File,
    val noBackupRoot: File,
) {
    constructor(context: Context) : this(
        filesRoot = context.filesDir,
        cacheRoot = context.cacheDir,
        noBackupRoot = context.noBackupFilesDir,
    )

    val artworksDir: File get() = File(filesRoot, "artworks").apply { mkdirs() }
    val trashDir: File get() = File(filesRoot, "trash").apply { mkdirs() }
    val assetsDir: File get() = File(filesRoot, "assets").apply { mkdirs() }
    val timelapseDir: File get() = File(filesRoot, "timelapse").apply { mkdirs() }
    val backupStagingDir: File get() = File(filesRoot, "backup_staging").apply { mkdirs() }
    val appCacheDir: File get() = File(cacheRoot, "artium_cache").apply { mkdirs() }
    val secretsFile: File get() = File(noBackupRoot, "artium_secrets.bin").also {
        it.parentFile?.mkdirs()
    }

    fun isInsideProtectedArtworkDirs(file: File): Boolean {
        val canonicalTarget = runCatching { file.canonicalPath }.getOrNull() ?: return false
        val artworksPrefix = artworksDir.canonicalPath + File.separator
        val trashPrefix = trashDir.canonicalPath + File.separator
        return canonicalTarget.startsWith(artworksPrefix) || canonicalTarget.startsWith(trashPrefix)
    }
}
