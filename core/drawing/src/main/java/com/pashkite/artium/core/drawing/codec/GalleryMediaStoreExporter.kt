package com.pashkite.artium.core.drawing.codec

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GalleryExportResult(
    val uri: Uri,
    val displayName: String,
    val relativePath: String,
    val bytesWritten: Long,
)

/**
 * Android 10+ (API 29+) MediaStore exporter for PNG artworks and H.264 MP4 timelapses.
 * - Requires ZERO external storage permissions (scoped storage compliant)
 * - Uses IS_PENDING = 1 -> write -> IS_PENDING = 0 atomicity
 * - Deletes incomplete MediaStore entries on any failure
 * - Shares strictly via content:// URI with FLAG_GRANT_READ_URI_PERMISSION
 */
object GalleryMediaStoreExporter {

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
            .take(48)
        return cleaned.ifBlank { fallback }
    }

    private fun timestampSuffix(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun exportPngToGallery(
        context: Context,
        bitmap: Bitmap,
        projectName: String,
    ): Result<GalleryExportResult> = runCatching {
        val resolver = context.contentResolver
        val safeName = sanitizeFileName(projectName, "Artium_Artwork")
        val displayName = "${safeName}_${timestampSuffix()}.png"
        val relativePath = "${Environment.DIRECTORY_PICTURES}/Artium"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore 이미지 항목을 생성할 수 없습니다.")

        try {
            var written = 0L
            resolver.openOutputStream(uri)?.use { out ->
                val baos = java.io.ByteArrayOutputStream()
                require(bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                    "PNG 인코딩에 실패했습니다."
                }
                val bytes = baos.toByteArray()
                out.write(bytes)
                out.flush()
                written = bytes.size.toLong()
            } ?: error("MediaStore 출력 스트림을 열 수 없습니다.")

            require(written > 0L) { "저장된 PNG 파일이 비어 있습니다." }

            val doneValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)

            GalleryExportResult(
                uri = uri,
                displayName = displayName,
                relativePath = relativePath,
                bytesWritten = written,
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /** Copies an animated GIF file into Pictures/Artium. */
    fun exportGifToGallery(
        context: Context,
        sourceGifFile: File,
        projectName: String,
    ): Result<GalleryExportResult> = runCatching {
        require(sourceGifFile.exists() && sourceGifFile.length() > 0L) { "내보낼 GIF 파일이 비어 있습니다." }
        val resolver = context.contentResolver
        val displayName = "${sanitizeFileName(projectName, "Artium_Animation")}_${timestampSuffix()}.gif"
        val relativePath = "${Environment.DIRECTORY_PICTURES}/Artium"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore 이미지 항목을 생성할 수 없습니다.")
        try {
            var written = 0L
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceGifFile).use { input -> written = input.copyTo(out) }
            } ?: error("MediaStore 출력 스트림을 열 수 없습니다.")
            require(written > 0L) { "저장된 GIF 파일이 비어 있습니다." }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            GalleryExportResult(uri = uri, displayName = displayName, relativePath = relativePath, bytesWritten = written)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /**
     * Writes a file into Download/Artium (MediaStore.Downloads, Android 10+, no permission). Used for
     * PSD, which other apps (CLIP STUDIO PAINT, Photoshop, ibisPaint, Infinite Painter) open from there.
     * Written to a temporary file first, so a failed export never leaves a broken entry.
     */
    fun exportToDownloads(
        context: Context,
        projectName: String,
        extension: String,
        mimeType: String,
        writer: (java.io.OutputStream) -> Unit,
    ): Result<GalleryExportResult> = runCatching {
        val resolver = context.contentResolver
        val safeName = sanitizeFileName(projectName, "Artium_Artwork")
        val displayName = "${safeName}_${timestampSuffix()}.$extension"
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/Artium"
        val tmp = File.createTempFile("artium_export_", ".$extension", context.cacheDir)
        try {
            java.io.BufferedOutputStream(java.io.FileOutputStream(tmp)).use { writer(it) }
            require(tmp.length() > 0L) { "내보낼 파일이 비어 있습니다." }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("다운로드 폴더 항목을 만들 수 없습니다.")
            try {
                var written = 0L
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tmp).use { written = it.copyTo(out, 64 * 1024) }
                } ?: error("다운로드 폴더 출력 스트림을 열 수 없습니다.")
                require(written == tmp.length()) { "파일이 끝까지 저장되지 않았습니다." }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                GalleryExportResult(uri = uri, displayName = displayName, relativePath = relativePath, bytesWritten = written)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } finally {
            tmp.delete()
        }
    }

    fun exportMp4ToGallery(
        context: Context,
        sourceMp4File: File,
        projectName: String,
    ): Result<GalleryExportResult> = runCatching {
        require(sourceMp4File.exists() && sourceMp4File.length() > 0L) {
            "내보낼 MP4 파일이 존재하지 않거나 비어 있습니다."
        }
        val resolver = context.contentResolver
        val safeName = sanitizeFileName(projectName, "Artium_Timelapse")
        val displayName = "${safeName}_timelapse_${timestampSuffix()}.mp4"
        val relativePath = "${Environment.DIRECTORY_MOVIES}/Artium"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore 동영상 항목을 생성할 수 없습니다.")

        try {
            var written = 0L
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceMp4File).use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        written += read
                    }
                }
                out.flush()
            } ?: error("MediaStore 동영상 출력 스트림을 열 수 없습니다.")

            require(written > 0L) { "저장된 MP4 파일이 비어 있습니다." }

            val doneValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)

            GalleryExportResult(
                uri = uri,
                displayName = displayName,
                relativePath = relativePath,
                bytesWritten = written,
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    fun createShareIntent(uri: Uri, mimeType: String, titleKo: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, titleKo).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createViewIntent(uri: Uri, mimeType: String): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
