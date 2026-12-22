package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.SparseRaster
import com.pashkite.artium.core.drawing.layer.RasterDab
import com.pashkite.artium.core.drawing.vector.StrokeBounds
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Desktop experiment for normal blend and small round brushes only. See ADR-0020. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MixedViewportProbe {
    @Test fun render() {
        val side = System.getProperty("probe.side").toInt()
        val layers = System.getProperty("probe.layers").toInt()
        require(side in listOf(8192, 16384, 40000) && layers in listOf(20, 64))
        val heap = ManagementFactory.getMemoryMXBean()
        val meter = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val start = System.nanoTime()
        val count = layers / 2
        val anchors = listOf(128, side / 4 / 256 * 256 + 128, side / 2 / 256 * 256 + 128,
            (side / 256 - 1) * 256 + 128)
        val raster = List(count) { i ->
            val layer = SparseRaster(side, side, 4L * SparseRaster.TILE_BYTES, historyDepth = 0)
            val marks = anchors.map { RasterDab(it + i, it - i, 3, 0x803578ef.toInt()) }
            check(layer.stroke(*marks.toTypedArray()) == SparseRaster.Result.APPLIED)
            layer
        }
        val random = kotlin.random.Random(303)
        val style = StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0x90401020, sizePx = 3f)
        val vectors = List(count) { i ->
            VectorStrokeList.from(List(10240 / count) { j ->
                val centre = anchors[j % 4]
                fun coordinate() = if (j % 5 == 0) centre + random.nextInt(-108, 108) else random.nextInt(side)
                val x = coordinate().toFloat()
                val y = coordinate().toFloat()
                val points = List(4) { Vec2(x + 4 * it, y + it % 2 * 2) }
                StrokeRecord("$i-$j", "v$i", points.mapIndexed { k, p ->
                    RawStylusPoint(p.x, p.y, k.toLong(), 0.7f, 0.3f, 0.1f, StylusToolType.STYLUS)
                }, points, style, isVector = true, createdAtMs = 0)
            })
        }
        val destination = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(destination)
        val buffer = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val target = Rect(0, 0, 256, 256)
        val setup = System.nanoTime() - start
        val tiles = raster.sumOf { it.tileCount }
        check(tiles == count * 4 && vectors.sumOf { it.size } == 10240)
        println("setupNs=$setup tiles=$tiles bitmapBytes=${buffer.allocationByteCount + destination.allocationByteCount}")
        for ((k, span) in listOf(256, 128, 64, 256).withIndex()) {
            val left = anchors[k] - span / 2
            val box = StrokeBounds(left - 16f, left - 16f, left + span + 16f, left + span + 16f)
            val matrix = Matrix().apply {
                setTranslate(-left.toFloat(), -left.toFloat())
                postScale(256f / span, 256f / span)
            }
            val pixels = IntArray(span * span)
            val source = Rect(0, 0, span, span)
            fun draw(cull: Boolean): Int {
                var drawn = 0
                destination.eraseColor(0)
                for (i in 0 until count) {
                    raster[i].readRegion(left, left, span, span, pixels)
                    buffer.setPixels(pixels, 0, span, 0, 0, span, span)
                    canvas.drawBitmap(buffer, source, target, null)
                    buffer.eraseColor(0)
                    val list = vectors[i]
                    for (j in list.indices) {
                        if (cull && !list.mayOverlap(j, box)) continue
                        StrokeRasterizer.renderStroke(buffer, list[j], transform = matrix)
                        drawn++
                    }
                    canvas.drawBitmap(buffer, 0f, 0f, null)
                }
                return drawn
            }
            val drawn = draw(true)
            val reference = IntArray(256 * 256)
            destination.getPixels(reference, 0, 256, 0, 0, 256, 256)
            check(reference.any { it != 0 } && drawn in 1 until 10240)
            val allocated = meter.currentThreadAllocatedBytes
            val begin = System.nanoTime()
            repeat(3) { check(draw(true) == drawn) }
            val elapsed = System.nanoTime() - begin
            val bytes = meter.currentThreadAllocatedBytes - allocated
            val heapUsed = heap.heapMemoryUsage.used
            val fullStart = System.nanoTime()
            check(draw(false) == 10240)
            val fullNs = System.nanoTime() - fullStart
            val actual = IntArray(reference.size)
            destination.getPixels(actual, 0, 256, 0, 0, 256, 256)
            check(reference.contentEquals(actual))
            println("span=$span drawn=$drawn ns3=$elapsed bytes3=$bytes heap=$heapUsed fullNs=$fullNs")
        }
    }
}
