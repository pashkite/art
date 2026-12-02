package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin

/**
 * The studio stamps a stroke piece by piece while the pen moves (live drawing, no placeholder line),
 * then writes the whole stroke into the layer on pen-up. Both must give the same pixels, or the line
 * would visibly change when the pen is lifted.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveStrokeStampingTest {

    private fun stroke(brushId: String): StrokeRecord {
        val raw = (0 until 40).map { i ->
            RawStylusPoint(
                x = 10f + i * 4f,
                y = 60f + 25f * sin(i / 6f),
                t = i * 8L,
                pressure = (i / 39f).coerceIn(0.05f, 1f), // light -> hard, so width must grow
                tilt = 0f,
                orientation = 0f,
                toolType = StylusToolType.STYLUS,
                tiltSupported = false,
                orientationSupported = false,
            )
        }
        val preset = DefaultBrushes.byId(brushId)
        return StrokeRecord(
            strokeId = "live-test-$brushId",
            layerId = "L",
            rawPoints = raw,
            renderedPoints = raw.map { Vec2(it.x, it.y) },
            style = preset.toStrokeStyle(colorArgb = 0xFF202020, sizePx = 14f),
            createdAtMs = 0L,
        )
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    @Test
    fun stampingInPieces_matchesWholeStroke_forPenAndGrainyPencil() {
        for (brush in listOf("brush_ink_gpen", "brush_pencil_hb")) {
            val s = stroke(brush)
            val whole = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
            StrokeRasterizer.renderStroke(whole, s)

            val pieces = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
            var done = 0
            for (end in listOf(5, 6, 17, 30, Int.MAX_VALUE)) {
                StrokeRasterizer.renderStroke(pieces, s, segmentFrom = done, segmentTo = end)
                done = minOf(end, s.renderedPoints.lastIndex)
            }
            assertThat(pixels(whole).count { Color.alpha(it) > 0 }).isGreaterThan(200)
            assertThat(pixels(pieces)).isEqualTo(pixels(whole))
        }
    }

    @Test
    fun pressureChangesWidthWhileDrawing() {
        val s = stroke("brush_ink_gpen")
        val bmp = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(bmp, s)
        fun inkHeightAt(x: Int) = (0 until bmp.height).count { Color.alpha(bmp.getPixel(x, it)) > 128 }
        // Start of the stroke is drawn with light pressure, the end with full pressure.
        assertThat(inkHeightAt(150)).isGreaterThan(inkHeightAt(16) + 3)
    }

    @Test
    fun transformDrawsTheStrokeAtScreenScale() {
        val s = stroke("brush_ink_gpen")
        val half = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(half, s, transform = Matrix().apply { setScale(0.5f, 0.5f) })
        val inked = pixels(half).count { Color.alpha(it) > 0 }
        assertThat(inked).isGreaterThan(50)
        // Nothing may land outside the scaled stroke's extent (x <= 0.5 * 170 + brush radius).
        assertThat((0 until half.height).none { Color.alpha(half.getPixel(99, it)) > 0 }).isTrue()
    }
}
