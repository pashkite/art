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

/** Actual single-store mutations, one extra durable intent fsync, no display timing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MixedIntentProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareBoundPairWithAndWithoutIntentCoordinator() {
        val a=File(folder.root,"legacy.mixlab");val b=File(folder.root,"coordinated.mixlab")
        val oldR=ArrayList<Double>();val newR=ArrayList<Double>();val oldV=ArrayList<Double>();val newV=ArrayList<Double>()
        BoundMixedDocument.create(a,40_000,40_000,coordinated=false).use { old ->
            BoundMixedDocument.create(b,40_000,40_000,coordinated=true).use { next ->
                repeat(240) { i ->
                    val raster=i%2==0
                    val x=((i/2)%16*24+20).toFloat();val y=(i/32*32+30).toFloat()
                    val pts=List(24) { j->Vec2(x+j*.8f,y+kotlin.math.sin(j*.4f)*5f) }
                    val stroke=StrokeRecord("r-$i",if(raster) "0" else "lineart",
                        pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) },
                        pts,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,
                            colorArgb=if(raster) 0xff3457af else 0xff223344,sizePx=6f),isVector=!raster,createdAtMs=i.toLong())
                    val op=UUID.randomUUID()
                    fun edit(doc:BoundMixedDocument,times:MutableList<Double>) {
                        val start=System.nanoTime()
                        if(raster) assertTrue(doc.paintRaster(0,stroke,operationId=op)>0)
                        else doc.appendVector(listOf(stroke),op)
                        times+=(System.nanoTime()-start)/1e6
                    }
                    fun legacy()=edit(old,if(raster)oldR else oldV)
                    fun coordinated()=edit(next,if(raster)newR else newV)
                    if((i/2)%2==0) { legacy();coordinated() } else { coordinated();legacy() }
                    if(raster) assertEquals(old.rasterCommitReceipt(),next.rasterCommitReceipt())
                    else assertEquals(old.vectorCommitReceipt(),next.vectorCommitReceipt())
                }
                assertEquals(121L,next.rasterCommitReceipt()!!.sequence)
                assertEquals(120L,next.vectorCommitReceipt()!!.sequence)
            }
        }
        BoundMixedDocument.open(a).use { old -> BoundMixedDocument.open(b).use { next ->
            assertEquals(old.rasterCommitReceipt(),next.rasterCommitReceipt())
            assertEquals(old.vectorCommitReceipt(),next.vectorCommitReceipt())
            val ba=old.render(0,0,512,512);val bb=next.render(0,0,512,512)
            try {
                val x=IntArray(512*512);val y=IntArray(x.size)
                NativeRasterPixels.read(ba,x,512);NativeRasterPixels.read(bb,y,512)
                assertArrayEquals(x,y);assertTrue(x.any { it!=0 })
            } finally { ba.recycle();bb.recycle() }
        } }
        assertEquals(104L+240*80,File(b,"actions.amj").length())
        assertFalse(File(a,"actions.amj").exists())
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("mixed single-store intent 240 pairs exact raster p50 ${p(oldR,.5)}->${p(newR,.5)} p95 ${p(oldR,.95)}->${p(newR,.95)} vector p50 ${p(oldV,.5)}->${p(newV,.5)} p95 ${p(oldV,.95)}->${p(newV,.95)} ms log=${File(b,"actions.amj").length()} bytes")
    }
}
