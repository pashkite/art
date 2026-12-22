package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PenDownCacheTest {
    private val style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xff214378, sizePx = 12f)
    private fun vector(id: String, size: Int) = DrawingLayer(id, LayerType.VECTOR, LayerProps(id, opacity = 0.6f),
        vectorStrokes = (0 until size step 256).flatMap { x ->
            (0 until size step 256).map { y ->
                StrokeRecord("$id-$x-$y", id, emptyList(), listOf(Vec2(x + 20f, y + 20f)),
                    style, isVector = true, createdAtMs = 1)
            }
        })

    @Test fun screenAndPenShareLowerCompositeAndProjectSwitchDropsIt() {
        val size = 1024
        val c = DrawingEngineController(widthPx = 32, heightPx = 32)
        val cache = c.javaClass.getDeclaredField("vectorCache").apply { isAccessible = true }.get(c) as VectorLayerCache
        val layers = List(20) { vector("v$it", size) }
        val manifest = ArtiumArchiveManifest(projectId = "one", name = "one", widthPx = size,
            heightPx = size, createdAtMs = 0, updatedAtMs = 0, layerCount = layers.size, commandCount = 0)
        c.loadDocument(ArtiumDocumentData(manifest, layers, emptyList()))
        val live = LiveStrokeComposite(size, size)
        val first = c.renderComposite()
        val renders = cache.renderCount
        check(cache.backdrop(size, size, c.state.value.layers) != null)
        check(cache.retainedBytes <= 64L * 1024 * 1024)
        check(c.beginLiveStroke(live, first))
        check(cache.renderCount == renders)
        live.strokeTarget!!.eraseColor(Color.TRANSPARENT)
        live.update(listOf(Rect(0, 0, size, size)))
        check(live.bitmap.sameAs(LayerCompositor.composite(size, size, layers.dropLast(1))))
        live.end()
        val id = layers.last().id
        val stroke = StrokeRecord("next", id, emptyList(), listOf(Vec2(414f, 420f)), style, createdAtMs = 1)
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = id, stroke = stroke))
        val next = c.renderComposite()
        check(cache.renderCount == renders && !next.sameAs(first))
        check(next.sameAs(LayerCompositor.composite(size, size, c.state.value.layers)))
        check(c.undo() && first.sameAs(c.renderComposite()))
        check(c.redo() && next.sameAs(c.renderComposite()))
        c.loadDocument(ArtiumDocumentData(manifest.copy(projectId = "two"),
            layers.map { it.copy(vectorStrokes = emptyList()) }, emptyList()))
        check(cache.retainedBytes == 0L)
        val blank = c.renderComposite()
        check(c.beginLiveStroke(live, blank))
        live.update(listOf(Rect(0, 0, size, size)))
        check(blank.sameAs(live.bitmap) && blank.getPixel(20, 20) == Color.WHITE)
    }

    @Test fun orderGenerationMasksAndOutputOptionsNeverReuseWrongBase() {
        val cache = VectorLayerCache(64L * 64 * 4)
        val paper = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        val base = DrawingLayer("b", LayerType.RASTER, LayerProps("b"), paper)
        val top = vector("t", 64)
        val stack = listOf(base, vector("a", 64), vector("b2", 64), vector("c", 64), top)
        fun verify(layers: List<DrawingLayer>, color: Int = Color.WHITE, exclude: Boolean = false) {
            val expected = LayerCompositor.composite(64, 64, layers, color, exclude)
            val actual = LayerCompositor.composite(64, 64, layers, color, exclude, cache, cacheBelowTop = true)
            check(expected.sameAs(actual))
        }
        verify(stack)
        check(cache.backdrop(64, 64, stack) != null)
        verify(stack, Color.TRANSPARENT)
        verify(stack.map { it.copy(isPrivate = true) }, exclude = true)
        paper.eraseColor(Color.RED)
        verify(stack)
        verify(stack.drop(1).dropLast(1) + base + top)
        verify(stack.dropLast(1) + top.copy(props = top.props.copy(blendMode = BlendModeType.MULTIPLY)))
        verify(stack.dropLast(1) + top.copy(props = top.props.copy(clippingMask = true)))
        verify(stack.dropLast(1) + top.copy(props = top.props.copy(hasLayerMask = true), maskBitmap = paper))
    }
}
