package com.pashkite.artium.core.drawing.layer

import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

/** Actual 40K native raster brush edits, fsync included, no physical display time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RasterBoundsDiscoveryProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareDrawnAndBoundsOnlyDiscovery() {
        val a=File(folder.root,"prior.atj");val b=File(folder.root,"memory.atj")
        val id=UUID.randomUUID()
        fun open(path:File,fast:Boolean,create:Boolean)=SparseTileJournal.open(path,40_000,40_000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true)
        val oldTimes=ArrayList<Double>();val newTimes=ArrayList<Double>()
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        if(bean?.isThreadAllocatedMemorySupported==true) bean.isThreadAllocatedMemoryEnabled=true
        fun allocated()=bean?.getThreadAllocatedBytes(Thread.currentThread().id) ?: -1L
        var oldBytes=0L;var newBytes=0L
        open(a,false,true).use { old -> open(b,true,true).use { next ->
            val initial=UUID.randomUUID();old.addLayer("Paint",operationId=initial);next.addLayer("Paint",operationId=initial)
            val base=SparseTileBrushEngine(old,boundsOnlyDiscovery=false);val fast=SparseTileBrushEngine(next,boundsOnlyDiscovery=true)
            repeat(240) { i ->
                val x=(i%20*50+20).toFloat();val y=(i/20*60+30).toFloat()
                val pts=List(24) { j->Vec2(x+j*1.8f,y+kotlin.math.sin(j*.4f)*8f) }
                val stroke=StrokeRecord("r-$i","0",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) },
                    pts,StrokeStyle("brush_ink_gpen",listOf(BrushType.PENCIL,BrushType.TEXTURE,BrushType.INK_PEN,BrushType.AIRBRUSH)[i%4],
                    brushVersion=2,colorArgb=0xff223344L or (i*17L and 0xffffffL),sizePx=if(i%4<2) 22f else 8f),isVector=false,createdAtMs=i.toLong())
                val op=UUID.randomUUID();var ca=0;var cb=0
                fun legacy() { val before=allocated();val t=System.nanoTime();ca=base.paint(0,stroke,operationId=op);oldTimes+=(System.nanoTime()-t)/1e6;oldBytes+=allocated()-before }
                fun memory() { val before=allocated();val t=System.nanoTime();cb=fast.paint(0,stroke,operationId=op);newTimes+=(System.nanoTime()-t)/1e6;newBytes+=allocated()-before }
                if(i%2==0) { legacy();memory() } else { memory();legacy() }
                assertTrue(ca>0);assertEquals(ca,cb);assertEquals(old.commitReceipt(),next.commitReceipt())
                assertEquals(SparseTileJournal.CommitReceipt(i+2L,op),next.commitReceipt())
            }
            assertArrayEquals(a.readBytes(),b.readBytes())
        } }
        open(a,false,false).use { old -> open(b,true,false).use { next ->
            assertEquals(old.commitReceipt(),next.commitReceipt());assertEquals(241L,next.commitReceipt()!!.sequence)
            val pa=IntArray(1024*768);val pb=IntArray(pa.size)
            old.readRegion(0,0,0,1024,768,pa);next.readRegion(0,0,0,1024,768,pb)
            assertArrayEquals(pa,pb);assertTrue(pa.any { it!=0 })
        } }
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("Raster actual brush 240 pairs exact drawn discovery p50=${p(oldTimes,.5)} p95=${p(oldTimes,.95)} bounds-only discovery p50=${p(newTimes,.5)} p95=${p(newTimes,.95)} ms; allocated bytes drawn=$oldBytes bounds=$newBytes")
    }
}
