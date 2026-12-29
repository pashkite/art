package com.pashkite.artium.core.drawing.layer

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** Actual raster history reopen, validates every compressed tile; no display timing. */
class RasterPackedValidationProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareScalarAndPackedValidationOnRealJournal() {
        val path=File(folder.root,"history.atj");val id=UUID.randomUUID()
        fun open(create:Boolean=false,fast:Boolean=true)=SparseTileJournal.open(path,40_000,40_000,
            cacheBytes=2L*SparseTileJournal.BYTES,premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,packedValidation=fast)
        val records=System.getProperty("artium.raster.history.records","1800").toInt()
        val samples=System.getProperty("artium.raster.history.samples","6").toInt()
        require(records in 256..100_000 && samples in 2..12)
        val expected=IntArray(256)
        open(true).use { s ->
            repeat(records) { n ->
                val layer=n%256
                val pixels=IntArray(SparseTileJournal.PIXELS)
                val color=0xff000000.toInt() or (n*9917 and 0xffffff)
                for(y in 0..15) for(x in 0..23) pixels[y*256+x]=color
                expected[layer]=color
                s.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layer.toLong(),156,156),pixels)))
            }
        }
        val fileBytes=path.length()
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        if(bean?.isThreadAllocatedMemorySupported==true) bean.isThreadAllocatedMemoryEnabled=true
        fun allocated()=bean?.getThreadAllocatedBytes(Thread.currentThread().id) ?: -1L
        fun check(store:SparseTileJournal) {
            assertEquals(records.toLong(),store.commitReceipt()!!.sequence);assertEquals(expected.size,store.tileCount)
            val pixel=IntArray(1)
            for(i in expected.indices) {
                store.readRegion(i.toLong(),39_936,39_936,1,1,pixel)
                assertEquals(expected[i],pixel[0])
            }
        }
        for(fast in listOf(false,true)) open(fast=fast).use(::check)
        val oldTimes=ArrayList<Double>();val newTimes=ArrayList<Double>()
        var oldBytes=0L;var newBytes=0L
        repeat(samples) { n ->
            fun measure(fast:Boolean) {
                val before=allocated();val start=System.nanoTime()
                val s=open(fast=fast)
                val ms=(System.nanoTime()-start)/1e6;val bytes=allocated()-before
                try { check(s) } finally { s.close() }
                if(fast) { newTimes+=ms;newBytes+=bytes } else { oldTimes+=ms;oldBytes+=bytes }
            }
            if(n%2==0) { measure(false);measure(true) } else { measure(true);measure(false) }
        }
        assertEquals(fileBytes,path.length())
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("actual validation history $records tx 256 visible tiles ${samples} reopen pairs exact journal=$fileBytes bytes old p50=${p(oldTimes,.5)} p95=${p(oldTimes,.95)} new p50=${p(newTimes,.5)} p95=${p(newTimes,.95)} ms allocated old=$oldBytes new=$newBytes")
    }
}
