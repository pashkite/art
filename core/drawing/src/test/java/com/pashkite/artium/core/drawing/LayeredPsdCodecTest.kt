package com.pashkite.artium.core.drawing

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.codec.LayeredPsdCodec
import com.pashkite.artium.core.drawing.codec.PsdBlend
import com.pashkite.artium.core.drawing.codec.PsdDocument
import com.pashkite.artium.core.drawing.codec.PsdLayer
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Random

/**
 * Layered PSD exchange (STUDIO_SPEC 교환 형식). The writer output was also opened with the independent
 * psd-tools 1.27 reader during development (names incl. Korean, opacity, hidden flag, blend keys,
 * clipping, layer bounds all matched); the fixture below was written by psd-tools, not by us.
 */
class LayeredPsdCodecTest {
    private val w = 64
    private val h = 40

    private fun rect(l: Int, t: Int, r: Int, b: Int, argb: Int) = IntArray(w * h).also {
        for (y in t until b) for (x in l until r) it[y * w + x] = argb
    }

    @Test
    fun roundTrip_keepsPixelsNamesOrderOpacityVisibilityBlendAndClipping() {
        val layers = listOf(
            PsdLayer("배경", IntArray(w * h) { -1 }),
            PsdLayer("선화 Line", rect(5, 5, 30, 20, 0xFF102030.toInt()), opacity = 200, blend = PsdBlend.MULTIPLY),
            PsdLayer("채색", rect(0, 0, w, h, 0x8040C080.toInt()), clipping = true, blend = PsdBlend.SCREEN),
            PsdLayer("숨김", rect(20, 10, 60, 38, 0x330000FF), visible = false, blend = PsdBlend.ADD),
            PsdLayer("오버레이", rect(1, 1, 2, 2, 0xFFFFFFFF.toInt()), blend = PsdBlend.OVERLAY),
            PsdLayer("빈 레이어", IntArray(w * h)),
        )
        val composite = IntArray(w * h) { 0xFF808080.toInt() }
        val bytes = ByteArrayOutputStream().also { LayeredPsdCodec.write(PsdDocument(w, h, layers, composite), it) }.toByteArray()
        assertThat(String(bytes, 0, 4, Charsets.US_ASCII)).isEqualTo("8BPS")

        val back = LayeredPsdCodec.read(ByteArrayInputStream(bytes))
        assertThat(back.widthPx).isEqualTo(w)
        assertThat(back.heightPx).isEqualTo(h)
        assertThat(back.layers.map { it.name }).containsExactlyElementsIn(layers.map { it.name }).inOrder()
        assertThat(back.layers.map { it.opacity }).containsExactly(255, 200, 255, 255, 255, 255).inOrder()
        assertThat(back.layers.map { it.visible }).containsExactly(true, true, true, false, true, true).inOrder()
        assertThat(back.layers.map { it.blend }).containsExactly(
            PsdBlend.NORMAL, PsdBlend.MULTIPLY, PsdBlend.SCREEN, PsdBlend.ADD, PsdBlend.OVERLAY, PsdBlend.NORMAL,
        ).inOrder()
        assertThat(back.layers.map { it.clipping }).containsExactly(false, false, true, false, false, false).inOrder()
        layers.zip(back.layers).forEach { (a, b) -> assertThat(b.argb).isEqualTo(a.argb) }
        assertThat(back.composite).isEqualTo(composite)
        assertThat(back.warnings).isEmpty()
    }

    @Test
    fun readsPsdWrittenByAnotherProgram_applyingLayerMasks() {
        val stream = javaClass.getResourceAsStream("/psd/psdtools_masked_layers.psd")!!
        val doc = stream.use { LayeredPsdCodec.read(it.buffered()) }
        assertThat(doc.widthPx).isEqualTo(120)
        assertThat(doc.heightPx).isEqualTo(80)
        assertThat(doc.layers.map { it.name }).containsExactly("Green", "Red").inOrder()
        val green = doc.layers[0]
        val red = doc.layers[1]
        assertThat(green.opacity).isEqualTo(128)
        assertThat(red.visible).isFalse()
        assertThat(green.argb[20 * 120 + 20]).isEqualTo(0xFF0AC81E.toInt())
        // Outside the painted area the other program hid pixels with a layer mask: must load transparent.
        assertThat(red.argb[20 * 120 + 20] ushr 24).isEqualTo(0)
        assertThat(red.argb[40 * 120 + 50]).isEqualTo(0xB4C80000.toInt())
        assertThat(doc.warnings.joinToString()).contains("마스크")
    }

    @Test
    fun packBits_roundTripsRandomRows() {
        val rnd = Random(7)
        repeat(500) {
            val n = rnd.nextInt(700) + 1
            val src = ByteArray(n) { if (rnd.nextInt(3) == 0) rnd.nextInt(256).toByte() else rnd.nextInt(2).toByte() }
            val enc = LayeredPsdCodec.packBits(src, 0, n)
            val dst = ByteArray(n)
            LayeredPsdCodec.unpackBits(enc, dst, 0, n)
            assertThat(dst).isEqualTo(src)
        }
    }

    @Test
    fun rejectsUnsupportedCanvasAndMaliciousLayerSectionBeforeAllocating() {
        fun header(w: Int, h: Int, lmLength: Int): ByteArray = ByteArrayOutputStream().also { bytes ->
            java.io.DataOutputStream(bytes).use { d ->
                d.writeBytes("8BPS"); d.writeShort(1); d.write(ByteArray(6)); d.writeShort(3)
                d.writeInt(h); d.writeInt(w); d.writeShort(8); d.writeShort(3)
                d.writeInt(0); d.writeInt(0); d.writeInt(lmLength)
            }
        }.toByteArray()
        val huge = runCatching { LayeredPsdCodec.read(ByteArrayInputStream(header(30000, 30000, 0))) }.exceptionOrNull()
        assertThat(huge).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(huge!!.message).contains("크기")
        listOf(Int.MAX_VALUE, -1).forEach { n ->
            val error = runCatching { LayeredPsdCodec.read(ByteArrayInputStream(header(64, 64, n))) }.exceptionOrNull()
            assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun rejectsNonPsdAndOversizedDocuments() {
        val notPsd = runCatching { LayeredPsdCodec.read(ByteArrayInputStream("PNG?....".toByteArray())) }
        assertThat(notPsd.isFailure).isTrue()
        val tooBig = runCatching {
            LayeredPsdCodec.write(PsdDocument(40_000, 1, emptyList(), IntArray(40_000)), ByteArrayOutputStream())
        }
        assertThat(tooBig.isFailure).isTrue()
    }
}
