package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.GuideSettings
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * ADR-0013 (owner, 2026-12-16): "Clip Studio, Samsung Notes, Sketchbook, ibisPaint and MediBang do not
 * change the line when the pen is lifted." The stroke is stabilized once while drawing, committed as
 * drawn, and shown inside its layer, so the canvas after pen-up is the canvas before it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WysiwygStrokeTest {

    private val w = 220
    private val h = 120

    private fun Bitmap.px(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun raw(n: Int) = (0 until n).map { i ->
        RawStylusPoint(
            x = 14f + i * 2.7f, y = 60f + 30f * sin(i / 11f), t = i * 4L, pressure = 0.25f + 0.7f * i / n,
            tilt = 0f, orientation = 0f, toolType = StylusToolType.STYLUS,
        )
    }

    private fun feed(preview: LiveStrokePreview, pts: List<RawStylusPoint>, after: () -> Unit = {}) {
        var i = 0
        val sizes = listOf(1, 3, 7, 2, 11, 5, 17, 9)
        var k = 0
        while (i < pts.size) {
            val n = minOf(sizes[k++ % sizes.size], pts.size - i)
            preview.add(pts.subList(i, i + n))
            after()
            i += n
        }
    }

    private fun maxChannelDiff(a: IntArray, b: IntArray): Int {
        var m = 0
        for (i in a.indices) {
            val x = a[i]
            val y = b[i]
            for (shift in intArrayOf(0, 8, 16, 24)) {
                m = maxOf(m, abs(((x ushr shift) and 0xFF) - ((y ushr shift) and 0xFF)))
            }
        }
        return m
    }

    @Test
    fun committedStroke_isPixelIdenticalToWhatWasShown_atAnyStabilization() {
        for (brush in listOf("brush_pencil_hb", "brush_ink_gpen", "brush_marker")) {
            for (stabilization in listOf(0, 20, 60, 95)) {
                val style = DefaultBrushes.byId(brush).toStrokeStyle(colorArgb = 0xFF202024, sizePx = 9f, stabilization = stabilization)
                val preview = LiveStrokePreview(w, h)
                preview.begin(style, stabilization, strokeId = "s-$brush-$stabilization")
                feed(preview, raw(70))
                preview.finish(finishLine = true)

                val committed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                StrokeRasterizer.renderStroke(
                    committed,
                    StrokeRecord(preview.strokeId, "L", preview.committedRawPoints, preview.committedRenderedPoints, style, createdAtMs = 0L),
                )
                assertThat(committed.px()).isEqualTo(preview.bitmap.px())
            }
        }
    }

    @Test
    fun finishLine_endsTheStabilizedLineAtThePen() {
        val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(colorArgb = 0xFF000000, sizePx = 6f, stabilization = 80)
        val preview = LiveStrokePreview(w, h)
        preview.begin(style, 80)
        val pts = raw(50)
        preview.add(pts)
        val lagging = preview.committedRenderedPoints.last()
        val pen = pts.last()
        assertThat(hypot(lagging.x - pen.x, lagging.y - pen.y)).isGreaterThan(2f) // the stabilizer lags
        preview.finish(finishLine = true)
        val end = preview.committedRenderedPoints.last()
        assertThat(end.x).isEqualTo(pen.x)
        assertThat(end.y).isEqualTo(pen.y)
        assertThat(preview.committedRawPoints.size).isEqualTo(preview.committedRenderedPoints.size)
        assertThat(preview.bitmap.getPixel(pen.x.toInt(), pen.y.toInt()) ushr 24).isGreaterThan(0)
        assertThat(preview.dirtyRects).isNotEmpty()
    }

    @Test
    fun aTap_isStampedOnFinish_asTheCommittedDotWillBe() {
        val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(colorArgb = 0xFF000000, sizePx = 8f, stabilization = 40)
        val preview = LiveStrokePreview(w, h)
        preview.begin(style, 40, strokeId = "tap")
        preview.add(raw(1))
        assertThat(preview.bitmap.px().all { it == 0 }).isTrue()
        preview.finish()
        val committed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(
            committed,
            StrokeRecord("tap", "L", preview.committedRawPoints, preview.committedRenderedPoints, style, createdAtMs = 0L),
        )
        assertThat(committed.px().any { it != 0 }).isTrue()
        assertThat(committed.px()).isEqualTo(preview.bitmap.px())
    }

    @Test
    fun symmetryCopies_appearWhileDrawing_exactlyAsCommitted() {
        val guides = GuideSettings(symmetryMode = SymmetryMode.VERTICAL, symmetryCenter = Vec2(w / 2f, h / 2f))
        val style = DefaultBrushes.byId("brush_pencil_hb").toStrokeStyle(colorArgb = 0xFF202024, sizePx = 8f, stabilization = 30)
        val preview = LiveStrokePreview(w, h)
        preview.begin(style, 30, strokeId = "sym", copies = { s -> DrawingGuides.generateSymmetryStrokes(s, guides) })
        feed(preview, raw(30))
        preview.finish()
        val base = StrokeRecord("sym", "L", preview.committedRawPoints, preview.committedRenderedPoints, style, createdAtMs = 0L)
        val committed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (s in DrawingGuides.generateSymmetryStrokes(base, guides)) StrokeRasterizer.renderStroke(committed, s)
        assertThat(committed.px()).isEqualTo(preview.bitmap.px())
    }

    private fun filled(color: Int, l: Int, t: Int, r: Int, b: Int): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), Paint().apply { this.color = color })
        }

    private fun liveEqualsCommitted(
        activeProps: LayerProps,
        aboveProps: LayerProps,
        clipProps: LayerProps?,
        eraser: Boolean = false,
    ) {
        val layers = buildList {
            add(DrawingLayer("bg", LayerType.RASTER, LayerProps("bg"), rasterBitmap = filled(0xFFE8D9B0.toInt(), 0, 0, w, 70)))
            add(DrawingLayer("active", LayerType.RASTER, activeProps, rasterBitmap = filled(0xFF3366CC.toInt(), 40, 20, 160, 100)))
            if (clipProps != null) add(DrawingLayer("clip", LayerType.RASTER, clipProps, rasterBitmap = filled(0x99CC2222.toInt(), 0, 50, w, h)))
            add(DrawingLayer("above", LayerType.RASTER, aboveProps, rasterBitmap = filled(0xFF22AA55.toInt(), 120, 0, 200, h)))
        }
        val current = LayerCompositor.composite(w, h, layers)
        val live = LiveStrokeComposite(w, h)
        assertThat(live.begin(layers, "active", current)).isTrue()
        assertThat(live.strokeAlphaLock).isEqualTo(activeProps.alphaLock)

        val style = DefaultBrushes.byId(if (eraser) "brush_ink_gpen" else "brush_pencil_hb")
            .toStrokeStyle(colorArgb = 0xFF101010, sizePx = 10f, stabilization = 25)
            .copy(isEraser = eraser)
        assertThat(LiveStrokePreview.supports(style, inLayer = true)).isTrue()
        val preview = LiveStrokePreview(w, h)
        preview.begin(style, 25, strokeId = "live", target = live.strokeTarget, alphaLock = live.strokeAlphaLock)
        feed(preview, raw(70)) { live.update(preview.dirtyRects) }
        preview.finish()
        live.update(preview.dirtyRects)

        // Commit the stroke the way DrawingEngineController does, then composite the whole canvas.
        val activeAfter = layers.first { it.id == "active" }.rasterBitmap!!.copy(Bitmap.Config.ARGB_8888, true)
        StrokeRasterizer.renderStroke(
            activeAfter,
            StrokeRecord("live", "active", preview.committedRawPoints, preview.committedRenderedPoints, style, createdAtMs = 0L),
            alphaLock = activeProps.alphaLock,
        )
        val after = layers.map { if (it.id == "active") it.copy(rasterBitmap = activeAfter) else it }
        val expected = LayerCompositor.composite(w, h, after)

        // Nothing changes on pen-up: the canvas shown while drawing is the committed canvas.
        assertThat(maxChannelDiff(live.bitmap.px(), expected.px())).isEqualTo(0)
        // And the stroke did change the canvas (it is not hidden everywhere).
        assertThat(maxChannelDiff(current.px(), expected.px())).isGreaterThan(20)
        // The live overlay was not used: the stroke went into the layer.
        assertThat(preview.bitmap.px().all { it == 0 }).isTrue()
    }

    @Test
    fun liveCanvas_matchesTheCommittedCanvas_underLayersAbove() =
        liveEqualsCommitted(LayerProps("active"), LayerProps("above"), clipProps = null)

    @Test
    fun liveCanvas_matchesTheCommittedCanvas_withOpacityBlendAndAlphaLock() =
        liveEqualsCommitted(
            LayerProps("active", opacity = 0.6f, blendMode = BlendModeType.MULTIPLY, alphaLock = true),
            LayerProps("above", opacity = 0.8f, blendMode = BlendModeType.SCREEN),
            clipProps = null,
        )

    @Test
    fun liveCanvas_matchesTheCommittedCanvas_withAClippedLayerAbove() =
        liveEqualsCommitted(LayerProps("active", opacity = 0.9f), LayerProps("above", blendMode = BlendModeType.OVERLAY), LayerProps("clip", clippingMask = true))

    @Test
    fun liveCanvas_showsTheEraserInPlace() =
        liveEqualsCommitted(LayerProps("active"), LayerProps("above", opacity = 0.5f), clipProps = null, eraser = true)

    @Test
    fun eraser_isOnlyPreviewedInsideTheLayer() {
        val eraser = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0xFF000000).copy(isEraser = true)
        assertThat(LiveStrokePreview.supports(eraser)).isFalse()
        assertThat(LiveStrokePreview.supports(eraser, inLayer = true)).isTrue()
    }

    @Test
    fun liveCanvas_refusesLayersThatTakeNoStrokes() {
        val layers = listOf(DrawingLayer("g", LayerType.GROUP, LayerProps("g")))
        val live = LiveStrokeComposite(w, h)
        val current = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertThat(live.begin(layers, "g", current)).isFalse()
        assertThat(live.isActive).isFalse()
    }
}
