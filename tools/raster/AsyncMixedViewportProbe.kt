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
class AsyncMixedViewportProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun latestOnlySubmission() {
        val count=System.getProperty("artium.mixed.offscreen.layers","4096").toInt()
        val samples=System.getProperty("artium.mixed.edits.samples","120").toInt()
        val remoteRecords=System.getProperty("artium.mixed.offscreen.rows","49").toInt()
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
                (0 until 1000).chunked(128).forEach { batch -> v.append(batch.map { record(0,it,true) }) }
                if(remoteRecords>0) for(layer in 1 until count/2) v.append(List(remoteRecords) { record(layer,it,false) })
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val async=AsyncMixedViewport(r,v)
                try {
                    val times=ArrayList<Double>()
                    val ids=ArrayList<Long>()
                    var submitted=0L
                    repeat(samples) { i ->
                        val start=System.nanoTime()
                        val id=async.submit(AsyncMixedViewport.Query(order,(i%16)*2,(i%16)*2,512,512))
                        submitted=System.nanoTime()
                        times+=(submitted-start)/1e6
                        ids+=id
                    }
                    ids.dropLast(1).forEach { assertNull(async.poll(it)) }
                    val last=ids.last()
                    val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
                    var outcome=async.poll(last)
                    while(outcome==null && System.nanoTime()<deadline) { Thread.sleep(1);outcome=async.poll(last) }
                    val elapsed=(System.nanoTime()-submitted)/1e6
                    if(outcome is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Failure) throw outcome.error
                    assertTrue(outcome is com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success)
                    val b=(outcome as com.pashkite.artium.core.drawing.vector.LatestViewportWorker.Outcome.Success<Bitmap>).value
                    val ref=MixedLargeViewport(r,v).render(order,((samples-1)%16)*2,((samples-1)%16)*2,512,512)
                    fun read(bitmap:Bitmap)=IntArray(512*512).also { NativeRasterPixels.read(bitmap,it,512) }
                    try { assertArrayEquals(read(ref),read(b)) } finally { b.recycle();ref.recycle() }
                    assertNull(async.poll(last))
                    fun stat(p:Double)=times.sorted()[(kotlin.math.ceil(times.size*p).toInt()-1).coerceAtLeast(0)]
                    println("actual async mixed specs=$count globally populated vector=${count/2} strokes=${1000+(count/2-1)*remoteRecords} points=24 samples=$samples stale=${samples-1} latestExact=true submit p50=${stat(.5)} p95=${stat(.95)} max=${times.maxOrNull()} ms finalReady=$elapsed ms")
                } finally { async.close();assertTrue(async.awaitTermination(30,java.util.concurrent.TimeUnit.SECONDS)) }
            }
        }
    }
}
