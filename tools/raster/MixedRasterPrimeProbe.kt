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
class MixedRasterPrimeProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun primedRasterTile() {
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
        SparseTileJournal.open(File(folder.root,"primed.atj"),40_000,40_000,premultiplied=true,primeCommittedTile=true).use { q ->
            val layers=(0 until count/2).map { r.addLayer("raster-$it") }
            val qlayers=(0 until count/2).map { q.addLayer("raster-$it") }
            assertEquals(layers,qlayers)
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            q.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            DiskVectorStrokeStore.create(File(folder.root,"vector.avdb"),lineartOnly=true,historyEnabled=true).use { v ->
                v.append(List(200) { record(0,it,true) })
                if(remoteRecords>0) for(layer in 1 until count/2) v.append(List(remoteRecords) { record(layer,it,false) })
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val slow=CachedMixedViewport(r,v,preciseRasterDamage=false)
                val fast=CachedMixedViewport(q,v,preciseRasterDamage=false)
                fun read(b:Bitmap)=try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                val base=ArrayList<Double>();val opt=ArrayList<Double>()
                assertArrayEquals(read(slow.render(order,0,0,512,512)),read(fast.render(order,0,0,512,512)))
                var reused=0L
                val bc=ArrayList<Double>();val fc=ArrayList<Double>()
                val bt=ArrayList<Double>();val ft=ArrayList<Double>()
                repeat(samples) { i ->
                    val edit=SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                        IntArray(SparseTileJournal.PIXELS) { p -> if(p%8==i%8) 0xff335599.toInt() else 0xffbbaa99.toInt() })
                    fun step(store:SparseTileJournal,view:CachedMixedViewport,commits:MutableList<Double>,
                             renders:MutableList<Double>,totals:MutableList<Double>):IntArray {
                        val start=System.nanoTime()
                        store.commit(listOf(edit))
                        val saved=System.nanoTime()
                        val b=view.render(order,0,0,512,512)
                        val end=System.nanoTime()
                        commits+=(saved-start)/1e6;renders+=(end-saved)/1e6;totals+=(end-start)/1e6
                        return read(b)
                    }
                    val expected:IntArray;val actual:IntArray
                    if(i%2==0) {
                        expected=step(r,slow,bc,base,bt);actual=step(q,fast,fc,opt,ft)
                    } else {
                        actual=step(q,fast,fc,opt,ft);expected=step(r,slow,bc,base,bt)
                    }
                    assertArrayEquals(expected,actual)
                    assertEquals(256*256,slow.lastRenderedPixels);assertEquals(256*256,fast.lastRenderedPixels)
                    reused+=fast.lastReusedPixels
                }
                fun stat(values:List<Double>,p:Double)=values.sorted()[(kotlin.math.ceil(values.size*p).toInt()-1).coerceAtLeast(0)]
                println("primed raster actual specs=$count vector strokes=${200+(count/2-1)*remoteRecords} samples=$samples exact=$samples/$samples reused=$reused baseline commit p50=${stat(bc,.5)} p95=${stat(bc,.95)} render p50=${stat(base,.5)} p95=${stat(base,.95)} total p50=${stat(bt,.5)} p95=${stat(bt,.95)} optimized commit p50=${stat(fc,.5)} p95=${stat(fc,.95)} render p50=${stat(opt,.5)} p95=${stat(opt,.95)} total p50=${stat(ft,.5)} p95=${stat(ft,.95)} ms")
            }
        }
        }
    }
}
