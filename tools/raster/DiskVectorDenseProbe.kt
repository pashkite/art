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
class DiskVectorDenseProbe {
    @get:Rule val folder=TemporaryFolder()

    @Test fun denseAndLongStrokes() {
        val count=System.getProperty("artium.vector.dense.count","10000").toInt()
        require(count in 10_000..100_000)
        val rng=Random(90341)
        val file=File(folder.root,"dense.avdb")
        val style=StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f)
        val center=19_500f
        val dense=count/10
        val long=count/100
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
        DiskVectorStrokeStore.create(file,lineartOnly=true).use { s ->
            val start=System.nanoTime()
            // Actual records have 48 distinct points, so byte-budget batches are smaller.
            for(begin in 0 until count step 128) {
                s.append((begin until minOf(count,begin+128)).map(::record))
            }
            println("dense actual records=$count points=${count.toLong()*pointCount} hotspot=$dense 2048px-long=$long insertMs=${(System.nanoTime()-start)/1e6} dbBytes=${file.length()}")
            val memoBytes=System.getProperty("artium.vector.dense.memoBytes","4194304").toInt()
            println("decode memo raw budget=$memoBytes bytes")
            val renderer=DiskVectorViewport(s,cacheTiles=32,decodeMemoBytes=memoBytes,prefetchColdTiles=false)
            val noCache=DiskVectorViewport(s,cacheTiles=0,decodeMemoBytes=memoBytes,prefetchColdTiles=false)
            fun queryCount(x:Int,y:Int):Pair<Int,Double> {
                val m=s.lineartMargin("lineart")
                val box=DiskVectorStrokeStore.Box(x-m,y-m,x+512+m,y+512+m)
                var token:DiskVectorStrokeStore.PageToken?=null
                var total=0
                val t=System.nanoTime()
                do {
                    val p=s.read("lineart",box,token)
                    total+=p.records.size
                    token=p.next
                } while(token!=null)
                return total to (System.nanoTime()-t)/1e6
            }
            fun pix(b:android.graphics.Bitmap):IntArray=try {
                IntArray(512*512).also { NativeRasterPixels.read(b,it,512) }
            } finally { b.recycle() }
            fun percentile(v:List<Double>,p:Double)=v.sorted()[(ceil(v.size*p).toInt()-1).coerceAtLeast(0)]
            fun stats(label:String,values:List<Double>)=println("$label p50=${percentile(values,.5)} p95=${percentile(values,.95)} max=${values.maxOrNull()} ms")
            for(hot in listOf(false,true)) {
                val candidates=ArrayList<Int>()
                val sql=ArrayList<Double>()
                val cold=ArrayList<Double>()
                val warm=ArrayList<Double>()
                var painted=0
                var decoded=0L; var reused=0L
                val digest=java.security.MessageDigest.getInstance("SHA-256")
                repeat(16) { i ->
                    val left=if(hot) 19_200+(i%4)*256 else 512+(i%4)*8192
                    val top=if(hot) 19_200+(i/4)*256 else 512+(i/4)*8192
                    val (n,ms)=queryCount(left,top)
                    candidates+=n;sql+=ms
                    var t=System.nanoTime()
                    val baseline=noCache.render("lineart",left,top,512,512,40_000,40_000)
                    cold+=(System.nanoTime()-t)/1e6
                    decoded+=noCache.lastDecodedRecords; reused+=noCache.lastReusedRecords
                    val expected=pix(baseline)
                    val bytes=java.nio.ByteBuffer.allocate(expected.size*4)
                    bytes.asIntBuffer().put(expected)
                    digest.update(bytes.array())
                    if(expected.any { it ushr 24 !=0 }) painted++
                    assertArrayEquals(expected,pix(renderer.render("lineart",left,top,512,512,40_000,40_000)))
                    t=System.nanoTime()
                    val cached=renderer.render("lineart",left,top,512,512,40_000,40_000)
                    warm+=(System.nanoTime()-t)/1e6
                    assertArrayEquals(expected,pix(cached))
                }
                val mode=if(hot) "hotspot" else "distributed"
                println("$mode candidates min=${candidates.minOrNull()} max=${candidates.maxOrNull()} painted=$painted/16 exact=16/16")
                println("$mode cold decoded=$decoded reused=$reused")
                println("$mode exact digest="+digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
                stats("$mode query",sql);stats("$mode cold render",cold);stats("$mode warm render",warm)
                if(hot) assertEquals(16,painted)
            }
        }
    }
}
