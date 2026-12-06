package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.brush.PaperGrain
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.input.StrokeStabilizer
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.sin

/**
 * Owner's device test (2026-12-06): the line shown while the S Pen is down looked different from the
 * line left after lifting it. Causes fixed: ink density followed the number of points (the committed
 * stroke is smoothed and subdivided, so it got more stamps and turned darker), and the committed
 * stroke had a different id, so the pencil's grain changed on lift.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PenLiftConsistencyTest {

    private fun Bitmap.alphas(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.map { it ushr 24 }.toIntArray()

    private fun ink(b: Bitmap): Long = b.alphas().sumOf { it.toLong() }

    private fun raw(n: Int, pressure: (Int) -> Float = { 0.6f }) = (0 until n).map { i ->
        RawStylusPoint(
            x = 12f + i * 3f, y = 50f + 18f * sin(i / 9f), t = i * 4L, pressure = pressure(i),
            tilt = 0f, orientation = 0f, toolType = StylusToolType.STYLUS,
        )
    }

    private fun render(id: String, brushId: String, rawPts: List<RawStylusPoint>, rendered: List<Vec2>): Bitmap {
        val style = DefaultBrushes.byId(brushId).toStrokeStyle(colorArgb = 0xFF202024, sizePx = 10f)
        return Bitmap.createBitmap(260, 100, Bitmap.Config.ARGB_8888).also {
            StrokeRasterizer.renderStroke(it, StrokeRecord(id, "L", rawPts, rendered, style, createdAtMs = 0L))
        }
    }

    @Test
    fun inkDoesNotDependOnHowDenselyTheLineWasSampled() {
        val pts = raw(60)
        for (brush in listOf("brush_pencil_hb", "brush_ink_gpen", "brush_marker")) {
            val sparse = render("s", brush, pts, pts.map { Vec2(it.x, it.y) })
            val dense = render("s", brush, pts, StrokeStabilizer.catmullRomSubdivide(pts.map { Vec2(it.x, it.y) }, 4))
            val a = ink(sparse).toDouble()
            val b = ink(dense).toDouble()
            assertThat(abs(a - b) / a).isLessThan(0.12)
        }
    }

    @Test
    fun previewMatchesTheCommittedStroke_atHighStabilization() {
        val stabilization = 60
        val pts = raw(70) { i -> 0.3f + 0.6f * i / 69f }
        for (brush in listOf("brush_pencil_hb", "brush_ink_gpen")) {
            val style = DefaultBrushes.byId(brush).toStrokeStyle(colorArgb = 0xFF202024, sizePx = 10f, stabilization = stabilization)
            val preview = LiveStrokePreview(260, 100)
            preview.begin(style, stabilization, strokeId = "pen-lift")
            var i = 0
            for (n in listOf(2, 5, 9, 1, 13, 20, 20)) {
                preview.add(pts.subList(i, i + n))
                i += n
            }
            // What the studio commits on pen-up: same id, stabilized (smoothed + subdivided) points.
            val committed = Bitmap.createBitmap(260, 100, Bitmap.Config.ARGB_8888)
            StrokeRasterizer.renderStroke(
                committed,
                StrokeRecord(preview.strokeId, "L", pts, StrokeStabilizer.stabilize(pts, stabilization), style, createdAtMs = 0L),
            )
            val a = ink(preview.bitmap).toDouble()
            val b = ink(committed).toDouble()
            assertThat(abs(a - b) / b).isLessThan(0.12)
            val pa = preview.bitmap.alphas().map { it > 24 }
            val pb = committed.alphas().map { it > 24 }
            val mismatch = pa.indices.count { pa[it] != pb[it] }
            assertThat(mismatch.toDouble() / pb.count { it }).isLessThan(0.25)
        }
    }

    @Test
    fun previewInPieces_isPixelIdenticalToTheSameStrokeAtOnce() {
        val pts = raw(50)
        val style = DefaultBrushes.byId("brush_pencil_hb").toStrokeStyle(colorArgb = 0xFF202024, sizePx = 10f, stabilization = 0)
        val preview = LiveStrokePreview(260, 100)
        preview.begin(style, 0, strokeId = "same")
        var i = 0
        for (n in listOf(1, 1, 4, 7, 37)) {
            preview.add(pts.subList(i, i + n))
            i += n
        }
        val once = render("same", "brush_pencil_hb", pts, pts.map { Vec2(it.x, it.y) })
        assertThat(preview.bitmap.alphas()).isEqualTo(once.alphas())
    }

    @Test
    fun pencil_firmPressureFillsThePaperTooth_lightPressureCatchesThePeaks() {
        val light = render("p", "brush_pencil_hb", raw(60) { 0.15f }, raw(60).map { Vec2(it.x, it.y) })
        val firm = render("p", "brush_pencil_hb", raw(60) { 1f }, raw(60).map { Vec2(it.x, it.y) })
        assertThat(ink(firm).toDouble()).isGreaterThan(ink(light) * 2.5)
        // Grainy, not a flat fill: inside the firm line the alpha still varies from pixel to pixel.
        val inside = firm.alphas().filter { it > 40 }
        val mean = inside.average()
        val spread = inside.map { (it - mean) * (it - mean) }.average()
        assertThat(spread).isGreaterThan(100.0)
    }

    @Test
    fun strokesSavedBeforeVersion2_keepTheirOldLook() {
        val pts = raw(40)
        val v2 = DefaultBrushes.byId("brush_pencil_hb").toStrokeStyle(colorArgb = 0xFF202024, sizePx = 10f)
        assertThat(v2.brushVersion).isEqualTo(StrokeRasterizer.CURRENT_BRUSH_VERSION)
        fun draw(style: com.pashkite.artium.core.model.StrokeStyle) = Bitmap.createBitmap(260, 100, Bitmap.Config.ARGB_8888).also {
            StrokeRasterizer.renderStroke(it, StrokeRecord("old", "L", pts, pts.map { p -> Vec2(p.x, p.y) }, style, createdAtMs = 0L))
        }
        val v1 = v2.copy(brushVersion = 1)
        // Old strokes take the old path (deterministically), new strokes the new one.
        assertThat(draw(v1).alphas()).isEqualTo(draw(v1).alphas())
        assertThat(draw(v1).alphas()).isNotEqualTo(draw(v2).alphas())
    }

    @Test
    fun paperGrain_isFixedToTheCanvas() {
        assertThat(PaperGrain.tooth(37.2f, 11.9f)).isEqualTo(PaperGrain.tooth(37.2f, 11.9f))
        val samples = (0 until 2000).map { PaperGrain.tooth(it * 0.73f, it * 1.31f) }
        assertThat(samples.min()).isAtLeast(0f)
        assertThat(samples.max()).isAtMost(1f)
        assertThat(samples.max() - samples.min()).isGreaterThan(0.5f)
        assertThat(PaperGrain.threshold(1f)).isLessThan(PaperGrain.threshold(0.2f))
        assertThat(PaperGrain.coverage(0.9f, PaperGrain.threshold(0.1f))).isGreaterThan(0f)
        assertThat(PaperGrain.coverage(0.05f, PaperGrain.threshold(0.1f))).isEqualTo(0f)
    }
}
