package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.codec.LayeredPsdReader
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class AdvancedPsdReaderSafetyTest {
    private fun raw(psb: Boolean, mode: Int, w: Int, h: Int, channelData: List<Pair<Int, ByteArray>>, layerWidth: Int = w, declaredLength: Long? = null): ByteArray {
        val li = ByteArrayOutputStream()
        DataOutputStream(li).use { l ->
            l.writeShort(1)
            l.writeInt(0); l.writeInt(0); l.writeInt(h); l.writeInt(layerWidth)
            l.writeShort(channelData.size)
            for ((id, data) in channelData) {
                l.writeShort(id)
                val len = declaredLength ?: (data.size + 2L)
                if (psb) l.writeLong(len) else l.writeInt(len.toInt())
            }
            l.writeBytes("8BIM"); l.writeBytes("norm"); l.writeByte(255); l.writeByte(0); l.writeByte(0); l.writeByte(0)
            l.writeInt(12); l.writeInt(0); l.writeInt(0); l.writeByte(3); l.writeBytes("lay")
            for ((_, data) in channelData) { l.writeShort(0); l.write(data) }
        }
        if (li.size() % 2 != 0) li.write(0)
        return ByteArrayOutputStream().also { bos -> DataOutputStream(bos).use { d ->
            d.writeBytes("8BPS"); d.writeShort(if (psb) 2 else 1); d.write(ByteArray(6)); d.writeShort(channelData.size)
            d.writeInt(h); d.writeInt(w); d.writeShort(8); d.writeShort(mode); d.writeInt(0); d.writeInt(0)
            if (psb) { d.writeLong(li.size() + 12L); d.writeLong(li.size().toLong()) }
            else { d.writeInt(li.size() + 8); d.writeInt(li.size()) }
            d.write(li.toByteArray()); d.writeInt(0)
        } }.toByteArray()
    }
    private val rgb = listOf(0 to byteArrayOf(10, 20), 1 to byteArrayOf(30, 40), 2 to byteArrayOf(50, 60))
    @Test fun keepsPsbAndSparseLayerPixels() {
        val ordinary = LayeredPsdReader.read(raw(true, 3, 2, 1, rgb).inputStream())
        assertArrayEquals(intArrayOf(0xff0a1e32.toInt(), 0xff14283c.toInt()), ordinary.layers.single().argb)
        val sparse = LayeredPsdReader.read(raw(true, 3, 40000, 1, rgb, layerWidth = 2).inputStream())
        assertEquals(40000, sparse.widthPx)
        assertEquals(2, sparse.layers.single().width)
    }
    @Test fun rejectsOversizedLayerAndChannelBeforeReadingPayload() {
        assertThrows(IllegalArgumentException::class.java) { LayeredPsdReader.read(raw(true, 3, 2, 1, rgb, layerWidth = Int.MAX_VALUE).inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { LayeredPsdReader.read(raw(true, 3, 2, 1, rgb, declaredLength = Long.MAX_VALUE).inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { LayeredPsdReader.read(raw(false, 3, 2, 1, rgb, declaredLength = -1).inputStream()) }
    }
}
