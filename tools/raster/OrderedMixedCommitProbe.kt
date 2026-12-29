package com.pashkite.artium.core.drawing.layer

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
import java.util.UUID

/** Actual mixed-store durable commits, including brush rendering and fsync,
 * plus exact visible raster/vector composition and reopen. Not screen/pen time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class OrderedMixedCommitProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareAmb3AndAmb4DurableMixedCommits() {
        val a=File(folder.root,"amb3.mixlab");val b=File(folder.root,"amb4.mixlab")
        val oldRaster=ArrayList<Double>();val newRaster=ArrayList<Double>()
        val oldVector=ArrayList<Double>();val newVector=ArrayList<Double>()
        val bean=java.lang.management.ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        if(bean?.isThreadAllocatedMemorySupported==true) bean.isThreadAllocatedMemoryEnabled=true
        fun allocated()=bean?.getThreadAllocatedBytes(Thread.currentThread().id) ?: -1L
        var oldBytes=0L;var newBytes=0L
        fun compare(old:BoundMixedDocument,next:BoundMixedDocument) {
            for(y in listOf(0,384)) for(x in listOf(0,512)) {
                val pa=old.render(x,y,512,384);val pb=next.render(x,y,512,384)
                try {
                    val aa=IntArray(512*384);val bb=IntArray(aa.size)
                    NativeRasterPixels.read(pa,aa,512);NativeRasterPixels.read(pb,bb,512)
                    assertArrayEquals(aa,bb)
                } finally { pa.recycle();pb.recycle() }
            }
        }
        BoundMixedDocument.create(a,40000,40000).use { old ->
            BoundMixedDocument.create(b,40000,40000,ordered=true).use { next ->
                repeat(240) { i ->
                    val vector=i%2==1
                    val x=(i%20*50+20).toFloat();val y=(i/20*60+30).toFloat()
                    val pts=List(24) { j->Vec2(x+j*1.8f,y+kotlin.math.sin(j*.4f)*8f) }
                    val stroke=StrokeRecord("m-$i",if(vector) "lineart" else "0",
                        pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) },
                        pts,StrokeStyle("brush_ink_gpen",if(vector) BrushType.INK_PEN else listOf(BrushType.INK_PEN,BrushType.ROUND_BRUSH,BrushType.PENCIL,BrushType.MARKER)[(i/2)%4],
                            brushVersion=2,colorArgb=0xff223344L or (i*17L and 0xffffffL),sizePx=8f),isVector=vector,createdAtMs=i.toLong())
                    val op=UUID.randomUUID();var ca=0;var cb=0
                    fun legacy() { val mem=allocated();val t=System.nanoTime()
                        if(vector) old.appendVector(listOf(stroke),op) else ca=old.paintRaster(0,stroke,op)
                        (if(vector) oldVector else oldRaster)+=(System.nanoTime()-t)/1e6;oldBytes+=allocated()-mem }
                    fun ordered() { val mem=allocated();val t=System.nanoTime()
                        if(vector) next.appendVector(listOf(stroke),op) else cb=next.paintRaster(0,stroke,op)
                        (if(vector) newVector else newRaster)+=(System.nanoTime()-t)/1e6;newBytes+=allocated()-mem }
                    // Alternate run order independently of target kind.
                    if(i/2%2==0) { legacy();ordered() } else { ordered();legacy() }
                    if(!vector) { assertTrue(ca>0);assertEquals(ca,cb) }
                    assertEquals(i+1L,next.orderedOrdinal())
                    if(vector) assertEquals(old.vectorCommitReceipt(),next.vectorCommitReceipt())
                    else assertEquals(old.rasterCommitReceipt(),next.rasterCommitReceipt())
                }
                compare(old,next)
            }
        }
        BoundMixedDocument.open(a).use { old -> BoundMixedDocument.open(b).use { next ->
            assertEquals(240L,next.orderedOrdinal())
            assertEquals(old.rasterCommitReceipt(),next.rasterCommitReceipt())
            assertEquals(old.vectorCommitReceipt(),next.vectorCommitReceipt())
            compare(old,next)
        } }
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        fun line(name:String,o:List<Double>,n:List<Double>)=println("$name 120 pairs p50 ${p(o,.5)} -> ${p(n,.5)} p95 ${p(o,.95)} -> ${p(n,.95)} ms")
        line("raster",oldRaster,newRaster);line("vector",oldVector,newVector)
        println("AMB3/AMB4 240 paired actual paints and vector edits exact composition + reopen; allocation $oldBytes -> $newBytes bytes; log bytes ${File(a,"actions.amj").length()} -> ${File(b,"actions.amj").length()}")
    }
}
