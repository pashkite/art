package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.GuideSettings
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.BrushPreset
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BrushTip
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TipStrokeTest {
    private val side = 300
    private val tipBrushes = DefaultBrushes.ALL.filter { it.tip != null }

    private fun raw(points: List<Vec2>, pressure: (Float) -> Float = { 0.2f + 0.8f * sin(it * PI.toFloat()) }) = points.mapIndexed { i, p ->
        RawStylusPoint(p.x, p.y, i * 8L, pressure(i / (points.size - 1f)).coerceIn(0.05f, 1f), 0.6f, 0.8f, StylusToolType.STYLUS, true, true)
    }

    /** A loop that crosses itself. */
    private val loop = List(60) { val t = it / 59f * 2 * PI.toFloat(); Vec2(150 + 95 * sin(t), 150 + 70 * sin(2 * t) + 20 * cos(t)) }

    /** A layer with solid, see-through and empty parts. */
    private fun layer() = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        c.drawRect(0f, 0f, 150f, 200f, Paint().apply { color = Color.rgb(230, 180, 90) })
        c.drawRect(120f, 80f, 300f, 230f, Paint().apply { color = Color.argb(110, 40, 90, 200) })
    }

    private fun Bitmap.all() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun stroke(style: StrokeStyle, points: List<Vec2> = loop, r: List<RawStylusPoint> = raw(points)) = StrokeRecord("id", "L", r, points, style, createdAtMs = 0L)

    private fun BrushPreset.style(opacity: Float = defaultOpacity) = toStrokeStyle(0xFFC03050L, defaultSizePx.coerceAtMost(46f), opacity, 0)

    @Test
    fun whatIsShownWhileDrawing_isWhatIsKept_forEveryBrush() {
        for (b in tipBrushes) {
            val live = layer()
            val preview = LiveStrokePreview(side, side)
            preview.begin(b.style(), 0, strokeId = "id", target = live)
            // The pen's points arrive in uneven lots.
            raw(loop).chunked(7).forEach(preview::add)
            preview.finish()
            val kept = layer()
            StrokeRasterizer.renderStroke(kept, StrokeRecord("id", "L", preview.committedRawPoints, preview.committedRenderedPoints, b.style(), createdAtMs = 0L))
            assertWithMessage(b.id).that(live.all().contentEquals(kept.all())).isTrue()
            assertWithMessage(b.id).that(kept.all().contentEquals(layer().all())).isFalse()
        }
    }

    @Test
    fun symmetryCopies_areShownAsTheyAreKept_whereTheyOverlap() {
        val guides = GuideSettings(symmetryMode = SymmetryMode.VERTICAL, symmetryCenter = Vec2(150f, 150f))
        for (id in listOf("brush_airbrush", "brush_marker", "brush_leaves", "eraser_soft")) {
            val b = DefaultBrushes.byId(id)
            val live = layer()
            val preview = LiveStrokePreview(side, side)
            preview.begin(b.style(0.5f), 0, strokeId = "id", target = live, copies = { DrawingGuides.generateSymmetryStrokes(it, guides) })
            raw(loop).chunked(5).forEach(preview::add)
            preview.finish()
            val kept = layer()
            val whole = StrokeRecord("id", "L", preview.committedRawPoints, preview.committedRenderedPoints, b.style(0.5f), createdAtMs = 0L)
            for (s in DrawingGuides.generateSymmetryStrokes(whole, guides)) StrokeRasterizer.renderStroke(kept, s)
            assertWithMessage(id).that(live.all().contentEquals(kept.all())).isTrue()
        }
    }

    @Test
    fun halfOpacity_isHalfEverywhere_evenWhereTheStrokeCrossesItself() {
        for (id in listOf("brush_cel", "brush_ink_gpen", "brush_fine_liner", "brush_flat_marker")) {
            val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            StrokeRasterizer.renderStroke(bmp, stroke(DefaultBrushes.byId(id).style(0.5f), r = raw(loop) { 1f }))
            assertWithMessage(id).that(bmp.all().maxOf { it ushr 24 }).isWithin(3).of(128)
        }
    }

    @Test
    fun softBrush_fadesWithoutBands() {
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val line = List(40) { Vec2(20f + it * 6.5f, 150f) }
        StrokeRasterizer.renderStroke(bmp, stroke(DefaultBrushes.byId("brush_airbrush").toStrokeStyle(0xFF000000L, 120f, 1f, 0), line, raw(line) { 1f }))
        val down = (150 until 215).map { bmp.getPixel(150, it) ushr 24 }
        assertThat(down.first()).isGreaterThan(90)
        assertThat(down.last()).isLessThan(8)
        // From the middle outwards it only gets lighter, and never in a jump.
        for ((a, b) in down.zipWithNext()) {
            assertThat(b).isAtMost(a + 1)
            assertThat(a - b).isAtMost(10)
        }
    }

    @Test
    fun alphaLockAndSelection_areKept_byEveryBrush() {
        val square = listOf(Vec2(60f, 60f), Vec2(200f, 60f), Vec2(200f, 200f), Vec2(60f, 200f))
        for (b in tipBrushes) {
            val before = layer().all()
            val locked = layer().also { StrokeRasterizer.renderStroke(it, stroke(b.style()), alphaLock = !b.style().isEraser) }.all()
            if (!b.style().isEraser) assertWithMessage(b.id).that(before.indices.count { before[it] ushr 24 != locked[it] ushr 24 }).isEqualTo(0)
            val inside = layer().also { StrokeRasterizer.renderStroke(it, stroke(b.style()), clipPolygon = square) }.all()
            val outside = before.indices.count { i -> before[i] != inside[i] && (i % side !in 59..200 || i / side !in 59..200) }
            assertWithMessage(b.id).that(outside).isEqualTo(0)
        }
    }

    @Test
    fun smudge_movesColour_andAddsNone() {
        val line = List(40) { Vec2(100f + it * 2.5f, 40f) }
        val bmp = layer()
        StrokeRasterizer.renderStroke(bmp, stroke(DefaultBrushes.byId("brush_smudge").style(), line, raw(line) { 1f }))
        // Orange has been pulled into the empty part, and the red of the brush is nowhere.
        val c = bmp.getPixel(168, 40)
        assertThat(c ushr 24).isGreaterThan(60)
        assertThat(Color.red(c)).isIn(215..245)
        assertThat(Color.green(c)).isIn(165..195)
    }

    @Test
    fun watercolour_isDarkerAtTheRim() {
        val line = List(40) { Vec2(20f + it * 6.5f, 150f) }
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        StrokeRasterizer.renderStroke(bmp, stroke(DefaultBrushes.byId("brush_watercolor").toStrokeStyle(0xFF204080L, 60f, 0.7f, 0), line, raw(line) { 1f }))
        val across = (100..200).map { y -> (100..200 step 4).map { x -> bmp.getPixel(x, y) ushr 24 }.average() }
        assertThat(across.max()).isGreaterThan(across[50] * 1.3)
    }

    @Test
    fun strokesWithoutATip_useTheEarlierEngine_andTipsAreSaved() {
        val old = ArtiumJson.decodeFromString(StrokeStyle.serializer(), """{"brushId":"brush_airbrush","brushType":"AIRBRUSH","colorArgb":4278190080,"sizePx":40.0}""")
        assertThat(old.tip).isNull()
        assertThat(DefaultBrushes.effectivePreset(old).tip).isNull()
        val style = DefaultBrushes.byId("brush_leaves").style()
        assertThat(ArtiumJson.decodeFromString(StrokeStyle.serializer(), ArtiumJson.encodeToString(StrokeStyle.serializer(), style))).isEqualTo(style)
        assertThat(DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0xFF000000L).tip).isNull()
        assertThat(DefaultBrushes.ALL.map { it.id }.toSet()).hasSize(DefaultBrushes.ALL.size)
        assertThat(BrushTip().mixes).isFalse()
        assertThat(old.brushType).isEqualTo(BrushType.AIRBRUSH)
    }
}
