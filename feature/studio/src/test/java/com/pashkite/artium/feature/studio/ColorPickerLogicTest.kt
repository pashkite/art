package com.pashkite.artium.feature.studio

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ColorPickerLogicTest {

    @Test
    fun hsvRoundTrip_forPrimaryAndMixedColours() {
        for (argb in listOf(0xFFFF0000L, 0xFF00FF00L, 0xFF0000FFL, 0xFF336699L, 0xFFFFFFFFL, 0xFF000000L)) {
            assertThat(Hsv.fromArgb(argb).toArgb()).isEqualTo(argb)
        }
        val red = Hsv.fromArgb(0xFFFF0000L)
        assertThat(red.h).isWithin(0.5f).of(0f)
        assertThat(red.s).isWithin(1e-3f).of(1f)
        assertThat(Hsv(240f, 1f, 1f).toArgb()).isEqualTo(0xFF0000FFL)
    }

    @Test
    fun hexParsingAndFormatting() {
        assertThat(parseHexColor("#336699")).isEqualTo(0xFF336699L)
        assertThat(parseHexColor("abc")).isEqualTo(0xFFAABBCCL)
        assertThat(parseHexColor("#12345")).isNull()
        assertThat(parseHexColor("#GG0000")).isNull()
        assertThat(argbToHex(0xFF336699L)).isEqualTo("#336699")
    }

    @Test
    fun recentColours_newestFirst_noDuplicates_capped() {
        var r = emptyList<Long>()
        for (c in 1L..20L) r = pushRecentColor(r, c, max = 5)
        assertThat(r).containsExactly(20L, 19L, 18L, 17L, 16L).inOrder()
        r = pushRecentColor(r, 18L, max = 5)
        assertThat(r).containsExactly(18L, 20L, 19L, 17L, 16L).inOrder()
    }
}
