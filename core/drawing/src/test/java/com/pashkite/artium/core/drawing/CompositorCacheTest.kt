package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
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

/**
 * The live canvas no longer copies raster layers or re-rasterizes every vector stroke on each
 * refresh. These tests pin that the faster path draws exactly the same picture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompositorCacheTest {

    private fun Bitmap.pixels(): List<Int> =
        IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()

    private fun stroke(id: String, layerId: String, y: Float, color: Long): StrokeRecord = StrokeRecord(
        strokeId = id,
        layerId = layerId,
        rawPoints = listOf(
            RawStylusPoint(4f, y, 1L, 0.9f, 0f, 0f, StylusToolType.STYLUS),
            RawStylusPoint(60f, y + 6f, 2L, 0.9f, 0f, 0f, StylusToolType.STYLUS),
        ),
        renderedPoints = listOf(Vec2(4f, y), Vec2(30f, y + 3f), Vec2(60f, y + 6f)),
        style = DefaultBrushes.byType(BrushType.ROUND_BRUSH).toStrokeStyle(color, sizePx = 5f),
        createdAtMs = 1L,
    )

    private fun DrawingEngineController.addLayer(id: String, type: LayerType) {
        execute(
            DocumentCommand.AddLayer(
                sequenceId = nextSeq(),
                timestampMs = 1L,
                layerId = id,
                layerType = type,
                props = LayerProps(name = id),
                insertIndex = state.value.layers.size,
            ),
        )
    }

    private fun DrawingEngineController.draw(layerId: String, s: StrokeRecord) {
        execute(DocumentCommand.AddStroke(sequenceId = nextSeq(), timestampMs = 1L, layerId = layerId, stroke = s))
    }

    private fun DrawingEngineController.uncachedComposite(): Bitmap = LayerCompositor.composite(
        widthPx = state.value.widthPx,
        heightPx = state.value.heightPx,
        layers = state.value.layers,
    )

    @Test
    fun vectorLayer_drawsOnlyNewStrokes_andMatchesFullRedraw() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        c.draw(c.state.value.layers.first().id, stroke("raster", c.state.value.layers.first().id, 30f, 0xFF3050D0))
        c.addLayer("lines", LayerType.VECTOR)
        c.renderComposite()

        repeat(6) { i ->
            c.draw("lines", stroke("v$i", "lines", 4f + i * 8f, 0xFF000000 + i * 0x202020L))
            assertThat(c.renderComposite().pixels()).isEqualTo(c.uncachedComposite().pixels())
        }
        // The controller's cache is private; count renders on a cache driven the same way.
        val cache = VectorLayerCache()
        val layer = c.state.value.layers.first { it.id == "lines" }
        val partial = layer.copy(vectorStrokes = layer.vectorStrokes.take(3))
        cache.get(64, 64, partial)
        cache.get(64, 64, layer)
        cache.get(64, 64, layer)
        assertThat(cache.renderCount).isEqualTo(1)
        assertThat(cache.appendCount).isEqualTo(1)

        // Undo shortens the list: the image is rebuilt, and still matches.
        c.undo()
        c.undo()
        assertThat(c.renderComposite().pixels()).isEqualTo(c.uncachedComposite().pixels())
    }

    @Test
    fun cachedImage_isRebuiltWhenStrokesAreReplacedNotAppended() {
        val cache = VectorLayerCache()
        val base = DrawingLayer(id = "v", type = LayerType.VECTOR, props = LayerProps(name = "v"))
        val a = base.copy(vectorStrokes = listOf(stroke("a", "v", 10f, 0xFF000000)))
        val b = base.copy(vectorStrokes = listOf(stroke("b", "v", 40f, 0xFFFF0000)))
        val imgA = cache.get(64, 64, a).pixels()
        val imgB = cache.get(64, 64, b).pixels()
        assertThat(imgB).isNotEqualTo(imgA)
        assertThat(cache.renderCount).isEqualTo(2)
        assertThat(cache.appendCount).isEqualTo(0)
    }

    @Test
    fun compositing_readsLayerBitmapsWithoutChangingThem() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val base = c.state.value.layers.first().id
        c.draw(base, stroke("a", base, 10f, 0xFFAA2020))
        c.addLayer("clip", LayerType.RASTER)
        c.draw("clip", stroke("b", "clip", 12f, 0x8020AA20))
        c.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = c.nextSeq(),
                timestampMs = 1L,
                layerId = "clip",
                props = LayerProps(name = "clip", clippingMask = true, opacity = 0.6f),
            ),
        )
        val before = c.state.value.layers.map { it.rasterBitmap!!.pixels() }
        repeat(3) { c.renderComposite() }
        assertThat(c.state.value.layers.map { it.rasterBitmap!!.pixels() }).isEqualTo(before)
    }
}
