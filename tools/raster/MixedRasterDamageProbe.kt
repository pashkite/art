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

/** Actual durable raster tile edits and mixed redraw; no physical pen timing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class MixedRasterDamageProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun exactRasterDamage() {
        val count=System.getProperty("artium.mixed.offscreen.layers","1024").toInt()
        val samples=System.getProperty("artium.mixed.edits.samples","120").toInt()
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
        SparseTileJournal.open(File(folder.root,"raster.atj"),40_000,40_000,premultiplied=true,primeCommittedTile=false).use { r ->
            val layers=(0 until count/2).map { r.addLayer("raster-$it") }
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            DiskVectorStrokeStore.create(File(folder.root,"vector.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                v.append(List(200) { record(0,it,true) })
                if(remoteRecords>0) for(layer in 1 until count/2) v.append(List(remoteRecords) { record(layer,it,false) })
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val slow=CachedMixedViewport(r,v,preciseRasterDamage=false)
                val fast=CachedMixedViewport(r,v)
                fun read(b:Bitmap)=try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                val base=ArrayList<Double>();val opt=ArrayList<Double>()
                assertArrayEquals(read(slow.render(order,0,0,512,512)),read(fast.render(order,0,0,512,512)))
                var reused=0L
                val commits=ArrayList<Double>()
                val paint=IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() }
                repeat(samples) { i ->
                    val x=8+(i%14)*16;val y=8+(i/14)*16
                    for(yy in y until y+12) for(xx in x until x+12) paint[yy*256+xx]=0xff335599.toInt()
                    val edit=SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),paint)
                    var start=System.nanoTime()
                    r.commit(listOf(edit))
                    commits+=(System.nanoTime()-start)/1e6
                    start=System.nanoTime()
                    val before=slow.render(order,0,0,512,512)
                    base+=(System.nanoTime()-start)/1e6
                    val reference=read(before)
                    start=System.nanoTime()
                    val after=fast.render(order,0,0,512,512)
                    opt+=(System.nanoTime()-start)/1e6
                    assertArrayEquals(reference,read(after))
                    assertEquals(256*256,slow.lastRenderedPixels)
                    assertEquals(12*12,fast.lastRenderedPixels)
                    assertEquals(512*512-fast.lastRenderedPixels,fast.lastReusedPixels)
                    reused+=fast.lastReusedPixels
                }
                fun stat(values:List<Double>,p:Double)=values.sorted()[(kotlin.math.ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
                println("precise raster damage actual specs=$count populated raster=1 vector=${if(remoteRecords>0) count/2 else 1} vector strokes=${200+(count/2-1)*remoteRecords} points=24 samples=$samples exact=$samples/$samples reused=$reused commit p50=${stat(commits,.5)} p95=${stat(commits,.95)} ms baseline p50=${stat(base,.5)} p95=${stat(base,.95)} ms optimized p50=${stat(opt,.5)} p95=${stat(opt,.95)} ms")
            }
        }
    }
}
