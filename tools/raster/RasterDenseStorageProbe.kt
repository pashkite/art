package com.pashkite.artium.core.drawing.layer

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

/** Actual synchronous dense and sparse tile transactions, including fsync and stage spill. */
class RasterDenseStorageProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareBestSpeedAndOptInDenseStorage() {
        val a=File(folder.root,"copied.atj");val b=File(folder.root,"borrowed.atj")
        val rng=Random(841)
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled=true
        fun allocated()=bean.getThreadAllocatedBytes(Thread.currentThread().id)
        fun open(path:File,borrow:Boolean)=SparseTileJournal.open(path,40_000,40_000,premultiplied=true,fastDenseStorage=borrow)
        val oldMs=ArrayList<Double>();val newMs=ArrayList<Double>()
        var oldAlloc=0L;var newAlloc=0L
        val samples=60
        open(a,false).use { old->open(b,true).use { fast->
            repeat(samples) { i ->
                val edits=List(if(i%3==0) 7 else 1) { j ->
                    val data=IntArray(SparseTileJournal.PIXELS) { n->
                        if(i%3==0) rng.nextInt() or 0xff000000.toInt()
                        else if(n%43==i%43) 0x80402010.toInt() else 0
                    }
                    SparseTileJournal.Edit(SparseTileJournal.Key(0,j,0),data)
                }
                fun copy() { val m=allocated();val t=System.nanoTime();old.commit(edits);oldMs+=(System.nanoTime()-t)/1e6;oldAlloc+=allocated()-m }
                fun borrow() { val m=allocated();val t=System.nanoTime();fast.commit(edits);newMs+=(System.nanoTime()-t)/1e6;newAlloc+=allocated()-m }
                if(i%2==0) { copy();borrow() } else { borrow();copy() }
            }
            assertTrue(b.length()>a.length())
            println("dense storage files: baseline=${a.length()} optimized=${b.length()}")
        } }
        open(a,false).use { old->open(b,true).use { fast->
            val p=IntArray(7*256*256);val q=IntArray(p.size)
            old.readRegion(0,0,0,7*256,256,p);fast.readRegion(0,0,0,7*256,256,q);assertArrayEquals(p,q)
        } }
        fun percentile(v:List<Double>,p:Double)=v.sorted()[(kotlin.math.ceil(v.size*p).toInt()-1).coerceAtLeast(0)]
        println("Raster opt-in dense storage actual $samples transactions exact reopened pixels baseline bytes=${a.length()} optimized bytes=${b.length()} p50 ${percentile(oldMs,.5)} -> ${percentile(newMs,.5)} p95 ${percentile(oldMs,.95)} -> ${percentile(newMs,.95)} allocated $oldAlloc -> $newAlloc")
    }
}
