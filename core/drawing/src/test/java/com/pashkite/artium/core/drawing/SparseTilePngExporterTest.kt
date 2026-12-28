package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.drawing.layer.SparseTilePngExporter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.imageio.ImageIO

class SparseTilePngExporterTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun exportFortyThousandPixelWideSparseLayerAndOpacity() {
        val journal = File(folder.root, "wide.atj")
        val png = File(folder.root, "wide.png")
        SparseTileJournal.open(journal, 40_000, 40).use { store ->
            val tile = IntArray(SparseTileJournal.PIXELS) { 0xff0000ff.toInt() }
            store.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(0,0,0),tile),
                SparseTileJournal.Edit(SparseTileJournal.Key(0,156,0),tile),
                SparseTileJournal.Edit(SparseTileJournal.Key(1,156,0), IntArray(tile.size) { 0xffff0000.toInt() })))
            SparseTilePngExporter.export(store,png,listOf(SparseTilePngExporter.Layer(0),SparseTilePngExporter.Layer(1, 0.5f)))
        }
        val image = ImageIO.read(png)
        assertEquals(40_000,image.width)
        assertEquals(40,image.height)
        assertEquals(0xff0000ff.toInt(),image.getRGB(0,0))
        assertEquals(0,image.getRGB(500,0))
        assertEquals(0xff80007f.toInt(),image.getRGB(39_999,39))
        image.flush()
    }

    @Test fun cancelledExportPreservesPreviousFile() {
        val journal = File(folder.root, "cancel.atj")
        val png = File(folder.root, "existing.png")
        val existing = byteArrayOf(1,2,3,4)
        png.writeBytes(existing)
        SparseTileJournal.open(journal, 512,512).use { store ->
            assertThrows(IllegalStateException::class.java) {
                SparseTilePngExporter.export(store,png,emptyList(),isCancelled = { true })
            }
        }
        assertArrayEquals(existing,png.readBytes())
    }
}
