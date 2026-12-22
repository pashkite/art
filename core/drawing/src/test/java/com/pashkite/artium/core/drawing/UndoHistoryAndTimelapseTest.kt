package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.FillReferenceMode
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
import kotlin.random.Random

/**
 * Regression tests for the memory-bounded undo history and for undo-aware timelapse replay.
 * Native graphics mode so strokes really rasterize and pixel equality is meaningful.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UndoHistoryAndTimelapseTest {

    private fun DrawingEngineController.stroke(
        id: String,
        from: Vec2,
        to: Vec2,
        color: Long = 0xFFD03030,
        size: Float = 6f,
        layerId: String = state.value.activeLayerId,
        brush: BrushType = BrushType.ROUND_BRUSH,
    ): DocumentCommand.AddStroke {
        val style = DefaultBrushes.byType(brush).toStrokeStyle(color, sizePx = size)
        val cmd = DocumentCommand.AddStroke(
            sequenceId = nextSeq(),
            timestampMs = 1L,
            layerId = layerId,
            stroke = StrokeRecord(
                strokeId = id,
                layerId = layerId,
                rawPoints = listOf(
                    RawStylusPoint(from.x, from.y, 1L, 0.9f, 0f, 0f, StylusToolType.STYLUS),
                    RawStylusPoint(to.x, to.y, 2L, 0.9f, 0f, 0f, StylusToolType.STYLUS),
                ),
                renderedPoints = listOf(from, Vec2((from.x + to.x) / 2f, (from.y + to.y) / 2f), to),
                style = style,
                createdAtMs = 1L,
            ),
        )
        execute(cmd)
        return cmd
    }

    private fun DrawingEngineController.addLayer(): String {
        val id = "layer_${nextSeq()}"
        execute(
            DocumentCommand.AddLayer(
                sequenceId = nextSeq(),
                timestampMs = 1L,
                layerId = id,
                layerType = LayerType.RASTER,
                props = LayerProps(name = id),
                insertIndex = state.value.layers.size,
            ),
        )
        selectLayer(id)
        return id
    }

    private fun DrawingEngineController.lassoFill(color: Long, x: Float, y: Float, r: Float) {
        execute(
            DocumentCommand.FloodFill(
                sequenceId = nextSeq(),
                timestampMs = 1L,
                layerId = state.value.activeLayerId,
                seedPoint = Vec2(x, y),
                colorArgb = color,
                tolerance = 0,
                gapClosePx = 0,
                expandPx = 0,
                referenceMode = FillReferenceMode.ACTIVE_LAYER,
                lassoPolygon = listOf(Vec2(x - r, y - r), Vec2(x + r, y - r), Vec2(x + r, y + r), Vec2(x - r, y + r)),
            ),
        )
    }

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    /** Layer ids, types and exact pixels: what the user's document consists of. */
    private fun DrawingEngineController.snapshot(): List<Triple<String, LayerType, List<Int>?>> =
        state.value.layers.map { Triple(it.id, it.type, it.rasterBitmap?.pixels()?.toList()) }

    @Test
    fun brushAndEraserAcrossFourTiles_rebuildExactPixels() {
        val c = DrawingEngineController(widthPx = 521, heightPx = 517)
        fun pixels() = c.state.value.layers.single().rasterBitmap!!.pixels()
        val blank = pixels()
        c.stroke("ink", Vec2(217f, 217f), Vec2(290f, 290f), color = 0x804080FF, size = 20f)
        val ink = pixels()
        for (x in 255..256) for (y in 255..256) assertThat(ink[y * 521 + x]).isNotEqualTo(0)
        c.stroke("erase", Vec2(256f, 220f), Vec2(256f, 290f), size = 12f, brush = BrushType.ERASER_PARTIAL)
        val erased = pixels()
        assertThat(erased[256 * 521 + 256]).isNotEqualTo(ink[256 * 521 + 256])
        assertThat(c.undo()).isTrue()
        assertThat(pixels().contentEquals(ink)).isTrue()
        assertThat(c.undo()).isTrue()
        assertThat(pixels().contentEquals(blank)).isTrue()
        assertThat(c.redo()).isTrue()
        assertThat(c.redo()).isTrue()
        assertThat(pixels().contentEquals(erased)).isTrue()
    }

    @Test
    fun undoAndRedo_restoreExactPixels() {
        val c = DrawingEngineController(widthPx = 96, heightPx = 96)
        val blank = c.snapshot()
        c.stroke("a", Vec2(10f, 10f), Vec2(80f, 20f))
        val afterA = c.snapshot()
        c.stroke("b", Vec2(20f, 70f), Vec2(70f, 30f), color = 0x803060FF) // semi-transparent
        val afterB = c.snapshot()
        assertThat(afterA).isNotEqualTo(blank)
        assertThat(afterB).isNotEqualTo(afterA)

        assertThat(c.undo()).isTrue()
        assertThat(c.snapshot()).isEqualTo(afterA)
        assertThat(c.undo()).isTrue()
        assertThat(c.snapshot()).isEqualTo(blank)
        assertThat(c.undo()).isFalse()

        assertThat(c.redo()).isTrue()
        assertThat(c.snapshot()).isEqualTo(afterA)
        assertThat(c.redo()).isTrue()
        assertThat(c.snapshot()).isEqualTo(afterB)
        assertThat(c.redo()).isFalse()
    }

    @Test
    fun publishedBitmapsAreNeverDrawnOnAgain() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        c.stroke("a", Vec2(5f, 5f), Vec2(50f, 50f))
        val published = c.state.value.layers.first().rasterBitmap!!
        val before = published.pixels().toList()
        c.stroke("b", Vec2(5f, 50f), Vec2(50f, 5f))
        c.lassoFill(0xFF00AA00, 32f, 32f, 10f)
        c.undo()
        c.redo()
        // Saving shares these bitmaps without copying; they must still hold what was published.
        assertThat(published.pixels().toList()).isEqualTo(before)
    }

    @Test
    fun history_keepsOnlyChangedRegions_200StepsOnFullSizeCanvas() {
        val c = DrawingEngineController(widthPx = 1080, heightPx = 1080)
        val rnd = Random(7)
        repeat(200) { i ->
            val x = rnd.nextInt(40, 1040).toFloat()
            val y = rnd.nextInt(40, 1040).toFloat()
            c.stroke("s$i", Vec2(x, y), Vec2(x + 20f, y + 12f))
        }
        assertThat(c.state.value.undoDepth).isEqualTo(200)
        val fullLayerBytes = 1080L * 1080L * 4L
        // The previous history copied the whole layer for every step: 200 x 4.7 MB = 933 MB.
        // Short strokes now cost two small rectangles each.
        assertThat(c.undoHistoryRetainedBytes()).isLessThan(fullLayerBytes * 2)
    }

    @Test
    fun history_respectsByteBudget_andStillUndoesWhatItKeeps() {
        val budget = 1L * 1024L * 1024L
        val c = DrawingEngineController(widthPx = 256, heightPx = 256, maxUndoBytes = budget)
        val states = mutableListOf(c.snapshot())
        repeat(10) { i ->
            // Each diagonal stroke changes nearly the whole 256x256 layer (~0.5 MB per step).
            c.stroke("big$i", Vec2(2f, 2f + i), Vec2(250f, 250f - i), color = 0xFF000000 + i * 0x101010L, size = 12f)
            states += c.snapshot()
        }
        val depth = c.state.value.undoDepth
        assertThat(depth).isAtLeast(1)
        assertThat(depth).isLessThan(10)
        assertThat(c.undoHistoryRetainedBytes() <= budget || depth == 1).isTrue()

        repeat(depth) { k ->
            assertThat(c.undo()).isTrue()
            assertThat(c.snapshot()).isEqualTo(states[10 - k - 1])
        }
        assertThat(c.undo()).isFalse()
    }

    @Test
    fun deletedLayer_comesBackWithItsPixels() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val layer = c.addLayer()
        c.stroke("on-layer", Vec2(4f, 4f), Vec2(60f, 30f), layerId = layer)
        val withStroke = c.snapshot()
        c.execute(DocumentCommand.DeleteLayer(sequenceId = c.nextSeq(), timestampMs = 1L, layerId = layer))
        assertThat(c.state.value.layers.none { it.id == layer }).isTrue()

        c.undo()
        assertThat(c.snapshot()).isEqualTo(withStroke)
        c.undo() // the stroke
        c.undo() // the layer itself
        assertThat(c.state.value.layers.map { it.id }).doesNotContain(layer)
        c.redo()
        c.redo()
        c.redo()
        assertThat(c.state.value.layers.none { it.id == layer }).isTrue()
    }

    @Test
    fun randomEditUndoRedoSequence_matchesReferenceModel() {
        val c = DrawingEngineController(widthPx = 48, heightPx = 48)
        val rnd = Random(2026)
        val undoModel = ArrayDeque<List<Triple<String, LayerType, List<Int>?>>>()
        val redoModel = ArrayDeque<List<Triple<String, LayerType, List<Int>?>>>()
        repeat(300) { step ->
            val before = c.snapshot()
            when (rnd.nextInt(10)) {
                in 0..3 -> {
                    val x = rnd.nextInt(2, 46).toFloat()
                    val y = rnd.nextInt(2, 46).toFloat()
                    c.stroke("r$step", Vec2(x, y), Vec2(rnd.nextInt(2, 46).toFloat(), y), color = 0xFF000000 or rnd.nextLong(0xFFFFFF))
                    undoModel.addLast(before); redoModel.clear()
                }
                4 -> {
                    c.lassoFill(0x80000000 or rnd.nextLong(0xFFFFFF), rnd.nextInt(8, 40).toFloat(), rnd.nextInt(8, 40).toFloat(), 6f)
                    undoModel.addLast(before); redoModel.clear()
                }
                5 -> {
                    if (c.state.value.layers.size < 4) {
                        c.addLayer()
                        undoModel.addLast(before); redoModel.clear()
                    }
                }
                6 -> {
                    val layers = c.state.value.layers
                    if (layers.size > 1) {
                        c.execute(DocumentCommand.DeleteLayer(sequenceId = c.nextSeq(), timestampMs = 1L, layerId = layers[rnd.nextInt(layers.size)].id))
                        undoModel.addLast(before); redoModel.clear()
                    }
                }
                in 7..8 -> {
                    val did = c.undo()
                    assertThat(did).isEqualTo(undoModel.isNotEmpty())
                    if (did) {
                        redoModel.addLast(before)
                        assertThat(c.snapshot()).isEqualTo(undoModel.removeLast())
                    }
                }
                else -> {
                    val did = c.redo()
                    assertThat(did).isEqualTo(redoModel.isNotEmpty())
                    if (did) {
                        undoModel.addLast(before)
                        assertThat(c.snapshot()).isEqualTo(redoModel.removeLast())
                    }
                }
            }
            if (c.state.value.layers.none { it.id == c.state.value.activeLayerId }) {
                c.selectLayer(c.state.value.layers.last().id)
            }
        }
    }

    @Test
    fun undoneStrokes_areNotReplayedInTimelapse_andFinalFrameMatchesCanvas() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val keep = c.stroke("keep", Vec2(5f, 10f), Vec2(58f, 10f))
        val undone = c.stroke("undone", Vec2(5f, 40f), Vec2(58f, 40f), color = 0xFF00C000)
        c.undo()
        val redone = c.stroke("redone-later", Vec2(30f, 5f), Vec2(30f, 58f), color = 0xFF2040FF)
        c.undo()
        c.redo()

        val history = c.getCommandHistory()
        val replay = TimelapsePlayer.filterReplayableCommands(history)
        val replayedIds = replay.filterIsInstance<DocumentCommand.AddStroke>().map { it.stroke.strokeId }
        assertThat(replayedIds).containsExactly("keep", "redone-later").inOrder()
        assertThat(c.getAllRecordedStrokes().map { it.strokeId }).containsExactly("keep", "redone-later").inOrder()

        // Markers name the command they act on.
        val markers = history.filter { it is DocumentCommand.UndoMarker || it is DocumentCommand.RedoMarker }
        val targets = markers.map {
            when (it) {
                is DocumentCommand.UndoMarker -> it.targetSequenceId
                is DocumentCommand.RedoMarker -> it.targetSequenceId
                else -> error("unreachable")
            }
        }
        assertThat(targets).containsExactly(undone.sequenceId, redone.sequenceId, redone.sequenceId).inOrder()
        assertThat(keep.sequenceId).isLessThan(undone.sequenceId)

        val finalFrame = TimelapsePlayer.renderFrameAtStep(64, 64, history, Int.MAX_VALUE)
        val canvas = c.renderComposite(excludePrivateAndRef = true)
        assertThat(finalFrame.pixels().toList()).isEqualTo(canvas.pixels().toList())
    }
}
