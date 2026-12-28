package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.drawing.codec.writeDocumentAtomically
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Row-streaming PNG path for the sparse raster engine. No canvas-sized bitmap; the
 * working strip is bounded to two 4 MiB pixel arrays plus one RGBA scanline and zlib
 * buffers. Normal source-over only, no masks/adjustments. Call off the editor thread:
 * reading a consistent view currently holds the store lock for the entire export.
 */
internal object SparseTilePngExporter {
    data class Layer(val id: Long, val opacity: Float = 1f)

    fun export(
        store: SparseTileJournal,
        target: File,
        layers: List<Layer>,
        background: Int = 0,
        isCancelled: () -> Boolean = { false },
        useManagedIndex: Boolean = false,
    ) = synchronized(store) {
        store.requireSeparateOutput(target)
        require(layers.all { it.id >= 0 && it.opacity in 0f..1f })
        require(!useManagedIndex || store.isManaged)
        val width = store.width
        val height = store.height
        val stripRows = ((4 * 1024 * 1024 / 4) / width).coerceIn(1, 256)
        writeDocumentAtomically(target) { output ->
            val out = DataOutputStream(output.buffered())
            out.writeLong(0x89504e470d0a1a0aUL.toLong())
            val header = java.io.ByteArrayOutputStream(13)
            DataOutputStream(header).use { io ->
                io.writeInt(width); io.writeInt(height)
                io.writeByte(8); io.writeByte(6) // eight-bit RGBA
                io.writeByte(0); io.writeByte(0); io.writeByte(0)
            }
            chunk(out, "IHDR", header.toByteArray(), 13)
            val idat = Idat(out)
            val deflater = Deflater(Deflater.BEST_SPEED)
            try {
                val compressed = DeflaterOutputStream(idat, deflater, 64 * 1024)
                val row = ByteArray(width * 4 + 1) // filter method 0 on every row
                var top = 0
                while (top < height) {
                    check(!isCancelled()) { "PNG export cancelled" }
                    val h = minOf(stripRows, height - top)
                    val pixels = IntArray(width * h) { background }
                    val input = IntArray(width * h)
                    // Managed exports consider only layers with tile coverage in this strip.
                    val stripLayers = if (useManagedIndex) store.visibleLayersInRegion(0, top, width, h)
                        .map { Layer(it.id, it.opacity) } else layers
                    for (layer in stripLayers) {
                        if (layer.opacity == 0f) continue
                        store.readRegion(layer.id, 0, top, width, h, input)
                        for (i in pixels.indices) pixels[i] = over(pixels[i],
                            if (store.premultiplied) straight(input[i]) else input[i], layer.opacity)
                    }
                    for (y in 0 until h) {
                        for (x in 0 until width) {
                            val color = pixels[y * width + x]
                            val at = 1 + x * 4
                            row[at] = (color ushr 16).toByte()
                            row[at + 1] = (color ushr 8).toByte()
                            row[at + 2] = color.toByte()
                            row[at + 3] = (color ushr 24).toByte()
                        }
                        compressed.write(row)
                    }
                    top += h
                }
                compressed.finish()
                idat.flushChunk()
            } finally { deflater.end() }
            chunk(out, "IEND", ByteArray(0), 0)
            out.flush()
        }
    }

    /** PNG expects straight RGBA. The brush journal keeps exact native premultiplied channels. */
    private fun straight(pixel: Int): Int {
        val alpha = pixel ushr 24
        if (alpha == 0) return 0
        if (alpha == 255) return pixel
        fun component(shift: Int) = ((((pixel ushr shift) and 255) * 255 + alpha / 2) / alpha).coerceAtMost(255)
        return (alpha shl 24) or (component(16) shl 16) or (component(8) shl 8) or component(0)
    }

    private fun over(dst: Int, src: Int, opacity: Float): Int {
        val sa = ((src ushr 24) * opacity + 0.5f).toInt()
        if (sa == 0) return dst
        if (sa == 255) return src or 0xff000000.toInt()
        val da = dst ushr 24
        if (da == 0) return (sa shl 24) or (src and 0x00ffffff)
        val weight = da * (255 - sa)
        val alpha = sa * 255 + weight
        fun channel(shift: Int): Int {
            val front = (src ushr shift) and 255
            val back = (dst ushr shift) and 255
            return (front * sa * 255 + back * weight + alpha / 2) / alpha
        }
        return (((alpha + 127) / 255) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun chunk(out: DataOutputStream, type: String, payload: ByteArray, size: Int) {
        val name = type.toByteArray(Charsets.US_ASCII)
        out.writeInt(size)
        out.write(name)
        out.write(payload, 0, size)
        val crc = CRC32().apply { update(name); update(payload, 0, size) }
        out.writeInt(crc.value.toInt())
    }

    private class Idat(private val out: DataOutputStream) : OutputStream() {
        private val buffer = ByteArray(64 * 1024)
        private var used = 0
        override fun write(b: Int) {
            if (used == buffer.size) flushChunk()
            buffer[used++] = b.toByte()
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            var index = off
            var remaining = len
            while (remaining > 0) {
                if (used == buffer.size) flushChunk()
                val n = minOf(buffer.size - used, remaining)
                b.copyInto(buffer, used, index, index + n)
                used += n
                index += n
                remaining -= n
            }
        }
        fun flushChunk() {
            if (used > 0) { chunk(out, "IDAT", buffer, used); used = 0 }
        }
    }
}
