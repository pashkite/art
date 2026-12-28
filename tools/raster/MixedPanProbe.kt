package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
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

/** Actual populated offscreen vector layers and overlapping small pans; no physical pen timings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class MixedPanProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun overlappingPan() {
        val count=System.getProperty("artium.mixed.offscreen.layers","1024").toInt()
        val samples=System.getProperty("artium.mixed.pan.samples","16").toInt()
        val remoteRecords=System.getProperty("artium.mixed.offscreen.rows","16").toInt()
        require(count in 64..4096 && count%2==0 && samples in 1..120 && remoteRecords in 0..64)
        val rng=Random(7412)
        val style=StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f)
        fun record(layer:Int,i:Int,near:Boolean):StrokeRecord {
            val x=if(near) rng.nextInt(8,240).toFloat() else rng.nextInt(5000,38_000).toFloat()
            val y=if(near) rng.nextInt(8,240).toFloat() else rng.nextInt(5000,38_000).toFloat()
            val pts=List(24) { j->Vec2(x+j*.7f,y+kotlin.math.sin(j*.3f)*6f) }
            return StrokeRecord("v-$layer-$i","v$layer",pts.mapIndexed { j,p ->
                RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS)
            },pts,style,isVector=true,createdAtMs=i.toLong())
        }
        SparseTileJournal.open(File(folder.root,"raster.atj"),40_000,40_000,premultiplied=true).use { r ->
            val layers=(0 until count/2).map { r.addLayer("raster-$it") }
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            DiskVectorStrokeStore.create(File(folder.root,"vector.avdb"),lineartOnly=true).use { v ->
                v.append(List(200) { record(0,it,true) })
                if(remoteRecords>0) for(layer in 1 until count/2) v.append(List(remoteRecords) { record(layer,it,false) })
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val slow=CachedMixedViewport(r,v,reuseOverlap=false)
                val fast=CachedMixedViewport(r,v)
                fun read(b:Bitmap)=try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                val base=ArrayList<Double>();val opt=ArrayList<Double>()
                // Initial frame separate from small-pan timings.
                var t=System.nanoTime()
                val initialReference=read(slow.render(order,16,16,512,512))
                val initialBase=(System.nanoTime()-t)/1e6
                t=System.nanoTime()
                val initialOptimized=read(fast.render(order,16,16,512,512))
                val initialOpt=(System.nanoTime()-t)/1e6
                assertArrayEquals(initialReference,initialOptimized)
                var reused=0L
                repeat(samples) { i ->
                    // A 2px diagonal pan each time; at 120 samples crosses a canonical boundary.
                    val x=16+(i+1)*2;val y=16+(i+1)*2
                    var start=System.nanoTime()
                    val before=slow.render(order,x,y,512,512)
                    base+=(System.nanoTime()-start)/1e6
                    val reference=read(before)
                    start=System.nanoTime()
                    val after=fast.render(order,x,y,512,512)
                    opt+=(System.nanoTime()-start)/1e6
                    assertArrayEquals(reference,read(after))
                    assertEquals(512*512,slow.lastRenderedPixels)
                    assertEquals(510*510,fast.lastReusedPixels)
                    assertEquals(512*512-510*510,fast.lastRenderedPixels)
                    reused+=fast.lastReusedPixels
                }
                println("initial frame base=$initialBase opt=$initialOpt ms (incl read)")
                fun stat(values:List<Double>,p:Double)=values.sorted()[(kotlin.math.ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
                println("pan actual specs=$count populated raster=1 vector=${if(remoteRecords>0) count/2 else 1} vector strokes=${200+(count/2-1)*remoteRecords} points=24 samples=$samples exact=$samples/$samples reused=$reused baseline p50=${stat(base,.5)} p95=${stat(base,.95)} ms optimized p50=${stat(opt,.5)} p95=${stat(opt,.95)} ms")
            }
        }
    }
}
