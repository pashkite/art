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

/** Actual sparse mixed layer specs, not thousands of dense layers or hardware pen timing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class MixedSparseLayersProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun sparseMixedLayers() {
        val count=System.getProperty("artium.mixed.layers","1024").toInt()
        val samples=System.getProperty("artium.mixed.samples","8").toInt()
        val compactReference=java.lang.Boolean.getBoolean("artium.mixed.compactReference")
        require(count in 64..4096 && count%2==0 && samples in 1..20)
        SparseTileJournal.open(File(folder.root,"raster.atj"),40_000,40_000,premultiplied=true).use { r ->
            val layers=(0 until count/2).map { r.addLayer("raster-$it") }
            val active=layers[0]
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(active,0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            DiskVectorStrokeStore.create(File(folder.root,"vector.avdb"),lineartOnly=true).use { v ->
                val rng=kotlin.random.Random(918)
                val strokes=List(200) { i ->
                    val x=rng.nextInt(8,240).toFloat();val y=rng.nextInt(8,240).toFloat()
                    val pts=List(24) { j->Vec2(x+j*.7f,y+kotlin.math.sin(j*.3f)*6f) }
                    StrokeRecord("v-$i","v0",pts.mapIndexed { j,p ->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS)},
                        pts,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f),
                        isVector=true,createdAtMs=i.toLong())
                }
                v.append(strokes)
                val order=layers.flatMapIndexed { i,id ->
                    listOf(MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                        MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i")))
                }
                val slow=MixedLargeViewport(r,v,skipEmptySources=false)
                val referenceOrder=if(compactReference) order.take(2) else order
                val fast=MixedLargeViewport(r,v)
                fun read(b:Bitmap)=try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                val base=ArrayList<Double>();val opt=ArrayList<Double>()
                repeat(samples) { i ->
                    val x=i*2;val y=i*2
                    var t=System.nanoTime()
                    val before=slow.render(referenceOrder,x,y,512,512)
                    base+=(System.nanoTime()-t)/1e6
                    val reference=read(before)
                    t=System.nanoTime()
                    val after=fast.render(order,x,y,512,512)
                    opt+=(System.nanoTime()-t)/1e6
                    assertArrayEquals(reference,read(after))
                    assertEquals(referenceOrder.size,slow.lastSourcesRendered)
                    assertEquals(2,fast.lastSourcesRendered)
                    assertEquals(count-2,fast.lastSourcesSkipped)
                }
                fun stat(values:List<Double>,p:Double)=values.sorted()[(kotlin.math.ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
                println("mixed sparse actual specs=$count raster=${count/2} vector=${count/2} nonempty=2 vector strokes=200 samples=$samples exact=$samples/$samples rendered=${referenceOrder.size}->2 compactReference=$compactReference baseline p50=${stat(base,.5)} p95=${stat(base,.95)} ms optimized p50=${stat(opt,.5)} p95=${stat(opt,.95)} ms")
            }
        }
    }
}
