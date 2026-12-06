package com.pashkite.artium.feature.studio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CanvasUnitTest {
    @Test
    fun printSizesBecomePixelsThroughDpi() {
        // A4 = 210 × 297 mm
        assertThat(CanvasUnit.MM.toPx(210.0, 350)).isEqualTo(2894)
        assertThat(CanvasUnit.MM.toPx(297.0, 350)).isEqualTo(4093)
        assertThat(CanvasUnit.MM.toPx(210.0, 600)).isEqualTo(4961)
        assertThat(CanvasUnit.CM.toPx(21.0, 350)).isEqualTo(2894)
        assertThat(CanvasUnit.INCH.toPx(2.0, 300)).isEqualTo(600)
        assertThat(CanvasUnit.PX.toPx(1234.0, 72)).isEqualTo(1234)
    }

    @Test
    fun switchingUnitsKeepsTheSameCanvas() {
        val px = CanvasUnit.MM.toPx(182.0, 350)
        val inInch = CanvasUnit.INCH.fromPx(px, 350)
        assertThat(CanvasUnit.INCH.toPx(inInch, 350)).isEqualTo(px)
    }

    @Test
    fun dpiAndLengthsAreValidatedNotGuessed() {
        assertThat(CanvasResolution.parseDpi("350")).isEqualTo(350)
        assertThat(CanvasResolution.parseDpi("0")).isNull()
        assertThat(CanvasResolution.parseDpi("2401")).isNull()
        assertThat(CanvasResolution.parseDpi("abc")).isNull()
        assertThat(CanvasResolution.parseLength("182,5")).isEqualTo(182.5)
        assertThat(CanvasResolution.parseLength("-3")).isNull()
    }
}
