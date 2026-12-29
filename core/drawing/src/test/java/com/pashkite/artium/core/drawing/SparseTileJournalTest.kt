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

class SparseTileJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = SparseTileJournal.BYTES.toLong()
    private fun tile(color: Int) = IntArray(SparseTileJournal.PIXELS) { color }
    private fun open(path: File, disk: Long = 64L shl 20, count: Int = 2048) =
        SparseTileJournal.open(path, 40_000, 40_000, 2 * bytes, disk, count)

    @Test fun farCornersCrossSeamsSeparateLayersAndReopenWithBoundedCache() {
        val f = File(folder.root, "large.atj")
        open(f).use { store ->
            // Sparse, 100 independent layer IDs, including the far edge of a 40K canvas.
            for (i in 0L until 100L) store.commit(listOf(Edit(Key(i, 156, 156), tile(0xff123456.toInt() + i.toInt()))))
            store.commit(listOf(Edit(Key(0, 0, 0), tile(-1)), Edit(Key(0, 1, 0), tile(0xffabcdef.toInt()))))
            val p = IntArray(8)
            store.readRegion(0, 254, 20, 4, 2, p)
            assertArrayEquals(intArrayOf(-1,-1,0xffabcdef.toInt(),0xffabcdef.toInt(),-1,-1,0xffabcdef.toInt(),0xffabcdef.toInt()), p)
            for (i in 0L until 100L) {
                val out = IntArray(1)
                store.readRegion(i, 39_999, 39_999, 1, 1, out)
                assertEquals(0xff123456.toInt() + i.toInt(), out[0])
                assertTrue(store.cachedPixelBytes <= 2 * bytes)
            }
            assertEquals(102, store.tileCount)
            assertTrue(store.bytesOnDisk < 102 * bytes)
            store.commit(listOf(Edit(Key(0, 1, 0), null)))
        }
        open(f).use { store ->
            val out = IntArray(4)
            store.readRegion(0, 254, 10, 4, 1, out)
            assertArrayEquals(intArrayOf(-1,-1,0,0), out)
            assertEquals(101, store.tileCount)
            val edge = IntArray(1)
            store.readRegion(99, 39_999, 39_999, 1, 1, edge)
            assertEquals(0xff123456.toInt() + 99, edge[0])
        }
    }

    @Test fun refuseDuplicateInvalidKeyIndexAndDiskBudgetWithoutPartialCommit() {
        val f = File(folder.root, "limit.atj")
        open(f, count = 1).use { store ->
            val key = Key(0, 0, 0)
            store.commit(listOf(Edit(key, tile(-1))))
            val before = f.length()
            assertThrows(IllegalArgumentException::class.java) { store.commit(listOf(Edit(key, tile(0xff123456.toInt())), Edit(key, null))) }
            assertThrows(IllegalArgumentException::class.java) { store.commit(listOf(Edit(key, tile(0xff123456.toInt())), Edit(Key(1, 0,0), tile(-1)))) }
            assertThrows(IllegalArgumentException::class.java) { store.commit(listOf(Edit(Key(0, 157, 0), tile(-1)))) }
            assertEquals(before, f.length())
            assertEquals(1, store.tileCount)
            val p = IntArray(1); store.readRegion(0, 0, 0, 1, 1, p); assertEquals(-1, p[0])
        }
        open(f, disk = f.length() + 128).use { store ->
            val before = f.length()
            val random = java.util.Random(6)
            assertThrows(IllegalArgumentException::class.java) { store.commit(listOf(Edit(Key(0, 0, 0),
                IntArray(SparseTileJournal.PIXELS) { random.nextInt() or 0xff000000.toInt() }))) }
            assertEquals(before, f.length())
        }
        open(f).use { store -> assertEquals(1, store.tileCount) }
    }

    @Test fun recoverEveryTornAppendBoundaryButRejectCorruptCompleteTransaction() {
        val f = File(folder.root, "recovery.atj")
        var before = 0L
        open(f).use { store ->
            store.commit(listOf(Edit(Key(0,0,0), tile(-1))))
            before = f.length()
            store.commit(listOf(Edit(Key(0,0,0), tile(0xff223344.toInt())), Edit(Key(1,0,0), tile(-1))))
        }
        val complete = f.readBytes()
        for (cut in listOf(before + 1, before + 19, before + 20, before + 27, complete.size.toLong() - 1)) {
            f.writeBytes(complete.copyOf(cut.toInt()))
            open(f).use { store ->
                assertEquals(before, f.length())
                assertEquals(1, store.tileCount)
                val p = IntArray(1); store.readRegion(0, 0, 0, 1, 1, p); assertEquals(-1, p[0])
            }
        }
        for (position in listOf(before + 8, before + 21, complete.size.toLong() - 1)) {
            f.writeBytes(complete)
            RandomAccessFile(f, "rw").use { io -> io.seek(position); val value = io.readByte(); io.seek(position); io.writeByte(value.toInt() xor 1) }
            val size = f.length()
            assertThrows(Exception::class.java) { open(f).close() }
            assertEquals(size, f.length()) // no deletion of a complete but corrupted transaction
        }
        f.writeBytes(complete)
        open(f).use { store -> assertEquals(2, store.tileCount) }
    }

    @Test fun canonicalTransparencyAndBoundedRandomPixels() {
        val f = File(folder.root, "pixels.atj")
        val random = java.util.Random(10)
        val source = IntArray(SparseTileJournal.PIXELS) { random.nextInt() or 0xff000000.toInt() }
        open(f).use { store -> store.commit(listOf(Edit(Key(0, 0, 0), source))) }
        open(f).use { store ->
            val p = IntArray(source.size)
            store.readRegion(0, 0, 0, 256, 256, p)
            assertArrayEquals(source, p)
            p.fill(0x00ffffff)
            store.commit(listOf(Edit(Key(0,0,0), p)))
            assertEquals(0, store.tileCount)
        }
        open(f).use { store -> assertEquals(0, store.tileCount) }
    }
    @Test fun compactCheckpointReopensLatestPixelsWithoutHistoryOrSourceChanges() {
        val path = File(folder.root, "history.atj")
        val compact = File(folder.root, "compact.atj")
        open(path).use { store ->
            val key = Key(7, 156, 156)
            repeat(64) { i -> store.commit(listOf(Edit(key, tile(0xff112200.toInt() + i)))) }
            val originalBytes = path.readBytes()
            store.checkpoint(compact)
            assertTrue(compact.length() * 20 < path.length())
            assertArrayEquals(originalBytes, path.readBytes())
            assertThrows(IllegalArgumentException::class.java) { store.checkpoint(compact) }
            open(compact).use { restored ->
                val pixel = IntArray(1)
                restored.readRegion(7, 39_999, 39_999, 1, 1, pixel)
                assertEquals(0xff11223f.toInt(), pixel[0])
                assertEquals(1, restored.tileCount)
            }
        }
    }
    @Test fun committedCacheIsDetachedCanonicalAndBounded() {
        val file=File(folder.root,"prime.atj")
        val key=SparseTileJournal.Key(0,0,0)
        val other=key.copy(col=1)
        val input=IntArray(SparseTileJournal.PIXELS) { 0xff123456.toInt() }
        input[0]=0x00123456
        SparseTileJournal.open(file,1024,1024,cacheBytes=SparseTileJournal.BYTES.toLong(),premultiplied=true).use { s ->
            s.commit(listOf(SparseTileJournal.Edit(key,input)))
            assertEquals(SparseTileJournal.BYTES.toLong(),s.cachedPixelBytes)
            input.fill(0)
            val actual=IntArray(SparseTileJournal.PIXELS)
            s.readRegion(0,0,0,256,256,actual)
            assertEquals(0,actual[0]);assertEquals(0xff123456.toInt(),actual[1])
            val failed=IntArray(SparseTileJournal.PIXELS) { 0x10203040 }
            assertTrue(runCatching { s.commit(listOf(SparseTileJournal.Edit(key,failed))) }.isFailure)
            s.readRegion(0,0,0,256,256,actual)
            assertEquals(0xff123456.toInt(),actual[1])
            s.commit(listOf(SparseTileJournal.Edit(other,actual)))
            assertEquals(SparseTileJournal.BYTES.toLong(),s.cachedPixelBytes)
            assertTrue(s.undo())
            val restored=IntArray(SparseTileJournal.PIXELS)
            s.readRegion(0,256,0,256,256,restored);assertTrue(restored.all { it==0 })
            assertTrue(s.redo())
            s.readRegion(0,256,0,256,256,restored);assertArrayEquals(actual,restored)
        }
        SparseTileJournal.open(file,1024,1024,premultiplied=true).use { s ->
            val actual=IntArray(SparseTileJournal.PIXELS)
            s.readRegion(0,256,0,256,256,actual)
            assertEquals(0,actual[0]);assertEquals(0xff123456.toInt(),actual[1])
        }
    }
}
