package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.pashkite.artium.core.drawing.layer.VectorLayerCache

/** ADR-0025. Run on the parent and candidate in separate JVMs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DistributedVectorProbe {
    @Test fun appendAndComposite() {
        val (n,total) = System.getProperty("workload").split("-").map { it.toInt() }
        val side = 4096
        val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0x99124ac7, sizePx = 5f)
        fun stroke(i: Int, j: Int): StrokeRecord {
            val rng = kotlin.random.Random(i * 1000003 + j)
            val x = if (j % 10 == 0) rng.nextInt(1,16)*256f-5f else rng.nextFloat()*4096
            val y = rng.nextFloat()*4096
            val length = if (j % 251 == 0) 550f else 9f
            return StrokeRecord("$i-$j", "L$i", emptyList(), listOf(Vec2(x, y), Vec2(x+length, y+length*0.6f)),
                style, isVector = true, createdAtMs = 1)
        }
        val layers = List(n) { i ->
            if (i < 2) {
                val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(0x44432211)
                DrawingLayer("L$i", LayerType.RASTER, LayerProps("L$i"), bmp)
            } else {
                val count = total / (n-2) + if (i-2 < total % (n-2)) 1 else 0
                DrawingLayer("L$i", LayerType.VECTOR, LayerProps("L$i", opacity = 0.75f),
                    vectorStrokes = List(count) { stroke(i, it) })
            }
        }
        val c = DrawingEngineController(widthPx = 16, heightPx = 16)
        val manifest = ArtiumArchiveManifest(projectId = "fixture", name = "test", widthPx = side,
            heightPx = side, createdAtMs = 0, updatedAtMs = 0, layerCount = n, commandCount = 0)
        c.loadDocument(ArtiumDocumentData(manifest, layers, emptyList()))
        val cache = c.javaClass.getDeclaredField("vectorCache").apply { isAccessible = true }.get(c) as VectorLayerCache
        val memory = ManagementFactory.getMemoryMXBean()
        val gc = ManagementFactory.getGarbageCollectorMXBeans()
        var peak = 0L
        var collections = 0L
        repeat(9) { frame ->
            System.gc()
            val before = gc.sumOf { it.collectionCount }
            val full = cache.renderCount
            val added = cache.appendCount
            val s = stroke(n-1, total+frame)
            val start = System.nanoTime()
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = s.layerId, stroke = s))
            val middle = System.nanoTime()
            val output = c.renderComposite()
            val end = System.nanoTime()
            val misses = cache.renderCount - full
            val appends = cache.appendCount - added
            run {
                peak = maxOf(peak, memory.heapMemoryUsage.used)
                collections += gc.sumOf { it.collectionCount } - before
                println("sample $frame ${(middle-start)/1e6} ${(end-middle)/1e6} $misses $appends ${n-2-misses-appends} ${cache.retainedBytes}")
            }
            if (frame == 8) {
                val row = IntArray(side)
                val crc = java.util.zip.CRC32()
                for (y in 0 until side) {
                    output.getPixels(row, 0, side, 0, y, side, 1)
                    for (v in row) for (shift in 0..24 step 8) crc.update(v ushr shift)
                }
                println("crc=${crc.value}")
            }
            val view = android.graphics.Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(view)
            val viewport = com.pashkite.artium.core.drawing.input.ViewportTransform()
            repeat(12) { step ->
                val t = System.nanoTime()
                val transform = viewport.zoomAt(listOf(0.5f,1f,2f,4f)[step%4],0f,0f).panBy(-step*64f,-step*32f)
                canvas.save()
                canvas.translate(transform.offsetX, transform.offsetY)
                canvas.scale(transform.scale, transform.scale)
                canvas.drawBitmap(output,0f,0f,null)
                canvas.restore()
                val drawn = System.nanoTime()
                check(c.undo())
                val undone = System.nanoTime()
                check(c.redo())
                val redone = System.nanoTime()
                if (frame >= 2) println("ops ${(drawn-t)/1e6} ${(undone-drawn)/1e6} ${(redone-undone)/1e6}")
            }
            view.recycle()
            output.recycle()
        }
        println("heap=$peak gc=$collections")
    }
}
