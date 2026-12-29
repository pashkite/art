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
class MemoizedDamageProofProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareDamageMemo() {
        val count=System.getProperty("artium.mixed.offscreen.layers","4096").toInt()
        val samples=System.getProperty("artium.mixed.edits.samples","20").toInt()
        val remoteRecords=System.getProperty("artium.mixed.offscreen.rows","49").toInt()
        val cold=false
        require(count in 64..4096 && count%2==0 && samples in 1..120 && remoteRecords in 0..64)
        val rng=Random(7412)
        val style=StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f)
        fun record(layer:Int,i:Int,near:Boolean):StrokeRecord {
            val base=5120+(layer%4)*8192
            val x=if(near) base+rng.nextInt(8,240).toFloat() else rng.nextInt(5000,38_000).toFloat()
            val y=if(near) base+rng.nextInt(8,240).toFloat() else rng.nextInt(5000,38_000).toFloat()
            val pts=List(24) { j->Vec2(x+j*.7f,y+kotlin.math.sin(j*.3f)*6f) }
            return StrokeRecord("v-$layer-$i","v$layer",pts.mapIndexed { j,p ->
                RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS)
            },pts,style,isVector=true,createdAtMs=i.toLong())
        }
        SparseTileJournal.open(File(folder.root,"raster.atj"),40_000,40_000,premultiplied=true,primeCommittedTile=false).use { r ->
            val layers=(0 until count/2).map { r.addLayer("raster-$it") }
            r.commit(listOf(SparseTileJournal.Edit(SparseTileJournal.Key(layers[0],0,0),
                IntArray(SparseTileJournal.PIXELS) { 0xffbbaa99.toInt() })))
            val newFile=File(folder.root,"indexed.avdb")
            DiskVectorStrokeStore.create(newFile,lineartOnly=true,historyEnabled=true).use { v ->
                val nearLayers=minOf(1000,count/2)
                var edited:StrokeRecord?=null
                for(layer in 0 until count/2) {
                    val hot=if(layer<nearLayers) listOf(record(layer,remoteRecords,true)) else emptyList()
                    if(layer==0) edited=hot.single()
                    v.append(List(remoteRecords) { record(layer,it,false) }+hot)
                }
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val ids=(0 until count/2).map { "v$it" }.toSet()
                                val baseRender=ArrayList<Double>();val fastRender=ArrayList<Double>()
                val baseline=CachedMixedViewport(r,v,memoizeDirtyProof=false)
                val optimized=CachedMixedViewport(r,v,memoizeDirtyProof=true)
                var remoteReuse=0;var editMillis=0.0;var oldProofs=0;var newProofs=0
                var peakWeight=0L;var peakEntries=0
                var sources=0;var oldPixels=0L;var newPixels=0L;var oldTiles=0;var newTiles=0;var oldScratch=0;var newScratch=0
                repeat(samples) { i ->
                    // Alternate near hotspot and far distributed / sparse screen.
                    val left=5120+(i%4)*8192
                    val top=left
                    if(i>=4) {
                        val row=checkNotNull(edited)
                        val next=row.copy(style=row.style.copy(colorArgb=if(i%2==0) 0xffdd8822 else 0xff223344))
                        val t=System.nanoTime();v.replace(next);editMillis+=(System.nanoTime()-t)/1e6
                        edited=next
                    }
                    fun render(fast:Boolean,times:MutableList<Double>):IntArray {
                        val renderer=if(fast) optimized else baseline
                        val start=System.nanoTime();val b=renderer.render(order,left,top,512,512)
                        times+=(System.nanoTime()-start)/1e6
                        if(fast) {
                            peakWeight=maxOf(peakWeight,renderer.retainedFrameBytes)
                            peakEntries=maxOf(peakEntries,renderer.retainedFrameCount)
                            assertTrue(renderer.retainedFrameBytes<=4L*1024*1024)
                            if(renderer.lastExactFrameHit) sources++
                            if(i>=4 && i%4!=0 && renderer.lastRenderedPixels==0) remoteReuse++
                            newPixels+=renderer.lastRenderedPixels;newProofs+=renderer.lastProofComputations
                        } else { oldPixels+=renderer.lastRenderedPixels;oldProofs+=renderer.lastProofComputations }
                        return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                    }
                    val before:IntArray;val after:IntArray
                    if(i%2==0) { before=render(false,baseRender);after=render(true,fastRender) }
                    else { after=render(true,fastRender);before=render(false,baseRender) }
                    assertArrayEquals(before,after)
                }
                fun stat(v:List<Double>,p:Double)=v.sorted()[(kotlin.math.ceil(v.size*p).toInt()-1).coerceAtLeast(0)]
                fun stats(label:String,base:List<Double>,fast:List<Double>)=println("$label baseline p50=${stat(base,.5)} p95=${stat(base,.95)} optimized p50=${stat(fast,.5)} p95=${stat(fast,.95)} ms")
                println("actual memoized damage proof specs=$count vector=${count/2} strokes=${nearLayers+count/2*remoteRecords} points=24 samples=$samples exact=$samples/$samples exactFrameHits=$sources renderedPixels old=$oldPixels new=$newPixels tiles old=$oldTiles new=$newTiles scratch old=$oldScratch new=$newScratch peakWeight=$peakWeight peakEntries=$peakEntries remoteReuse=$remoteReuse durableEditMs=$editMillis oldProofs=$oldProofs newProofs=$newProofs")
                stats("all views",baseRender,fastRender)
                stats("first four cold",baseRender.take(4),fastRender.take(4))
                if(samples>4) {
                    stats("unaffected revisits",baseRender.filterIndexed { i,_->i>=4 && i%4!=0 },fastRender.filterIndexed { i,_->i>=4 && i%4!=0 })
                    stats("edited view",baseRender.filterIndexed { i,_->i>=4 && i%4==0 },fastRender.filterIndexed { i,_->i>=4 && i%4==0 })
                    assertEquals((4 until samples).count { it%4!=0 },remoteReuse)
                    assertEquals(oldPixels,newPixels);assertTrue(newProofs<oldProofs)
                }
            }
        }
    }
}
