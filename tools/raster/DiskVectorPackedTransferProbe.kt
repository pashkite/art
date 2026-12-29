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
class DiskVectorPackedTransferProbe {
    @get:Rule val folder=TemporaryFolder()

    @Test fun compareNativeTransferPaths() {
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
            val baseline=DiskVectorViewport(s,cacheTiles=32,fastNativePixels=false,prefetchColdTiles=false)
            val fast=DiskVectorViewport(s,cacheTiles=32,fastNativePixels=true,prefetchColdTiles=false)
            fun stats(values:List<Double>,p:Double)=values.sorted()[(ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
            fun pix(b:android.graphics.Bitmap):IntArray=try {
                IntArray(512*512).also { NativeRasterPixels.read(b,it,512) }
            } finally { b.recycle() }
            val samples=System.getProperty("artium.vector.history.samples","40").toInt()
            require(samples in 20..120 && samples%2==0)
            for(hot in listOf(true,false)) {
                val left=if(hot) 19_712 else 5120
                val top=if(hot) 19_712 else 5120
                val pts=List(48) { k -> Vec2(left+40f+k*3f,top+50f+sin(k*.2f)*15f) }
                val tail=StrokeRecord("history-tail-$hot","lineart",pts.mapIndexed { k,p ->
                    RawStylusPoint(p.x,p.y,k*8L,.8f,0f,0f,StylusToolType.STYLUS)
                },pts,style.copy(colorArgb=0xffcc5522),isVector=true,createdAtMs=count.toLong())
                fun draw(view:DiskVectorViewport)=view.render("lineart",left,top,512,512,40_000,40_000)
                val t0=System.nanoTime()
                val original=pix(draw(baseline))
                val coldMs=(System.nanoTime()-t0)/1e6
                assertArrayEquals(original,pix(draw(fast)))
                s.append(listOf(tail))
                val added=pix(draw(baseline));assertArrayEquals(added,pix(draw(fast)))
                assertFalse(original.contentEquals(added))
                val old=ArrayList<Double>();val opt=ArrayList<Double>();val commit=ArrayList<Double>()
                var hits=0;var rendered=0
                repeat(samples) { i ->
                    val t=System.nanoTime()
                    assertTrue(if(i%2==0) s.undo() else s.redo())
                    commit+=(System.nanoTime()-t)/1e6
                    fun measure(view:DiskVectorViewport,values:MutableList<Double>):IntArray {
                        val start=System.nanoTime();val b=draw(view);values+=(System.nanoTime()-start)/1e6
                        return pix(b)
                    }
                    val expected:IntArray;val actual:IntArray
                    if(i%2==0) { expected=measure(baseline,old);actual=measure(fast,opt) }
                    else { actual=measure(fast,opt);expected=measure(baseline,old) }
                    assertArrayEquals(expected,actual);assertArrayEquals(if(i%2==0) original else added,actual)
                    assertTrue(fast.retainedTileCount<=32)
                    hits+=fast.lastHistoryTiles;rendered+=fast.lastRenderedTiles
                }
                val fullOld=DiskVectorViewport(s,cacheTiles=0,fastNativePixels=false,prefetchColdTiles=false)
                val fullFast=DiskVectorViewport(s,cacheTiles=0,fastNativePixels=true,prefetchColdTiles=false)
                val coldOld=ArrayList<Double>();val coldFast=ArrayList<Double>()
                repeat(20) { i ->
                    fun measure(view:DiskVectorViewport,values:MutableList<Double>):IntArray {
                        val start=System.nanoTime();val b=draw(view);values+=(System.nanoTime()-start)/1e6
                        return pix(b)
                    }
                    val expected:IntArray;val actual:IntArray
                    if(i%2==0) { expected=measure(fullOld,coldOld);actual=measure(fullFast,coldFast) }
                    else { actual=measure(fullFast,coldFast);expected=measure(fullOld,coldOld) }
                    assertArrayEquals(expected,actual)
                }
                println("actual uncached transfer hot=$hot samples=20 exact=20/20 baseline p50=${stats(coldOld,.5)} p95=${stats(coldOld,.95)} optimized p50=${stats(coldFast,.5)} p95=${stats(coldFast,.95)} ms")
                println("actual packed transfer hot=$hot count=$count samples=$samples exact=$samples/$samples baseline coldRead=$coldMs ms historyHits=$hits rendered=$rendered commit p50=${stats(commit,.5)} p95=${stats(commit,.95)} baseline p50=${stats(old,.5)} p95=${stats(old,.95)} optimized p50=${stats(opt,.5)} p95=${stats(opt,.95)} ms")
            }
        }
    }
}
