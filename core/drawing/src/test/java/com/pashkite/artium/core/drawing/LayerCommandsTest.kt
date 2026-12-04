package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.drawing.tools.LayerFilters
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.FillReferenceMode
import com.pashkite.artium.core.model.LayerFilterType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Matrix2D
import com.pashkite.artium.core.model.TextSpec
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerCommandsTest {

    private fun Bitmap.pixels(): List<Int> = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()

    private fun DrawingEngineController.fillSquare(layerId: String, color: Long, x: Float, y: Float, r: Float) = execute(
        DocumentCommand.FloodFill(
            sequenceId = nextSeq(), timestampMs = 1L, layerId = layerId, seedPoint = Vec2(x, y), colorArgb = color,
            tolerance = 0, gapClosePx = 0, expandPx = 0, referenceMode = FillReferenceMode.ACTIVE_LAYER,
            lassoPolygon = listOf(Vec2(x - r, y - r), Vec2(x + r, y - r), Vec2(x + r, y + r), Vec2(x - r, y + r)),
        ),
    )

    private fun DrawingEngineController.addLayer(id: String, type: LayerType = LayerType.RASTER) = execute(
        DocumentCommand.AddLayer(
            sequenceId = nextSeq(), timestampMs = 1L, layerId = id, layerType = type,
            props = LayerProps(name = id), insertIndex = state.value.layers.size,
        ),
    )

    private fun DrawingEngineController.layer(id: String) = state.value.layers.first { it.id == id }

    @Test
    fun duplicateCopiesPixels_clearEmpties_reorderMoves_andAllUndo() {
        val c = DrawingEngineController(widthPx = 40, heightPx = 40)
        val base = c.state.value.layers.first().id
        c.fillSquare(base, 0xFFCC2222, 20f, 20f, 8f)
        c.execute(DocumentCommand.DuplicateLayer(c.nextSeq(), 1L, layerId = base, newLayerId = "dup", newName = "복사", insertIndex = 1))
        assertThat(c.state.value.layers.map { it.id }).containsExactly(base, "dup").inOrder()
        assertThat(c.layer("dup").rasterBitmap!!.pixels()).isEqualTo(c.layer(base).rasterBitmap!!.pixels())
        assertThat(c.layer("dup").rasterBitmap).isNotSameInstanceAs(c.layer(base).rasterBitmap)
        assertThat(c.layer("dup").props.name).isEqualTo("복사")

        c.execute(DocumentCommand.ReorderLayer(c.nextSeq(), 1L, layerId = "dup", fromIndex = 1, toIndex = 0))
        assertThat(c.state.value.layers.map { it.id }).containsExactly("dup", base).inOrder()

        c.execute(DocumentCommand.ClearLayer(c.nextSeq(), 1L, layerId = "dup"))
        assertThat(c.layer("dup").rasterBitmap!!.pixels().all { it == 0 }).isTrue()

        c.undo(); c.undo(); c.undo()
        assertThat(c.state.value.layers.map { it.id }).containsExactly(base)
    }

    @Test
    fun mergeDown_bakesOpacityOnce_soTheCanvasLooksTheSame() {
        val c = DrawingEngineController(widthPx = 32, heightPx = 32)
        val base = c.state.value.layers.first().id
        c.fillSquare(base, 0xFF2060E0, 12f, 12f, 8f)
        c.addLayer("top")
        c.fillSquare("top", 0xFFE04020, 18f, 18f, 8f)
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 1L, layerId = "top", props = LayerProps(name = "top", opacity = 0.5f)))
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 1L, layerId = base, props = LayerProps(name = "base", opacity = 0.8f)))
        val before = c.renderComposite().pixels()

        c.execute(DocumentCommand.MergeLayers(c.nextSeq(), 1L, layerId = base, sourceLayerIds = listOf(base, "top"), targetLayerId = base))
        assertThat(c.state.value.layers).hasSize(1)
        assertThat(c.layer(base).props.opacity).isEqualTo(1f)
        assertThat(c.layer(base).props.name).isEqualTo("base")
        val after = c.renderComposite().pixels()
        // Merged picture matches the layered one (allowing 2 levels of rounding per channel).
        for (i in before.indices) {
            for (shift in intArrayOf(0, 8, 16)) {
                assertThat(abs(((before[i] shr shift) and 0xFF) - ((after[i] shr shift) and 0xFF))).isAtMost(2)
            }
        }
    }

    @Test
    fun placeImage_addsAFittedLayer_andReplaysFromTheLog() {
        val c = DrawingEngineController(widthPx = 50, heightPx = 50)
        val picture = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 200, 30)) }
        val matrix = LayerFilters.fitMatrix(100, 50, 50, 50)
        c.execute(
            DocumentCommand.PlaceImage(
                c.nextSeq(), 1L, layerId = "img", name = "사진", pngBase64 = LayerFilters.encodePngBase64(picture),
                matrix = matrix, insertIndex = 1,
            ),
        )
        val bmp = c.layer("img").rasterBitmap!!
        // 100x50 fitted into 50x50 -> 50x25, centred vertically (rows 12.5..37.5).
        assertThat(Color.green(bmp.getPixel(25, 25))).isGreaterThan(180)
        assertThat(Color.alpha(bmp.getPixel(25, 5))).isEqualTo(0)
        assertThat(Color.alpha(bmp.getPixel(25, 45))).isEqualTo(0)

        val replay = TimelapsePlayer.renderFrameAtStep(50, 50, c.getCommandHistory(), Int.MAX_VALUE)
        assertThat(replay.pixels()).isEqualTo(c.renderComposite(excludePrivateAndRef = true).pixels())
        assertThat(matrix).isNotEqualTo(Matrix2D.IDENTITY)
    }

    @Test
    fun filters_changePixelsAsDescribed_andRespectTheSelection() {
        val src = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        for (y in 0 until 40) for (x in 0 until 40) src.setPixel(x, y, if (x < 20) Color.BLACK else Color.WHITE)
        val blurred = LayerFilters.applyFilter(src, LayerFilterType.GAUSSIAN_BLUR, 3f)
        val edge = Color.red(blurred.getPixel(20, 20))
        assertThat(edge).isGreaterThan(40)
        assertThat(edge).isLessThan(215)
        assertThat(Color.red(blurred.getPixel(2, 20))).isLessThan(10)
        // Input untouched.
        assertThat(src.getPixel(20, 20)).isEqualTo(Color.WHITE)

        val inverted = LayerFilters.applyFilter(src, LayerFilterType.INVERT, 0f)
        assertThat(inverted.getPixel(2, 2)).isEqualTo(Color.WHITE)

        val gray = LayerFilters.applyFilter(
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(255, 0, 0)) },
            LayerFilterType.GRAYSCALE, 0f,
        )
        val g = gray.getPixel(1, 1)
        assertThat(Color.red(g)).isEqualTo(Color.green(g))
        assertThat(Color.green(g)).isEqualTo(Color.blue(g))

        val mosaic = LayerFilters.applyFilter(src, LayerFilterType.MOSAIC, 8f)
        assertThat(mosaic.getPixel(17, 3)).isEqualTo(mosaic.getPixel(23, 3)) // cell 16..23 straddles the edge

        // Selection: only the left half is inverted.
        val half = listOf(Vec2(0f, 0f), Vec2(10f, 0f), Vec2(10f, 40f), Vec2(0f, 40f))
        val sel = LayerFilters.applyFilter(src, LayerFilterType.INVERT, 0f, half)
        assertThat(sel.getPixel(2, 2)).isEqualTo(Color.WHITE)
        assertThat(sel.getPixel(15, 2)).isEqualTo(Color.BLACK)

        // Blur keeps transparent surroundings free of dark fringes.
        val dot = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888)
        for (y in 10 until 20) for (x in 10 until 20) dot.setPixel(x, y, Color.WHITE)
        val soft = LayerFilters.applyFilter(dot, LayerFilterType.GAUSSIAN_BLUR, 2f).getPixel(9, 15)
        assertThat(Color.alpha(soft)).isGreaterThan(0)
        assertThat(Color.red(soft)).isGreaterThan(240)
    }

    @Test
    fun gradient_runsBetweenTheTwoColours_andAlphaLockKeepsEmptyPixelsEmpty() {
        val empty = Bitmap.createBitmap(100, 10, Bitmap.Config.ARGB_8888)
        val g = LayerFilters.gradientFill(empty, Vec2(0f, 5f), Vec2(100f, 5f), 0xFF000000, 0xFFFFFFFF, radial = false, alphaLock = false)
        assertThat(Color.red(g.getPixel(1, 5))).isLessThan(10)
        assertThat(Color.red(g.getPixel(98, 5))).isGreaterThan(245)
        assertThat(Color.red(g.getPixel(50, 5))).isIn(110..145)

        val partly = Bitmap.createBitmap(100, 10, Bitmap.Config.ARGB_8888)
        for (x in 0 until 50) for (y in 0 until 10) partly.setPixel(x, y, Color.BLUE)
        val locked = LayerFilters.gradientFill(partly, Vec2(0f, 5f), Vec2(100f, 5f), 0xFFFF0000, 0xFFFF0000, radial = false, alphaLock = true)
        assertThat(locked.getPixel(10, 5)).isEqualTo(Color.RED)
        assertThat(Color.alpha(locked.getPixel(80, 5))).isEqualTo(0)
    }

    @Test
    fun setText_rendersOnATextLayer() {
        val c = DrawingEngineController(widthPx = 120, heightPx = 60)
        c.addLayer("t", LayerType.TEXT)
        c.execute(DocumentCommand.SetText(c.nextSeq(), 1L, layerId = "t", text = TextSpec("가나다 ABC", Vec2(5f, 40f), 28f, 0xFF000000)))
        assertThat(c.layer("t").textContent!!.text).isEqualTo("가나다 ABC")
        val img = LayerCompositor.composite(120, 60, c.state.value.layers)
        assertThat(img.pixels().count { Color.red(it) < 100 }).isGreaterThan(30)
    }
}
