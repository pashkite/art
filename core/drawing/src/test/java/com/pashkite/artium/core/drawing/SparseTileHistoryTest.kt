package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.drawing.layer.SparseTileJournal.Edit
import com.pashkite.artium.core.drawing.layer.SparseTileJournal.Key
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class SparseTileHistoryTest {
    @get:Rule val folder = TemporaryFolder()
    private fun tile(color: Int) = IntArray(SparseTileJournal.PIXELS) { color }
    private fun open(f: File, disk: Long = 64L shl 20) = SparseTileJournal.open(f, 40_000, 40_000,
        cacheBytes = SparseTileJournal.BYTES.toLong(), diskBudget = disk)
    private fun pixel(store: SparseTileJournal, layer: Long, x: Int = 0, y: Int = 0): Int =
        IntArray(1).also { store.readRegion(layer, x, y, 1, 1, it) }[0]

    @Test fun historyRestoresMultiLayerEditsDeleteAndRedoAcrossReopenWithoutPixelCopies() {
        val f = File(folder.root, "history.atj")
        val a = Key(0,0,0); val b = Key(9,156,156)
        open(f).use { store ->
            assertFalse(store.undo())
            store.commit(listOf(Edit(a,tile(-1)), Edit(b,tile(0xff123456.toInt()))))
            store.commit(listOf(Edit(a,null), Edit(b,tile(0xff654321.toInt()))))
            assertEquals(0,pixel(store,0))
            assertEquals(0xff654321.toInt(),pixel(store,9,39999,39999))
            val before = f.length()
            assertTrue(store.undo())
            assertEquals(36L, f.length() - before) // metadata marker, not pixel payload
            assertEquals(-1,pixel(store,0))
            assertEquals(0xff123456.toInt(),pixel(store,9,39999,39999))
            assertTrue(store.canRedo)
        }
        open(f).use { store ->
            assertTrue(store.canRedo)
            assertEquals(-1,pixel(store,0))
            assertTrue(store.redo())
            assertEquals(0,pixel(store,0))
            assertTrue(store.undo())
            assertTrue(store.undo())
            assertEquals(0,store.tileCount)
            assertFalse(store.canUndo)
            assertTrue(store.redo())
            store.commit(listOf(Edit(a,tile(0xff0000ff.toInt()))))
            assertFalse(store.canRedo)
        }
        open(f).use { store ->
            assertFalse(store.canRedo)
            assertEquals(0xff0000ff.toInt(),pixel(store,0))
            assertTrue(store.undo())
            assertEquals(-1,pixel(store,0))
        }
    }

    @Test fun tornHistoryMarkerRecoversPriorViewAndCorruptCompleteMarkerIsRejected() {
        val f = File(folder.root, "torn.atj")
        var start = 0L
        open(f).use { store ->
            store.commit(listOf(Edit(Key(0,0,0),tile(-1))))
            start = f.length()
            assertTrue(store.undo())
        }
        val complete = f.readBytes()
        for (cut in listOf(start + 1,start + 19,start + 20,start + 27,complete.size.toLong() - 1)) {
            f.writeBytes(complete.copyOf(cut.toInt()))
            open(f).use { store ->
                assertEquals(start,f.length())
                assertEquals(-1,pixel(store,0))
                assertTrue(store.canUndo)
                assertFalse(store.canRedo)
            }
        }
        f.writeBytes(complete)
        open(f).use { store -> assertEquals(0,pixel(store,0)); assertTrue(store.canRedo) }
        f.writeBytes(complete)
        RandomAccessFile(f,"rw").use { io ->
            io.seek(start + 23); val value = io.readByte(); io.seek(start + 23); io.writeByte(value.toInt() xor 1)
        }
        assertThrows(IllegalArgumentException::class.java) { open(f).close() }
        assertEquals(complete.size.toLong(),f.length())
    }

    @Test fun quotaFailureDoesNotChangeHistoryAndCompactCheckpointHasNoUndo() {
        val f = File(folder.root,"quota.atj")
        val compact = File(folder.root,"compact.atj")
        open(f).use { store ->
            store.commit(listOf(Edit(Key(0,0,0),tile(-1))))
            store.commit(listOf(Edit(Key(0,0,0),tile(0xff010203.toInt()))))
        }
        val size = f.length()
        open(f,disk=size+35).use { store ->
            assertThrows(IllegalArgumentException::class.java) { store.undo() }
            assertTrue(store.canUndo)
            assertFalse(store.canRedo)
            assertEquals(size,f.length())
            assertEquals(0xff010203.toInt(),pixel(store,0))
            store.checkpoint(compact)
        }
        open(compact).use { store ->
            assertFalse(store.canUndo)
            assertEquals(0xff010203.toInt(),pixel(store,0))
        }
    }

    @Test fun boundedHistorySurvivesRestartAndRepeatingUndoDoesNotGrowTileCache() {
        val f = File(folder.root,"limited.atj")
        open(f).use { store ->
            repeat(70) { i -> store.commit(listOf(Edit(Key(0,0,0),tile(0xff123400.toInt() + i)))) }
        }
        open(f).use { store ->
            repeat(64) { assertTrue(store.undo()); pixel(store,0) }
            assertFalse(store.undo())
            assertEquals(0xff123405.toInt(),pixel(store,0))
            assertTrue(store.cachedPixelBytes <= SparseTileJournal.BYTES)
            repeat(64) { assertTrue(store.redo()) }
            assertFalse(store.redo())
            assertEquals(0xff123445.toInt(),pixel(store,0))
        }
        open(f).use { store -> assertEquals(0xff123445.toInt(),pixel(store,0)); assertTrue(store.canUndo) }
    }
    @Test fun premultipliedFormatRejectsWrongModeAndKeepsNativeValuesAcrossCheckpoint() {
        val path=File(folder.root,"premul.atj")
        val compact=File(folder.root,"premul-compact.atj")
        val premul=0x80402010.toInt()
        SparseTileJournal.open(path,40_000,40_000,premultiplied=true).use { s ->
            s.commit(listOf(Edit(Key(0,0,0),tile(premul))))
            assertEquals(premul,pixel(s,0))
            assertThrows(IllegalArgumentException::class.java) { s.commit(listOf(Edit(Key(0,0,0),tile(0x1080ff01)))) }
            s.checkpoint(compact)
        }
        assertThrows(IllegalArgumentException::class.java) { open(path).close() }
        SparseTileJournal.open(compact,40_000,40_000,premultiplied=true).use { s -> assertEquals(premul,pixel(s,0)) }
    }
}
