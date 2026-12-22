package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveBackdropTest {
    private fun raster(id: String, w: Int, h: Int, color: Int) =
        DrawingLayer(id, LayerType.RASTER, LayerProps(id), Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(color) })

    @Test fun studioStrokeAcrossSeamMatchesCommitUndoAndRedo() {
        val w = 519
        val h = 513
        val c = DrawingEngineController(widthPx = w, heightPx = h)
        val layers = listOf(raster("paper", w, h, 0xff7090ab.toInt()), raster("ink", w, h, 0))
        val manifest = ArtiumArchiveManifest(projectId = "p", name = "test", widthPx = w, heightPx = h,
            createdAtMs = 0, updatedAtMs = 0, layerCount = 2, commandCount = 0)
        c.loadDocument(ArtiumDocumentData(manifest, layers, emptyList()))
        val live = LiveStrokeComposite(w, h)
        val before = c.renderComposite()
        assertTrue(c.beginLiveStroke(live, before))
        assertEquals(0, live.backdropBytes)
        val preview = LiveStrokePreview(w, h)
        val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0xff112233, sizePx = 9f)
        preview.begin(style, 25, strokeId = "seam", target = live.strokeTarget)
        for (i in 240..274 step 2) {
            preview.add(listOf(RawStylusPoint(i.toFloat(), i.toFloat(), i.toLong(), 0.8f, 0.3f, 0.2f, StylusToolType.STYLUS)))
            live.update(preview.dirtyRects)
        }
        preview.finish()
        live.update(preview.dirtyRects)
        assertFalse(preview.overlayAllocated)
        assertEquals(4, live.backdropTileCount)
        assertFalse(before.sameAs(live.bitmap))
        val stroke = StrokeRecord("seam", "ink", preview.committedRawPoints, preview.committedRenderedPoints,
            style, createdAtMs = 1L)
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1L, layerId = "ink", stroke = stroke))
        assertTrue(live.bitmap.sameAs(c.renderComposite()))
        assertTrue(c.undo())
        assertTrue(before.sameAs(c.renderComposite()))
        assertTrue(c.redo())
        assertTrue(live.bitmap.sameAs(c.renderComposite()))
        live.end()
        preview.clear()
        assertEquals(0, live.backdropBytes)
        assertFalse(preview.overlayAllocated)
        preview.begin(style, 0)
        preview.add(stroke.rawPoints)
        preview.finish()
        assertTrue(preview.overlayAllocated)
        preview.clear()
        assertEquals(Color.TRANSPARENT, preview.bitmap.getPixel(256, 256))
    }

    @Test fun evictedTilesAndPartialEdgesRebuildWithCorrectOpacityAndBlend() {
        val w = 1031
        val h = 1033
        val live = LiveStrokeComposite(w, h)
        val group = DrawingLayer("g", LayerType.GROUP, LayerProps("g", opacity = 0.7f))
        val base = raster("base", w, h, 0x90f03355.toInt())
        val overlay = raster("mix", w, h, 0xb0552288.toInt())
        val ink = raster("ink", w, h, 0)
        for (y in 0 until h step 256) for (x in 0 until w step 256) {
            base.rasterBitmap!!.setPixel(x, y, Color.rgb(x / 8, y / 8, 100))
        }
        for (blend in BlendModeType.entries) {
            val layers = listOf(group, base, overlay.copy(props = LayerProps("mix", opacity = 0.6f,
                parentGroupId = "g", blendMode = blend)), ink)
            val expected = LayerCompositor.composite(w, h, layers, Color.TRANSPARENT)
            assertTrue(live.begin(layers, "ink", expected, backgroundColorArgb = Color.TRANSPARENT))
            live.bitmap.eraseColor(Color.GREEN)
            live.update(listOf(Rect(-10, -10, w + 5, h + 5)))
            assertEquals(16, live.backdropTileCount)
            assertEquals(4 * 1024 * 1024, live.backdropBytes)
            live.bitmap.setPixel(0, 0, Color.GREEN)
            live.update(listOf(Rect(0, 0, 1, 1)))
            assertTrue(blend.name, live.bitmap.sameAs(expected))
            live.end()
        }
    }

    @Test fun maskedOrClippedBackdropFallsBackAndNextStrokeDropsOldPixels() {
        val w = 301
        val h = 281
        val live = LiveStrokeComposite(w, h)
        val ink = raster("ink", w, h, 0)
        val paper = raster("paper", w, h, Color.BLUE)
        val mask = raster("mask", w, h, 0x80808080.toInt()).rasterBitmap
        val masked = paper.copy(maskBitmap = mask, props = paper.props.copy(hasLayerMask = true))
        val clipped = paper.copy(id = "clip", props = paper.props.copy(clippingMask = true))
        for (layers in listOf(listOf(paper, ink), listOf(masked, ink), listOf(masked, clipped, ink), listOf(ink))) {
            val current = LayerCompositor.composite(w, h, layers)
            assertTrue(live.begin(layers, "ink", current))
            live.bitmap.eraseColor(Color.GREEN)
            live.update(listOf(Rect(0, 0, w, h)))
            assertTrue(current.sameAs(live.bitmap))
            if (masked in layers) assertEquals(w * h * 4, live.backdropBytes)
            if (layers.size == 1) assertEquals(0, live.backdropBytes)
        }
    }
}
