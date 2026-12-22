package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.pashkite.artium.core.drawing.engine.LayerUndoHistory
import kotlin.math.*

/** Desktop probe, run in a fresh JVM per scenario (ADR-0022). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StrokeSpeedProbe {
    @Test fun profile() {
        val mode = System.getProperty("workload")
        val (w,h,n,count) = when (mode) {
            "4k" -> listOf(4096,4096,4,300)
            "a4" -> listOf(2480,3508,10,400)
            "mixed" -> listOf(1024,1024,20,1000)
            else -> listOf(4096,4096,4,24)
        }
        val layers = List(n) { i ->
            val vector = mode == "mixed" && i % 2 == 0
            DrawingLayer("L$i", if (vector) LayerType.VECTOR else LayerType.RASTER, LayerProps("L$i"),
                if (vector) null else Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888))
        }
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val manifest = ArtiumArchiveManifest(projectId = "fixture", name = "test", widthPx = w,
            heightPx = h, createdAtMs = 0, updatedAtMs = 0, layerCount = n, commandCount = 0)
        c.loadDocument(ArtiumDocumentData(manifest, layers, emptyList()))
        val times = linkedMapOf<String, MutableList<Double>>()
        val memory = ManagementFactory.getMemoryMXBean()
        val gc = ManagementFactory.getGarbageCollectorMXBeans()
        val thread = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        fun allocated() = thread.getThreadAllocatedBytes(Thread.currentThread().id)
        var peak = 0L
        var measuring = false
        fun <T> time(key: String, block: () -> T): T {
            val t = System.nanoTime()
            val result = block()
            if (measuring) times.getOrPut(key) { mutableListOf() }.add((System.nanoTime()-t)/1e6)
            return result
        }
        val live = if (mode == "live") LiveStrokeComposite(w,h) else null
        val preview = LiveStrokePreview(w,h)
        val history = LayerUndoHistory(1, 1024*1024)
        var start = 0L
        var collections = 0L
        val snapshots = mutableListOf<List<DrawingLayer>>()
        for (i in 0 until count + 8) {
            if (mode == "mixed" && i >= count + 8 - 12) snapshots += c.state.value.layers
            if (i % 8 == 0) System.gc()
            if (i == 8) {
                measuring = true
                collections = gc.sumOf { it.collectionCount }
                start = allocated()
            }
            val id = "L${if (live != null) n-1 else i%n}"
            val stroke = if (live != null) {
                val before = c.renderComposite()
                val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0xff112233, sizePx = 9f)
                time("begin") {
                    check(c.beginLiveStroke(live,before))
                    preview.begin(style,25,strokeId="s$i",target=live.strokeTarget)
                }
                repeat(65) { k ->
                    val p = RawStylusPoint(2016f+k,2000f+k+i,k.toLong(),0.8f,0.3f,0.2f,StylusToolType.STYLUS)
                    time("move") { preview.add(listOf(p)) }
                    time("update") { live.update(preview.dirtyRects) }
                }
                time("finish") { preview.finish(); live.update(preview.dirtyRects) }
                StrokeRecord("s$i",id,preview.committedRawPoints,preview.committedRenderedPoints,style,createdAtMs=1)
            } else {
                val y = (i*37%97)/97f*h
                val pts = List(80) { k ->
                    val t = k/79f
                    Vec2(t*w,(y+sin(t*9f+i)*h*0.08f+cos(t*3f)*h*0.03f).coerceIn(0f,h-1f))
                }
                val brush = DefaultBrushes.byType(if (i%2==0) BrushType.INK_PEN else BrushType.PENCIL)
                val style = brush.toStrokeStyle(0xff000000L or ((i*2654435761L) and 0xffffffL),sizePx=18f)
                StrokeRecord("s$i",id,emptyList(),pts,style,createdAtMs=1)
            }
            val old = c.state.value.layers
            val cmd = DocumentCommand.AddStroke(c.nextSeq(),1,layerId=id,stroke=stroke)
            time(if (old.first { it.id==id }.type == LayerType.VECTOR) "vector" else "execute") { c.execute(cmd) }
            if (live != null) {
                time("fullDiffControl") { history.record(old,c.state.value.layers,1,false) }
                val result = time("render") { c.renderComposite() }
                check(result.sameAs(live.bitmap))
                preview.clear()
                live.end()
            } else if (mode=="mixed" && i%20==0) {
                time("mixedRender") { c.renderComposite() }
            }
            if (measuring) peak = max(peak,memory.heapMemoryUsage.used)
        }
        if (mode == "mixed") {
            snapshots += c.state.value.layers
            val retained = c.undoHistoryRetainedBytes()
            fun verify(index: Int) {
                val actual = c.state.value.layers
                val expected = snapshots[index]
                check(actual.size == expected.size)
                for ((layer, original) in actual.zip(expected)) {
                    check(layer.id == original.id && layer.vectorStrokes == original.vectorStrokes)
                    original.rasterBitmap?.let { check(it.sameAs(layer.rasterBitmap)) }
                }
                check(c.undoHistoryRetainedBytes() == retained)
            }
            // Last stroke is raster, the first of the last twelve is vector.
            repeat(31) { cycle ->
                measuring = cycle in 5..29
                repeat(12) { step ->
                    time(if (step % 2 == 0) "undoRaster" else "undoVector") { check(c.undo()) }
                    if (cycle == 0 || cycle == 30) verify(11 - step)
                }
                repeat(12) { step ->
                    time(if (step % 2 == 0) "redoVector" else "redoRaster") { check(c.redo()) }
                    if (cycle == 0 || cycle == 30) verify(step + 1)
                }
            }
            println("retained=$retained")
            for (action in listOf("undo", "redo")) {
                times[action] = (times.getValue(action + "Vector") + times.getValue(action + "Raster")).toMutableList()
            }
        } else {
            repeat(12) { time("undo") { check(c.undo()) } }
            repeat(12) { time("redo") { check(c.redo()) } }
        }
        println("$mode heapSample=$peak allocated=${allocated()-start} collections=${gc.sumOf { it.collectionCount }-collections}")
        for ((key,list) in times) {
            if (mode == "mixed" && (key.startsWith("undo") || key.startsWith("redo"))) {
                println("samples $key " + list.joinToString(","))
            }
            list.sort()
            println("$key n=${list.size} avg=${list.average()} p50=${list[(list.size-1)/2]} p95=${list[((list.size-1)*.95).toInt()]}")
        }
    }
}
