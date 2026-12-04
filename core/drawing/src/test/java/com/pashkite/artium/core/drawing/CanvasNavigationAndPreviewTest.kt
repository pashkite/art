package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasNavigationAndPreviewTest {

    private fun near(a: Vec2, b: Vec2, tol: Float = 0.05f) = abs(a.x - b.x) < tol && abs(a.y - b.y) < tol

    @Test
    fun screenAndDocumentRoundTrip_withRotationAndMirror() {
        for (mirror in listOf(false, true)) {
            val vp = ViewportTransform(offsetX = 300f, offsetY = -40f, scale = 1.7f, rotationRadians = -0.9f, mirrored = mirror)
            val doc = vp.screenToDocument(512f, 333f)
            val back = vp.documentToScreen(doc.x, doc.y)
            assertThat(near(back, Vec2(512f, 333f))).isTrue()
        }
    }

    @Test
    fun pinch_keepsTheDocumentPointUnderTheFingers_andScalesByFingerDistance() {
        val vp = ViewportTransform(offsetX = 50f, offsetY = 20f, scale = 1f)
        val a0 = Vec2(400f, 400f); val b0 = Vec2(600f, 400f)
        val docUnderMid = vp.screenToDocument(500f, 400f)
        // Fingers spread to twice the distance and the midpoint moves by (30, -10).
        val a1 = Vec2(330f, 390f); val b1 = Vec2(730f, 390f)
        val next = vp.applyTwoFingerGesture(a0, b0, a1, b1)
        assertThat(next.scale).isWithin(1e-4f).of(2f)
        assertThat(near(next.documentToScreen(docUnderMid.x, docUnderMid.y), Vec2(530f, 390f))).isTrue()
        assertThat(next.rotationRadians).isWithin(1e-4f).of(0f)
    }

    @Test
    fun twist_rotatesTheViewByTheFingerAngle_andSnapsBackNearUpright() {
        val vp = ViewportTransform(scale = 1f)
        val c = Vec2(500f, 500f)
        fun at(angle: Double, r: Float) = Vec2(c.x + r * cos(angle).toFloat(), c.y + r * sin(angle).toFloat())
        val twisted = vp.applyTwoFingerGesture(at(PI, 100f), at(0.0, 100f), at(PI + 0.5, 100f), at(0.5, 100f))
        assertThat(twisted.rotationRadians).isWithin(1e-4f).of(0.5f)
        assertThat(near(twisted.documentToScreen(500f, 500f), c)).isTrue()

        val slightly = vp.applyTwoFingerGesture(at(PI, 100f), at(0.0, 100f), at(PI + 0.05, 100f), at(0.05, 100f))
        val snapped = slightly.snapRotation(500f, 500f)
        assertThat(snapped.rotationRadians).isEqualTo(0f)
        assertThat(near(snapped.documentToScreen(500f, 500f), c)).isTrue()
        assertThat(twisted.snapRotation(500f, 500f).rotationRadians).isWithin(1e-4f).of(0.5f)
    }

    @Test
    fun mirror_flipsLeftAndRightAroundThePivot() {
        val vp = ViewportTransform(offsetX = 100f, offsetY = 0f, scale = 1f)
        val flipped = vp.toggleMirror(600f, 300f)
        // The pivot stays put; a document point 50 px to the right of it now shows 50 px to the left.
        val pivotDoc = vp.screenToDocument(600f, 300f)
        assertThat(near(flipped.documentToScreen(pivotDoc.x, pivotDoc.y), Vec2(600f, 300f))).isTrue()
        assertThat(near(flipped.documentToScreen(pivotDoc.x + 50f, pivotDoc.y), Vec2(550f, 300f))).isTrue()
        val back = flipped.toggleMirror(600f, 300f)
        assertThat(back.mirrored).isFalse()
        assertThat(near(back.documentToScreen(0f, 0f), vp.documentToScreen(0f, 0f))).isTrue()
    }

    @Test
    fun fit_centresTheWholeCanvasUpright() {
        val fitted = ViewportTransform(scale = 3f, rotationRadians = 1f).fitBounds(1000f, 500f, 1200f, 900f, paddingPx = 100f)
        assertThat(fitted.rotationRadians).isEqualTo(0f)
        assertThat(fitted.scale).isWithin(1e-4f).of(1f)
        assertThat(near(fitted.documentToScreen(500f, 250f), Vec2(600f, 450f))).isTrue()
    }

    private fun Bitmap.pixels(): List<Int> = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()

    @Test
    fun livePreview_drawsTheRealBrush_matchingAOneShotRender() {
        val style = DefaultBrushes.byType(BrushType.MARKER).toStrokeStyle(0xFF2050C0, sizePx = 9f, stabilization = 0)
        val pts = (0 until 40).map { i ->
            RawStylusPoint(8f + i * 2f, 30f + 12f * sin(i / 6.0).toFloat(), i.toLong(), 0.4f + i / 80f, 0f, 0f, StylusToolType.STYLUS)
        }
        val preview = LiveStrokePreview(100, 64)
        preview.begin(style, stabilization = 0)
        // Delivered in uneven chunks as MotionEvents would be.
        var i = 0
        for (n in listOf(1, 3, 7, 2, 11, 16)) {
            preview.add(pts.subList(i, i + n))
            i += n
        }
        assertThat(preview.bitmap.pixels().any { it != 0 }).isTrue()

        val oneShot = Bitmap.createBitmap(100, 64, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(
            oneShot,
            StrokeRecord("x", "", pts, pts.map { Vec2(it.x, it.y) }, style, createdAtMs = 0L),
        )
        // Same coverage: every pixel the committed stroke paints is painted in the preview and vice versa.
        val a = preview.bitmap.pixels().map { (it ushr 24) > 8 }
        val b = oneShot.pixels().map { (it ushr 24) > 8 }
        val mismatch = a.indices.count { a[it] != b[it] }
        assertThat(mismatch.toDouble() / b.count { it }).isLessThan(0.03)

        preview.clear()
        assertThat(preview.isActive).isFalse()
        assertThat(preview.bitmap.pixels().all { it == 0 }).isTrue()
    }

    @Test
    fun livePreview_skipsBrushesThatPickUpCanvasColour() {
        assertThat(LiveStrokePreview.supports(DefaultBrushes.byType(BrushType.SMUDGE).toStrokeStyle(0xFF000000))).isFalse()
        assertThat(LiveStrokePreview.supports(DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(0xFF000000))).isTrue()
        assertThat(LiveStrokePreview.supports(DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(0xFF000000).copy(isEraser = true))).isFalse()
    }
}
