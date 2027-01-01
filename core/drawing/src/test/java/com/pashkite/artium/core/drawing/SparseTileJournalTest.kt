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

    @Test fun boundReceiptAtomicAcrossPaintMetadataHistoryAndTornTransactions() {
        val path=File(folder.root,"receipt.atj")
        val id=java.util.UUID.randomUUID()
        fun openReceipt(create:Boolean=false)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true)
        val alpha=java.util.UUID.randomUUID();val beta=java.util.UUID.randomUUID()
        val gamma=java.util.UUID.randomUUID();val undo=java.util.UUID.randomUUID();val redo=java.util.UUID.randomUUID()
        val key=Key(0,0,0)
        var before=0L
        openReceipt(true).use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(0,id),r.commitReceipt())
            assertFalse(r.undo())
            r.addLayer("Paint",operationId=alpha)
            assertEquals(SparseTileJournal.CommitReceipt(1,alpha),r.commitReceipt())
            r.updateLayer(r.layers().single(),operationId=beta)
            r.commit(emptyList(),beta)
            assertEquals(SparseTileJournal.CommitReceipt(1,alpha),r.commitReceipt())
            r.commit(listOf(Edit(key,tile(-1))),beta)
            assertEquals(SparseTileJournal.CommitReceipt(2,beta),r.commitReceipt())
            before=r.bytesOnDisk
            assertThrows(IllegalArgumentException::class.java) { r.commit(listOf(Edit(key,null)),beta) }
            assertThrows(IllegalArgumentException::class.java) { r.commit(listOf(Edit(key,null),Edit(key,null)),gamma) }
            assertEquals(before,r.bytesOnDisk)
            assertEquals(SparseTileJournal.CommitReceipt(2,beta),r.commitReceipt())
            r.commit(listOf(Edit(key,tile(0xff112233.toInt()))),gamma)
            assertEquals(SparseTileJournal.CommitReceipt(3,gamma),r.commitReceipt())
        }
        val complete=path.readBytes()
        for(cut in listOf(before+1,before+20,before+43,before+44,before+50,complete.size.toLong()-1)) {
            path.writeBytes(complete.copyOf(cut.toInt()))
            openReceipt().use { r ->
                assertEquals(before,r.bytesOnDisk)
                assertEquals(SparseTileJournal.CommitReceipt(2,beta),r.commitReceipt())
                val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(-1,out.single())
            }
        }
        for(offset in listOf(before+16,before+24,before+40,before+45,complete.size.toLong()-1)) {
            val corrupt=complete.copyOf().apply { this[offset.toInt()]=(this[offset.toInt()].toInt() xor 1).toByte() }
            path.writeBytes(corrupt)
            assertTrue(runCatching { openReceipt().close() }.isFailure)
            assertArrayEquals(corrupt,path.readBytes())
        }
        path.writeBytes(complete)
        assertTrue(runCatching { SparseTileJournal.open(path,40_000,40_000,premultiplied=true,boundIdentity=id).close() }.isFailure)
        assertArrayEquals(complete,path.readBytes())
        openReceipt().use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(3,gamma),r.commitReceipt())
            assertTrue(r.undo(undo));assertEquals(SparseTileJournal.CommitReceipt(4,undo),r.commitReceipt())
            val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(-1,out.single())
        }
        openReceipt().use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(4,undo),r.commitReceipt())
            assertTrue(r.redo(redo));assertEquals(SparseTileJournal.CommitReceipt(5,redo),r.commitReceipt())
        }
        openReceipt().use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(5,redo),r.commitReceipt())
            val out=IntArray(1);r.readRegion(0,0,0,1,1,out);assertEquals(0xff112233.toInt(),out.single())
            assertFalse(r.redo())
            assertEquals(SparseTileJournal.CommitReceipt(5,redo),r.commitReceipt())
        }
    }

    @Test fun legacyBoundRasterRemainsUnchangedAndRejectsReceiptMode() {
        val path=File(folder.root,"legacy.atj");val id=java.util.UUID.randomUUID()
        SparseTileJournal.open(path,1024,1024,premultiplied=true,boundIdentity=id,createBound=true).use { r ->
            r.commit(listOf(Edit(Key(0,0,0),tile(-1))))
            assertNull(r.commitReceipt())
        }
        val old=path.readBytes()
        assertFalse(SparseTileJournal.inspectBoundHeader(path).receiptEnabled)
        assertTrue(runCatching { SparseTileJournal.open(path,1024,1024,premultiplied=true,boundIdentity=id,receiptEnabled=true).close() }.isFailure)
        assertArrayEquals(old,path.readBytes())
        SparseTileJournal.open(path,1024,1024,premultiplied=true,boundIdentity=id).use { r ->
            assertNull(r.commitReceipt());assertTrue(r.undo());assertTrue(r.redo())
        }
    }

    @Test fun boundedMemoryStageAndSpillPreserveExactJournalAndFailureRollback() {
        val a=File(folder.root,"file-stage.atj");val b=File(folder.root,"memory-stage.atj")
        val id=java.util.UUID.randomUUID()
        fun open(path:File,fast:Boolean,create:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,memoryStage=fast)
        val random=java.util.Random(744)
        val small=listOf(Edit(Key(0,0,0),tile(-1)))
        // Distinct incompressible opaque tiles force >1 MiB of encoded payload.
        val large=List(7) { i -> Edit(Key(0,i+1,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        val ids=List(5){java.util.UUID.randomUUID()}
        open(a,false,true).use { baseline ->open(b,true,true).use { fast ->
            for(r in listOf(baseline,fast)) {
                r.commit(small,ids[0]);r.commit(large,ids[1])
                val before=r.bytesOnDisk
                assertTrue(runCatching { r.commit(large+large.first(),ids[2]) }.isFailure)
                assertEquals(before,r.bytesOnDisk)
                assertEquals(SparseTileJournal.CommitReceipt(2,ids[1]),r.commitReceipt())
                assertTrue(r.undo(ids[3]));assertTrue(r.redo(ids[4]))
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
            assertFalse(folder.root.listFiles()!!.any { it.extension=="stage" })
        } }
        open(b,true,false).use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(4,ids[4]),r.commitReceipt())
            for(edit in small+large) {
                val out=IntArray(SparseTileJournal.PIXELS);val k=edit.key
                r.readRegion(k.layer,k.col*256,k.row*256,256,256,out)
                assertArrayEquals(edit.argb,out)
            }
        }
    }

    @Test fun reusableCodecRetainsNoPreviousPixelsAndRecoversFromRejectedInput() {
        val a=File(folder.root,"new-codec.atj");val b=File(folder.root,"reuse-codec.atj")
        val id=java.util.UUID.randomUUID()
        fun open(path:File,fast:Boolean,create:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,reuseEncoder=fast)
        val random=java.util.Random(449)
        val row1=List(4) { i -> Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        val row2=List(4) { i -> Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){n->if(n%73==i) 0x80402010.toInt() else 0x00123456}) }
        val ids=List(5){java.util.UUID.randomUUID()}
        open(a,false,true).use { baseline -> open(b,true,true).use { fast ->
            for(r in listOf(baseline,fast)) {
                r.commit(row1,ids[0])
                val before=r.bytesOnDisk
                assertTrue(runCatching { r.commit(listOf(Edit(Key(0,0,0),IntArray(SparseTileJournal.PIXELS) {
                    n->if(n==65_535) 0x10203040 else 0xffabcdef.toInt()
                })),ids[1]) }.isFailure)
                assertEquals(before,r.bytesOnDisk);assertEquals(SparseTileJournal.CommitReceipt(1,ids[0]),r.commitReceipt())
                r.commit(row2,ids[2]);assertTrue(r.undo(ids[3]));assertTrue(r.redo(ids[4]))
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
        } }
        open(b,true,false).use { r ->
            assertEquals(SparseTileJournal.CommitReceipt(4,ids[4]),r.commitReceipt())
            for(edit in row2) {
                val out=IntArray(SparseTileJournal.PIXELS);val k=edit.key
                r.readRegion(k.layer,k.col*256,k.row*256,256,256,out)
                assertArrayEquals(edit.argb!!.map { if(it ushr 24==0) 0 else it }.toIntArray(),out)
            }
        }
    }

    @Test fun reusedDecoderValidatesEveryRecordAndKeepsCacheDetached() {
        val a=File(folder.root,"decode-reuse.atj")
        val id=java.util.UUID.randomUUID()
        fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(a,40_000,40_000,cacheBytes=3*bytes,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,reuseDecoder=fast)
        val random=java.util.Random(872)
        val first=IntArray(SparseTileJournal.PIXELS) { random.nextInt() or 0xff000000.toInt() }
        val second=IntArray(first.size) { i->if(i%34==0) 0x80402010.toInt() else 0x00123456 }
        val canonical=second.map { if(it ushr 24==0) 0 else it }.toIntArray()
        var boundary=0L
        open(true).use { r ->
            r.commit(listOf(Edit(Key(1,0,0),first)))
            boundary=r.bytesOnDisk
            r.commit(listOf(Edit(Key(2,0,0),second),Edit(Key(3,1,0),tile(-1))))
        }
        val complete=a.readBytes()
        for(fast in listOf(false,true)) open(fast=fast).use { r ->
            val out=IntArray(first.size)
            r.readRegion(1,0,0,256,256,out);assertArrayEquals(first,out)
            r.readRegion(2,0,0,256,256,out);assertArrayEquals(canonical,out)
            r.readRegion(3,256,0,256,256,out);assertArrayEquals(tile(-1),out)
            r.readRegion(1,0,0,256,256,out);assertArrayEquals(first,out) // earlier cached pixels unaffected
        }
        val corrupt=complete.copyOf().apply { this[(boundary+44+24+9).toInt()]=(this[(boundary+44+24+9).toInt()].toInt() xor 1).toByte() }
        a.writeBytes(corrupt)
        assertTrue(runCatching { open().close() }.isFailure)
        assertArrayEquals(corrupt,a.readBytes())
        a.writeBytes(complete)
        open().use { r -> assertEquals(3,r.tileCount);assertEquals(2L,r.commitReceipt()!!.sequence) }
    }

    @Test fun packedPremultipliedValidationMatchesScalarForAllAlphaAndRandomChannels() {
        val random=java.util.Random(73621)
        val buffer=java.nio.ByteBuffer.allocate(4)
        for(alpha in 0..255) {
            val cases=intArrayOf(alpha, (alpha+1).coerceAtMost(255), 0,255)
            for(r in cases) for(g in cases) for(b in cases) {
                buffer.putInt(0,(alpha shl 24) or (r shl 16) or (g shl 8) or b)
                val valid=r<=alpha && g<=alpha && b<=alpha
                assertEquals(valid,runCatching { SparseTileJournal.validatePremultiplied(buffer.array(),false) }.isSuccess)
                assertEquals(valid,runCatching { SparseTileJournal.validatePremultiplied(buffer.array(),true) }.isSuccess)
            }
        }
        repeat(100_000) {
            buffer.putInt(0,random.nextInt())
            assertEquals(runCatching { SparseTileJournal.validatePremultiplied(buffer.array(),false) }.isSuccess,
                runCatching { SparseTileJournal.validatePremultiplied(buffer.array(),true) }.isSuccess)
        }
        val id=java.util.UUID.randomUUID();val op=java.util.UUID.randomUUID()
        val files=listOf(File(folder.root,"scalar.atj"),File(folder.root,"packed.atj"))
        val valid=IntArray(SparseTileJournal.PIXELS) { i->
            if(i%3==0) 0x00123456 else if(i%3==1) random.nextInt() or 0xff000000.toInt()
            else 0x80402010.toInt()
        }
        for((n,path) in files.withIndex()) SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
            boundIdentity=id,createBound=true,receiptEnabled=true,packedValidation=n==1).use { r ->
            r.commit(listOf(Edit(Key(0,0,0),valid)),op)
        }
        assertArrayEquals(files[0].readBytes(),files[1].readBytes())

    }
}
