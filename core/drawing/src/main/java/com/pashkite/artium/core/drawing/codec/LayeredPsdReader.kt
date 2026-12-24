package com.pashkite.artium.core.drawing.codec

import com.pashkite.artium.core.model.BlendModeType
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** One pixel layer read from a PSD. [argb] is [width] x [height], placed at ([left], [top]). */
class PsdReadLayer(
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

class PsdReadDocument(val widthPx: Int, val heightPx: Int, val layers: List<PsdReadLayer>, val warnings: List<String>)

/**
 * Reads the pixel layers of a Photoshop PSD or PSB (8- or 16-bit RGB, CMYK or grayscale; raw, PackBits or ZIP channels).
 * Group markers and empty layers are skipped; adjustment/text/smart-object layers come in as the
 * pixels Photoshop stored for them. Unsupported files fail with a message saying why.
 */
object LayeredPsdReader {
    private const val MODE_GRAYSCALE = 1
    private const val MODE_RGB = 3
    private const val MODE_CMYK = 4

    fun read(input: InputStream): PsdReadDocument {
        val d = DataInputStream(input.buffered())
        val warnings0 = ArrayList<String>()
        val sig = String(ByteArray(4).also { d.readFully(it) }, Charsets.ISO_8859_1)
        require(sig == "8BPS") { "PSD 파일이 아닙니다." }
        val version = d.readUnsignedShort()
        require(version == 1 || version == 2) { "알 수 없는 PSD 버전($version)입니다." }
        // PSB (large document format, version 2) widens some length fields to 8 bytes.
        val psb = version == 2
        d.skipFully(6)
        d.readUnsignedShort() // merged channel count
        val height = d.readInt()
        val width = d.readInt()
        val depth = d.readUnsignedShort()
        val mode = d.readUnsignedShort()
        require(depth == 8 || depth == 16) { "8비트·16비트 PSD만 지원합니다 (이 파일: ${depth}비트)." }
        if (depth == 16) warnings0 += "16비트 PSD를 8비트로 변환해 불러왔습니다."
        require(mode == MODE_GRAYSCALE || mode == MODE_RGB || mode == MODE_CMYK) {
            "RGB·CMYK·그레이스케일 PSD만 지원합니다 (이 파일 색상 모드 번호: $mode)."
        }
        if (mode == MODE_CMYK) warnings0 += "CMYK PSD를 RGB로 단순 변환했습니다. 인쇄용 색 관리(ICC)는 적용하지 않아 색이 조금 다를 수 있습니다."
        d.skipFully(d.readInt().toLong()) // color mode data
        d.skipFully(d.readInt().toLong()) // image resources

        val sectionLen = if (psb) d.readLong() else d.readInt().toLong() and 0xFFFFFFFFL
        val warnings = ArrayList<String>(warnings0)
        if (sectionLen == 0L) {
            return PsdReadDocument(width, height, emptyList(), listOf("레이어 정보가 없는 PSD입니다 (합성 이미지만 있음)."))
        }
        val layerInfoLen = if (psb) d.readLong() else d.readInt().toLong() and 0xFFFFFFFFL
        if (layerInfoLen == 0L) {
            return PsdReadDocument(width, height, emptyList(), listOf("레이어 정보가 없는 PSD입니다 (합성 이미지만 있음)."))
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
            val chans = (0 until nch).map {
                d.readShort().toInt() to (if (psb) d.readLong() else d.readInt().toLong() and 0xFFFFFFFFL)
            }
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

        val layers = ArrayList<PsdReadLayer>(count)
        for (r in recs) {
            val w = r.right - r.left
            val h = r.bottom - r.top
            val planes = HashMap<Int, ByteArray>()
            for ((id, len) in r.channels) {
                val data = ByteArray(len.toInt()).also { d.readFully(it) }
                if (w > 0 && h > 0) planes[id] = decodeChannel(data, w, h, depth, psb)
            }
            // Section dividers (groups) carry no pixels; skip them and empty layers.
            if (w <= 0 || h <= 0) continue
            val aa = planes[-1]
            val needed = when (mode) {
                MODE_GRAYSCALE -> listOf(0)
                MODE_CMYK -> listOf(0, 1, 2, 3)
                else -> listOf(0, 1, 2)
            }
            if (needed.any { planes[it] == null }) {
                warnings += "'${r.name}' 레이어는 색 채널이 빠져 있어 건너뛰었습니다."
                continue
            }
            fun u(id: Int, i: Int) = planes.getValue(id)[i].toInt() and 0xFF
            val argb = IntArray(w * h) { i ->
                val a = aa?.get(i)?.toInt()?.and(0xFF) ?: 255
                val (r8, g8, b8) = when (mode) {
                    MODE_GRAYSCALE -> Triple(u(0, i), u(0, i), u(0, i))
                    // PSD stores CMYK inverted (255 = no ink): RGB = inverted ink x inverted black.
                    MODE_CMYK -> Triple(u(0, i) * u(3, i) / 255, u(1, i) * u(3, i) / 255, u(2, i) * u(3, i) / 255)
                    else -> Triple(u(0, i), u(1, i), u(2, i))
                }
                (a shl 24) or (r8 shl 16) or (g8 shl 8) or b8
            }
            val mapped = blendFromKey(r.blend)
            if (mapped == null) warnings += "'${r.name}'의 혼합 모드(${r.blend.trim()})는 지원하지 않아 표준으로 불러왔습니다."
            layers += PsdReadLayer(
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
        return PsdReadDocument(width, height, layers, warnings)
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
        return runCatching { unicodeName(d) }.getOrNull() ?: pascal
    }

    /** Looks for the "luni" block among the additional layer information; null if absent. */
    private fun unicodeName(d: DataInputStream): String? {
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
        return null
    }

    /** One channel as 8-bit samples; 16-bit channels keep their high byte. */
    private fun decodeChannel(data: ByteArray, w: Int, h: Int, depth: Int, psb: Boolean = false): ByteArray {
        val bytesPerSample = depth / 8
        val rowBytes = w * bytesPerSample
        val d = DataInputStream(data.inputStream())
        val raw: ByteArray = when (val compression = d.readUnsignedShort()) {
            0 -> ByteArray(rowBytes * h).also { d.readFully(it) }
            1 -> {
                // Row byte counts are 2 bytes in PSD and 4 bytes in PSB.
                val counts = IntArray(h) { if (psb) d.readInt() else d.readUnsignedShort() }
                val out = ByteArray(rowBytes * h)
                for (y in 0 until h) {
                    val row = ByteArray(counts[y]).also { d.readFully(it) }
                    unpackBits(row, out, y * rowBytes, rowBytes)
                }
                out
            }
            2, 3 -> {
                val packed = data.copyOfRange(2, data.size)
                val out = ByteArray(rowBytes * h)
                val inflater = java.util.zip.Inflater()
                try {
                    inflater.setInput(packed)
                    var n = 0
                    while (n < out.size && !inflater.finished()) {
                        val k = inflater.inflate(out, n, out.size - n)
                        if (k == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                        n += k
                    }
                    require(n == out.size) { "압축된 채널 데이터가 손상되었습니다." }
                } finally {
                    inflater.end()
                }
                if (compression == 3) undoPrediction(out, w, h, bytesPerSample)
                out
            }
            else -> error("알 수 없는 채널 압축 방식($compression)입니다.")
        }
        if (bytesPerSample == 1) return raw
        return ByteArray(w * h) { i -> raw[i * 2] } // big-endian: high byte first
    }

    /** ZIP-with-prediction stores each row as differences from the previous sample. */
    private fun undoPrediction(buf: ByteArray, w: Int, h: Int, bytesPerSample: Int) {
        for (y in 0 until h) {
            val row = y * w * bytesPerSample
            if (bytesPerSample == 1) {
                for (x in 1 until w) buf[row + x] = (buf[row + x] + buf[row + x - 1]).toByte()
            } else {
                var prev = ((buf[row].toInt() and 0xFF) shl 8) or (buf[row + 1].toInt() and 0xFF)
                for (x in 1 until w) {
                    val o = row + x * 2
                    val v = ((((buf[o].toInt() and 0xFF) shl 8) or (buf[o + 1].toInt() and 0xFF)) + prev) and 0xFFFF
                    buf[o] = (v shr 8).toByte()
                    buf[o + 1] = v.toByte()
                    prev = v
                }
            }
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
        else -> PsdBlend.fromKey(key)?.let { BlendModeType.valueOf(it.name) }
    }
}
