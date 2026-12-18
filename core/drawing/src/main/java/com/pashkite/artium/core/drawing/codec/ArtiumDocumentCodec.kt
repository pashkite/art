package com.pashkite.artium.core.drawing.codec

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.TextLayerContent
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class ArtiumArchiveManifest(
    val formatVersion: Int = 1,
    val projectId: String,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int = 300,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val layerCount: Int,
    val commandCount: Int,
)

@Serializable
data class SerializedLayerMeta(
    val id: String,
    val type: LayerType,
    val props: LayerProps,
    val rasterEntryName: String? = null,
    val maskEntryName: String? = null,
    val vectorStrokes: List<StrokeRecord> = emptyList(),
    val textContent: TextLayerContent? = null,
    val isPrivate: Boolean = false,
)

@Serializable
data class ArtiumChecksums(
    val sha256ByEntry: Map<String, String>,
)

data class ArtiumDocumentData(
    val manifest: ArtiumArchiveManifest,
    val layers: List<DrawingLayer>,
    val commands: List<DocumentCommand>,
    /** Extra named parts saved with the artwork (animation frames, webtoon layout); "extras/" entries. */
    val extras: Map<String, ByteArray> = emptyMap(),
)

/**
 * `.artium` ZIP container codec with atomic write, Anti-Zip-Slip validation,
 * and per-entry SHA-256 checksum verification (PRODUCT_SPEC §58; S19).
 */
object ArtiumDocumentCodec {

    fun saveAtomic(
        targetFile: File,
        manifest: ArtiumArchiveManifest,
        layers: List<DrawingLayer>,
        commands: List<DocumentCommand>,
        previewBitmap: Bitmap? = null,
        extras: Map<String, ByteArray> = emptyMap(),
    ) {
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp.${System.nanoTime()}")
        val checksums = linkedMapOf<String, String>()

        try {
            FileOutputStream(tempFile).use { fos ->
                ZipOutputStream(BufferedOutputStream(fos)).use { zos ->
                    fun writeEntry(name: String, bytes: ByteArray) {
                        zos.putNextEntry(ZipEntry(name))
                        zos.write(bytes)
                        zos.closeEntry()
                        checksums[name] = sha256Hex(bytes)
                    }

                    // Large entries (layer PNGs, the command log) are written straight into the archive and
                    // hashed on the way, never held whole in the Java heap: a 4096x4096 layer can compress to
                    // tens of MB, and buffering it (plus the buffer's growth copies) ran out of memory on device.
                    fun streamEntry(name: String, write: (java.io.OutputStream) -> Unit) {
                        zos.putNextEntry(ZipEntry(name))
                        val digest = MessageDigest.getInstance("SHA-256")
                        val out = java.security.DigestOutputStream(NonClosingOutputStream(zos), digest)
                        write(out)
                        out.flush()
                        zos.closeEntry()
                        checksums[name] = digest.digest().toHex()
                    }

                    val layerMetas = layers.mapIndexed { idx, layer ->
                        val raster = layer.rasterBitmap
                        val rasterName = if (raster != null) {
                            val entryName = "layers/layer_${idx}_${layer.id}.png"
                            streamEntry(entryName) { raster.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            entryName
                        } else {
                            null
                        }
                        val mask = layer.maskBitmap
                        val maskName = if (mask != null) {
                            val entryName = "layers/mask_${idx}_${layer.id}.png"
                            streamEntry(entryName) { mask.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            entryName
                        } else {
                            null
                        }
                        SerializedLayerMeta(
                            id = layer.id,
                            type = layer.type,
                            props = layer.props,
                            rasterEntryName = rasterName,
                            maskEntryName = maskName,
                            vectorStrokes = layer.vectorStrokes,
                            textContent = layer.textContent,
                            isPrivate = layer.isPrivate,
                        )
                    }

                    writeEntry("manifest.json", ArtiumJson.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                    writeEntry("layers.json", ArtiumJson.encodeToString(layerMetas).toByteArray(Charsets.UTF_8))

                    streamEntry("commands.jsonl") { out ->
                        commands.forEachIndexed { i, cmd ->
                            if (i > 0) out.write('\n'.code)
                            out.write(ArtiumJson.encodeToString(DocumentCommand.serializer(), cmd).toByteArray(Charsets.UTF_8))
                        }
                    }

                    if (previewBitmap != null) {
                        streamEntry("preview.png") { previewBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    for ((name, bytes) in extras) {
                        require(!name.contains("..") && !name.startsWith("/") && !name.contains("\\")) { "Unsafe extra name: $name" }
                        writeEntry("extras/$name", bytes)
                    }

                    val checksumBytes = ArtiumJson.encodeToString(ArtiumChecksums(checksums)).toByteArray(Charsets.UTF_8)
                    zos.putNextEntry(ZipEntry("checksums.json"))
                    zos.write(checksumBytes)
                    zos.closeEntry()
                    zos.finish()
                    zos.flush()
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
            }

            if (targetFile.exists() && !targetFile.delete()) {
                // fallback overwrite on rename
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    /**
     * Number of layers in an `.artium` archive, read from the zip directory only (no image is decoded),
     * for the gallery's "4L" badge. Null if the file is missing or unreadable.
     */
    fun layerCount(sourceFile: File): Int? = runCatching {
        if (!sourceFile.exists()) return null
        java.util.zip.ZipFile(sourceFile).use { zip ->
            zip.entries().asSequence().count { it.name.startsWith("layers/layer_") && it.name.endsWith(".png") }
        }
    }.getOrNull()

    fun load(sourceFile: File): ArtiumDocumentData {
        require(sourceFile.exists()) { "Artium archive not found: ${sourceFile.absolutePath}" }
        // One streaming pass. Small entries (JSON, the command log, extras) are kept as bytes; layer and
        // mask PNGs are decoded straight from the archive into mutable bitmaps, so the compressed images are
        // never all held in the Java heap at once. Every entry is hashed as it is read and checked below.
        val entries = linkedMapOf<String, ByteArray>()
        val bitmaps = linkedMapOf<String, Bitmap>()
        val hashes = linkedMapOf<String, String>()
        val decodeOptions = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(sourceFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    require(!name.contains("..") && !name.startsWith("/") && !name.contains("\\")) {
                        "Unsafe zip entry path rejected: $name"
                    }
                    if (!entry.isDirectory) {
                        require(!hashes.containsKey(name)) { "Duplicate zip entry rejected: $name" }
                        val digest = MessageDigest.getInstance("SHA-256")
                        val input = java.security.DigestInputStream(NonClosingInputStream(zis), digest)
                        if (name.startsWith("layers/") && name.endsWith(".png")) {
                            BitmapFactory.decodeStream(input, null, decodeOptions)?.let { bitmaps[name] = it }
                            input.drainTo()
                        } else if (name == "preview.png") {
                            input.drainTo()
                        } else {
                            entries[name] = input.readBytes()
                        }
                        hashes[name] = digest.digest().toHex()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val checksumRaw = entries["checksums.json"] ?: error("Missing checksums.json in .artium archive")
            val checksums = ArtiumJson.decodeFromString<ArtiumChecksums>(checksumRaw.toString(Charsets.UTF_8))
            for ((entryName, expectedHash) in checksums.sha256ByEntry) {
                val actualHash = hashes[entryName] ?: error("Missing checksummed entry: $entryName")
                require(actualHash == expectedHash) {
                    "Checksum mismatch for $entryName: expected=$expectedHash actual=$actualHash"
                }
            }
        } catch (t: Throwable) {
            bitmaps.values.forEach { it.recycle() }
            throw t
        }

        val manifest = ArtiumJson.decodeFromString<ArtiumArchiveManifest>(
            (entries["manifest.json"] ?: error("Missing manifest.json")).toString(Charsets.UTF_8),
        )
        val layerMetas = ArtiumJson.decodeFromString<List<SerializedLayerMeta>>(
            (entries["layers.json"] ?: error("Missing layers.json")).toString(Charsets.UTF_8),
        )
        val cmdText = (entries["commands.jsonl"] ?: ByteArray(0)).toString(Charsets.UTF_8)
        val commands = cmdText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { ArtiumJson.decodeFromString(DocumentCommand.serializer(), it) }
            .toList()

        val layers = layerMetas.map { meta ->
            val raster = meta.rasterEntryName?.let { bitmaps[it] }
            val mask = meta.maskEntryName?.let { bitmaps[it] }
            DrawingLayer(
                id = meta.id,
                type = meta.type,
                props = meta.props,
                rasterBitmap = raster,
                maskBitmap = mask,
                vectorStrokes = meta.vectorStrokes,
                textContent = meta.textContent,
                isPrivate = meta.isPrivate,
            )
        }
        val extras = entries.filterKeys { it.startsWith("extras/") }.mapKeys { it.key.removePrefix("extras/") }
        return ArtiumDocumentData(manifest = manifest, layers = layers, commands = commands, extras = extras)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

enum class ExportImageFormat {
    PNG,
    JPEG,
    WEBP,
}

data class PsdImportReport(
    val widthPx: Int,
    val heightPx: Int,
    val compositeBitmap: Bitmap,
    val warnings: List<String>,
)

/**
 * PNG/JPEG/WebP export and basic Photoshop 8BPS PSD v1 raster read/write
 * with explicit unsupported-feature warning reporting (STUDIO_SPEC S19).
 */
object ImageExchangeCodec {

    fun exportImage(
        bitmap: Bitmap,
        targetFile: File,
        format: ExportImageFormat,
        quality: Int = 95,
    ) {
        targetFile.parentFile?.mkdirs()
        val compressFormat = when (format) {
            ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ExportImageFormat.WEBP -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        FileOutputStream(targetFile).use { fos ->
            bitmap.compress(compressFormat, quality.coerceIn(1, 100), fos)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
    }

    /**
     * Writes a valid Photoshop 8BPS v1 uncompressed RGBA (8-bit, 4-channel) PSD file.
     */
    fun exportBasicPsd(compositeBitmap: Bitmap, targetFile: File) {
        targetFile.parentFile?.mkdirs()
        val w = compositeBitmap.width
        val h = compositeBitmap.height
        val pixels = IntArray(w * h)
        compositeBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        DataOutputStream(BufferedOutputStream(FileOutputStream(targetFile))).use { dos ->
            // Header (26 bytes)
            dos.writeBytes("8BPS")
            dos.writeShort(1) // Version 1
            dos.write(ByteArray(6)) // Reserved
            dos.writeShort(4) // Channels: R, G, B, A
            dos.writeInt(h)
            dos.writeInt(w)
            dos.writeShort(8) // Depth: 8 bits per channel
            dos.writeShort(3) // Color Mode: RGB

            // Color Mode Data Section (empty)
            dos.writeInt(0)
            // Image Resources Section (empty)
            dos.writeInt(0)
            // Layer and Mask Information Section (empty - flattened composite)
            dos.writeInt(0)

            // Image Data Section: compression = 0 (Raw)
            dos.writeShort(0)
            val plane = ByteArray(w * h)
            // R
            for (i in pixels.indices) plane[i] = Color.red(pixels[i]).toByte()
            dos.write(plane)
            // G
            for (i in pixels.indices) plane[i] = Color.green(pixels[i]).toByte()
            dos.write(plane)
            // B
            for (i in pixels.indices) plane[i] = Color.blue(pixels[i]).toByte()
            dos.write(plane)
            // A
            for (i in pixels.indices) plane[i] = Color.alpha(pixels[i]).toByte()
            dos.write(plane)
        }
    }

    /**
     * Reads a Photoshop 8BPS v1 RGB PSD file (Raw or PackBits RLE) and reports warnings
     * when complex layer/mask/adjustment sections are present (S19).
     */
    fun importBasicPsd(sourceFile: File): PsdImportReport {
        val warnings = mutableListOf<String>()
        DataInputStream(BufferedInputStream(FileInputStream(sourceFile))).use { dis ->
            val sig = ByteArray(4)
            dis.readFully(sig)
            require(String(sig, Charsets.US_ASCII) == "8BPS") { "Invalid PSD signature" }
            val version = dis.readUnsignedShort()
            require(version == 1) { "Unsupported PSD version: $version (PSB not supported)" }
            dis.skipBytes(6)
            val channels = dis.readUnsignedShort()
            val height = dis.readInt()
            val width = dis.readInt()
            val depth = dis.readUnsignedShort()
            val colorMode = dis.readUnsignedShort()
            require(width in 1..16384 && height in 1..16384) { "Invalid PSD dimensions: ${width}x$height" }
            require(depth == 8 && colorMode == 3) { "Only 8-bit RGB PSD is supported (depth=$depth, mode=$colorMode)" }

            val colorDataLen = dis.readInt()
            if (colorDataLen > 0) dis.skipBytes(colorDataLen)

            val resourcesLen = dis.readInt()
            if (resourcesLen > 0) dis.skipBytes(resourcesLen)

            val layerMaskLen = dis.readInt()
            if (layerMaskLen > 0) {
                warnings += "PSD 내부의 고급 레이어/조정/스마트 오브젝트 정보는 호환 제한으로 인해 병합 래스터 이미지로 불러왔습니다."
                dis.skipBytes(layerMaskLen)
            }

            val compression = dis.readUnsignedShort()
            val planeSize = width * height
            val chCount = minOf(channels, 4)
            val planes = Array(chCount) { ByteArray(planeSize) }

            when (compression) {
                0 -> {
                    for (c in 0 until chCount) dis.readFully(planes[c])
                }
                1 -> {
                    // PackBits RLE: row byte counts for all channels * height
                    val rowCounts = IntArray(channels * height) { dis.readUnsignedShort() }
                    for (c in 0 until channels) {
                        for (y in 0 until height) {
                            val compressedRow = ByteArray(rowCounts[c * height + y])
                            dis.readFully(compressedRow)
                            if (c < chCount) {
                                decodePackBitsRow(compressedRow, planes[c], y * width, width)
                            }
                        }
                    }
                }
                else -> error("Unsupported PSD compression mode: $compression")
            }

            val pixels = IntArray(planeSize) { i ->
                val r = planes[0][i].toInt() and 0xFF
                val g = if (chCount > 1) planes[1][i].toInt() and 0xFF else r
                val b = if (chCount > 2) planes[2][i].toInt() and 0xFF else r
                val a = if (chCount > 3) planes[3][i].toInt() and 0xFF else 255
                Color.argb(a, r, g, b)
            }
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, width, 0, 0, width, height)
            return PsdImportReport(widthPx = width, heightPx = height, compositeBitmap = bmp, warnings = warnings)
        }
    }

    private fun decodePackBitsRow(src: ByteArray, dst: ByteArray, dstOffset: Int, expectedWidth: Int) {
        var si = 0
        var di = 0
        while (si < src.size && di < expectedWidth) {
            val n = src[si++].toInt()
            when {
                n >= 0 -> {
                    val count = n + 1
                    for (k in 0 until count) {
                        if (si < src.size && di < expectedWidth) dst[dstOffset + di++] = src[si++]
                    }
                }
                n != -128 -> {
                    val count = 1 - n
                    if (si < src.size) {
                        val value = src[si++]
                        for (k in 0 until count) {
                            if (di < expectedWidth) dst[dstOffset + di++] = value
                        }
                    }
                }
            }
        }
    }
}


/** Lets a nested stream be closed without closing the archive stream underneath it. */
private class NonClosingOutputStream(out: java.io.OutputStream) : java.io.FilterOutputStream(out) {
    override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
    override fun close() = out.flush()
}

private class NonClosingInputStream(input: java.io.InputStream) : java.io.FilterInputStream(input) {
    override fun close() = Unit
}

/** Reads the rest of the stream (so its digest covers the whole entry) and discards it. */
private fun java.io.InputStream.drainTo() {
    val buf = ByteArray(64 * 1024)
    while (read(buf) >= 0) Unit
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
