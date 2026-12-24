package com.pashkite.artium.core.drawing

import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.GuideSettings
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionClipAndSymmetryTest {

    private fun line(layerId: String, y: Float) = StrokeRecord(
        strokeId = "s$y", layerId = layerId,
        rawPoints = (0..30).map { RawStylusPoint(5f + it * 3f, y, it.toLong(), 1f, 0f, 0f, StylusToolType.STYLUS) },
        renderedPoints = (0..30).map { Vec2(5f + it * 3f, y) },
        style = DefaultBrushes.byType(BrushType.MARKER).toStrokeStyle(0xFF000000, sizePx = 6f, opacity = 1f),
        createdAtMs = 0L,
    )

    @Test
    fun strokeInsideASelection_paintsOnlyWithinIt() {
        val c = DrawingEngineController(widthPx = 100, heightPx = 40)
        val layer = c.state.value.layers.first().id
        val box = listOf(Vec2(30f, 0f), Vec2(60f, 0f), Vec2(60f, 40f), Vec2(30f, 40f))
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = layer, stroke = line(layer, 20f), clipPolygon = box))
        val bmp = c.state.value.layers.first().rasterBitmap!!
        assertThat(Color.alpha(bmp.getPixel(45, 20))).isGreaterThan(200)
        assertThat(Color.alpha(bmp.getPixel(15, 20))).isEqualTo(0)
        assertThat(Color.alpha(bmp.getPixel(80, 20))).isEqualTo(0)
    }

    @Test
    fun symmetricStroke_isOneUndoStep() {
        val c = DrawingEngineController(widthPx = 100, heightPx = 100)
        val layer = c.state.value.layers.first().id
        val guides = GuideSettings(symmetryMode = SymmetryMode.HORIZONTAL, symmetryCenter = Vec2(50f, 50f))
        val all = DrawingGuides.generateSymmetryStrokes(line(layer, 20f), guides)
        assertThat(all).hasSize(2)
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = layer, stroke = all[0], extraStrokes = all.drop(1)))
        val bmp = c.state.value.layers.first().rasterBitmap!!
        assertThat(Color.alpha(bmp.getPixel(50, 20))).isGreaterThan(200)
        assertThat(Color.alpha(bmp.getPixel(50, 80))).isGreaterThan(200) // mirrored copy
        assertThat(c.getAllRecordedStrokes()).hasSize(2)
        assertThat(c.undo()).isTrue()
        assertThat(c.state.value.layers.first().rasterBitmap!!.let { b -> Color.alpha(b.getPixel(50, 80)) }).isEqualTo(0)
        assertThat(c.state.value.canUndo).isFalse()
    }

    @Test
    fun vectorStrokeInASelection_staysEditableButIsOnlyPaintedInside() {
        val c = DrawingEngineController(widthPx = 100, heightPx = 40)
        c.execute(DocumentCommand.AddLayer(c.nextSeq(), 1L, layerId = "v", layerType = com.pashkite.artium.core.model.LayerType.VECTOR, props = com.pashkite.artium.core.model.LayerProps(name = "v"), insertIndex = 1))
        val box = listOf(Vec2(30f, 0f), Vec2(60f, 0f), Vec2(60f, 40f), Vec2(30f, 40f))
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = "v", stroke = line("v", 20f), clipPolygon = box))
        val layer = c.state.value.layers.first { it.id == "v" }
        assertThat(layer.vectorStrokes).hasSize(1)
        assertThat(layer.vectorStrokes[0].clipPolygon).isEqualTo(box)
        val img = c.renderComposite(transparentBackground = true)
        assertThat(Color.alpha(img.getPixel(45, 20))).isGreaterThan(200)
        assertThat(Color.alpha(img.getPixel(15, 20))).isEqualTo(0)
    }
}
