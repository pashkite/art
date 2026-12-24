package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** ADR-0026: the layer being drawn on is replayed once, and every shortcut gives the pixels of a full replay. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActiveVectorLayerTest {
    private val w = 1031
    private val h = 779
    private val tile = 256L * 256 * 4

    private fun stroke(id: String, type: BrushType, points: List<Vec2>, clip: List<Vec2> = emptyList(), size: Float = 23f) =
        StrokeRecord(id, "v", emptyList(), points, DefaultBrushes.byType(type).toStrokeStyle(0xffd84a72, sizePx = size, opacity = 0.6f),
            isVector = true, createdAtMs = 0L, clipPolygon = clip)

    private fun full(layer: DrawingLayer) = LayerCompositor.renderLayerToBitmap(w, h, layer)!!

    private fun cacheOf(c: DrawingEngineController) =
        c.javaClass.getDeclaredField("vectorCache").apply { isAccessible = true }.get(c) as VectorLayerCache

    @Test fun everyBrushMatchesFullReplayAfterAppendUndoAndRedo() {
        val c = DrawingEngineController(widthPx = w, heightPx = h)
        c.execute(DocumentCommand.AddLayer(sequenceId = c.nextSeq(), timestampMs = 0, layerId = "v",
            layerType = LayerType.VECTOR, props = LayerProps("v", opacity = 0.63f), insertIndex = 1))
        c.selectLayer("v")
        val cache = cacheOf(c)
        val live = LiveStrokeComposite(w, h)
        fun compare() {
            val shown = c.renderComposite()
            check(shown.sameAs(LayerCompositor.composite(w, h, c.state.value.layers)))
            check(c.beginLiveStroke(live, shown))
            check(live.strokeTarget!!.sameAs(full(c.state.value.layers.last())))
            live.end()
        }
        compare()
        val across = listOf(Vec2(240f, 250f), Vec2(275f, 262f), Vec2(300f, 235f))
        val strokes = BrushType.entries.mapIndexed { i, type -> stroke("a$i", type, across.map { Vec2(it.x + i * 9f, it.y + i * 6f) }) } +
            // Stamps outside the canvas sample its edge.
            stroke("off", BrushType.INK_PEN, listOf(Vec2(1020f, 300f), Vec2(1030f, 400f))) +
            stroke("smudgeOff", BrushType.SMUDGE, listOf(Vec2(1500f, 330f), Vec2(1010f, 340f))) +
            stroke("oilOff", BrushType.OIL_STYLE, listOf(Vec2(-400f, 250f), Vec2(20f, 255f))) +
            stroke("clip", BrushType.INK_PEN, listOf(Vec2(200f, 500f), Vec2(600f, 520f)),
                clip = listOf(Vec2(250f, 480f), Vec2(520f, 500f), Vec2(400f, 560f)))
        for (s in strokes) {
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 0, layerId = "v", stroke = s))
            compare()
        }
        repeat(strokes.size) { check(c.undo()); compare() }
        repeat(strokes.size) { check(c.redo()); compare() }
        check(cache.renderCount == 1) { "replayed ${cache.renderCount} times" }
        check(cache.appendCount == strokes.size)
    }

    @Test fun olderVersionsStayWithinBudgetAndEvictedOnesAreRedrawnCorrectly() {
        val cache = VectorLayerCache(maxBytes = 0, maxActiveExtraBytes = 2 * tile)
        cache.setActiveLayer("v")
        var list = VectorStrokeList.from(listOf(stroke("0", BrushType.INK_PEN, listOf(Vec2(100f, 100f)))))
        val base = DrawingLayer("v", LayerType.VECTOR, LayerProps("v"), vectorStrokes = list)
        val history = mutableListOf(base)
        cache.get(w, h, base)
        for (i in 1..6) {
            list = VectorStrokeList.append(list, listOf(stroke("$i", BrushType.INK_PEN, listOf(Vec2(100f + i, 100f)))))
            history += base.copy(vectorStrokes = list)
            check(cache.get(w, h, history.last()).sameAs(full(history.last())))
            check(cache.retainedBytes <= 3 * tile)
        }
        check(cache.renderCount == 1 && cache.appendCount == 6)
        cache.get(w, h, history[5])
        cache.get(w, h, history[4])
        check(cache.renderCount == 1)
        check(cache.get(w, h, history[0]).sameAs(full(history[0])))
        check(cache.renderCount == 2)
        // A new branch after undo extends the version on screen, not the newest one.
        val branch = base.copy(vectorStrokes = VectorStrokeList.append(history[0].vectorStrokes,
            listOf(stroke("branch", BrushType.PENCIL, listOf(Vec2(500f, 500f), Vec2(560f, 530f))))))
        check(cache.get(w, h, branch).sameAs(full(branch)))
        check(cache.renderCount == 2)
        val edited = base.copy(vectorStrokes = listOf(stroke("other", BrushType.INK_PEN, listOf(Vec2(700f, 300f)))))
        check(cache.get(w, h, edited).sameAs(full(edited)))
        check(cache.get(513, 300, edited).sameAs(LayerCompositor.renderLayerToBitmap(513, 300, edited)))
    }

    @Test fun denseActiveLayerIsKeptBesideAFullBudgetAndReleased() {
        val canvasBytes = w * h * 4L
        val dense = DrawingLayer("v", LayerType.VECTOR, LayerProps("v"), vectorStrokes = VectorStrokeList.from(
            (0..h step 90).map { y -> stroke("d$y", BrushType.INK_PEN, listOf(Vec2(0f, y.toFloat()), Vec2(w.toFloat(), y.toFloat()))) }))
        val none = VectorLayerCache(maxBytes = 0, maxActiveExtraBytes = 0)
        none.setActiveLayer("v")
        repeat(3) { check(none.get(w, h, dense).sameAs(full(dense))) }
        // No stroke reaches the 11 px strip at the bottom edge, so it has no tiles.
        check(none.renderCount == 1 && none.retainedBytes == canvasBytes - w * 11 * 4L) { "${none.renderCount} ${none.retainedBytes} $canvasBytes" }
        none.setActiveLayer("other")
        check(none.retainedBytes == 0L)

        // With room in the shared budget, choosing another layer and coming back costs no replay.
        val cache = VectorLayerCache()
        cache.setActiveLayer("v")
        cache.get(w, h, dense)
        val other = DrawingLayer("other", LayerType.VECTOR, LayerProps("o"), vectorStrokes = listOf(
            stroke("o", BrushType.INK_PEN, listOf(Vec2(300f, 300f)))))
        cache.setActiveLayer("other")
        cache.get(w, h, other)
        check(cache.get(w, h, dense).sameAs(full(dense)))
        cache.setActiveLayer("v")
        check(cache.get(w, h, dense).sameAs(full(dense)) && cache.get(w, h, other).sameAs(full(other)))
        check(cache.renderCount == 2) { "replayed ${cache.renderCount} times" }
        cache.retainOnly(setOf("other"))
        check(cache.retainedBytes in 1..2 * tile) { "kept ${cache.retainedBytes}" }
        cache.clear()
        check(cache.retainedBytes == 0L)
    }
}
