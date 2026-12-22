package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentData
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TiledHistoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun clearUndoReopenAndRedoAcrossCornersAndPartialTiles() {
        val w = 1031
        val h = 519
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val points = listOf(0 to 0, 255 to 255, 256 to 255, 255 to 256, 256 to 256, w - 1 to h - 1)
        for ((x, y) in points) bitmap.setPixel(x, y, -1)
        val manifest = ArtiumArchiveManifest(projectId = "a", name = "tiles", widthPx = w,
            heightPx = h, createdAtMs = 1, updatedAtMs = 1, layerCount = 1, commandCount = 0)
        val layer = DrawingLayer("l", LayerType.RASTER, LayerProps("layer"), bitmap)
        val c = DrawingEngineController(widthPx = w, heightPx = h)
        c.loadDocument(ArtiumDocumentData(manifest, listOf(layer), emptyList()))
        fun current() = c.state.value.layers.single().rasterBitmap!!
        c.execute(DocumentCommand.ClearLayer(c.nextSeq(), 2, layerId = "l"))
        assertTrue(c.undoHistoryRetainedBytes() in 1L..530000L)
        for ((x, y) in points) assertEquals(0, current().getPixel(x, y))
        assertTrue(c.undo())
        val file = folder.newFile("roundtrip.artium")
        c.saveAtomic(file)
        val restored = ArtiumDocumentCodec.load(file).layers.single().rasterBitmap!!
        for ((x, y) in points) {
            assertEquals(-1, current().getPixel(x, y))
            assertEquals(-1, restored.getPixel(x, y))
        }
        assertEquals(0, restored.getPixel(700, 400))
        assertTrue(c.redo())
        for ((x, y) in points) assertEquals(0, current().getPixel(x, y))
    }
}
