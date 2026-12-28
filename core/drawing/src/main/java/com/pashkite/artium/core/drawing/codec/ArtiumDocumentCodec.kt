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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.decodeFromStream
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
import java.util.zip.ZipFile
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
@OptIn(ExperimentalSerializationApi::class)
object ArtiumDocumentCodec {

    fun saveAtomic(
        targetFile: File,
        manifest: ArtiumArchiveManifest,
        layers: List<DrawingLayer>,
        commands: List<DocumentCommand>,
        previewBitmap: Bitmap? = null,
        extras: Map<String, ByteArray> = emptyMap(),
    ) {
        val checksums = linkedMapOf<String, String>()
        writeDocumentAtomically(targetFile) { stream ->
            ZipOutputStream(BufferedOutputStream(NonClosingOutputStream(stream))).use { zos ->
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
                        streamEntry(entryName) { if (!raster.compress(Bitmap.CompressFormat.PNG, 100, it)) throw java.io.IOException("PNG encoding failed") }
                        entryName
                    } else {
                        null
                    }
                    val mask = layer.maskBitmap
                    val maskName = if (mask != null) {
                        val entryName = "layers/mask_${idx}_${layer.id}.png"
                        streamEntry(entryName) { if (!mask.compress(Bitmap.CompressFormat.PNG, 100, it)) throw java.io.IOException("PNG encoding failed") }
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
                // Vector-heavy layers.json can be very large. Do not create a full JSON String
                // plus its UTF-8 copy before compressing; retain the original v1 JSON schema.
                streamEntry("layers.json") { out ->
                    ArtiumJson.encodeToStream(ListSerializer(SerializedLayerMeta.serializer()), layerMetas, out)
                }

                streamEntry("commands.jsonl") { out ->
                    commands.forEachIndexed { i, cmd ->
                        if (i > 0) out.write('\n'.code)
                        ArtiumJson.encodeToStream(DocumentCommand.serializer(), cmd, out)
                    }
                }

                if (previewBitmap != null) {
                    streamEntry("preview.png") { if (!previewBitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw java.io.IOException("PNG encoding failed") }
                }
                for ((name, bytes) in extras) {
                    require(!name.contains("..") && !name.startsWith("/") && !name.contains("\\")) { "Unsafe extra name: $name" }
                    writeEntry("extras/$name", bytes)
                }

                val checksumBytes = ArtiumJson.encodeToString(ArtiumChecksums(checksums)).toByteArray(Charsets.UTF_8)
                zos.putNextEntry(ZipEntry("checksums.json"))
                zos.write(checksumBytes)
                zos.closeEntry()
            }
        }
    }

    // These limits match the currently supported canvas size and layer count. The byte admission
    // budgets are specific to today's eager in-memory decoder, not the future sparse file format.
    private const val MAX_SIDE = 8192
    private const val MAX_PIXELS = 4096L * 4096
    private const val MAX_ENTRIES = 4096
    private const val MAX_LAYERS = 64
    private const val MIB = 1024L * 1024
    private val safeId = Regex("[A-Za-z0-9_-]{1,128}")

    internal data class ReadBudget(
        val metadataBytes: Long = (Runtime.getRuntime().maxMemory() / 8).coerceIn(32 * MIB, 256 * MIB),
        val bitmapBytes: Long = (Runtime.getRuntime().maxMemory() * 2).coerceIn(256 * MIB, 1536 * MIB),
    )

    private fun pixels(w: Int, h: Int): Long {
        require(w in 1..MAX_SIDE && h in 1..MAX_SIDE && w.toLong() * h <= MAX_PIXELS) { "지원 범위를 벗어난 작품 크기: ${w}x$h" }
        return w.toLong() * h
    }

    /** Gallery count includes vector, text, adjustment and group layers, not just raster PNGs. */
    fun layerCount(sourceFile: File): Int? = runCatching {
        ZipFile(sourceFile).use { zip ->
            val entry = zip.getEntry("manifest.json") ?: return@use null
            ArtiumJson.decodeFromString<ArtiumArchiveManifest>(readExact(zip, entry, MIB).toString(Charsets.UTF_8))
                .layerCount.takeIf { it in 0..MAX_LAYERS }
        }
    }.getOrNull()

    fun load(sourceFile: File): ArtiumDocumentData = load(sourceFile, ReadBudget())

    internal fun load(sourceFile: File, budget: ReadBudget): ArtiumDocumentData {
        require(sourceFile.exists()) { "Artium archive not found: ${sourceFile.name}" }
        val bitmaps = linkedMapOf<String, Bitmap>()
        try {
            return ZipFile(sourceFile).use { zip ->
                // Read the central directory first, before any large allocation. Check the actual
                // expanded bytes as well: ZIP size fields and checksums are untrusted.
                val all = linkedMapOf<String, ZipEntry>()
                val seen = hashSetOf<String>()
                var metadataBytes = 0L
                var expanded = 0L
                val expandedLimit = budget.bitmapBytes * 2 + budget.metadataBytes
                for (entry in zip.entries().asSequence()) {
                    val name = entry.name
                    require(name.isNotEmpty() && !name.contains("..") && !name.startsWith("/") && !name.contains("\\")) { "Unsafe zip entry path rejected: $name" }
                    require(seen.add(name) && seen.size <= MAX_ENTRIES) { "중복 또는 과도한 ZIP 항목" }
                    if (entry.isDirectory) continue
                    require(entry.size in 0..(expandedLimit - expanded)) { "작품 압축 해제 크기가 너무 큽니다" }
                    expanded += entry.size
                    val pngLayer = name.startsWith("layers/") && name.endsWith(".png")
                    require(pngLayer || name in setOf("manifest.json", "layers.json", "commands.jsonl", "checksums.json", "preview.png") || name.startsWith("extras/")) { "지원하지 않는 작품 항목: $name" }
                    if (!pngLayer && name != "preview.png") {
                        require(entry.size <= budget.metadataBytes - metadataBytes) { "작품 기록이 기기 메모리 한도를 넘습니다" }
                        metadataBytes += entry.size
                    }
                    all[name] = entry
                }
                fun bytes(name: String, limit: Long = budget.metadataBytes): ByteArray = readExact(zip, all[name] ?: error("Missing $name"), limit)
                val manifest = ArtiumJson.decodeFromString<ArtiumArchiveManifest>(bytes("manifest.json", MIB).toString(Charsets.UTF_8))
                require(manifest.formatVersion == 1) { "지원하지 않는 작품 파일 버전" }
                require(safeId.matches(manifest.projectId)) { "작품 식별자가 올바르지 않습니다" }
                val canvasPixels = pixels(manifest.widthPx, manifest.heightPx)
                require(manifest.layerCount in 0..MAX_LAYERS && manifest.commandCount >= 0) { "잘못된 레이어/명령 수" }
                val checksumRaw = bytes("checksums.json", MIB)
                val checksums = ArtiumJson.decodeFromString<ArtiumChecksums>(checksumRaw.toString(Charsets.UTF_8))
                require(checksums.sha256ByEntry.keys == all.keys - "checksums.json") { "Unchecksummed or missing archive entries" }
                // Verify all entries before the first bitmap decode. Hash PNGs as streams, not byte arrays.
                val buffer = ByteArray(64 * 1024)
                for ((name, expected) in checksums.sha256ByEntry) {
                    val entry = all.getValue(name)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var count = 0L
                    zip.getInputStream(entry).use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            require(count <= entry.size) { "ZIP 항목 크기 불일치: $name" }
                            digest.update(buffer, 0, n)
                        }
                    }
                    require(count == entry.size && digest.digest().toHex() == expected) { "Checksum mismatch for $name" }
                }
                // Admission and streaming SHA-256 verification above still cover this entry.
                // Decode directly from the archive, without a full uncompressed byte[] and String.
                val metas = zip.getInputStream(all["layers.json"] ?: error("Missing layers.json")).use {
                    ArtiumJson.decodeFromStream(ListSerializer(SerializedLayerMeta.serializer()), it)
                }
                require(metas.size == manifest.layerCount && metas.all { safeId.matches(it.id) } && metas.map { it.id }.toSet().size == metas.size) { "레이어 목록 불일치 또는 중복 ID" }
                // Cyclic parent references would otherwise hang the compositor.
                val groups = metas.filter { it.type == LayerType.GROUP }.associateBy { it.id }
                for (meta in metas) {
                    val ancestors = hashSetOf(meta.id)
                    var parent = meta.props.parentGroupId
                    while (parent != null) {
                        require(ancestors.add(parent)) { "레이어 그룹 순환 참조" }
                        parent = groups[parent]?.props?.parentGroupId
                    }
                }
                val pictureNames = metas.flatMap { listOfNotNull(it.rasterEntryName, it.maskEntryName) }
                require(pictureNames.toSet().size == pictureNames.size) { "레이어 이미지가 중복 참조되었습니다" }
                require(pictureNames.toSet() == all.keys.filter { it.startsWith("layers/") }.toSet()) { "레이어 이미지 목록 불일치" }
                var bitmapEstimate = canvasPixels * 4 * pictureNames.size
                val extras = all.keys.filter { it.startsWith("extras/") }.associate { name -> name.removePrefix("extras/") to bytes(name) }
                extras["webtoon.json"]?.let {
                    require(com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.decodeWebtoon(it) != null) { "웹툰 정보가 손상되었습니다" }
                }
                // The timeline eagerly materializes every saved frame.
                if (extras["animation.json"] == null) bitmapEstimate += canvasPixels * 4 // default blank frame in Studio
                extras["animation.json"]?.let { raw ->
                    val meta = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.decodeAnimation(raw) ?: error("애니메이션 정보가 손상되었습니다")
                    require(meta.frames.size in 1..240 && meta.frames.all { safeId.matches(it.id) } && meta.frames.map { it.id }.toSet().size == meta.frames.size) { "잘못된 애니메이션 프레임 목록" }
                    bitmapEstimate += pixels(meta.widthPx, meta.heightPx) * 4 * meta.frames.size
                    require(bitmapEstimate <= budget.bitmapBytes) { "작품의 레이어 또는 프레임이 현재 기기 메모리 한도를 넘습니다" }
                    for (frame in meta.frames) {
                        val png = extras["animation/${frame.id}.png"] ?: error("애니메이션 프레임 누락: ${frame.id}")
                        validatePngHeader(png.inputStream(), meta.widthPx, meta.heightPx)
                    }
                }
                require(bitmapEstimate <= budget.bitmapBytes) { "작품의 레이어 또는 프레임이 현재 기기 메모리 한도를 넘습니다" }
                val commands = if (all.containsKey("commands.jsonl")) {
                    zip.getInputStream(all.getValue("commands.jsonl")).bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.filter { it.isNotBlank() }.map { ArtiumJson.decodeFromString(DocumentCommand.serializer(), it.trim()) }.toList()
                    }
                } else emptyList()
                require(commands.size == manifest.commandCount) { "편집 기록 수 불일치" }
                val options by lazy { BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 } }
                for (name in pictureNames) {
                    val entry = all.getValue(name)
                    zip.getInputStream(entry).use { validatePngHeader(it, manifest.widthPx, manifest.heightPx) }
                    val bitmap = zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, options) } ?: error("레이어 PNG 디코딩 실패: $name")
                    bitmaps[name] = bitmap
                    require(bitmap.width == manifest.widthPx && bitmap.height == manifest.heightPx) { "레이어 PNG 크기 불일치: $name" }
                }
                val layers = metas.map { meta ->
                    DrawingLayer(id = meta.id, type = meta.type, props = meta.props,
                        rasterBitmap = meta.rasterEntryName?.let { bitmaps.getValue(it) }, maskBitmap = meta.maskEntryName?.let { bitmaps.getValue(it) },
                        vectorStrokes = meta.vectorStrokes, textContent = meta.textContent, isPrivate = meta.isPrivate)
                }
                ArtiumDocumentData(manifest, layers, commands, extras)
            }
        } catch (t: Throwable) {
            bitmaps.values.forEach { it.recycle() }
            throw t
        }
    }

    private fun readExact(zip: ZipFile, entry: ZipEntry, limit: Long): ByteArray {
        require(entry.size in 0..minOf(limit, Int.MAX_VALUE.toLong())) { "ZIP 항목이 너무 큽니다: ${entry.name}" }
        return ByteArray(entry.size.toInt()).also { out ->
            DataInputStream(zip.getInputStream(entry)).use { input ->
                input.readFully(out)
                require(input.read() == -1) { "ZIP 항목 크기 불일치: ${entry.name}" }
            }
        }
    }

    /** A PNG header is 24 bytes; reject bogus dimensions before calling Android's native decoder. */
    private fun validatePngHeader(input: java.io.InputStream, width: Int, height: Int) {
        val d = DataInputStream(input)
        require(d.readLong() == 0x89504e470d0a1a0aUL.toLong() && d.readInt() == 13 && d.readInt() == 0x49484452) { "잘못된 PNG 헤더" }
        require(d.readInt() == width && d.readInt() == height) { "레이어 또는 프레임 PNG 크기 불일치" }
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
