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
class SpatialFirstAdmissionProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareSpatialFirstAdmission() {
        val count=System.getProperty("artium.mixed.offscreen.layers","4096").toInt()
        val samples=System.getProperty("artium.mixed.edits.samples","20").toInt()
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
            val oldFile=File(folder.root,"legacy.avdb");val newFile=File(folder.root,"indexed.avdb")
            var oldWrite=0L;var newWrite=0L;var batches=0
            DiskVectorStrokeStore.create(oldFile,lineartOnly=true,historyEnabled=true,viewportIndex=false).use { old ->
                DiskVectorStrokeStore.create(newFile,lineartOnly=true,historyEnabled=true,viewportIndex=true).use { indexed ->
                    fun append(rows:List<StrokeRecord>) {
                        fun timed(store:DiskVectorStrokeStore):Long { val start=System.nanoTime();store.append(rows);return System.nanoTime()-start }
                        if(batches++%2==0) { oldWrite+=timed(old);newWrite+=timed(indexed) }
                        else { newWrite+=timed(indexed);oldWrite+=timed(old) }
                    }
                    (0 until 1000).chunked(128).forEach { batch -> append(batch.map { record(0,it,true) }) }
                    if(remoteRecords>0) for(layer in 1 until count/2) append(List(remoteRecords) { record(layer,it,false) })
                }
            }
            println("actual insert specs=$count vector strokes=${1000+(count/2-1)*remoteRecords} oldMs=${oldWrite/1e6} indexedMs=${newWrite/1e6} oldBytes=${oldFile.length()} indexedBytes=${newFile.length()}")
            DiskVectorStrokeStore.open(newFile,lineartOnly=true,historyEnabled=true).use { v ->
                assertTrue(v.viewportIndexed)
                val order=layers.flatMapIndexed { i,id -> listOf(
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Raster(id)),
                    MixedLargeViewport.Layer(MixedLargeViewport.Source.Vector("v$i"))) }
                val ids=(0 until count/2).map { "v$it" }.toSet()
                val baseAdmission=ArrayList<Double>();val fastAdmission=ArrayList<Double>()
                val baseRender=ArrayList<Double>();val fastRender=ArrayList<Double>()
                var used=0;var candidates=0;var sources=0
                repeat(samples) { i ->
                    // Alternate near hotspot and far distributed / sparse screen.
                    val left=if(i%2==0) i%8*2 else 5120+(i%7)*4096
                    val top=if(i%2==0) i%8*2 else 5120+(i%6)*4096
                    val box=DiskVectorStrokeStore.Box(left/256*256-384,top/256*256-384,
                        minOf(40_000,((left+511)/256+1)*256)+384,minOf(40_000,((top+511)/256+1)*256)+384)
                    fun admission(fast:Boolean,times:MutableList<Double>):Set<String> {
                        val start=System.nanoTime()
                        val result=checkNotNull(v.layersWithCandidates(ids,box,useViewportIndex=fast))
                        times+=(System.nanoTime()-start)/1e6
                        if(fast && v.lastViewportFirst) used++
                        return result
                    }
                    val expected:Set<String>;val actual:Set<String>
                    if(i%2==0) { expected=admission(false,baseAdmission);actual=admission(true,fastAdmission) }
                    else { actual=admission(true,fastAdmission);expected=admission(false,baseAdmission) }
                    assertEquals(expected,actual);candidates+=actual.size
                    fun render(fast:Boolean,times:MutableList<Double>):IntArray {
                        val renderer=MixedLargeViewport(r,v,viewportFirstAdmission=fast)
                        val start=System.nanoTime();val b=renderer.render(order,left,top,512,512)
                        times+=(System.nanoTime()-start)/1e6
                        if(fast) sources+=renderer.lastSourcesRendered
                        return try { IntArray(512*512).also { NativeRasterPixels.read(b,it,512) } } finally { b.recycle() }
                    }
                    val before:IntArray;val after:IntArray
                    if(i%2==0) { before=render(false,baseRender);after=render(true,fastRender) }
                    else { after=render(true,fastRender);before=render(false,baseRender) }
                    assertArrayEquals(before,after)
                }
                fun stat(v:List<Double>,p:Double)=v.sorted()[(kotlin.math.ceil(v.size*p).toInt()-1).coerceAtLeast(0)]
                fun stats(label:String,base:List<Double>,fast:List<Double>)=println("$label baseline p50=${stat(base,.5)} p95=${stat(base,.95)} optimized p50=${stat(fast,.5)} p95=${stat(fast,.95)} ms")
                println("actual spatial first specs=$count vector=${count/2} strokes=${1000+(count/2-1)*remoteRecords} points=24 samples=$samples exact=$samples/$samples used=$used candidates=$candidates renderedSources=$sources")
                stats("admission only",baseAdmission,fastAdmission)
                stats("full cold mixed",baseRender,fastRender)
                stats("near cold",baseRender.filterIndexed { i,_->i%2==0 },fastRender.filterIndexed { i,_->i%2==0 })
                stats("far cold",baseRender.filterIndexed { i,_->i%2==1 },fastRender.filterIndexed { i,_->i%2==1 })
            }
        }
    }
}
