package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Compare this same desktop fixture on the parent and the changed engine. See ADR-0021. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveBackdropProbe {
    @Test fun penDownAndMove() {
        val side = 4096
        val layers = List(4) { i ->
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            if (i < 3) bitmap.eraseColor(0x70776655 + i)
            DrawingLayer("L$i", LayerType.RASTER, LayerProps("L$i"), bitmap)
        }
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        val manifest = ArtiumArchiveManifest(projectId = "fixture", name = "test", widthPx = side,
            heightPx = side, createdAtMs = 0, updatedAtMs = 0, layerCount = 4, commandCount = 0)
        c.loadDocument(ArtiumDocumentData(manifest, layers, emptyList()))
        val before = c.renderComposite()
        val style = DefaultBrushes.byId("brush_ink_gpen").toStrokeStyle(0xff112233, sizePx = 9f)
        val points = List(65) { i ->
            RawStylusPoint(2016f + i, 2016f + i, i.toLong(), 0.8f, 0.3f, 0.2f, StylusToolType.STYLUS)
        }
        val start = System.nanoTime()
        val live = LiveStrokeComposite(side, side)
        val preview = LiveStrokePreview(side, side)
        check(c.beginLiveStroke(live, before))
        preview.begin(style, 25, strokeId = "probe", target = live.strokeTarget)
        val ready = System.nanoTime()
        for (point in points) {
            preview.add(listOf(point))
            live.update(preview.dirtyRects)
        }
        preview.finish()
        live.update(preview.dirtyRects)
        val done = System.nanoTime()
        // Avoid triggering lazy overlay allocation while inspecting either version.
        val fields = preview.javaClass.declaredFields
        val old = fields.firstOrNull { it.name == "bitmap" }
        val overlay = if (old != null) {
            (old.apply { isAccessible = true }.get(preview) as Bitmap).allocationByteCount
        } else {
            val lazy = fields.single { it.name == "overlay" }.apply { isAccessible = true }.get(preview) as Lazy<*>
            if (lazy.isInitialized()) preview.bitmap.allocationByteCount else 0
        }
        val lower = live.javaClass.getDeclaredField("below").apply { isAccessible = true }.get(live) as Bitmap?
        val backdrop = lower?.allocationByteCount ?: live.javaClass.methods
            .single { it.name.startsWith("getBackdropBytes") }.invoke(live) as Int
        val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage.used
        println("overlay=$overlay backdrop=$backdrop setupNs=${ready-start} moveNs=${done-ready} heap=$heap")
        check(!live.bitmap.sameAs(before))
        val stroke = StrokeRecord("probe", "L3", preview.committedRawPoints, preview.committedRenderedPoints,
            style, createdAtMs = 1)
        c.execute(DocumentCommand.AddStroke(c.nextSeq(), 1, layerId = "L3", stroke = stroke))
        check(c.renderComposite().sameAs(live.bitmap))
    }
}
