package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DiskVectorParallelColdProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun actualColdVectorTiles() {
        val rng=Random(891)
        val n=System.getProperty("artium.parallel.count","10000").toInt();val pointCount=24
        val samples=System.getProperty("artium.parallel.samples","12").toInt()
        require(n in 10_000..100_000 && samples in 4..12)
        val types=listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.MARKER,BrushType.PENCIL)
        fun record(i:Int):StrokeRecord {
            val hot=i<n/10
            val x=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val y=if(hot) 19_400f+rng.nextFloat()*1024 else 1000+rng.nextFloat()*37000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(pointCount) { j ->Vec2(x+j*4*kotlin.math.cos(angle),y+j*4*kotlin.math.sin(angle)) }
            return StrokeRecord("v-$i","v",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.8f,.3f,.4f,StylusToolType.STYLUS) },
                pts,StrokeStyle(types[i%4].name,types[i%4],brushVersion=if(i%4==3) 1 else 2,
                    colorArgb=0xff223344,sizePx=6f),isVector=true,createdAtMs=i.toLong())
        }
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled=true
        fun alloc()=bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val ta=ArrayList<Double>();val tb=ArrayList<Double>();var aa=0L;var ab=0L
        DiskVectorStrokeStore.create(File(folder.root,"rng.avdb"),lineartOnly=true).use { s->
            for(i in 0 until n step 128) s.append((i until minOf(n,i+128)).map(::record))
            val old=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=false)
            val fast=DiskVectorViewport(s,cacheTiles=0,parallelColdTiles=true)
            repeat(samples) { i->
                val x=19_200+(i%3)*256;val y=19_200+(i/3)*256
                lateinit var a:IntArray;lateinit var b:IntArray
                fun timed(v:DiskVectorViewport,out:MutableList<Double>):Pair<IntArray,Long>{
                    val before=alloc();val t=System.nanoTime();val image=v.render("v",x,y,512,512,40_000,40_000)
                    out+=(System.nanoTime()-t)/1e6;val bytes=alloc()-before
                    return try { IntArray(512*512).also { NativeRasterPixels.read(image,it,512) } to bytes }
                    finally { image.recycle() }
                }
                fun baseline(){val r=timed(old,ta);a=r.first;aa+=r.second}
                fun optimize(){val r=timed(fast,tb);b=r.first;ab+=r.second}
                if(i%2==0){baseline();optimize()}else{optimize();baseline()}
                assertArrayEquals(a,b);assertTrue(fast.lastParallelTiles>0)
            }
        }
        fun stat(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("Actual cold $n records, 24 points, ${n/10} hotspot, exact $samples frames p50 ${stat(ta,.5)} -> ${stat(tb,.5)} p95 ${stat(ta,.95)} -> ${stat(tb,.95)} owner-thread only allocated $aa -> $ab")
    }
}
