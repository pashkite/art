package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Desktop comparison only. Use the same fixture and JVM flags on both revisions. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VectorEditProbe {
    @Test fun appendAndErase() {
        val meter = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        fun measure(label: String, operation: () -> Unit) {
            val allocated = meter.currentThreadAllocatedBytes
            val start = System.nanoTime()
            operation()
            val elapsed = System.nanoTime() - start
            val bytes = meter.currentThreadAllocatedBytes - allocated
            println("$label ns=$elapsed threadBytes=$bytes heap=${ManagementFactory.getMemoryMXBean().heapMemoryUsage.used}")
        }
        val controller = DrawingEngineController(widthPx = 1024, heightPx = 1024)
        controller.execute(DocumentCommand.AddLayer(sequenceId = controller.nextSeq(), timestampMs = 1,
            layerId = "v", layerType = LayerType.VECTOR, props = LayerProps("v"), insertIndex = 1))
        val style = StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0xff000000, sizePx = 2f)
        val strokes = List(10000) { i ->
            val x = (i % 100) * 10f
            val y = (i / 100) * 10f
            StrokeRecord("s$i", "v", emptyList(), List(8) { Vec2(x + it, y) }, style, createdAtMs = 1)
        }
        measure("append") {
            for (stroke in strokes) controller.execute(DocumentCommand.AddStroke(
                sequenceId = controller.nextSeq(), timestampMs = 1, layerId = "v", stroke = stroke))
        }
        check(controller.state.value.layers.last().vectorStrokes.size == 10000)
        val path = List(32) { Vec2(500f, 499f + it / 16f) }
        measure("intersection") {
            controller.execute(DocumentCommand.EraseStroke(sequenceId = controller.nextSeq(),
                timestampMs = 2, layerId = "v", eraseMode = EraseMode.INTERSECTION,
                eraserPath = path, eraserRadiusPx = 1f))
        }
        check(controller.state.value.layers.last().vectorStrokes.size == 9999)
        check(controller.undo() && controller.state.value.layers.last().vectorStrokes.size == 10000)
        check(controller.redo() && controller.state.value.layers.last().vectorStrokes.size == 9999)
    }
}
