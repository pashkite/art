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
import kotlin.math.*
import kotlin.random.Random

/** Opt-in non-uniform workload, distinct multi-point records; not device/pen latency. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class DiskVectorColdUnionProbe {
    @get:Rule val folder=TemporaryFolder()

    @Test fun compareColdUnion() {
        val count=System.getProperty("artium.vector.dense.count","10000").toInt()
        require(count in 10_000..100_000)
        val rng=Random(90341)
        val file=File(folder.root,"dense.avdb")
        val style=StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f)
        val center=19_500f
        val dense=1000
        val long=100
        val pointCount=48
        fun record(i:Int):StrokeRecord {
            val inHotspot=i<dense
            val length=if(i<long) 2048f else if(inHotspot) 280f else 100f
            val x=if(inHotspot) center+rng.nextFloat()*1024 else rng.nextFloat()*37_000+1000
            val y=if(inHotspot) center+rng.nextFloat()*1024 else rng.nextFloat()*37_000+1000
            val angle=rng.nextFloat()*6.283185f
            val pts=List(pointCount) { k ->
                val t=k/(pointCount-1f)
                val sway=sin(t*9f+i)*18f
                Vec2((x+t*length*cos(angle)+sway*sin(angle)).coerceIn(0f,39_999f),
                    (y+t*length*sin(angle)-sway*cos(angle)).coerceIn(0f,39_999f))
            }
            val raw=pts.mapIndexed { k,p -> RawStylusPoint(p.x,p.y,k*8L,.25f+.65f*k/(pointCount-1f),.2f,0f,StylusToolType.STYLUS) }
            return StrokeRecord("dense-$i","lineart",raw,pts,style,isVector=true,
                vectorWidths=raw.map { 1f+4f*it.pressure },createdAtMs=i.toLong())
        }
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { s ->
            val start=System.nanoTime()
            // Actual records have 48 distinct points, so byte-budget batches are smaller.
            for(begin in 0 until count step 128) {
                s.append((begin until minOf(count,begin+128)).map(::record))
            }
            println("dense actual records=$count points=${count.toLong()*pointCount} hotspot=$dense 2048px-long=$long insertMs=${(System.nanoTime()-start)/1e6} dbBytes=${file.length()}")
            val old=DiskVectorViewport(s,cacheTiles=0,prefetchColdTiles=false)
            val fast=DiskVectorViewport(s,cacheTiles=0,prefetchColdTiles=true)
            fun stats(values:List<Double>,p:Double)=values.sorted()[(ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
            fun pix(b:android.graphics.Bitmap):IntArray=try {
                IntArray(512*512).also { NativeRasterPixels.read(b,it,512) }
            } finally { b.recycle() }
            for(hot in listOf(true,false)) {
                val base=ArrayList<Double>();val opt=ArrayList<Double>()
                var countOld=0;var countFast=0;var union=0;var fallback=0
                repeat(20) { i ->
                    // Aligned contiguous 2x2 canonical tiles.
                    val left=if(hot) 19_456+(i%3)*256 else 512+(i%4)*8192
                    val top=if(hot) 19_456+(i/3%3)*256 else 512+(i/4)*7680
                    fun measure(view:DiskVectorViewport,values:MutableList<Double>):IntArray {
                        val start=System.nanoTime();val b=view.render("lineart",left,top,512,512,40_000,40_000)
                        values+=(System.nanoTime()-start)/1e6
                        return pix(b)
                    }
                    val expected:IntArray;val actual:IntArray
                    if(i%2==0) { expected=measure(old,base);actual=measure(fast,opt) }
                    else { actual=measure(fast,opt);expected=measure(old,base) }
                    assertArrayEquals(expected,actual)
                    countOld+=old.lastDecodedRecords;countFast+=fast.lastDecodedRecords
                    union+=fast.lastPrefetchedRecords
                    if(fast.lastPrefetchFallback) fallback++
                }
                println("actual cold union hot=$hot count=$count samples=20 exact=20/20 decoded baseline=$countOld optimized=$countFast prefetched=$union fallback=$fallback baseline p50=${stats(base,.5)} p95=${stats(base,.95)} optimized p50=${stats(opt,.5)} p95=${stats(opt,.95)} ms")
            }
        }
    }
}
