package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.drawing.vector.VectorLineartEngine
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VectorSnapshotsTest {
    @get:Rule val folder = TemporaryFolder()
    private val ink = StrokeRecord(
        "ink", "v", listOf(RawStylusPoint(1f, 20f, 1L, 0.5f, 0.4f, 0.3f, StylusToolType.STYLUS)),
        listOf(Vec2(1f, 20f), Vec2(32f, 20f), Vec2(62f, 20f)),
        StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0xff101020, sizePx = 3f, stabilization = 60),
        isVector = true, vectorWidths = listOf(1f, 5f, 2f), createdAtMs = 1L,
        clipPolygon = listOf(Vec2(0f, 0f), Vec2(55f, 0f), Vec2(55f, 55f)),
    )

    @Test fun snapshotsAreImmutableAcrossBlocksAndDivergentBranches() {
        val records = List(10001) { ink.copy(strokeId = it.toString()) }
        val prefix = VectorStrokeList.from(records.take(127))
        val bulk = VectorStrokeList.append(prefix, records.drop(127))
        val sibling = VectorStrokeList.append(prefix, listOf(ink))
        assertTrue(bulk.directlyExtends(prefix))
        assertFalse(bulk.directlyExtends(sibling))
        assertEquals(records, bulk)
        assertEquals(127, prefix.size)
        assertSame(ink, sibling.last())
        assertSame(bulk, VectorStrokeList.rebuild(bulk, bulk.toList()))
        assertThrows(IndexOutOfBoundsException::class.java) { bulk[-1] }
    }

    @Test fun allErasersMatchUnindexedIncludingDistantCuttersAndEmptyGeometry() {
        val cutters = listOf(10f, 50f).map { x ->
            ink.copy(strokeId = "c$x", renderedPoints = listOf(Vec2(x, 0f), Vec2(x, 60f)))
        }
        val records = listOf(ink, ink.copy(strokeId = "empty", renderedPoints = emptyList())) +
            cutters + List(350) { i ->
                ink.copy(strokeId = "far$i", renderedPoints = listOf(Vec2(i.toFloat(), -200f), Vec2(120f, -300f)))
            }
        val indexed = VectorStrokeList.from(records)
        for (mode in EraseMode.entries) {
            for (path in listOf(listOf(Vec2(32f, 20f)), listOf(Vec2(0f, -199f), Vec2(99f, -202f)),
                listOf(Vec2(500f, 500f)))) {
                fun erase(source: List<StrokeRecord>) =
                    VectorLineartEngine.eraseVectorStrokes(source, path, 1f, mode)
                        .map { it.copy(strokeId = "") } // Split segments get fresh UUIDs.
                assertEquals(erase(records), erase(indexed))
            }
        }
    }

    @Test fun editedBoundsUndoAndArchiveRetainStrokeTelemetryAndClip() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        c.execute(DocumentCommand.AddLayer(c.nextSeq(), 1, layerId = "v", layerType = LayerType.VECTOR,
            props = LayerProps("v"), insertIndex = 1))
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 2, layerId = "v", stroke = ink))
        fun lines() = c.state.value.layers.last().vectorStrokes
        val original = lines()
        val target = Vec2(40f, 48f)
        c.execute(DocumentCommand.EditVectorControlPoint(c.nextSeq(), 3, layerId = "v",
            strokeId = "ink", pointIndex = 1, newPosition = target, newWidth = 7f))
        val edited = lines().single()
        assertEquals(7f, edited.vectorWidths[1])
        assertEquals(ink, original.single())
        assertEquals(ink.rawPoints, edited.rawPoints)
        assertEquals(ink.style, edited.style)
        assertEquals(ink.clipPolygon, edited.clipPolygon)
        val file = folder.newFile("vector.artium")
        c.saveAtomic(file)
        c.loadDocument(ArtiumDocumentCodec.load(file))
        assertEquals(edited, lines().single())
        assertTrue(lines() is VectorStrokeList)
        c.execute(DocumentCommand.EraseStroke(c.nextSeq(), 4, layerId = "v", eraseMode = EraseMode.WHOLE,
            eraserPath = listOf(target), eraserRadiusPx = 0.5f))
        assertTrue(lines().isEmpty())
        assertTrue(c.undo())
        assertEquals(edited, lines().single())
        assertTrue(c.redo())
        assertTrue(lines().isEmpty())
    }

    @Test fun overBudgetImagesAreRenderedButNotRetainedAndOldReadersStayValid() {
        val bytes = 64L * 64 * 4
        val cache = VectorLayerCache(bytes)
        val first = DrawingLayer("v", LayerType.VECTOR, LayerProps("v"),
            vectorStrokes = VectorStrokeList.from(listOf(ink)))
        val other = first.copy(id = "w")
        val old = cache.get(64, 64, first)
        val temporary = cache.get(64, 64, other)
        assertTrue(temporary.sameAs(old))
        assertSame(old, cache.get(64, 64, first))
        assertEquals(bytes, cache.retainedBytes)
        cache.retainOnly(setOf("w"))
        assertEquals(0L, cache.retainedBytes)
        assertFalse(old.isRecycled)
        cache.get(64, 64, other)
        assertEquals(bytes, cache.retainedBytes)
        cache.get(128, 128, other)
        assertEquals(0L, cache.retainedBytes)
    }
}
