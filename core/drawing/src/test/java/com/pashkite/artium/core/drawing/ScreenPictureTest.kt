package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** ADR-0027: the picture updated in place is always the picture a full composite gives. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenPictureTest {
    private val w = 700
    private val h = 531

    /** Drives the engine as StudioCanvasView does. */
    private inner class Screen(layers: List<DrawingLayer>) {
        val c = DrawingEngineController(widthPx = 16, heightPx = 16)
        val live = LiveStrokeComposite(w, h)
        val preview = LiveStrokePreview(w, h)
        var strokes = 0

        init {
            c.loadDocument(ArtiumDocumentData(ArtiumArchiveManifest(projectId = "p", name = "n", widthPx = w, heightPx = h,
                createdAtMs = 0, updatedAtMs = 0, layerCount = layers.size, commandCount = 0), layers, emptyList()))
            check("load")
        }

        val layers get() = c.state.value.layers
        val active get() = layers.first { it.id == c.state.value.activeLayerId }

        fun check(step: String): Bitmap {
            val shown = c.renderScreen(live)
            check(shown.sameAs(LayerCompositor.composite(w, h, layers))) { "wrong picture after $step" }
            return shown
        }

        fun stroke(type: BrushType, rnd: Random, commit: Boolean = true, eraser: Boolean = false, points: Int = 14) {
            val name = "$type ${active.type} commit=$commit"
            check(c.beginLiveStroke(live, c.renderScreen(live))) { name }
            val source = active.rasterBitmap ?: LayerCompositor.renderLayerToBitmap(w, h, active)
            check(live.strokeTarget!!.sameAs(source)) { "wrong working copy before $name" }
            val style = DefaultBrushes.byType(type).toStrokeStyle(0xff000000 or rnd.nextLong(0xffffff), sizePx = 4f + rnd.nextInt(40), opacity = 0.7f)
                .copy(isEraser = eraser)
            var x = rnd.nextInt(-20, w + 20).toFloat()
            var y = rnd.nextInt(-20, h + 20).toFloat()
            preview.begin(style, 20, strokeId = "s${strokes++}", target = live.strokeTarget, alphaLock = live.strokeAlphaLock)
            repeat(points) { i ->
                preview.add(listOf(RawStylusPoint(x, y, i.toLong(), 0.3f + 0.05f * i, 1.1f, 0.4f, StylusToolType.STYLUS)))
                live.update(preview.dirtyRects)
                x += rnd.nextInt(-10, 30)
                y += rnd.nextInt(-15, 25)
            }
            preview.finish()
            live.update(preview.dirtyRects)
            if (commit) {
                val id = active.id
                c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = id, stroke = StrokeRecord(preview.strokeId, id,
                    preview.committedRawPoints, preview.committedRenderedPoints, style, isVector = active.type == LayerType.VECTOR, createdAtMs = 1)))
            }
            preview.clear()
            live.end()
            check(name)
        }

        fun props(id: String, change: (LayerProps) -> LayerProps) = c.execute(DocumentCommand.UpdateLayerProps(
            sequenceId = c.nextSeq(), timestampMs = 1, layerId = id, props = change(layers.first { it.id == id }.props)))
    }

    private fun raster(id: String, color: Int, props: LayerProps = LayerProps(id)) = DrawingLayer(id, LayerType.RASTER, props,
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) })

    private fun vector(id: String, props: LayerProps = LayerProps(id)) = DrawingLayer(id, LayerType.VECTOR, props,
        vectorStrokes = List(12) { i -> StrokeRecord("$id$i", id, emptyList(), listOf(Vec2(i * 60f, 100f + i * 20f), Vec2(i * 60f + 70f, 130f + i * 25f)),
            DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xff3366aa, sizePx = 12f), isVector = true, createdAtMs = 1) })

    private fun stack() = listOf(raster("paper", 0x55aa8844), vector("low", LayerProps("low", opacity = 0.8f)),
        raster("ink", Color.TRANSPARENT, LayerProps("ink", opacity = 0.7f)), vector("lines", LayerProps("lines", opacity = 0.6f)))

    @Test fun strokesCancelUndoAndRedoKeepTheSameBitmapOnEveryLayer() {
        val s = Screen(stack())
        val rnd = Random(7)
        for (id in listOf("lines", "ink", "low", "paper")) {
            s.c.selectLayer(id)
            s.stroke(BrushType.INK_PEN, rnd, commit = false)
            // Drawing on another layer may need one full picture first; from here on only tiles change.
            s.stroke(BrushType.INK_PEN, rnd)
            val picture = s.c.renderScreen(s.live)
            for (type in BrushType.entries) {
                if (type == BrushType.SMUDGE || type == BrushType.OIL_STYLE) continue
                s.stroke(type, rnd, commit = false)
                s.stroke(type, rnd)
            }
            repeat(3) { check(s.c.undo()); s.check("undo on $id") }
            repeat(3) { check(s.c.redo()); s.check("redo on $id") }
            check(s.c.renderScreen(s.live) === picture) { "full picture redrawn on $id" }
        }
    }

    @Test fun blendModesGroupsMasksAndClippingMatchAFullComposite() {
        val rnd = Random(3)
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0x80000000.toInt()) }
        for (top in listOf("lines", "ink")) for (blend in BlendModeType.entries) {
            val group = DrawingLayer("g", LayerType.GROUP, LayerProps("g", opacity = 0.7f))
            val s = Screen(listOf(group) + stack().map { it.copy(props = it.props.copy(blendMode = blend, parentGroupId = "g")) })
            s.c.selectLayer(top)
            repeat(3) { s.stroke(BrushType.PENCIL, rnd) }
            check(s.c.undo()); s.check("undo $blend")
            s.props("g") { it.copy(opacity = 0.4f) }; s.check("group opacity")
            s.stroke(BrushType.INK_PEN, rnd)
            s.props("ink") { it.copy(clippingMask = true) }; s.check("clipping")
            repeat(2) { s.stroke(BrushType.INK_PEN, rnd) }
            repeat(3) { check(s.c.undo()); s.check("undo clipping") }
        }
        val s = Screen(stack().map { if (it.id == "ink") it.copy(maskBitmap = mask, props = it.props.copy(hasLayerMask = true)) else it })
        for (id in listOf("ink", "lines")) {
            s.c.selectLayer(id)
            repeat(2) { s.stroke(BrushType.INK_PEN, rnd) }
            s.stroke(BrushType.INK_PEN, rnd, commit = false)
            check(s.c.undo()); s.check("undo under a mask")
        }
    }

    @Test fun anyOrderOfEditsMatchesAFullComposite() {
        for (seed in 1..6) {
            val rnd = Random(seed)
            val s = Screen(stack())
            var added = 0
            repeat(70) { step ->
                val ids = s.layers.filter { it.type == LayerType.RASTER || it.type == LayerType.VECTOR }.map { it.id }
                val what = rnd.nextInt(13)
                when (what) {
                    0, 1, 2, 3 -> s.stroke(listOf(BrushType.INK_PEN, BrushType.PENCIL, BrushType.AIRBRUSH, BrushType.ROUND_BRUSH).random(rnd), rnd,
                        eraser = s.active.type == LayerType.RASTER && rnd.nextInt(3) == 0)
                    4 -> s.stroke(BrushType.WATERCOLOR_STYLE, rnd, commit = false)
                    5, 6 -> repeat(1 + rnd.nextInt(3)) { s.c.undo() }
                    7 -> repeat(1 + rnd.nextInt(3)) { s.c.redo() }
                    8, 9 -> s.c.selectLayer(ids.random(rnd))
                    10 -> s.props(ids.random(rnd)) { it.copy(opacity = rnd.nextFloat(), visible = rnd.nextInt(4) != 0) }
                    11 -> s.c.execute(DocumentCommand.AddLayer(sequenceId = s.c.nextSeq(), timestampMs = 1, layerId = "new${added}",
                        layerType = if (added++ % 2 == 0) LayerType.VECTOR else LayerType.RASTER, props = LayerProps("new"), insertIndex = rnd.nextInt(s.layers.size + 1)))
                    else -> { // Committed without a preview, and an edit during a stroke.
                        val id = s.active.id
                        s.c.beginLiveStroke(s.live, s.c.renderScreen(s.live))
                        s.c.execute(DocumentCommand.AddStroke(s.c.nextSeq(), 1, layerId = id, stroke = StrokeRecord("x$step", id, emptyList(),
                            listOf(Vec2(rnd.nextInt(w).toFloat(), 20f), Vec2(rnd.nextInt(w).toFloat(), 500f)),
                            DefaultBrushes.byType(BrushType.OIL_STYLE).toStrokeStyle(0xff118833, sizePx = 15f), createdAtMs = 1)))
                        s.c.renderScreen(s.live)
                        s.live.end()
                    }
                }
                s.check("seed $seed step $step action $what")
            }
            s.c.loadDocument(ArtiumDocumentData(ArtiumArchiveManifest(projectId = "q", name = "n", widthPx = w, heightPx = h,
                createdAtMs = 0, updatedAtMs = 0, layerCount = 1, commandCount = 0), listOf(raster("paper", Color.TRANSPARENT)), emptyList()))
            s.check("another document")
        }
    }
}
