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
}
