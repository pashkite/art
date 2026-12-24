package com.pashkite.artium.core.drawing.codec

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerType
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Writes a Photoshop PSD (version 1, 8-bit RGB) that keeps the document's layers: each raster,
 * vector or text layer becomes a pixel layer with its name (Unicode, so Korean names survive),
 * opacity, blend mode, visibility and clipping. Pixel data is PackBits (RLE) compressed. The merged
 * image (what other apps show as a preview) is the composite on white.
 *
 * Not carried over: groups (their layers are written flat), layer masks, vector/text editability.
 */
object LayeredPsdWriter {

    fun write(widthPx: Int, heightPx: Int, layers: List<DrawingLayer>, out: OutputStream) {
        val exportable = layers.filter { it.type != LayerType.GROUP && it.type != LayerType.ADJUSTMENT }
        val data = DataOutputStream(out.buffered())

        // --- header ---
        data.writeBytes("8BPS")
        data.writeShort(1)
        data.write(ByteArray(6))
        data.writeShort(3) // merged image channels (RGB)
        data.writeInt(heightPx)
        data.writeInt(widthPx)
        data.writeShort(8)
        data.writeShort(3) // RGB
        data.writeInt(0) // color mode data
        data.writeInt(0) // image resources

        // --- layer and mask information ---
        val layerInfo = ByteArrayOutputStream()
        val li = DataOutputStream(layerInfo)
        li.writeShort(exportable.size)
        val channelData = ArrayList<List<ByteArray>>(exportable.size)
        for (layer in exportable) {
            val bmp = pixelsOf(layer, widthPx, heightPx)
            val argb = IntArray(widthPx * heightPx)
            bmp.getPixels(argb, 0, widthPx, 0, 0, widthPx, heightPx)
            if (bmp !== layer.rasterBitmap) bmp.recycle()
            // Channel order: alpha (-1), R (0), G (1), B (2).
            val channels = listOf(24, 16, 8, 0).map { shift -> rleChannel(argb, widthPx, heightPx, shift) }
            channelData += channels

            li.writeInt(0) // top
            li.writeInt(0) // left
            li.writeInt(heightPx) // bottom
            li.writeInt(widthPx) // right
            li.writeShort(4)
            for ((i, id) in listOf(-1, 0, 1, 2).withIndex()) {
                li.writeShort(id)
                li.writeInt(channels[i].size)
            }
            li.writeBytes("8BIM")
            li.writeBytes(blendKey(layer.props.blendMode))
            li.writeByte((layer.props.opacity.coerceIn(0f, 1f) * 255f).roundToInt())
            li.writeByte(if (layer.props.clippingMask) 1 else 0)
            li.writeByte(if (layer.props.visible) 0 else 2) // bit 1 = hidden
            li.writeByte(0)

            val extra = ByteArrayOutputStream()
            val ex = DataOutputStream(extra)
            ex.writeInt(0) // layer mask data
            ex.writeInt(0) // blending ranges
            writePascalName(ex, layer.props.name)
            writeUnicodeName(ex, layer.props.name)
            ex.flush()
            li.writeInt(extra.size())
            li.write(extra.toByteArray())
        }
        for (channels in channelData) for (c in channels) li.write(c)
        li.flush()
        if (layerInfo.size() % 2 != 0) layerInfo.write(0)

        data.writeInt(4 + layerInfo.size() + 4) // section length: layer info length field + data + global mask length
        data.writeInt(layerInfo.size())
        data.write(layerInfo.toByteArray())
        data.writeInt(0) // global layer mask info

        // --- merged image ---
        val merged = LayerCompositor.composite(widthPx, heightPx, layers, backgroundColorArgb = Color.WHITE)
        val px = IntArray(widthPx * heightPx)
        merged.getPixels(px, 0, widthPx, 0, 0, widthPx, heightPx)
        merged.recycle()
        val mergedChannels = listOf(16, 8, 0).map { shift -> packRows(px, widthPx, heightPx, shift) }
        data.writeShort(1) // RLE
        for ((counts, _) in mergedChannels) for (c in counts) data.writeShort(c)
        for ((_, bytes) in mergedChannels) data.write(bytes)
        data.flush()
    }

    private fun pixelsOf(layer: DrawingLayer, w: Int, h: Int): Bitmap = when (layer.type) {
        LayerType.RASTER, LayerType.REFERENCE -> layer.rasterBitmap ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        else -> LayerCompositor.renderLayerToBitmap(w, h, layer) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }

    private fun blendKey(mode: BlendModeType): String = when (mode) {
        BlendModeType.NORMAL -> "norm"
        BlendModeType.MULTIPLY -> "mul "
        BlendModeType.SCREEN -> "scrn"
        BlendModeType.OVERLAY -> "over"
        BlendModeType.ADD -> "lddg" // linear dodge (add)
        else -> PsdBlend.valueOf(mode.name).key
    }

    /** Pascal string padded so that (length byte + text) is a multiple of 4; non-ASCII becomes '?'. */
    private fun writePascalName(out: DataOutputStream, name: String) {
        val ascii = name.map { if (it.code in 32..126) it.code.toByte() else '?'.code.toByte() }.take(255).toByteArray()
        out.writeByte(ascii.size)
        out.write(ascii)
        var total = 1 + ascii.size
        while (total % 4 != 0) {
            out.writeByte(0)
            total++
        }
    }

    /** "luni" additional layer info: the real (Unicode) layer name. */
    private fun writeUnicodeName(out: DataOutputStream, name: String) {
        val body = ByteArrayOutputStream()
        val b = DataOutputStream(body)
        b.writeInt(name.length)
        b.writeChars(name) // UTF-16 big endian
        b.flush()
        while (body.size() % 4 != 0) body.write(0)
        out.writeBytes("8BIM")
        out.writeBytes("luni")
        out.writeInt(body.size())
        out.write(body.toByteArray())
    }

    /** One layer channel: compression (1 = RLE), row byte counts, packed rows. */
    private fun rleChannel(argb: IntArray, w: Int, h: Int, shift: Int): ByteArray {
        val (counts, bytes) = packRows(argb, w, h, shift)
        val out = ByteArrayOutputStream(2 + counts.size * 2 + bytes.size)
        val d = DataOutputStream(out)
        d.writeShort(1)
        for (c in counts) d.writeShort(c)
        d.write(bytes)
        d.flush()
        return out.toByteArray()
    }

    private fun packRows(argb: IntArray, w: Int, h: Int, shift: Int): Pair<IntArray, ByteArray> {
        val counts = IntArray(h)
        val all = ByteArrayOutputStream()
        val row = ByteArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) row[x] = ((argb[y * w + x] ushr shift) and 0xFF).toByte()
            val packed = packBits(row)
            counts[y] = packed.size
            all.write(packed)
        }
        return counts to all.toByteArray()
    }

    /** Apple PackBits: runs of 2..128 equal bytes as (1 - n, byte); literals as (n - 1, bytes...). */
    internal fun packBits(src: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(src.size + src.size / 128 + 1)
        var i = 0
        val n = src.size
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && src[i + run] == src[i]) run++
            if (run >= 2) {
                out.write(1 - run)
                out.write(src[i].toInt())
                i += run
            } else {
                val start = i
                var len = 0
                while (i < n && len < 128) {
                    if (i + 1 < n && src[i] == src[i + 1]) break
                    i++
                    len++
                }
                out.write(len - 1)
                out.write(src, start, len)
            }
        }
        return out.toByteArray()
    }
}
