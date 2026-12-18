package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.brush.BrushPreviewRenderer
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Brush picker previews come from the real brush engine and are cached by brush id + engine version. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushPreviewRendererTest {

    private val ink = Color.rgb(0xE6, 0xE6, 0xE8)

    @Before
    fun clear() = BrushPreviewRenderer.clear()

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun inked(b: Bitmap) = pixels(b).count { Color.alpha(it) > 0 }

    @Test
    fun everyBuiltInBrush_drawsAVisibleStroke_includingErasers() {
        DefaultBrushes.ALL.forEach { preset ->
            val b = BrushPreviewRenderer.render(preset, 288, 104, ink)
            assertWithMessage(preset.id).that(inked(b)).isGreaterThan(200)
        }
    }

    @Test
    fun grainyPencil_andHardPen_giveDifferentPreviews() {
        val pencil = BrushPreviewRenderer.render(DefaultBrushes.byId("brush_pencil_hb"), 288, 104, ink)
        val gpen = BrushPreviewRenderer.render(DefaultBrushes.byId("brush_ink_gpen"), 288, 104, ink)
        val charcoal = BrushPreviewRenderer.render(DefaultBrushes.byId("brush_texture_charcoal"), 288, 104, ink)
        assertThat(pixels(pencil).contentEquals(pixels(gpen))).isFalse()
        assertThat(pixels(charcoal).contentEquals(pixels(gpen))).isFalse()
        // The pencil's paper tooth leaves partly covered pixels inside the line; the G-pen is mostly solid.
        fun partial(b: Bitmap) = pixels(b).count { Color.alpha(it) in 1..200 }.toFloat() / inked(b)
        assertThat(partial(pencil)).isGreaterThan(partial(gpen))
    }

    @Test
    fun previews_areDeterministic_andCachedByIdAndEngineVersion() {
        val p = DefaultBrushes.byId("brush_pencil_hb")
        val a = BrushPreviewRenderer.render(p, 200, 80, ink)
        val b = BrushPreviewRenderer.render(p, 200, 80, ink)
        assertThat(pixels(a).contentEquals(pixels(b))).isTrue()

        val first = BrushPreviewRenderer.preview(p, 200, 80, ink)
        assertThat(BrushPreviewRenderer.preview(p, 200, 80, ink)).isSameInstanceAs(first)
        assertThat(BrushPreviewRenderer.cached(p, 200, 80, ink)).isSameInstanceAs(first)

        val key = BrushPreviewRenderer.cacheKey(p, 200, 80, ink)
        assertThat(key).startsWith("${p.id}@v${StrokeRasterizer.CURRENT_BRUSH_VERSION}")
        // An edited custom brush with the same id gets its own preview.
        assertThat(BrushPreviewRenderer.cacheKey(p.copy(pressureSizeInfluence = 0.1f), 200, 80, ink)).isNotEqualTo(key)
    }
}
