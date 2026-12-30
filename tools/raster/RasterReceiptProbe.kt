package com.pashkite.artium.core.drawing.layer

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** Paired actual fsync commits; no physical input or display measurement. */
class RasterReceiptProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareLegacyRasterToReceipts() {
        val a=File(folder.root,"a.atj");val b=File(folder.root,"b.atj")
        val aid=UUID.randomUUID();val bid=UUID.randomUUID()
        fun open(file:File,id:UUID,receipt:Boolean,create:Boolean)=SparseTileJournal.open(file,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=receipt)
        val oldTimes=ArrayList<Double>();val newTimes=ArrayList<Double>()
        open(a,aid,false,true).use { old -> open(b,bid,true,true).use { next ->
            old.addLayer("Paint");next.addLayer("Paint")
            repeat(240) { i ->
                val edits=List(if(i%12==0) 4 else 1) { j ->
                    val pixels=IntArray(SparseTileJournal.PIXELS)
                    val x=i%24*8;val y=i%17*8
                    for(dy in 0..15) for(dx in 0..23) pixels[(y+dy)*256+x+dx]=0xff000000.toInt() or (i*9257 and 0x00ffffff)
                    SparseTileJournal.Edit(SparseTileJournal.Key(0,i%8+j,i%5),pixels)
                }
                val op=UUID.randomUUID()
                fun legacy() { val t=System.nanoTime();old.commit(edits);oldTimes+=(System.nanoTime()-t)/1e6 }
                fun receipt() { val t=System.nanoTime();next.commit(edits,op);newTimes+=(System.nanoTime()-t)/1e6 }
                if(i%2==0) { legacy();receipt() } else { receipt();legacy() }
                assertEquals(SparseTileJournal.CommitReceipt(i+2L,op),next.commitReceipt())
                for(edit in edits) {
                    val pa=IntArray(SparseTileJournal.PIXELS);val pb=IntArray(pa.size)
                    val k=edit.key;old.readRegion(k.layer,k.col*256,k.row*256,256,256,pa)
                    next.readRegion(k.layer,k.col*256,k.row*256,256,256,pb)
                    assertArrayEquals(pa,pb);assertArrayEquals(edit.argb,pb)
                }
            }
        } }
        open(a,aid,false,false).use { old -> open(b,bid,true,false).use { next ->
            assertEquals(241L,next.commitReceipt()!!.sequence);assertNull(old.commitReceipt())
            assertEquals(old.tileCount,next.tileCount)
            for(row in 0..4) for(col in 0..10) {
                val pa=IntArray(SparseTileJournal.PIXELS);val pb=IntArray(pa.size)
                old.readRegion(0,col*256,row*256,256,256,pa);next.readRegion(0,col*256,row*256,256,256,pb)
                assertArrayEquals(pa,pb)
            }
        } }
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("ATP2/ATP3 actual 240 pairs exact old p50=${p(oldTimes,.5)} p95=${p(oldTimes,.95)} new p50=${p(newTimes,.5)} p95=${p(newTimes,.95)} ms")
    }
}
