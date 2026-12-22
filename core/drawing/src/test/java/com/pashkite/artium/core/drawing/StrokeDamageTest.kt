package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StrokeDamageTest {
    @Test fun distantStampsSkipTheGapAndUnknownCoordinatesFallBack() {
        val source = Bitmap.createBitmap(1025, 513, Bitmap.Config.ARGB_8888)
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        val damage = StrokeDamage(source, copy)
        damage.include(copy, false, 255.9f, 256f, 5f)
        damage.include(copy, false, 1030f, 517f, 10f)
        assertThat(damage.mayChange(0, 0)).isTrue()
        assertThat(damage.mayChange(256, 256)).isTrue()
        assertThat(damage.mayChange(1024, 512)).isTrue()
        assertThat(damage.mayChange(512, 256)).isFalse()
        damage.include(copy, false, Float.NaN, 0f, 1f)
        assertThat(damage.mayChange(512, 256)).isTrue()
    }

    @Test fun allBrushesRestoreWholeLayerIncludingSymmetryTiltAndClippedTileEdges() {
        val c = DrawingEngineController(widthPx = 1031, heightPx = 519)
        val id = c.state.value.activeLayerId
        fun pixels() = c.state.value.layers.single().rasterBitmap!!
        fun point(x: Float, y: Float) = RawStylusPoint(x, y, 1L, 0.94f, 1.25f, 0.63f, StylusToolType.STYLUS)
        fun apply(stroke: StrokeRecord, extras: List<StrokeRecord>, clip: List<Vec2>) {
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = id, stroke = stroke,
                extraStrokes = extras, clipPolygon = clip))
        }
        val ink = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xff114477, sizePx = 130f)
        val seed = StrokeRecord("seed", id, emptyList(), listOf(Vec2(0f, 255f), Vec2(1030f, 255f)),
            ink, createdAtMs = 1L)
        apply(seed, emptyList(), emptyList())
        val selection = listOf(Vec2(0f, 0f), Vec2(1029f, 0f), Vec2(1029f, 518f), Vec2(0f, 518f))
        for (type in BrushType.entries) for (version in 1..2) {
            val before = pixels()
            val style = DefaultBrushes.byType(type).toStrokeStyle(0xffcc6633, sizePx = 36f)
                .copy(brushType = type, brushVersion = version)
            val stroke = seed.copy(strokeId = "$type-$version", style = style,
                rawPoints = listOf(point(248f, 248f), point(263f, 257f)),
                renderedPoints = listOf(Vec2(248f, 248f), Vec2(263f, 257f)), vectorWidths = listOf(42f, 63f))
            val dot = stroke.copy(strokeId = "mirror-$type-$version", renderedPoints = emptyList(),
                rawPoints = listOf(point(1025f, 255f)), vectorWidths = emptyList())
            apply(stroke, listOf(dot), if (version == 1) selection else emptyList())
            val after = pixels()
            check(c.undo() && pixels().sameAs(before)) { "undo $type $version" }
            check(c.redo() && pixels().sameAs(after)) { "redo $type $version" }
            check(c.undo())
        }
        apply(seed.copy(strokeId = "final", renderedPoints = listOf(Vec2(512f, 512f))), emptyList(), emptyList())
        check(c.undo() && c.redo())
        val file = File.createTempFile("stroke-damage", ".artium")
        try {
            c.saveAtomic(file, nowMs = 42)
            val reopened = DrawingEngineController(widthPx = 16, heightPx = 16)
            reopened.loadDocument(ArtiumDocumentCodec.load(file))
            check(reopened.renderComposite().sameAs(c.renderComposite()))
        } finally {
            file.delete()
        }
    }

    @Test fun mixedHistoryKeepsPixelsVectorsAndPatchBudgetAcrossRepeatedUndoRedo() {
        val c = DrawingEngineController(widthPx = 521, heightPx = 271)
        val raster = c.state.value.activeLayerId
        val vector = "editable"
        c.execute(DocumentCommand.AddLayer(sequenceId = c.nextSeq(), timestampMs = 1L,
            layerId = vector, layerType = LayerType.VECTOR, props = LayerProps(name = vector), insertIndex = 1))
        val states = mutableListOf(c.state.value.layers)
        repeat(12) { i ->
            val id = if (i % 2 == 0) vector else raster
            val brush = if (id == vector) BrushType.INK_PEN else BrushType.PENCIL
            val points = listOf(Vec2(242f + i, 249f), Vec2(519f, 264f - i))
            val stroke = StrokeRecord("mixed$i", id, emptyList(), points,
                DefaultBrushes.byType(brush).toStrokeStyle(0xff223344, sizePx = 9f), createdAtMs = 1L)
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = id, stroke = stroke))
            states += c.state.value.layers
        }
        val retained = c.undoHistoryRetainedBytes()
        check(retained > 0)
        val result = c.renderComposite()
        fun verify(index: Int) {
            val layers = c.state.value.layers
            check(layers[0].rasterBitmap!!.sameAs(states[index][0].rasterBitmap))
            check(layers[1].vectorStrokes == states[index][1].vectorStrokes)
            check(c.undoHistoryRetainedBytes() == retained)
        }
        repeat(5) {
            repeat(12) { check(c.undo()); verify(11 - it) }
            repeat(12) { check(c.redo()); verify(it + 1) }
            check(result.sameAs(c.renderComposite()))
        }
    }
}
