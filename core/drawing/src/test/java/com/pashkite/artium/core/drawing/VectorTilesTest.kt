package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VectorTilesTest {
    private val w = 1031
    private val h = 779
    private fun bitmap(color: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    private fun line(id: String, x: Float, y: Float, type: BrushType = BrushType.INK_PEN) =
        StrokeRecord(id, "v", emptyList(), listOf(Vec2(x - 10.2f, y - 2.3f), Vec2(x + 16.5f, y + 3.2f)),
            DefaultBrushes.byType(type).toStrokeStyle(0xff58da72, sizePx = 10.5f, opacity = 0.47f),
            isVector = true, createdAtMs = 0L)

    @Test fun cachedCompositesMatchFullReplayAcrossBoundariesAndMaskChanges() {
        val cache = VectorLayerCache()
        val bottom = DrawingLayer("b", LayerType.RASTER, LayerProps("b"), bitmap(0x99558822.toInt()))
        val layer = DrawingLayer("v", LayerType.VECTOR, LayerProps("v", opacity = 0.63f),
            vectorStrokes = listOf(line("a", 256f, 256f), line("b", 1024f, 770f, BrushType.PENCIL)))
        fun compare(stack: List<DrawingLayer>) {
            val full = LayerCompositor.composite(w, h, stack, 0)
            repeat(2) { check(full.sameAs(LayerCompositor.composite(w, h, stack, 0, vectorCache = cache))) }
        }
        compare(listOf(bottom, layer))
        check(cache.retainedBytes in 1 until w.toLong() * h * 2)
        for (mode in BlendModeType.entries) {
            compare(listOf(bottom, layer.copy(props = layer.props.copy(blendMode = mode))))
        }
        compare(listOf(bottom, layer.copy(maskBitmap = bitmap(0x66445566), props = layer.props.copy(hasLayerMask = true))))
        compare(listOf(layer, bottom.copy(props = bottom.props.copy(clippingMask = true))))
        check(cache.renderCount == 1)
        val old = cache.get(w, h, layer)
        val edited = layer.copy(vectorStrokes = listOf(line("a", 620f, 351f)))
        compare(listOf(bottom, edited))
        check(cache.renderCount == 2)
        check(old.sameAs(LayerCompositor.renderLayerToBitmap(w, h, layer)))
        check(cache.get(513, 513, layer).sameAs(LayerCompositor.renderLayerToBitmap(513, 513, layer)))
        cache.clear()
        check(cache.retainedBytes == 0L)
    }

    @Test fun appendingReusesUnchangedTilesAndUndoRestoresOriginal() {
        val c = DrawingEngineController(widthPx = w, heightPx = h)
        c.execute(DocumentCommand.AddLayer(sequenceId = c.nextSeq(), timestampMs = 0, layerId = "v",
            layerType = LayerType.VECTOR, props = LayerProps("v"), insertIndex = 1))
        fun compare() {
            val reference = LayerCompositor.composite(w, h, c.state.value.layers)
            repeat(2) { check(reference.sameAs(c.renderComposite())) }
        }
        val strokes = listOf(line("a", 256f, 256f), line("b", 900f, 660f), line("c", 256f, 256f, BrushType.ERASER_STROKE))
        for (s in strokes) {
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 0, layerId = "v", stroke = s))
            compare()
        }
        repeat(3) { check(c.undo()); compare() }
        repeat(3) { check(c.redo()); compare() }
        val cache = VectorLayerCache(256L * 256 * 4)
        val layer = c.state.value.layers.last()
        check(cache.get(w, h, layer).sameAs(LayerCompositor.renderLayerToBitmap(w, h, layer)))
        check(cache.retainedBytes == 0L)
    }
}
