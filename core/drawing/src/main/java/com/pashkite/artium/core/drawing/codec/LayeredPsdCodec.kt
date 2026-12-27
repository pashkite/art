package com.pashkite.artium.core.drawing.codec

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * One raster layer of a PSD file. [argb] holds the full canvas ([PsdDocument.widthPx] x
 * [PsdDocument.heightPx]) in non-premultiplied ARGB, so callers never deal with layer bounds.
 */
class PsdLayer(
    val name: String,
    val argb: IntArray,
    /** 0..255 */
    val opacity: Int = 255,
    val visible: Boolean = true,
    val blend: PsdBlend = PsdBlend.NORMAL,
    /** Clipped to the layer below (Photoshop "clipping mask", CLIP STUDIO "clip to layer below"). */
    val clipping: Boolean = false,
)

/** The blend modes Artium has, with their Photoshop keys. */
enum class PsdBlend(val key: String) {
    NORMAL("norm"),
    MULTIPLY("mul "),
    SCREEN("scrn"),
    OVERLAY("over"),
    ADD("lddg"), // Photoshop "Linear Dodge (Add)"
    DARKEN("dark"),
    COLOR_BURN("idiv"),
    LIGHTEN("lite"),
    COLOR_DODGE("div "),
    SOFT_LIGHT("sLit"),
    HARD_LIGHT("hLit"),
    DIFFERENCE("diff"),
    EXCLUSION("smud"),
    HUE("hue "),
    SATURATION("sat "),
    COLOR("colr"),
    LUMINOSITY("lum "),
    ;

    companion object {
        fun fromKey(key: String): PsdBlend? = entries.firstOrNull { it.key == key }
    }
}

/** Layers are ordered bottom to top, as in Photoshop's file order. */
class PsdDocument(
    val widthPx: Int,
    val heightPx: Int,
    val layers: List<PsdLayer>,
    /** Flattened image (ARGB, opaque) that viewers without layer support show. */
    val composite: IntArray,
    /** Things the reader could not keep (Korean, shown to the user). */
    val warnings: List<String> = emptyList(),
)

/**
 * Layered Photoshop PSD (version 1, 8-bit RGB) writer and reader, written from Adobe's published
 * "Photoshop File Formats Specification". Keeps per layer: pixels, name (Unicode via `luni`),
 * order, opacity, visibility, blend mode (5 modes) and clipping. This is the format CLIP STUDIO
 * PAINT, Photoshop, ibisPaint and Infinite Painter all import with layers.
 *
 * Not kept (STUDIO_SPEC: report, never claim full compatibility): vector strokes and text are
 * written as raster pixels, layer masks are applied into the pixels, groups are flattened into
 * their child layers, alpha lock is dropped. The caller lists these to the user before export.
 *
 * Pure Kotlin (no Android types) so it is unit-tested on the JVM.
 */
object LayeredPsdCodec {
    const val MAX_SIDE = 30_000 // PSD v1 limit

    // ------------------------------------------------------------------ writing

    fun write(doc: PsdDocument, out: OutputStream) {
        require(doc.widthPx in 1..MAX_SIDE && doc.heightPx in 1..MAX_SIDE) { "PSD size out of range" }
        require(doc.composite.size == doc.widthPx * doc.heightPx) { "composite size mismatch" }
        doc.layers.forEach { require(it.argb.size == doc.widthPx * doc.heightPx) { "layer '${it.name}' size mismatch" } }
        val o = DataOutputStream(out)
        // Header
        o.writeBytes("8BPS")
        o.writeShort(1)
        o.write(ByteArray(6))
        o.writeShort(3) // merged image: R, G, B
        o.writeInt(doc.heightPx)
        o.writeInt(doc.widthPx)
        o.writeShort(8)
        o.writeShort(3) // RGB
        o.writeInt(0) // colour mode data
        o.writeInt(0) // image resources

        val layerInfo = buildLayerInfo(doc)
        o.writeInt(4 + layerInfo.size + 4) // layer and mask information section
        o.writeInt(layerInfo.size)
        o.write(layerInfo)
        o.writeInt(0) // global layer mask info

        // Merged image, PackBits
        val w = doc.widthPx
        val h = doc.heightPx
        val planes = listOf(16, 8, 0).map { shift -> ByteArray(w * h) { i -> (doc.composite[i] ushr shift).toByte() } }
        val rows = planes.map { p -> List(h) { y -> packBits(p, y * w, w) } }
        o.writeShort(1)
        rows.forEach { ch -> ch.forEach { o.writeShort(it.size) } }
        rows.forEach { ch -> ch.forEach { o.write(it) } }
        o.flush()
    }

    private class Bounds(val top: Int, val left: Int, val bottom: Int, val right: Int) {
        val w get() = right - left
        val h get() = bottom - top
    }

    private fun opaqueBounds(argb: IntArray, w: Int, h: Int): Bounds {
        var top = h; var left = w; var bottom = 0; var right = 0
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (argb[row + x] ushr 24 != 0) {
                    if (y < top) top = y
                    if (y + 1 > bottom) bottom = y + 1
                    if (x < left) left = x
                    if (x + 1 > right) right = x + 1
                }
            }
        }
        return if (bottom == 0) Bounds(0, 0, 0, 0) else Bounds(top, left, bottom, right)
    }

    private fun buildLayerInfo(doc: PsdDocument): ByteArray {
        val w = doc.widthPx
        val h = doc.heightPx
        val records = ByteArrayOutputStream()
        val image = ByteArrayOutputStream()
        val r = DataOutputStream(records)
        val img = DataOutputStream(image)
        r.writeShort(doc.layers.size)
        for (layer in doc.layers) {
            val b = opaqueBounds(layer.argb, w, h)
            // Channel data: alpha (-1), R (0), G (1), B (2); each is compression(2) + row counts + rows.
            val channels = listOf(-1 to 24, 0 to 16, 1 to 8, 2 to 0).map { (id, shift) ->
                val bytes = ByteArrayOutputStream()
                val d = DataOutputStream(bytes)
                d.writeShort(1)
                val plane = ByteArray(b.w)
                val rows = List(b.h) { yy ->
                    val base = (b.top + yy) * w + b.left
                    for (x in 0 until b.w) plane[x] = (layer.argb[base + x] ushr shift).toByte()
                    packBits(plane, 0, b.w)
                }
                rows.forEach { d.writeShort(it.size) }
                rows.forEach { d.write(it) }
                id to bytes.toByteArray()
            }
            r.writeInt(b.top); r.writeInt(b.left); r.writeInt(b.bottom); r.writeInt(b.right)
            r.writeShort(channels.size)
            channels.forEach { (id, data) -> r.writeShort(id); r.writeInt(data.size) }
            r.writeBytes("8BIM")
            r.writeBytes(layer.blend.key)
            r.writeByte(layer.opacity.coerceIn(0, 255))
            r.writeByte(if (layer.clipping) 1 else 0)
            r.writeByte(if (layer.visible) 0 else 2) // bit 1 = hidden
            r.writeByte(0)
            val extra = ByteArrayOutputStream()
            val e = DataOutputStream(extra)
            e.writeInt(0) // layer mask data
            e.writeInt(0) // blending ranges
            val ascii = layer.name.map { if (it.code in 32..126) it.code.toByte() else '_'.code.toByte() }.take(255).toByteArray()
            e.writeByte(ascii.size)
            e.write(ascii)
            repeat((4 - (1 + ascii.size) % 4) % 4) { e.writeByte(0) } // Pascal string padded to 4
            // Unicode layer name
            val chars = layer.name.take(255)
            val luni = ByteArrayOutputStream().also { lb ->
                val l = DataOutputStream(lb)
                l.writeInt(chars.length)
                chars.forEach { l.writeShort(it.code) }
                if (lb.size() % 4 != 0) repeat(4 - lb.size() % 4) { l.writeByte(0) }
            }.toByteArray()
            e.writeBytes("8BIM"); e.writeBytes("luni"); e.writeInt(luni.size); e.write(luni)
            r.writeInt(extra.size())
            r.write(extra.toByteArray())
            channels.forEach { (_, data) -> img.write(data) }
        }
        val all = records.toByteArray() + image.toByteArray()
        return if (all.size % 2 == 0) all else all + byteArrayOf(0)
    }

    /** PackBits (Apple TN1023) encoding of one row. */
    internal fun packBits(src: ByteArray, offset: Int, length: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < length) {
            // Run of identical bytes?
            var run = 1
            while (i + run < length && run < 128 && src[offset + i + run] == src[offset + i]) run++
            if (run >= 2) {
                out.write(1 - run)
                out.write(src[offset + i].toInt())
                i += run
                continue
            }
            // Literal run until the next repeat of 2+ or 128 bytes.
            val start = i
            var n = 0
            while (i < length && n < 128) {
                if (i + 1 < length && src[offset + i] == src[offset + i + 1]) break
                i++; n++
            }
            out.write(n - 1)
            out.write(src, offset + start, n)
        }
        return out.toByteArray()
    }

    // ------------------------------------------------------------------ reading

    /**
     * Reads an 8-bit RGB PSD with its raster layers. Group folders are dropped (their layers are
     * kept in order), layer masks and adjustment/effect layers are reported in [PsdDocument.warnings].
     */
    // The current reader expands each layer to a full-canvas IntArray. Reject unsupported
    // dimensions and oversized sections before allocation, not after the import completed.
    private const val LOAD_SIDE = 8192
    private const val LOAD_PIXELS = 4096L * 4096
    private const val MIB = 1024L * 1024
    private fun checkedPixels(w: Int, h: Int): Long {
        require(w in 1..LOAD_SIDE && h in 1..LOAD_SIDE && w.toLong() * h <= LOAD_PIXELS) { "지원 범위를 벗어난 PSD 이미지 크기: ${w}x$h" }
        return w.toLong() * h
    }

    fun read(input: InputStream): PsdDocument {
        val budget = (Runtime.getRuntime().maxMemory() / 2).coerceIn(64 * MIB, 1024 * MIB)
        val d = DataInputStream(input)
        val sig = ByteArray(4).also { d.readFully(it) }
        require(String(sig, Charsets.US_ASCII) == "8BPS") { "PSD 파일이 아닙니다." }
        val version = d.readUnsignedShort()
        require(version == 1) { "PSB(대용량 PSD)는 지원하지 않습니다." }
        d.skipFully(6)
        val channels = d.readUnsignedShort()
        val h = d.readInt()
        val w = d.readInt()
        val depth = d.readUnsignedShort()
        val mode = d.readUnsignedShort()
        val canvasPixels = checkedPixels(w, h)
        require(channels in 3..56) { "PSD 채널 수가 잘못되었습니다" }
        require(canvasPixels * 7 <= budget) { "현재 기기에서 PSD를 불러올 메모리가 부족합니다" }
        require(depth == 8 && mode == 3) { "8비트 RGB PSD만 불러올 수 있습니다 (depth=$depth, mode=$mode)." }
        d.skipFully(d.readInt().toLong())
        d.skipFully(d.readInt().toLong())

        val warnings = linkedSetOf<String>()
        val layers = mutableListOf<PsdLayer>()
        val lmLen = d.readInt().toLong()
        require(lmLen in 0..minOf(256 * MIB, budget - canvasPixels * 7)) { "PSD 레이어 데이터가 너무 큽니다" }
        if (lmLen > 0) {
            val section = ByteArray(lmLen.toInt()).also { d.readFully(it) }
            readLayers(DataInputStream(section.inputStream()), w, h, layers, warnings, budget - lmLen)
        }
        val compression = d.readUnsignedShort()
        val planes = readPlanes(d, compression, channels, w, h)
        val composite = IntArray(w * h) { i ->
            val r = planes[0][i].toInt() and 0xFF
            val g = if (planes.size > 1) planes[1][i].toInt() and 0xFF else r
            val b = if (planes.size > 2) planes[2][i].toInt() and 0xFF else r
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return PsdDocument(w, h, layers, composite, warnings.toList())
    }

    private fun readLayers(d: DataInputStream, w: Int, h: Int, out: MutableList<PsdLayer>, warnings: MutableSet<String>, budget: Long) {
        val infoLen = d.readInt()
        require(infoLen in 0..d.available()) { "PSD 레이어 정보 길이 불일치" }
        if (infoLen == 0) return
        val count = kotlin.math.abs(d.readShort().toInt())
        require(count <= 256) { "PSD 레이어 레코드가 너무 많습니다" }
        val canvasBytes = w.toLong() * h * 4
        fun dimensions(a: Int, b: Int): Int {
            val delta = a.toLong() - b.toLong()
            require(delta in 0..LOAD_SIDE.toLong()) { "PSD 레이어 좌표 범위 오류" }
            return delta.toInt()
        }
        class Rec(val t: Int, val l: Int, val b: Int, val r: Int, val ch: List<Pair<Int, Int>>, val blend: String,
                  val opacity: Int, val clip: Boolean, val visible: Boolean, val name: String, val divider: Int,
                  val mask: IntArray?)
        val recs = List(count) {
            val t = d.readInt(); val l = d.readInt(); val b = d.readInt(); val r = d.readInt()
            val lw = dimensions(r, l); val lh = dimensions(b, t)
            require(lw.toLong() * lh <= LOAD_PIXELS) { "PSD 레이어 면적 초과" }
            val n = d.readUnsignedShort()
            require(n in 0..56) { "PSD 레이어 채널 수 오류" }
            val ch = List(n) { d.readShort().toInt() to d.readInt().also { len -> require(len >= 0) { "PSD 채널 길이 오류" } } }
            require(ch.map { it.first }.toSet().size == ch.size) { "PSD 중복 채널" }
            d.skipFully(4) // 8BIM
            val key = String(ByteArray(4).also { d.readFully(it) }, Charsets.US_ASCII)
            val opacity = d.readUnsignedByte()
            val clip = d.readUnsignedByte() != 0
            val flags = d.readUnsignedByte()
            d.skipFully(1)
            val extraLen = d.readInt()
            require(extraLen in 0..minOf(d.available(), 8 * 1024 * 1024)) { "PSD 레이어 메타데이터 크기 오류" }
            val extra = ByteArray(extraLen).also { d.readFully(it) }
            val e = DataInputStream(extra.inputStream())
            val maskLen = e.readInt()
            require(maskLen in 0..e.available()) { "PSD 마스크 정보 길이 오류" }
            // Layer mask: top, left, bottom, right, default colour, flags (bit 1 = disabled).
            var mask: IntArray? = null
            if (maskLen >= 18) {
                val m = IntArray(6)
                for (k in 0 until 4) m[k] = e.readInt()
                m[4] = e.readUnsignedByte()
                m[5] = e.readUnsignedByte()
                e.skipFully((maskLen - 18).toLong())
                val mw = dimensions(m[3], m[1]); val mh = dimensions(m[2], m[0])
                require(mw.toLong() * mh <= LOAD_PIXELS) { "PSD 마스크 면적 초과" }
                if (m[5] and 2 == 0) mask = m
            } else {
                e.skipFully(maskLen.toLong())
            }
            e.skipFully(e.readInt().toLong())
            val nameLen = e.readUnsignedByte()
            var name = String(ByteArray(nameLen).also { e.readFully(it) }, Charsets.ISO_8859_1)
            e.skipFully(((4 - (1 + nameLen) % 4) % 4).toLong())
            var divider = 0
            while (true) {
                val tag = ByteArray(4)
                try { e.readFully(tag) } catch (_: EOFException) { break }
                val s = String(tag, Charsets.US_ASCII)
                if (s != "8BIM" && s != "8B64") break
                val k = String(ByteArray(4).also { e.readFully(it) }, Charsets.US_ASCII)
                val len = e.readInt()
                require(len in 0..e.available()) { "PSD 레이어 태그 길이 오류" }
                val data = ByteArray(len).also { e.readFully(it) }
                when (k) {
                    "luni" -> DataInputStream(data.inputStream()).let { u ->
                        val c = u.readInt()
                        require(c in 0..minOf(65536, u.available() / 2)) { "PSD 레이어 이름 길이 오류" }
                        name = String(CharArray(c) { u.readChar() })
                    }
                    "lsct" -> divider = DataInputStream(data.inputStream()).readInt()
                    "SoLd", "PlLd", "TySh", "levl", "curv", "hue2", "blnc", "brit", "selc", "mixr", "grdm", "phfl", "expA", "vibA", "nvrt", "post", "thrs", "SoCo", "GdFl", "PtFl" ->
                        warnings += "스마트 오브젝트·텍스트·조정·칠 레이어는 그려진 픽셀로만 불러오거나 건너뜁니다."
                }
                if (len % 2 != 0) runCatching { e.skipFully(1) }
            }
            Rec(t, l, b, r, ch, key, opacity, clip, flags and 2 == 0, name, divider, mask)
        }
        val rasterCount = recs.count { it.divider == 0 }
        val retained = canvasBytes * (rasterCount + 2L)
        require(rasterCount <= 64 && retained <= budget) { "현재 기기에서 PSD 레이어를 불러올 메모리가 부족합니다" }
        for (rec in recs) {
            val lw = dimensions(rec.r, rec.l)
            val lh = dimensions(rec.b, rec.t)
            val maskPixels = rec.mask?.let { dimensions(it[3], it[1]).toLong() * dimensions(it[2], it[0]) } ?: 0L
            val scratchBytes = lw.toLong() * lh * 4 + maskPixels + (rec.ch.maxOfOrNull { it.second } ?: 0)
            require(scratchBytes <= budget - retained) { "PSD 레이어/마스크 디코딩 메모리 한도 초과" }
            val planes = HashMap<Int, ByteArray>()
            for ((id, len) in rec.ch) {
                require(len in 0..minOf(d.available().toLong(), budget).toInt()) { "PSD 채널 데이터 길이 오류" }
                val data = ByteArray(len).also { d.readFully(it) }
                if (lw <= 0 || lh <= 0 || len < 2) continue
                val cd = DataInputStream(data.inputStream())
                val comp = cd.readUnsignedShort()
                if (id == -2) {
                    val m = rec.mask ?: continue
                    val mw = m[3] - m[1]
                    val mh = m[2] - m[0]
                    if (mw > 0 && mh > 0) planes[-2] = readPlanes(cd, comp, 1, mw, mh)[0]
                    continue
                }
                if (id !in -1..2) continue // discard unsupported extra channels, not whole-canvas planes
                planes[id] = readPlanes(cd, comp, 1, lw, lh)[0]
            }
            if (rec.divider != 0) {
                if (rec.divider == 1 || rec.divider == 2) warnings += "그룹(폴더)은 풀고 안의 레이어만 순서대로 불러왔습니다."
                continue
            }
            if (rec.mask != null) warnings += "레이어 마스크는 투명도에 합쳐서 불러왔습니다(마스크를 따로 편집할 수는 없음)."
            val blend = PsdBlend.fromKey(rec.blend) ?: PsdBlend.NORMAL.also {
                warnings += "지원하지 않는 혼합 모드는 '보통'으로 불러왔습니다."
            }
            val argb = IntArray(w * h)
            if (lw > 0 && lh > 0) {
                val a = planes[-1]; val r = planes[0]; val g = planes[1]; val b = planes[2]
                for (yy in 0 until lh) {
                    val yLong = rec.t.toLong() + yy
                    if (yLong !in 0L until h.toLong()) continue
                    val y = yLong.toInt()
                    for (xx in 0 until lw) {
                        val xLong = rec.l.toLong() + xx
                        if (xLong !in 0L until w.toLong()) continue
                        val x = xLong.toInt()
                        val i = yy * lw + xx
                        val av = a?.get(i)?.toInt()?.and(0xFF) ?: 255
                        val rv = r?.get(i)?.toInt()?.and(0xFF) ?: 0
                        val gv = g?.get(i)?.toInt()?.and(0xFF) ?: rv
                        val bv = b?.get(i)?.toInt()?.and(0xFF) ?: rv
                        val mv = rec.mask?.let { m ->
                            val mx = x.toLong() - m[1]
                            val my = y.toLong() - m[0]
                            val mp = planes[-2]
                            if (mp != null && mx in 0L until (m[3].toLong() - m[1]) && my in 0L until (m[2].toLong() - m[0])) {
                                mp[(my * (m[3].toLong() - m[1]) + mx).toInt()].toInt() and 0xFF
                            } else {
                                m[4]
                            }
                        } ?: 255
                        val alpha = (av * mv + 127) / 255
                        argb[y * w + x] = (alpha shl 24) or (rv shl 16) or (gv shl 8) or bv
                    }
                }
            }
            out += PsdLayer(rec.name, argb, rec.opacity, rec.visible, blend, rec.clip)
        }
    }

    private fun readPlanes(d: DataInputStream, compression: Int, channels: Int, w: Int, h: Int): Array<ByteArray> {
        checkedPixels(w, h)
        require(channels in 1..56) { "PSD 채널 수 오류" }
        val keep = minOf(channels, 3)
        val planes = Array(keep) { ByteArray(w * h) }
        when (compression) {
            0 -> for (c in 0 until channels) {
                if (c < keep) d.readFully(planes[c]) else d.skipFully(w.toLong() * h)
            }
            1 -> {
                val counts = IntArray(channels * h) { d.readUnsignedShort() }
                for (c in 0 until channels) for (y in 0 until h) {
                    val row = ByteArray(counts[c * h + y]).also { d.readFully(it) }
                    if (c < keep) unpackBits(row, planes[c], y * w, w)
                }
            }
            else -> error("ZIP 압축 PSD는 지원하지 않습니다 (compression=$compression).")
        }
        return planes
    }

    internal fun unpackBits(src: ByteArray, dst: ByteArray, dstOffset: Int, width: Int) {
        var si = 0
        var di = 0
        while (si < src.size && di < width) {
            val n = src[si++].toInt()
            if (n >= 0) {
                repeat(n + 1) { if (si < src.size && di < width) dst[dstOffset + di++] = src[si++] }
            } else if (n != -128) {
                val v = src.getOrNull(si++) ?: return
                repeat(1 - n) { if (di < width) dst[dstOffset + di++] = v }
            }
        }
    }

    private fun DataInputStream.skipFully(n: Long) {
        require(n >= 0) { "PSD 섹션 길이 오류" }
        var left = n
        while (left > 0) {
            val s = skip(left)
            if (s <= 0) { if (read() < 0) throw EOFException(); left-- } else left -= s
        }
    }
}
