package com.pashkite.artium.core.drawing.codec

import com.pashkite.artium.core.model.BlendModeType
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** One pixel layer read from a PSD. [argb] is [width] x [height], placed at ([left], [top]). */
class PsdLayer(
    val name: String,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val argb: IntArray,
    val opacity: Float,
    val visible: Boolean,
    val clipping: Boolean,
    val blendMode: BlendModeType,
    /** Blend key we could not map (kept as normal); null when mapped. */
    val unsupportedBlendKey: String?,
)

class PsdDocument(val widthPx: Int, val heightPx: Int, val layers: List<PsdLayer>, val warnings: List<String>)

/**
 * Reads the pixel layers of a Photoshop PSD (version 1, 8-bit RGB; raw or PackBits channels).
 * Group markers and empty layers are skipped; adjustment/text/smart-object layers come in as the
 * pixels Photoshop stored for them. Unsupported files fail with a message saying why.
 */
object LayeredPsdReader {

    fun read(input: InputStream): PsdDocument {
        val d = DataInputStream(input.buffered())
        val sig = String(ByteArray(4).also { d.readFully(it) }, Charsets.ISO_8859_1)
        require(sig == "8BPS") { "PSD 파일이 아닙니다." }
        val version = d.readUnsignedShort()
        require(version == 1) { "PSB(대용량 PSD, 버전 $version)는 지원하지 않습니다." }
        d.skipFully(6)
        d.readUnsignedShort() // merged channel count
        val height = d.readInt()
        val width = d.readInt()
        val depth = d.readUnsignedShort()
        val mode = d.readUnsignedShort()
        require(depth == 8) { "8비트 PSD만 지원합니다 (이 파일: ${depth}비트)." }
        require(mode == 3) { "RGB 색상 모드 PSD만 지원합니다 (이 파일 모드: $mode)." }
        d.skipFully(d.readInt().toLong()) // color mode data
        d.skipFully(d.readInt().toLong()) // image resources

        val sectionLen = d.readInt().toLong() and 0xFFFFFFFFL
        val warnings = ArrayList<String>()
        if (sectionLen == 0L) {
            return PsdDocument(width, height, emptyList(), listOf("레이어 정보가 없는 PSD입니다 (합성 이미지만 있음)."))
        }
        val layerInfoLen = d.readInt().toLong() and 0xFFFFFFFFL
        if (layerInfoLen == 0L) {
            return PsdDocument(width, height, emptyList(), listOf("레이어 정보가 없는 PSD입니다 (합성 이미지만 있음)."))
        }
        val count = kotlin.math.abs(d.readShort().toInt())

        class Rec(
            val top: Int, val left: Int, val bottom: Int, val right: Int,
            val channels: List<Pair<Int, Long>>,
            val blend: String, val opacity: Int, val clipping: Int, val flags: Int,
            val name: String,
        )

        val recs = ArrayList<Rec>(count)
        repeat(count) {
            val top = d.readInt()
            val left = d.readInt()
            val bottom = d.readInt()
            val right = d.readInt()
            val nch = d.readUnsignedShort()
            val chans = (0 until nch).map { d.readShort().toInt() to (d.readInt().toLong() and 0xFFFFFFFFL) }
            val blendSig = String(ByteArray(4).also { b -> d.readFully(b) }, Charsets.ISO_8859_1)
            require(blendSig == "8BIM") { "레이어 정보가 손상되었습니다." }
            val blend = String(ByteArray(4).also { b -> d.readFully(b) }, Charsets.ISO_8859_1)
            val opacity = d.readUnsignedByte()
            val clipping = d.readUnsignedByte()
            val flags = d.readUnsignedByte()
            d.readUnsignedByte()
            val extraLen = d.readInt()
            val extra = ByteArray(extraLen).also { b -> d.readFully(b) }
            recs += Rec(top, left, bottom, right, chans, blend, opacity, clipping, flags, layerName(extra))
        }

        val layers = ArrayList<PsdLayer>(count)
        for (r in recs) {
            val w = r.right - r.left
            val h = r.bottom - r.top
            val planes = HashMap<Int, ByteArray>()
            for ((id, len) in r.channels) {
                val data = ByteArray(len.toInt()).also { d.readFully(it) }
                if (w > 0 && h > 0) planes[id] = decodeChannel(data, w, h)
            }
            // Section dividers (groups) carry no pixels; skip them and empty layers.
            if (w <= 0 || h <= 0) continue
            val rr = planes[0]
            val gg = planes[1]
            val bb = planes[2]
            if (rr == null || gg == null || bb == null) {
                warnings += "'${r.name}' 레이어는 RGB 채널이 없어 건너뛰었습니다."
                continue
            }
            val aa = planes[-1]
            val argb = IntArray(w * h) { i ->
                val a = aa?.get(i)?.toInt()?.and(0xFF) ?: 255
                (a shl 24) or ((rr[i].toInt() and 0xFF) shl 16) or ((gg[i].toInt() and 0xFF) shl 8) or (bb[i].toInt() and 0xFF)
            }
            val mapped = blendFromKey(r.blend)
            if (mapped == null) warnings += "'${r.name}'의 혼합 모드(${r.blend.trim()})는 지원하지 않아 표준으로 불러왔습니다."
            layers += PsdLayer(
                name = r.name.ifBlank { "레이어" },
                left = r.left,
                top = r.top,
                width = w,
                height = h,
                argb = argb,
                opacity = r.opacity / 255f,
                visible = (r.flags and 2) == 0,
                clipping = r.clipping != 0,
                blendMode = mapped ?: BlendModeType.NORMAL,
                unsupportedBlendKey = if (mapped == null) r.blend else null,
            )
        }
        return PsdDocument(width, height, layers, warnings)
    }

    private fun DataInputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) {
            val k = skip(left)
            if (k <= 0) {
                if (read() < 0) throw EOFException()
                left--
            } else {
                left -= k
            }
        }
    }

    /** Unicode name from the "luni" block if present, else the Pascal name. */
    private fun layerName(extra: ByteArray): String {
        val d = DataInputStream(extra.inputStream())
        val maskLen = d.readInt()
        d.skipFully(maskLen.toLong())
        val rangesLen = d.readInt()
        d.skipFully(rangesLen.toLong())
        val nameLen = d.readUnsignedByte()
        val pascal = String(ByteArray(nameLen).also { d.readFully(it) }, Charsets.ISO_8859_1)
        var consumed = 1 + nameLen
        while (consumed % 4 != 0) {
            d.readUnsignedByte()
            consumed++
        }
        while (d.available() >= 12) {
            val sig = String(ByteArray(4).also { d.readFully(it) }, Charsets.ISO_8859_1)
            if (sig != "8BIM" && sig != "8B64") break
            val key = String(ByteArray(4).also { d.readFully(it) }, Charsets.ISO_8859_1)
            val len = d.readInt()
            if (key == "luni" && len >= 4) {
                val n = d.readInt()
                return String(CharArray(n) { d.readChar() })
            }
            d.skipFully(len.toLong())
        }
        return pascal
    }

    private fun decodeChannel(data: ByteArray, w: Int, h: Int): ByteArray {
        val d = DataInputStream(data.inputStream())
        return when (val compression = d.readUnsignedShort()) {
            0 -> ByteArray(w * h).also { d.readFully(it) }
            1 -> {
                val counts = IntArray(h) { d.readUnsignedShort() }
                val out = ByteArray(w * h)
                for (y in 0 until h) {
                    val row = ByteArray(counts[y]).also { d.readFully(it) }
                    unpackBits(row, out, y * w, w)
                }
                out
            }
            else -> error("ZIP 압축 채널(방식 $compression)은 지원하지 않습니다. Photoshop에서 '호환성 최대화'로 저장해 주세요.")
        }
    }

    private fun unpackBits(src: ByteArray, dst: ByteArray, offset: Int, length: Int) {
        var i = 0
        var o = offset
        val end = offset + length
        while (i < src.size && o < end) {
            val n = src[i].toInt()
            i++
            if (n >= 0) {
                val k = minOf(n + 1, end - o, src.size - i)
                System.arraycopy(src, i, dst, o, k)
                i += n + 1
                o += k
            } else if (n != -128) {
                val k = minOf(1 - n, end - o)
                val v = src[i]
                i++
                repeat(k) { dst[o++] = v }
            }
        }
    }

    private fun blendFromKey(key: String): BlendModeType? = when (key) {
        "norm", "pass" -> BlendModeType.NORMAL
        "mul " -> BlendModeType.MULTIPLY
        "scrn" -> BlendModeType.SCREEN
        "over" -> BlendModeType.OVERLAY
        "lddg" -> BlendModeType.ADD
        else -> null
    }
}
