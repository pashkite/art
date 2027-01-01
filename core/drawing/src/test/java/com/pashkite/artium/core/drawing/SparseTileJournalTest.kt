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

    private fun indexPath(path:File)=File(path.parentFile,path.name+".recovery-v1")

    @Test fun verifiedRecoveryIndexRestoresLayersHistoryReceiptAndExactAppendedTail() {
        val source=File(folder.root,"indexed.atj")
        val plain=File(folder.root,"plain-copy.atj")
        val id=java.util.UUID.randomUUID()
        fun open(path:File=source,create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(path,40_000,40_000,
            cacheBytes=2*bytes,premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,
            recoveryIndex=fast,recoveryIndexMinBytes=0)
        open(create=true).use { r ->
            val a=r.addLayer("paint");val b=r.addLayer("other");val c=r.addLayer("deleted")
            repeat(75) { i->r.commit(listOf(Edit(Key(a,0,0),tile(0xff001100.toInt()+i)))) }
            r.commit(listOf(Edit(Key(b,156,156),tile(0xffabcdef.toInt())),Edit(Key(c,1,1),tile(-1))))
            r.moveLayer(b,0)
            r.updateLayer(r.layers().first().copy(name="renamed",opacity=.5f,visible=false))
            r.removeLayer(c)
            assertTrue(r.undo());assertTrue(r.undo())
        }
        val cachedLength=source.length();assertTrue(indexPath(source).isFile)
        source.copyTo(plain)
        fun compare(a:SparseTileJournal,b:SparseTileJournal) {
            assertEquals(a.commitReceipt(),b.commitReceipt());assertEquals(a.layers(),b.layers())
            assertEquals(a.tileCount,b.tileCount);assertEquals(a.canUndo,b.canUndo);assertEquals(a.canRedo,b.canRedo)
            assertEquals(a.occupiedLayersInRegion(0,0,512,512),b.occupiedLayersInRegion(0,0,512,512))
            for(layer in a.layers()) for((x,y) in listOf(0 to 0,256 to 256,39_936 to 39_936)) {
                val pa=IntArray(4);val pb=IntArray(4)
                a.readRegion(layer.id,x,y,2,2,pa);b.readRegion(layer.id,x,y,2,2,pb);assertArrayEquals(pa,pb)
            }
        }
        // Append using a legacy writer that does not update the sidecar.
        open(fast=false).use { a ->open(plain,fast=false).use { b ->
            val op=java.util.UUID.randomUUID()
            assertEquals(a.redo(op),b.redo(op))
            compare(a,b)
        } }
        open().use { a ->open(plain,fast=false).use { b ->
            assertEquals(cachedLength,a.recoveredPrefixBytes)
            compare(a,b)
            repeat(5) {
                val op=java.util.UUID.randomUUID();assertEquals(a.undo(op),b.undo(op));compare(a,b)
            }
            repeat(3) {
                val op=java.util.UUID.randomUUID();assertEquals(a.redo(op),b.redo(op));compare(a,b)
            }
            val op=java.util.UUID.randomUUID()
            a.commit(listOf(Edit(Key(0,1,1),tile(0x80402010.toInt()))),op)
            b.commit(listOf(Edit(Key(0,1,1),tile(0x80402010.toInt()))),op)
            compare(a,b)
        } }
        assertArrayEquals(plain.readBytes(),source.readBytes())
        open().use { a ->open(plain,fast=false).use { b ->
            assertEquals(source.length(),a.recoveredPrefixBytes);compare(a,b)
            var undone=0
            while(a.canUndo) {
                val op=java.util.UUID.randomUUID();assertTrue(a.undo(op));assertTrue(b.undo(op));compare(a,b);undone++
            }
            assertTrue(undone in 1..64)
            while(a.canRedo) {
                val op=java.util.UUID.randomUUID();assertTrue(a.redo(op));assertTrue(b.redo(op));compare(a,b)
            }
        } }
        assertArrayEquals(plain.readBytes(),source.readBytes())
    }

    @Test fun recoveryIndexRejectsCorruptCachePrefixAndCompleteTailButRecoversTornTail() {
        val source=File(folder.root,"corrupt-index.atj");val id=java.util.UUID.randomUUID()
        fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(source,40_000,40_000,
            cacheBytes=2*bytes,premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,
            recoveryIndex=fast,recoveryIndexMinBytes=0)
        open(true).use { r -> r.commit(listOf(Edit(Key(1,0,0),tile(-1)))) }
        val sidecar=indexPath(source);val prefix=source.readBytes();val cache=sidecar.readBytes()
        // Damage only the cache body/checksum. Full journal validation and
        // recognizable-cache replacement restore a usable sidecar.
        sidecar.writeBytes(cache.copyOf().apply { this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte() })
        open().use { r -> assertEquals(0L,r.recoveredPrefixBytes);assertEquals(1L,r.commitReceipt()!!.sequence) }
        open().use { r -> assertEquals(source.length(),r.recoveredPrefixBytes) }
        val stableCache=sidecar.readBytes()
        val brokenPrefix=prefix.copyOf().apply { this[110]=(this[110].toInt() xor 1).toByte() }
        source.writeBytes(brokenPrefix)
        assertTrue(runCatching { open().close() }.isFailure)
        assertArrayEquals(brokenPrefix,source.readBytes());assertArrayEquals(stableCache,sidecar.readBytes())
        source.writeBytes(prefix)
        open(fast=false).use { r ->r.commit(listOf(Edit(Key(2,0,0),tile(0xff123456.toInt())))) }
        val complete=source.readBytes()
        val brokenTail=complete.copyOf().apply { this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte() }
        source.writeBytes(brokenTail)
        assertTrue(runCatching { open().close() }.isFailure)
        assertArrayEquals(brokenTail,source.readBytes());assertArrayEquals(stableCache,sidecar.readBytes())
        source.writeBytes(complete.copyOf(complete.size-3))
        open().use { r ->
            assertEquals(prefix.size.toLong(),r.recoveredPrefixBytes)
            assertEquals(1L,r.commitReceipt()!!.sequence)
            val out=IntArray(1);r.readRegion(1,0,0,1,1,out);assertEquals(-1,out[0])
        }
        assertArrayEquals(prefix,source.readBytes())
        assertArrayEquals(stableCache,sidecar.readBytes())
    }

    @Test fun recoveryIndexDoesNotBindMutatedSourceOrReplaceForeignCollisionOrBypassCap() {
        val id=java.util.UUID.randomUUID();val changed=File(folder.root,"mutated-open.atj")
        fun open(path:File,create:Boolean=false,cap:Int=2048)=SparseTileJournal.open(path,40_000,40_000,
            cacheBytes=2*bytes,maxTiles=cap,premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,
            recoveryIndex=true,recoveryIndexMinBytes=0)
        open(changed,true).use { r ->
            r.commit(listOf(Edit(Key(1,0,0),tile(-1))))
            r.commit(listOf(Edit(Key(1,0,0),tile(0xff123456.toInt()))))
            // Incidental changed source byte after a successful append: the
            // index digest is from intended serialized writes, not rescanned
            // unverified data on close.
            RandomAccessFile(changed,"rw").use { file ->
                file.seek(110);val b=file.read();file.seek(110);file.write(b xor 1)
            }
        }
        val damaged=changed.readBytes();assertTrue(indexPath(changed).isFile)
        assertTrue(runCatching { open(changed).close() }.isFailure);assertArrayEquals(damaged,changed.readBytes())
        val collision=File(folder.root,"collision.atj")
        val unrelated=byteArrayOf(8,7,6,5,4)
        indexPath(collision).writeBytes(unrelated)
        open(collision,true).use { it.commit(listOf(Edit(Key(0,0,0),tile(-1)))) }
        open(collision).use { assertEquals(0L,it.recoveredPrefixBytes) }
        assertArrayEquals(unrelated,indexPath(collision).readBytes())
        val budget=File(folder.root,"historic-cap.atj")
        open(budget,true,cap=8).use {
            it.commit(listOf(Edit(Key(0,0,0),tile(-1)),Edit(Key(1,0,0),tile(-1))))
            it.commit(listOf(Edit(Key(1,0,0),null)))
        }
        val bytes=budget.readBytes()
        assertTrue(runCatching { open(budget,cap=1).close() }.isFailure)
        assertArrayEquals(bytes,budget.readBytes())
    }

    @Test fun recoveryIndexPublicationSkipsAbandonedSessionAndSymlink() {
        val id=java.util.UUID.randomUUID()
        val path=File(folder.root,"abandon.atj")
        fun open(create:Boolean=false)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,
            boundIdentity=id,createBound=create,receiptEnabled=true,recoveryIndex=true,recoveryIndexMinBytes=0)
        open(true).use { r ->
            r.commit(listOf(Edit(Key(0,0,0),tile(-1))))
            r.abandonRecoveryIndexWrite()
        }
        assertFalse(indexPath(path).exists())
        val unrelated=File(folder.root,"protected-peer").apply { writeBytes(byteArrayOf(9,8,7)) }
        java.nio.file.Files.createSymbolicLink(indexPath(path).toPath(),unrelated.toPath())
        open().use { assertEquals(0L,it.recoveredPrefixBytes) }
        assertTrue(java.nio.file.Files.isSymbolicLink(indexPath(path).toPath()))
        assertArrayEquals(byteArrayOf(9,8,7),unrelated.readBytes())
    }

    @Test fun recoveryIndexDigestIncludesSpilledLargePayloadAndPreservesExactJournalBytes() {
        val a=File(folder.root,"large-digest.atj");val b=File(folder.root,"large-plain.atj")
        val id=java.util.UUID.randomUUID();val op=java.util.UUID.randomUUID()
        fun open(path:File,create:Boolean=false,fast:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,recoveryIndex=fast,recoveryIndexMinBytes=0)
        val random=java.util.Random(183)
        val edits=List(8) { n->Edit(Key(n.toLong(),0,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        open(a,true,true).use { it.commit(edits,op) }
        open(b,true,false).use { it.commit(edits,op) }
        assertTrue(a.length()>1024*1024)
        assertArrayEquals(a.readBytes(),b.readBytes())
        open(a,fast=true).use { r ->
            assertEquals(a.length(),r.recoveredPrefixBytes)
            val pixels=IntArray(SparseTileJournal.PIXELS)
            for(edit in edits) { r.readRegion(edit.key.layer,0,0,256,256,pixels);assertArrayEquals(edit.argb,pixels) }
        }
    }

    @Test fun exclusiveRecoveryCacheCreateRejectsPartialAndOnlyReplacesRecognizedBinding() {
        val path=File(folder.root,"exclusive.recovery-v1")
        val index=com.pashkite.artium.core.drawing.layer.RasterRecoveryIndex
        val binding=com.pashkite.artium.core.drawing.layer.RasterRecoveryIndex.Binding(java.util.UUID.randomUUID(),40000,40000)
        val header=com.pashkite.artium.core.drawing.layer.RasterRecoveryIndex.Header(32,ByteArray(32))
        assertTrue(runCatching { index.save(path,binding,header) {
            it.write(ByteArray(32768));it.flush();error("interrupted cache publication")
        } }.isFailure)
        assertTrue(path.isFile)
        assertTrue(runCatching { index.load(path,binding) { input,_-> input.readInt() } }.isFailure)
        index.save(path,binding,header) { it.writeInt(1234) }
        assertEquals(1234,index.load(path,binding) { input,_->input.readInt() }.state)
        val stable=path.readBytes()
        val foreign=binding.copy(id=java.util.UUID.randomUUID())
        assertTrue(runCatching { index.save(path,foreign,header) { it.writeInt(5678) } }.isFailure)
        assertArrayEquals(stable,path.readBytes())
    }

    @Test fun borrowedCompressedPrefixIsExactAcrossSpilledStagesAndLateRejection() {
        val random=java.util.Random(1432)
        val dense=List(7) { i->Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        val sparse=List(7) { i-> Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){n->if(n%113==i) 0x80402010.toInt() else 0}) }
        for (reuse in listOf(false,true)) {
            val a=File(folder.root,"prefix-$reuse-a.atj");val b=File(folder.root,"prefix-$reuse-b.atj")
            fun open(path:File,borrow:Boolean)=SparseTileJournal.open(path,40_000,40_000,
                premultiplied=true,reuseEncoder=reuse,borrowEncodedPrefix=borrow)
            open(a,false).use { baseline -> open(b,true).use { fast ->
                for(r in listOf(baseline,fast)) {
                    r.commit(dense)
                    val before=r.bytesOnDisk
                    val invalid=Edit(Key(0,7,0),IntArray(SparseTileJournal.PIXELS){0x10203040})
                    assertThrows(IllegalArgumentException::class.java) { r.commit(dense+invalid) }
                    assertEquals(before,r.bytesOnDisk)
                    r.commit(sparse)
                    assertTrue(r.undo());assertTrue(r.redo())
                }
                assertArrayEquals(a.readBytes(),b.readBytes())
            } }
            open(b,true).use { recovered->
                for(e in sparse) {
                    val out=IntArray(SparseTileJournal.PIXELS)
                    recovered.readRegion(0,e.key.col*256,0,256,256,out)
                    assertArrayEquals(e.argb,out)
                }
            }
        }
    }

    @Test fun optionalDenseStorageKeepsPixelsAndFallsBackForTightQuota() {
        val rng=java.util.Random(821)
        val dense=List(7) { i->Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){rng.nextInt() or 0xff000000.toInt()}) }
        val sparse=List(7) { i->Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){n->if(n%113==i) 0x80402010.toInt() else 0}) }
        val a=File(folder.root,"dense-best-speed.atj");val b=File(folder.root,"dense-stored.atj")
        val c=File(folder.root,"dense-quota.atj")
        fun open(path:File,fast:Boolean,quota:Long=64L*1024*1024)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,diskBudget=quota,fastDenseStorage=fast)
        open(a,false).use { it.commit(dense) }
        val denseBaselineSize=a.length()
        // Just enough for actual conservative baseline, below worst case.
        open(c,true,denseBaselineSize).use { it.commit(dense) }
        assertArrayEquals(a.readBytes(),c.readBytes())
        open(b,true).use { r->
            r.commit(dense)
            assertTrue(b.length()>denseBaselineSize)
            for(e in dense) {
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,e.key.col*256,0,256,256,out);assertArrayEquals(e.argb,out)
            }
            val before=r.bytesOnDisk
            val invalid=Edit(Key(0,7,0),IntArray(SparseTileJournal.PIXELS){0x10203040})
            assertThrows(IllegalArgumentException::class.java) { r.commit(dense+invalid) }
            assertEquals(before,r.bytesOnDisk)
            r.commit(sparse);assertTrue(r.undo())
        }
        open(b,false).use { r->
            for(e in dense) {
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,e.key.col*256,0,256,256,out);assertArrayEquals(e.argb,out)
            }
            assertTrue(r.redo())
            for(e in sparse) {
                val out=IntArray(SparseTileJournal.PIXELS)
                r.readRegion(0,e.key.col*256,0,256,256,out);assertArrayEquals(e.argb,out)
            }
        }
    }

    @Test fun reusedStageBufferKeepsExactBytesAfterSpillRejectionAndShrink() {
        val random=java.util.Random(325)
        val dense=List(7) { i->Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        val sparse=listOf(Edit(Key(0,0,0),tile(-1)))
        val a=File(folder.root,"stage-fresh.atj");val b=File(folder.root,"stage-reused.atj")
        fun open(path:File,reuse:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,reuseStageMemory=reuse)
        open(a,false).use { old->open(b,true).use { fast->
            for(r in listOf(old,fast)) {
                r.commit(dense.take(2));r.commit(dense)
                val before=r.bytesOnDisk
                assertThrows(IllegalArgumentException::class.java) { r.commit(dense+dense.first()) }
                assertEquals(before,r.bytesOnDisk)
                r.commit(sparse);r.commit(listOf(Edit(Key(0,1,0),null)))
                assertTrue(r.undo());assertTrue(r.redo())
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
            assertFalse(folder.root.listFiles()!!.any { it.extension=="stage" })
        } }
        open(b,true).use { r->
            val out=IntArray(SparseTileJournal.PIXELS)
            r.readRegion(0,0,0,256,256,out);assertArrayEquals(sparse.first().argb,out)
            r.readRegion(0,256,0,256,256,out);assertTrue(out.all { it==0 })
            r.readRegion(0,512,0,256,256,out);assertArrayEquals(dense[2].argb,out)
        }
    }

    @Test fun optInDenseMemoryStageMatchesSpillAndRejectsInvalidInput() {
        val random=java.util.Random(325)
        val dense=List(7) { i->Edit(Key(0,i,0),IntArray(SparseTileJournal.PIXELS){random.nextInt() or 0xff000000.toInt()}) }
        val a=File(folder.root,"dense-spill.atj");val b=File(folder.root,"dense-memory.atj")
        fun open(path:File,fast:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,fastDenseStorage=true,denseMemoryStage=fast)
        open(a,false).use { old->open(b,true).use { fast->
            for(r in listOf(old,fast)) {
                r.commit(dense)
                val before=r.bytesOnDisk
                assertThrows(IllegalArgumentException::class.java) { r.commit(dense+dense.first()) }
                assertEquals(before,r.bytesOnDisk)
                r.commit(listOf(Edit(Key(0,0,0),tile(-1))))
                assertTrue(r.undo());assertTrue(r.redo())
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
        } }
        open(b,true).use { r->
            val out=IntArray(SparseTileJournal.PIXELS)
            r.readRegion(0,0,0,256,256,out);assertArrayEquals(tile(-1),out)
            r.readRegion(0,256,0,256,256,out);assertArrayEquals(dense[1].argb,out)
        }
    }

    @Test fun exclusiveCheckpointPublishesExactDataAndRejectsIncompleteReservations() {
        val f=File(folder.root,"checkpoint-source.atj");val hard=File(folder.root,"checkpoint-hard.atj")
        val exclusive=File(folder.root,"checkpoint-exclusive.atj");val foreign=File(folder.root,"foreign.atj")
        val empty=File(folder.root,"empty.atj");val incomplete=File(folder.root,"incomplete.atj")
        val original=IntArray(SparseTileJournal.PIXELS){0xff223344.toInt()}
        open(f).use { r->
            r.commit(listOf(Edit(Key(0,0,0),original)));r.commit(listOf(Edit(Key(0,1,0),tile(-1))))
            val live=f.readBytes()
            r.checkpoint(hard);r.checkpoint(exclusive,preferHardLink=false)
            assertArrayEquals(hard.readBytes(),exclusive.readBytes())
            foreign.writeBytes(byteArrayOf(4,3,2,1));val saved=foreign.readBytes()
            assertThrows(IllegalArgumentException::class.java){r.checkpoint(foreign,preferHardLink=false)}
            assertArrayEquals(saved,foreign.readBytes())
            assertArrayEquals(live,f.readBytes())
        }
        empty.createNewFile()
        assertThrows(IllegalArgumentException::class.java){open(empty).close()}
        assertEquals(0L,empty.length())
        incomplete.writeBytes(exclusive.readBytes().apply { for(i in 0..3) this[i]=0 })
        val bad=incomplete.readBytes()
        assertThrows(IllegalArgumentException::class.java){open(incomplete).close()}
        assertArrayEquals(bad,incomplete.readBytes())
        open(exclusive).use { r->
            val out=IntArray(SparseTileJournal.PIXELS)
            r.readRegion(0,0,0,256,256,out);assertArrayEquals(original,out)
            r.readRegion(0,256,0,256,256,out);assertArrayEquals(tile(-1),out)
        }
    }
}
