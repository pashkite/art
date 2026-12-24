package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.drawing.tools.PixelAdjust
import com.pashkite.artium.core.model.Adjustment
import com.pashkite.artium.core.model.AdjustmentKind
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.MaskAction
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
class MaskAndAdjustmentTest {
    private val w = 600
    private val h = 400
    private val c = DrawingEngineController(widthPx = w, heightPx = h)
    private val live = LiveStrokeComposite(w, h)
    private val paper get() = c.state.value.layers.first().id
    private val state get() = c.state.value

    private fun Bitmap.all() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun line(id: String, y: Float, brush: String = "brush_cel", color: Long = 0xFFD04040L, size: Float = 40f, eraser: Boolean = false, layer: String = state.activeLayerId): StrokeRecord {
        val pts = List(50) { Vec2(30f + it * 11f, y + if (it % 2 == 0) 0f else 1f) }
        val raw = pts.mapIndexed { i, p -> RawStylusPoint(p.x, p.y, i * 8L, 1f, 0f, 0f, StylusToolType.STYLUS, false, false) }
        return StrokeRecord(id, layer, raw, pts, DefaultBrushes.byId(brush).toStrokeStyle(color, size, 1f, 0).copy(isEraser = eraser), createdAtMs = 0L)
    }

    private fun draw(s: StrokeRecord, onMask: Boolean = false) = c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = s.layerId, stroke = s, onMask = onMask))
    private fun mask(a: MaskAction, sel: List<Vec2> = emptyList(), id: String = state.activeLayerId) = c.execute(DocumentCommand.LayerMask(c.nextSeq(), 1L, layerId = id, action = a, selectionPolygon = sel))

    private fun add(id: String, type: LayerType, props: LayerProps) {
        c.execute(DocumentCommand.AddLayer(c.nextSeq(), 1L, layerId = id, layerType = type, props = props, insertIndex = state.layers.size))
        c.selectLayer(id)
    }

    /** What the screen shows must be what a fresh drawing of the document gives. */
    private fun checkScreen(what: String) {
        val screen = c.renderScreen(live).all()
        val whole = c.renderComposite().all()
        assertWithMessage(what).that(screen.indices.count { screen[it] != whole[it] }).isEqualTo(0)
    }

    private fun stack() {
        draw(line("a", 100f))
        add("ink", LayerType.RASTER, LayerProps("ink", opacity = 0.8f, blendMode = BlendModeType.MULTIPLY))
        draw(line("b", 160f, "brush_watercolor", 0xFF4060C0L, 90f))
        add("clip", LayerType.RASTER, LayerProps("clip", clippingMask = true))
        draw(line("c", 180f, "brush_cel", 0xFF20A040L, 60f))
        add("fix", LayerType.ADJUSTMENT, LayerProps("fix", opacity = 0.7f, adjustment = Adjustment(AdjustmentKind.HUE, hue = 120f, saturation = -0.2f)))
        add("vec", LayerType.VECTOR, LayerProps("vec"))
        draw(line("d", 220f, "brush_ink_gpen", 0xFF101010L, 8f))
        add("own", LayerType.ADJUSTMENT, LayerProps("own", clippingMask = true, adjustment = Adjustment(AdjustmentKind.INVERT)))
    }

    @Test
    fun aBrushOnTheMaskShows_anEraserHides_andThePictureStays() {
        draw(line("a", 200f, size = 120f))
        val before = state.layers[0].rasterBitmap!!
        mask(MaskAction.HIDE_ALL)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(Color.WHITE)
        draw(line("m", 200f, color = 0xFF000000L, size = 40f), onMask = true)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(0xFFD04040.toInt())
        assertThat(c.renderComposite().getPixel(300, 245)).isEqualTo(Color.WHITE)
        draw(line("e", 200f, "eraser_partial", size = 14f, eraser = true), onMask = true)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(Color.WHITE)
        assertThat(state.layers[0].rasterBitmap).isSameInstanceAs(before)
        mask(MaskAction.INVERT)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(0xFFD04040.toInt())
        mask(MaskAction.APPLY)
        assertThat(state.layers[0].maskBitmap).isNull()
        assertThat(state.layers[0].rasterBitmap!!.getPixel(300, 215) ushr 24).isEqualTo(0)
    }

    @Test
    fun maskSteps_areUndoneAndRedone_andHoldLittleMemory() {
        draw(line("a", 200f, size = 120f))
        val pictures = ArrayList<IntArray>()
        pictures += c.renderComposite().all()
        mask(MaskAction.SHOW_SELECTION, listOf(Vec2(0f, 0f), Vec2(300f, 0f), Vec2(300f, 400f), Vec2(0f, 400f)))
        pictures += c.renderComposite().all()
        val held = c.undoHistoryRetainedBytes()
        repeat(6) { draw(line("m$it", 180f + it * 8, size = 8f, color = 0xFF000000L), onMask = true); pictures += c.renderComposite().all() }
        // Only the pieces that changed are kept, not a mask for each stroke.
        assertThat(c.undoHistoryRetainedBytes() - held).isLessThan(6L * w * h * 4)
        for (k in pictures.size - 2 downTo 0) { c.undo(); assertThat(c.renderComposite().all().contentEquals(pictures[k])).isTrue(); checkScreen("undo $k") }
        for (k in 1 until pictures.size) { c.redo(); assertThat(c.renderComposite().all().contentEquals(pictures[k])).isTrue(); checkScreen("redo $k") }
    }

    @Test
    fun theScreen_isRedrawnInTiles_exactlyLikeTheWhole_withMasksClippingAndAdjustments() {
        stack()
        mask(MaskAction.SHOW_SELECTION, listOf(Vec2(100f, 50f), Vec2(520f, 80f), Vec2(400f, 380f)), "ink")
        mask(MaskAction.HIDE_SELECTION, listOf(Vec2(250f, 0f), Vec2(350f, 0f), Vec2(350f, 400f), Vec2(250f, 400f)), "fix")
        checkScreen("start")
        var n = 0
        for (id in listOf(paper, "ink", "clip", "vec")) {
            c.selectLayer(id)
            draw(line("s${n++}", 120f + 30 * n, color = 0xFF805020L)); checkScreen("stroke on $id")
        }
        for (id in listOf("ink", "fix")) { draw(line("k${n++}", 190f, color = 0xFF000000L, layer = id), onMask = true); checkScreen("mask of $id") }
        repeat(6) { c.undo(); checkScreen("undo $it") }
    }

    @Test
    fun whatIsShownWhileDrawing_isWhatIsKept_onMasksAndUnderAdjustments() {
        stack()
        mask(MaskAction.REVEAL_ALL, id = "ink")
        mask(MaskAction.REVEAL_ALL, id = "fix")
        for ((id, onMask) in listOf(paper to false, "ink" to false, "ink" to true, "clip" to false, "fix" to true, "vec" to false)) for (erase in listOf(false, true)) {
            if (id == "vec" && erase) continue
            c.selectLayer(id)
            c.setEditingMask(onMask)
            assertThat(state.editingMask).isEqualTo(onMask)
            assertWithMessage("$id $onMask").that(c.beginLiveStroke(live, c.renderScreen(live))).isTrue()
            val s = line("live$id$onMask$erase", 170f, if (erase) "eraser_soft" else "brush_airbrush", 0xFF000000L, 70f, erase)
            val preview = LiveStrokePreview(w, h)
            preview.begin(s.style, 0, strokeId = s.strokeId, target = live.strokeTarget, alphaLock = live.strokeAlphaLock)
            for (part in s.rawPoints.chunked(9)) { preview.add(part); live.update(preview.dirtyRects) }
            preview.finish(); live.update(preview.dirtyRects)
            val shown = live.bitmap.all()
            c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = id, stroke = s.copy(rawPoints = preview.committedRawPoints, renderedPoints = preview.committedRenderedPoints), onMask = onMask))
            val kept = c.renderComposite().all()
            assertWithMessage("$id $onMask $erase").that(shown.indices.count { shown[it] != kept[it] }).isEqualTo(0)
            live.end()
            checkScreen("after $id")
        }
    }

    @Test
    fun adjustmentLayers_changeWhatIsBelow_andNothingElse() {
        draw(line("a", 200f, size = 120f))
        val pixels = state.layers[0].rasterBitmap!!.all()
        add("fix", LayerType.ADJUSTMENT, LayerProps("fix", adjustment = Adjustment(AdjustmentKind.INVERT)))
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(0xFF2FBFBF.toInt())
        assertThat(c.renderComposite().getPixel(300, 20)).isEqualTo(Color.BLACK)
        assertThat(state.layers[0].rasterBitmap!!.all().contentEquals(pixels)).isTrue()
        // Clipped, it only reaches where the layer below it is.
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 1L, layerId = "fix", props = state.layers[1].props.copy(clippingMask = true)))
        assertThat(c.renderComposite().getPixel(300, 20)).isEqualTo(Color.WHITE)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(0xFF2FBFBF.toInt())
        // Merged down, the colours become the layer's own.
        c.execute(DocumentCommand.MergeLayers(c.nextSeq(), 1L, layerId = paper, sourceLayerIds = listOf(paper, "fix"), targetLayerId = paper))
        assertThat(state.layers).hasSize(1)
        assertThat(c.renderComposite().getPixel(300, 200)).isEqualTo(0xFF2FBFBF.toInt())
    }

    @Test
    fun previewsOfAnAdjustment_leaveNoTrace() {
        draw(line("a", 200f, size = 120f))
        add("fix", LayerType.ADJUSTMENT, LayerProps("fix", adjustment = Adjustment(AdjustmentKind.BRIGHTNESS)))
        val steps = state.undoDepth
        val before = c.renderComposite().all()
        val props = state.layers[1].props
        for (b in listOf(0.2f, 0.5f)) c.previewLayerProps("fix", props.copy(adjustment = Adjustment(AdjustmentKind.BRIGHTNESS, brightness = b)))
        assertThat(c.renderComposite().all().contentEquals(before)).isFalse()
        checkScreen("preview")
        assertThat(state.undoDepth).isEqualTo(steps)
        c.execute(DocumentCommand.UpdateLayerProps(c.nextSeq(), 1L, layerId = "fix", props = props.copy(adjustment = Adjustment(AdjustmentKind.BRIGHTNESS, brightness = 0.5f))))
        assertThat(state.undoDepth).isEqualTo(steps + 1)
        c.undo()
        assertThat(c.renderComposite().all().contentEquals(before)).isTrue()
    }

    @Test
    fun masksAndAdjustments_areSavedAndOpened() {
        stack()
        mask(MaskAction.SHOW_SELECTION, listOf(Vec2(100f, 50f), Vec2(520f, 80f), Vec2(400f, 380f)), "fix")
        val picture = c.renderComposite().all()
        val file = java.io.File.createTempFile("mask", ".artium")
        c.saveAtomic(file)
        val other = DrawingEngineController(widthPx = w, heightPx = h)
        other.loadDocument(com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec.load(file))
        assertThat(other.renderComposite().all().contentEquals(picture)).isTrue()
    }

    @Test
    fun eachAdjustment_doesWhatItSays() {
        fun of(a: Adjustment, c: Long) = PixelAdjust(a).of(c.toInt())
        val mid = 0xFF808080L
        for (k in AdjustmentKind.entries) if (k !in listOf(AdjustmentKind.INVERT, AdjustmentKind.POSTERIZE, AdjustmentKind.THRESHOLD, AdjustmentKind.GRADIENT_MAP)) {
            for (c in listOf(0xFF000000L, 0xFFFFFFFFL, 0xFF3A7BC8L, 0x80112233L)) assertWithMessage("$k at rest").that(of(Adjustment(k), c)).isEqualTo(c.toInt())
        }
        assertThat(of(Adjustment(AdjustmentKind.HUE, hue = 120f), 0xFFFF0000L)).isEqualTo(0xFF00FF00.toInt())
        assertThat(of(Adjustment(AdjustmentKind.HUE, saturation = -1f), 0xFFFF0000L)).isEqualTo(0xFF808080.toInt())
        assertThat(Color.red(of(Adjustment(AdjustmentKind.LEVELS, black = 0.25f, white = 0.75f), 0xFF404040L))).isAtMost(1)
        assertThat(Color.red(of(Adjustment(AdjustmentKind.LEVELS, gamma = 2f), mid))).isGreaterThan(170)
        val s = Adjustment(AdjustmentKind.CURVES, curve = listOf(Vec2(0f, 0f), Vec2(0.25f, 0.1f), Vec2(0.75f, 0.9f), Vec2(1f, 1f)))
        assertThat(Color.red(of(s, 0xFF404040L))).isIn(20..30)
        val ramp = (0..255).map { Color.red(of(s, 0xFF000000L or (it * 0x10101L))) }
        assertThat(ramp).isInOrder()
        assertThat(Color.red(of(Adjustment(AdjustmentKind.CURVES, curveRed = listOf(Vec2(0f, 0.5f), Vec2(1f, 1f))), 0xFF000000L))).isEqualTo(128)
        assertThat(of(Adjustment(AdjustmentKind.THRESHOLD), 0xFF909090L)).isEqualTo(Color.WHITE)
        assertThat((0..255).map { of(Adjustment(AdjustmentKind.POSTERIZE, steps = 3), 0xFF000000L or (it * 0x10101L)) }.toSet()).hasSize(3)
        val map = Adjustment(AdjustmentKind.GRADIENT_MAP, stops = listOf(0xFF0000FF, 0xFFFFFF00))
        assertThat(of(map, 0xFF000000L)).isEqualTo(0xFF0000FF.toInt())
        assertThat(of(map, 0xFFFFFFFFL)).isEqualTo(0xFFFFFF00.toInt())
        val warm = of(Adjustment(AdjustmentKind.BALANCE, red = 0.6f, blue = -0.6f), mid)
        assertThat(Color.red(warm)).isGreaterThan(Color.blue(warm) + 60)
        assertThat(of(Adjustment(AdjustmentKind.INVERT), 0x00123456L)).isEqualTo(0x00123456)
    }

    @Test
    fun everyBlendMode_givesItsOwnPicture_andGoesThroughPsd() {
        val a = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawRect(0f, 0f, 400f, 400f, Paint().apply { color = 0xFFB06040.toInt() }) }
        val pictures = BlendModeType.entries.associateWith { mode ->
            val top = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawRect(200f, 0f, 600f, 400f, Paint().apply { color = 0xFF5090C0.toInt() }) }
            val layers = listOf(
                com.pashkite.artium.core.drawing.layer.DrawingLayer("a", LayerType.RASTER, LayerProps("a"), a),
                com.pashkite.artium.core.drawing.layer.DrawingLayer("b", LayerType.RASTER, LayerProps("b", blendMode = mode), top),
            )
            val psd = com.pashkite.artium.core.drawing.codec.PsdLayerBridge.toPsd(w, h, layers, a)
            assertThat(com.pashkite.artium.core.drawing.codec.PsdLayerBridge.toDocument(psd, "x", 0L).layers[1].props.blendMode).isEqualTo(mode)
            com.pashkite.artium.core.drawing.layer.LayerCompositor.composite(w, h, layers).getPixel(300, 200)
        }
        assertThat(pictures.values.toSet().size).isAtLeast(BlendModeType.entries.size - 1)
    }
}
