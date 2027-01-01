package com.pashkite.artium.core.drawing.layer

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** Actual durable raster history (not distinct strokes or display latency).
 * Strong source digest + index restoration + exact tail replay. */
class RasterRecoveryIndexProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareFullValidationAndVerifiedIndex() {
        val path=File(folder.root,"history.atj");val id=UUID.randomUUID()
        val sidecar=File(folder.root,path.name+".recovery-v1")
        val records=System.getProperty("artium.raster.history.records","10000").toInt()
        val samples=System.getProperty("artium.raster.history.samples","3").toInt()
        require(records in 256..100_000 && samples in 2..12)
        val expected=IntArray(256)
        fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(path,40_000,40_000,
            cacheBytes=2L*SparseTileJournal.BYTES,premultiplied=true,boundIdentity=id,createBound=create,
            receiptEnabled=true,recoveryIndex=fast,recoveryIndexMinBytes=0)
        fun append(s:SparseTileJournal,range:IntRange) {
            for(n in range) {
                val layer=n%256
                val pixels=IntArray(SparseTileJournal.PIXELS)
                val color=0xff000000.toInt() or (n*9917 and 0xffffff)
                for(y in 0..15) for(x in 0..23) pixels[y*256+x]=color
                expected[layer]=color
                s.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layer.toLong(),156,156),pixels)))
            }
        }
        val writer=open(create=true)
        append(writer,0 until records)
        val closeStart=System.nanoTime()
        writer.close()
        val closeMs=(System.nanoTime()-closeStart)/1e6
        val prefix=path.length()
        assertTrue(sidecar.length()>0)
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        if(bean?.isThreadAllocatedMemorySupported==true) bean.isThreadAllocatedMemoryEnabled=true
        fun allocated()=bean?.getThreadAllocatedBytes(Thread.currentThread().id) ?: -1L
        fun check(store:SparseTileJournal,sequence:Long) {
            assertEquals(sequence,store.commitReceipt()!!.sequence);assertEquals(expected.size,store.tileCount)
            val pixel=IntArray(1)
            for(i in expected.indices) {
                store.readRegion(i.toLong(),39_936,39_936,1,1,pixel)
                assertEquals(expected[i],pixel[0])
            }
        }
        for(fast in listOf(false,true)) open(fast=fast).use { s ->
            assertEquals(if(fast) prefix else 0L,s.recoveredPrefixBytes)
            check(s,records.toLong())
        }
        val oldTimes=ArrayList<Double>();val newTimes=ArrayList<Double>()
        var oldBytes=0L;var newBytes=0L
        repeat(samples) { n ->
            fun measure(fast:Boolean) {
                val before=allocated();val start=System.nanoTime()
                val s=open(fast=fast)
                val ms=(System.nanoTime()-start)/1e6;val bytes=allocated()-before
                try {
                    assertEquals(if(fast) prefix else 0L,s.recoveredPrefixBytes)
                    check(s,records.toLong())
                } finally { s.close() }
                if(fast) { newTimes+=ms;newBytes+=bytes } else { oldTimes+=ms;oldBytes+=bytes }
            }
            if(n%2==0) { measure(false);measure(true) } else { measure(true);measure(false) }
        }
        assertEquals(prefix,path.length())
        // An older writer leaves the sidecar untouched; open must replay the
        // actual 256 tail edits in order and then refresh the derived index.
        open(fast=false).use { append(it,records until records+256) }
        val updated=path.length()
        val fullStart=System.nanoTime()
        val full=open(fast=false);val fullTail=(System.nanoTime()-fullStart)/1e6
        full.use { check(it,records+256L);assertEquals(0L,it.recoveredPrefixBytes) }
        val cachedStart=System.nanoTime()
        val cached=open();val cachedTail=(System.nanoTime()-cachedStart)/1e6
        cached.use { check(it,records+256L);assertEquals(prefix,it.recoveredPrefixBytes) }
        val refreshStart=System.nanoTime()
        val refreshed=open();val refresh=(System.nanoTime()-refreshStart)/1e6
        refreshed.use { check(it,records+256L);assertEquals(updated,it.recoveredPrefixBytes) }
        assertEquals(updated,path.length())
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("actual index history $records tx 256 visible tiles $samples reopen pairs exact prefix=$prefix sidecar=${sidecar.length()} closeSnapshotMs=$closeMs old p50=${p(oldTimes,.5)} max=${oldTimes.maxOrNull()} new p50=${p(newTimes,.5)} max=${newTimes.maxOrNull()} ms allocated old=$oldBytes new=$newBytes; actual appended 256 tx full reopen=$fullTail cached tail=$cachedTail refreshed=$refresh ms")
    }
}
