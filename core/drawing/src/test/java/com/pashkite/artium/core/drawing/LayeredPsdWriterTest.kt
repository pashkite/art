package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.codec.LayeredPsdWriter
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayeredPsdWriterTest {

    private fun unpackBits(src: ByteArray, expected: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < src.size) {
            val n = src[i].toInt()
            i++
            if (n >= 0) {
                out.write(src, i, n + 1)
                i += n + 1
            } else if (n != -128) {
                repeat(1 - n) { out.write(src[i].toInt()) }
                i++
            }
        }
        return out.toByteArray().also { assertThat(it.size).isEqualTo(expected) }
    }

    @Test
    fun packBits_roundTrips() {
        val samples = listOf(ByteArray(0), byteArrayOf(1), ByteArray(300) { 7 }, ByteArray(257) { (it % 3).toByte() }, byteArrayOf(1, 1, 2, 3, 3, 3, 4))
        for (s in samples) assertThat(unpackBits(LayeredPsdWriter.packBits(s), s.size)).isEqualTo(s)
    }

    @Test
    fun writesLayersWithNamesSettingsAndPixels() {
        val w = 20
        val h = 10
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 10, 10)) }
        val top = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixel(3, 4, Color.argb(128, 0, 0, 255)) }
        val layers = listOf(
            DrawingLayer("a", LayerType.RASTER, LayerProps(name = "배경"), rasterBitmap = base),
            DrawingLayer("b", LayerType.RASTER, LayerProps(name = "Ink", opacity = 0.5f, blendMode = BlendModeType.MULTIPLY, visible = false, clippingMask = true), rasterBitmap = top),
        )
        val bytes = ByteArrayOutputStream().also { LayeredPsdWriter.write(w, h, layers, it) }.toByteArray()
        val d = DataInputStream(bytes.inputStream())
        assertThat(String(ByteArray(4).also { d.readFully(it) })).isEqualTo("8BPS")
        assertThat(d.readShort().toInt()).isEqualTo(1)
        d.skipBytes(6)
        assertThat(d.readShort().toInt()).isEqualTo(3)
        assertThat(d.readInt()).isEqualTo(h)
        assertThat(d.readInt()).isEqualTo(w)
        assertThat(d.readShort().toInt()).isEqualTo(8)
        assertThat(d.readShort().toInt()).isEqualTo(3)
        assertThat(d.readInt()).isEqualTo(0)
        assertThat(d.readInt()).isEqualTo(0)
        val sectionLen = d.readInt()
        val layerInfoLen = d.readInt()
        assertThat(sectionLen).isEqualTo(layerInfoLen + 8)
        assertThat(d.readShort().toInt()).isEqualTo(2)

        data class Rec(val name: String, val channelLens: List<Int>, val blend: String, val opacity: Int, val clip: Int, val flags: Int)
        val recs = (0 until 2).map {
            d.skipBytes(16)
            assertThat(d.readShort().toInt()).isEqualTo(4)
            val lens = (0 until 4).map { d.readShort(); d.readInt() }
            assertThat(String(ByteArray(4).also { d.readFully(it) })).isEqualTo("8BIM")
            val blend = String(ByteArray(4).also { d.readFully(it) })
            val opacity = d.readUnsignedByte()
            val clip = d.readUnsignedByte()
            val flags = d.readUnsignedByte()
            d.readUnsignedByte()
            val extraLen = d.readInt()
            val extra = ByteArray(extraLen).also { d.readFully(it) }
            // Find the Unicode name block.
            val idx = String(extra, Charsets.ISO_8859_1).indexOf("luni")
            val ed = DataInputStream(extra.inputStream().also { s -> s.skip((idx + 8).toLong()) })
            val n = ed.readInt()
            val name = String(CharArray(n) { ed.readChar() })
            Rec(name, lens, blend, opacity, clip, flags)
        }
        assertThat(recs.map { it.name }).containsExactly("배경", "Ink").inOrder()
        assertThat(recs[1].blend).isEqualTo("mul ")
        assertThat(recs[1].opacity).isEqualTo(128)
        assertThat(recs[1].clip).isEqualTo(1)
        assertThat(recs[1].flags and 2).isEqualTo(2)
        assertThat(recs[0].flags and 2).isEqualTo(0)

        // Channel data of the top layer decodes to its pixels (alpha channel first).
        val layerChannels = recs.map { r -> r.channelLens.map { ByteArray(it).also { b -> d.readFully(b) } } }
        fun decode(ch: ByteArray): ByteArray {
            val di = DataInputStream(ch.inputStream())
            assertThat(di.readShort().toInt()).isEqualTo(1)
            val counts = (0 until h).map { di.readUnsignedShort() }
            return counts.map { c -> unpackBits(ByteArray(c).also { di.readFully(it) }, w) }.reduce { a, b -> a + b }
        }
        val alpha = decode(layerChannels[1][0])
        val blue = decode(layerChannels[1][3])
        assertThat(alpha[4 * w + 3].toInt() and 0xFF).isEqualTo(128)
        assertThat(blue[4 * w + 3].toInt() and 0xFF).isEqualTo(255)
        assertThat(alpha[0].toInt()).isEqualTo(0)
        val red = decode(layerChannels[0][1])
        assertThat(red.all { (it.toInt() and 0xFF) == 200 }).isTrue()
    }

    @Test
    fun readerRoundTripsWhatTheWriterWrites() {
        val w = 30
        val h = 12
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(20, 120, 220)) }
        val top = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixel(5, 6, Color.argb(200, 250, 10, 10))
            setPixel(29, 11, Color.argb(255, 1, 2, 3))
        }
        val layers = listOf(
            DrawingLayer("a", LayerType.RASTER, LayerProps(name = "밑색"), rasterBitmap = base),
            DrawingLayer("b", LayerType.RASTER, LayerProps(name = "선화 ✏", opacity = 0.6f, blendMode = BlendModeType.SCREEN, visible = false, clippingMask = true), rasterBitmap = top),
        )
        val bytes = ByteArrayOutputStream().also { LayeredPsdWriter.write(w, h, layers, it) }.toByteArray()
        val doc = com.pashkite.artium.core.drawing.codec.LayeredPsdReader.read(bytes.inputStream())
        assertThat(doc.widthPx).isEqualTo(w)
        assertThat(doc.heightPx).isEqualTo(h)
        assertThat(doc.layers.map { it.name }).containsExactly("밑색", "선화 ✏").inOrder()
        val t = doc.layers[1]
        assertThat(t.blendMode).isEqualTo(BlendModeType.SCREEN)
        assertThat(t.visible).isFalse()
        assertThat(t.clipping).isTrue()
        assertThat(t.opacity).isWithin(0.01f).of(0.6f)
        assertThat(t.argb[6 * w + 5]).isEqualTo(Color.argb(200, 250, 10, 10))
        assertThat(t.argb[11 * w + 29]).isEqualTo(Color.argb(255, 1, 2, 3))
        assertThat(doc.layers[0].argb.all { it == Color.rgb(20, 120, 220) }).isTrue()
        assertThat(doc.warnings).isEmpty()
    }

    @Test
    fun readerRejectsNonPsdWithAMessage() {
        val e = runCatching { com.pashkite.artium.core.drawing.codec.LayeredPsdReader.read(ByteArray(40).inputStream()) }.exceptionOrNull()
        assertThat(e).isNotNull()
        assertThat(e!!.message).contains("PSD")
    }

    /** Hand-built PSD: one 3x2 layer, 16-bit samples, ZIP-with-prediction channels. */
    @Test
    fun readerHandles16BitZipWithPredictionChannels() {
        val w = 3
        val h = 2
        // 16-bit values per channel (alpha, R, G, B), row-major.
        val planes = mapOf(
            -1 to intArrayOf(0xFFFF, 0xFFFF, 0x8000, 0xFFFF, 0x0000, 0xFFFF),
            0 to intArrayOf(0xFF00, 0x1000, 0x2000, 0x3000, 0x4000, 0xAB00),
            1 to intArrayOf(0x0000, 0x0100, 0x0200, 0x0300, 0x0400, 0xCD00),
            2 to intArrayOf(0x1100, 0x2200, 0x3300, 0x4400, 0x5500, 0xEF00),
        )
        fun zipPredicted(values: IntArray): ByteArray {
            val raw = java.io.ByteArrayOutputStream()
            for (y in 0 until h) {
                var prev = 0
                for (x in 0 until w) {
                    val v = values[y * w + x]
                    val delta = if (x == 0) v else (v - prev) and 0xFFFF
                    raw.write(delta shr 8); raw.write(delta and 0xFF)
                    prev = v
                }
            }
            val def = java.util.zip.Deflater()
            def.setInput(raw.toByteArray()); def.finish()
            val buf = ByteArray(256)
            val out = java.io.ByteArrayOutputStream()
            out.write(0); out.write(3)
            while (!def.finished()) { val n = def.deflate(buf); out.write(buf, 0, n) }
            return out.toByteArray()
        }
        val channels = listOf(-1, 0, 1, 2).map { it to zipPredicted(planes.getValue(it)) }
        val bos = java.io.ByteArrayOutputStream()
        val d = java.io.DataOutputStream(bos)
        d.writeBytes("8BPS"); d.writeShort(1); d.write(ByteArray(6)); d.writeShort(3)
        d.writeInt(h); d.writeInt(w); d.writeShort(16); d.writeShort(3); d.writeInt(0); d.writeInt(0)
        val li = java.io.ByteArrayOutputStream()
        val l = java.io.DataOutputStream(li)
        l.writeShort(1)
        l.writeInt(0); l.writeInt(0); l.writeInt(h); l.writeInt(w)
        l.writeShort(4)
        for ((id, data) in channels) { l.writeShort(id); l.writeInt(data.size) }
        l.writeBytes("8BIM"); l.writeBytes("norm"); l.writeByte(255); l.writeByte(0); l.writeByte(0); l.writeByte(0)
        l.writeInt(12); l.writeInt(0); l.writeInt(0); l.writeByte(3); l.writeBytes("abc")
        for ((_, data) in channels) l.write(data)
        l.flush()
        if (li.size() % 2 != 0) li.write(0)
        d.writeInt(li.size() + 8); d.writeInt(li.size()); d.write(li.toByteArray()); d.writeInt(0)
        d.flush()

        val doc = com.pashkite.artium.core.drawing.codec.LayeredPsdReader.read(bos.toByteArray().inputStream())
        assertThat(doc.layers).hasSize(1)
        val px = doc.layers[0].argb
        assertThat(doc.layers[0].name).isEqualTo("abc")
        assertThat(px[0]).isEqualTo(Color.argb(0xFF, 0xFF, 0x00, 0x11))
        assertThat(px[2]).isEqualTo(Color.argb(0x80, 0x20, 0x02, 0x33))
        assertThat(px[5]).isEqualTo(Color.argb(0xFF, 0xAB, 0xCD, 0xEF))
        assertThat(doc.warnings.any { it.contains("16비트") }).isTrue()
    }

    /** Minimal one-layer file with raw (uncompressed) 8-bit channels; [psb] writes the large-document variant. */
    private fun rawPsd(psb: Boolean, mode: Int, w: Int, h: Int, channels: List<Pair<Int, ByteArray>>): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        val d = java.io.DataOutputStream(bos)
        d.writeBytes("8BPS"); d.writeShort(if (psb) 2 else 1); d.write(ByteArray(6)); d.writeShort(channels.size)
        d.writeInt(h); d.writeInt(w); d.writeShort(8); d.writeShort(mode); d.writeInt(0); d.writeInt(0)
        val li = java.io.ByteArrayOutputStream()
        val l = java.io.DataOutputStream(li)
        l.writeShort(1)
        l.writeInt(0); l.writeInt(0); l.writeInt(h); l.writeInt(w)
        l.writeShort(channels.size)
        for ((id, data) in channels) {
            l.writeShort(id)
            if (psb) l.writeLong((data.size + 2).toLong()) else l.writeInt(data.size + 2)
        }
        l.writeBytes("8BIM"); l.writeBytes("norm"); l.writeByte(255); l.writeByte(0); l.writeByte(0); l.writeByte(0)
        l.writeInt(12); l.writeInt(0); l.writeInt(0); l.writeByte(3); l.writeBytes("lay")
        for ((_, data) in channels) { l.writeShort(0); l.write(data) }
        l.flush()
        if (li.size() % 2 != 0) li.write(0)
        if (psb) { d.writeLong((li.size() + 12).toLong()); d.writeLong(li.size().toLong()) } else { d.writeInt(li.size() + 8); d.writeInt(li.size()) }
        d.write(li.toByteArray()); d.writeInt(0)
        d.flush()
        return bos.toByteArray()
    }

    @Test
    fun readerHandlesPsbCmykAndGrayscale() {
        val reader = com.pashkite.artium.core.drawing.codec.LayeredPsdReader
        // PSB, RGB: 2x1 pixels.
        val psb = reader.read(rawPsd(true, 3, 2, 1, listOf(0 to byteArrayOf(10, 20), 1 to byteArrayOf(30, 40), 2 to byteArrayOf(50, 60))).inputStream())
        assertThat(psb.layers.single().argb.toList()).containsExactly(Color.rgb(10, 30, 50), Color.rgb(20, 40, 60)).inOrder()
        // CMYK stored inverted: (255,255,255,255) = paper white; cyan ink (C=0 stored) gives no red.
        val cmyk = reader.read(
            rawPsd(false, 4, 2, 1, listOf(0 to byteArrayOf(-1, 0), 1 to byteArrayOf(-1, -1), 2 to byteArrayOf(-1, -1), 3 to byteArrayOf(-1, -1))).inputStream(),
        )
        assertThat(cmyk.layers.single().argb.toList()).containsExactly(Color.WHITE, Color.rgb(0, 255, 255)).inOrder()
        assertThat(cmyk.warnings.any { it.contains("CMYK") }).isTrue()
        // Grayscale.
        val gray = reader.read(rawPsd(false, 1, 1, 1, listOf(0 to byteArrayOf(100))).inputStream())
        assertThat(gray.layers.single().argb.single()).isEqualTo(Color.rgb(100, 100, 100))
        // Unsupported colour modes still fail with a reason.
        val lab = runCatching { reader.read(rawPsd(false, 9, 1, 1, listOf(0 to byteArrayOf(1))).inputStream()) }.exceptionOrNull()
        assertThat(lab!!.message).contains("색상 모드")
    }
}
