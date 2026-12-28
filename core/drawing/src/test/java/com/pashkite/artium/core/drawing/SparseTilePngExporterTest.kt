package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.drawing.layer.SparseTilePngExporter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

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
        // Android's unit-test compiler does not expose desktop java.awt/ImageIO.
        // Independently read the PNG header, all chunk CRCs and decompressed scanlines.
        val idat = ByteArrayOutputStream()
        DataInputStream(png.inputStream().buffered()).use { input ->
            assertEquals(0x89504e470d0a1a0aUL.toLong(), input.readLong())
            var sawHeader = false
            var sawEnd = false
            while (!sawEnd) {
                val length = input.readInt()
                assertTrue(length in 0..65536)
                val type = ByteArray(4).also(input::readFully)
                val payload = ByteArray(length).also(input::readFully)
                assertEquals(CRC32().apply { update(type); update(payload) }.value.toInt(), input.readInt())
                when (type.toString(Charsets.US_ASCII)) {
                    "IHDR" -> {
                        assertFalse(sawHeader)
                        assertEquals(13, length)
                        DataInputStream(payload.inputStream()).use { header ->
                            assertEquals(40_000, header.readInt())
                            assertEquals(40, header.readInt())
                            assertEquals(8, header.readUnsignedByte())
                            assertEquals(6, header.readUnsignedByte())
                            repeat(3) { assertEquals(0, header.readUnsignedByte()) }
                        }
                        sawHeader = true
                    }
                    "IDAT" -> { assertTrue(sawHeader); idat.write(payload) }
                    "IEND" -> { assertTrue(sawHeader); assertEquals(0, length); sawEnd = true }
                    else -> error("Unexpected PNG chunk")
                }
            }
            assertEquals(-1, input.read())
        }
        DataInputStream(InflaterInputStream(idat.toByteArray().inputStream())).use { pixels ->
            val row = ByteArray(160_000)
            repeat(40) {
                assertEquals(0, pixels.readUnsignedByte()) // no filter
                pixels.readFully(row)
                fun argb(x: Int): Int {
                    val i = x * 4
                    return ((row[i + 3].toInt() and 255) shl 24) or
                        ((row[i].toInt() and 255) shl 16) or
                        ((row[i + 1].toInt() and 255) shl 8) or (row[i + 2].toInt() and 255)
                }
                assertEquals(0xff0000ff.toInt(), argb(0))
                assertEquals(0, argb(500))
                assertEquals(0xff80007f.toInt(), argb(39_999))
            }
            assertEquals(-1, pixels.read())
        }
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
