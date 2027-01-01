package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.GrainTiles
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * ADR-0117: version-3 pencil and texture grain come from pre-rendered tiles. Version-2 strokes keep
 * their dots; version-3 strokes keep the version-2 look on average, stay deterministic and split-safe.
 *
 * [beforeAndAfterCaptures] writes side-by-side PNGs (left: version 2, right: version 3) to
 * build/test-results/testDebugUnitTest/brush-captures for review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GrainTilesTest {

    private fun Bitmap.alphas(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.map { it ushr 24 }.toIntArray()

    private fun ink(b: Bitmap): Long = b.alphas().sumOf { it.toLong() }

    private fun line(n: Int, y0: Float, pressure: (Int) -> Float, tilt: Float = 0f, orientation: Float = 0f) = (0 until n).map { i ->
        RawStylusPoint(
            x = 14f + i * 4f, y = y0 + 14f * sin(i / 8f), t = i * 4L, pressure = pressure(i),
            tilt = tilt, orientation = orientation, toolType = StylusToolType.STYLUS,
        )
    }

    private fun style(brushId: String, version: Int, size: Float, noTip: Boolean = false): StrokeStyle {
        val s = DefaultBrushes.byId(brushId).toStrokeStyle(colorArgb = 0xFF202024, sizePx = size)
        return s.copy(brushVersion = version, tip = if (noTip) null else s.tip)
    }

    private fun stroke(id: String, style: StrokeStyle, pts: List<RawStylusPoint>) =
        StrokeRecord(id, "L", pts, pts.map { Vec2(it.x, it.y) }, style, createdAtMs = 0L)

    private fun render(w: Int, h: Int, vararg strokes: StrokeRecord): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> strokes.forEach { StrokeRasterizer.renderStroke(b, it) } }

    @Test
    fun newStrokesAreVersion3_andVersion2StrokesKeepTheirDots() {
        assertThat(StrokeRasterizer.CURRENT_BRUSH_VERSION).isEqualTo(3)
        assertThat(DefaultBrushes.byId("brush_pencil_hb").toStrokeStyle(0xFF000000).brushVersion).isEqualTo(3)
        val pts = line(50, 50f, { 0.7f })
        val v2 = render(240, 100, stroke("s", style("brush_pencil_hb", 2, 10f), pts))
        val v3 = render(240, 100, stroke("s", style("brush_pencil_hb", 3, 10f), pts))
        // Version 2 still draws its own way, every time; version 3 draws differently.
        assertThat(v2.alphas()).isEqualTo(render(240, 100, stroke("s", style("brush_pencil_hb", 2, 10f), pts)).alphas())
        assertThat(v3.alphas()).isNotEqualTo(v2.alphas())
    }

    @Test
    fun paperTooth_repeatsWithoutASeam_andKeepsItsRange() {
        val p = GrainTiles.PAPER_PERIOD.toFloat()
        for (i in 0 until 200) {
            val x = i * 3.7f
            val y = i * 1.3f
            assertThat(GrainTiles.periodicTooth(x + p, y)).isWithin(1e-3f).of(GrainTiles.periodicTooth(x, y))
            assertThat(GrainTiles.periodicTooth(x, y + p)).isWithin(1e-3f).of(GrainTiles.periodicTooth(x, y))
        }
        val samples = (0 until 4000).map { GrainTiles.periodicTooth(it * 0.73f, it * 1.31f) }
        assertThat(samples.min()).isAtLeast(0f)
        assertThat(samples.max()).isAtMost(1f)
        assertThat(samples.max() - samples.min()).isGreaterThan(0.5f)
        // Firmer pressure lets graphite onto more of the tile.
        fun covered(level: Int) = GrainTiles.paperTile(level).let { b ->
            IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.count { (it ushr 24) > 0 }
        }
        assertThat(covered(GrainTiles.PRESSURE_LEVELS - 1)).isGreaterThan(covered(4))
    }

    @Test
    fun version3_isDeterministic_andTheSameHoweverTheStrokeIsSplit() {
        for ((brush, noTip) in listOf("brush_pencil_hb" to false, "brush_pencil_2b" to false, "brush_texture_charcoal" to true)) {
            val pts = line(70, 50f, { i -> 0.3f + 0.6f * (i % 20) / 20f }, tilt = 0.8f, orientation = 0.6f)
            val st = stroke("split", style(brush, 3, 12f, noTip), pts)
            val whole = render(320, 110, st)
            assertWithMessage(brush).that(whole.alphas()).isEqualTo(render(320, 110, st).alphas())
            val pieces = Bitmap.createBitmap(320, 110, Bitmap.Config.ARGB_8888)
            var from = 0
            for (to in listOf(3, 11, 12, 40, 69)) {
                StrokeRasterizer.renderStroke(pieces, st, segmentFrom = from, segmentTo = to)
                from = to
            }
            assertWithMessage(brush).that(pieces.alphas()).isEqualTo(whole.alphas())
        }
    }

    @Test
    fun version3_keepsThePencilsWeight_andItsPressureResponse() {
        for (brush in listOf("brush_pencil_hb", "brush_pencil_2b", "brush_mechanical")) {
            for (pressure in listOf(0.25f, 0.6f, 1f)) {
                val pts = line(60, 50f, { pressure })
                val v2 = ink(render(260, 100, stroke("w", style(brush, 2, 10f), pts))).toDouble()
                val v3 = ink(render(260, 100, stroke("w", style(brush, 3, 10f), pts))).toDouble()
                println("GRAIN_INK $brush p=$pressure v2=${v2.toLong()} v3=${v3.toLong()} ratio=${"%.3f".format(v3 / v2)}")
                assertWithMessage("$brush at $pressure: v3/v2 = ${v3 / v2}").that(abs(v3 / v2 - 1.0)).isLessThan(0.35)
            }
        }
        val light = ink(render(260, 100, stroke("p", style("brush_pencil_hb", 3, 10f), line(60, 50f, { 0.15f })))).toDouble()
        val firm = render(260, 100, stroke("p", style("brush_pencil_hb", 3, 10f), line(60, 50f, { 1f })))
        assertThat(ink(firm).toDouble()).isGreaterThan(light * 2.5)
        // Still grain, not a flat fill.
        val inside = firm.alphas().filter { it > 40 }
        val mean = inside.average()
        assertThat(inside.map { (it - mean) * (it - mean) }.average()).isGreaterThan(100.0)
    }

    @Test
    fun version3_textureGrain_keepsItsWeight() {
        for (size in listOf(8f, 28f, 60f)) {
            val pts = line(60, 70f, { 0.7f })
            val v2 = ink(render(300, 140, stroke("t", style("brush_texture_charcoal", 2, size, noTip = true), pts))).toDouble()
            val v3 = ink(render(300, 140, stroke("t", style("brush_texture_charcoal", 3, size, noTip = true), pts))).toDouble()
            println("GRAIN_INK texture size=$size v2=${v2.toLong()} v3=${v3.toLong()} ratio=${"%.3f".format(v3 / v2)}")
            assertWithMessage("texture size $size: v3/v2 = ${v3 / v2}").that(abs(v3 / v2 - 1.0)).isLessThan(0.4)
        }
    }

    @Test
    fun erasersKeepTheirVersion2Look() {
        val base = Bitmap.createBitmap(240, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val pts = line(50, 50f, { 0.8f })
        fun erased(version: Int) = base.copy(Bitmap.Config.ARGB_8888, true).also {
            StrokeRasterizer.renderStroke(it, stroke("e", style("brush_pencil_hb", version, 12f).copy(isEraser = true), pts))
        }
        assertThat(erased(3).alphas()).isEqualTo(erased(2).alphas())
    }

    /**
     * Not an assertion: side-by-side captures (left version 2, right version 3) and host render times,
     * for the owner to compare. Host times are Robolectric's software Skia, not a device.
     */
    @Test
    fun beforeAndAfterCaptures() {
        val out = File("build/test-results/testDebugUnitTest/brush-captures").apply { mkdirs() }
        data class Case(val name: String, val brush: String, val size: Float, val noTip: Boolean = false, val tilt: Float = 0f)
        val cases = listOf(
            Case("pencil_hb", "brush_pencil_hb", 10f),
            Case("pencil_hb_big", "brush_pencil_hb", 40f),
            Case("pencil_2b_tilted", "brush_pencil_2b", 8f, tilt = 0.9f),
            Case("pencil_mechanical", "brush_mechanical", 3f),
            Case("texture_charcoal_no_tip", "brush_texture_charcoal", 28f, noTip = true),
        )
        val w = 420
        val h = 260
        for (c in cases) {
            val panels = (2..3).map { version ->
                val st = style(c.brush, version, c.size, c.noTip)
                val strokes = buildList {
                    // Pressure ramp from light to firm.
                    add(stroke("ramp", st, line(95, 40f, { i -> 0.1f + 0.9f * i / 94f }, tilt = c.tilt, orientation = 0.5f)))
                    // Hatching: overlapping strokes share the paper's tooth.
                    for (k in 0 until 14) {
                        val x0 = 30f + k * 9f
                        add(stroke("hatch$k", st, (0 until 30).map { i ->
                            RawStylusPoint(x0 + i * 3f, 110f + i * 4f, i * 4L, 0.55f, c.tilt, 0.5f, StylusToolType.STYLUS)
                        }))
                    }
                    // A circle at firm pressure.
                    add(stroke("circle", st, (0..60).map { i ->
                        val a = i / 60f * 6.2832f
                        RawStylusPoint(320f + 55f * cos(a), 170f + 55f * sin(a), i * 4L, 0.9f, c.tilt, a, StylusToolType.STYLUS)
                    }))
                }
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val t0 = System.nanoTime()
                strokes.forEach { StrokeRasterizer.renderStroke(bmp, it) }
                val firstMs = (System.nanoTime() - t0) / 1e6
                // Median of 5 more renders, after warm-up.
                val times = (0 until 5).map {
                    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val s = System.nanoTime()
                    strokes.forEach { StrokeRasterizer.renderStroke(b, it) }
                    ((System.nanoTime() - s) / 1e6).also { b.recycle() }
                }.sorted()
                println("GRAIN_TIME ${c.name} v$version first=${"%.1f".format(firstMs)}ms median=${"%.1f".format(times[2])}ms")
                bmp
            }
            val sheet = Bitmap.createBitmap(w * 2 + 12, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(panels[0], 0f, 0f, null)
            canvas.drawRect(w.toFloat(), 0f, w + 12f, h.toFloat(), Paint().apply { color = Color.rgb(210, 210, 214) })
            canvas.drawBitmap(panels[1], w + 12f, 0f, null)
            File(out, "${c.name}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertThat(out.listFiles()!!.count { it.extension == "png" }).isAtLeast(cases.size)
    }
}
