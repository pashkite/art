package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Matrix
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.drawing.vector.VectorViewportAdmission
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class DiskVectorViewportTest {
    @get:Rule val dir=TemporaryFolder()
    private fun stroke(id: String, pts: List<Vec2>, color: Long, type: BrushType=BrushType.ROUND_BRUSH,
                       width: Float=18f): StrokeRecord=StrokeRecord(id,"v",
        pts.mapIndexed { i,p-> RawStylusPoint(p.x,p.y,i.toLong(),.9f,1.2f,.5f,StylusToolType.STYLUS) },
        pts,StrokeStyle(type.name,type,brushVersion=2,colorArgb=color,sizePx=width,opacity=.75f),
        isVector=true,vectorWidths=pts.map { width },createdAtMs=0)

    @Test fun indexedCanonicalTilesEqualBruteForceAndPanOverlapDoesNotChangePixels() {
        val records=listOf(
            stroke("outside",listOf(Vec2(690f,550f),Vec2(690f,1020f)),0xffa01030, width=64f),
            stroke("across",listOf(Vec2(20f,820f),Vec2(1590f,820f)),0xff0066ff,width=27f),
            stroke("tilt",listOf(Vec2(810f,750f),Vec2(850f,910f)),0xff004422,BrushType.PENCIL,32f),
            stroke("other",listOf(Vec2(20f,20f),Vec2(30f,30f)),0xff000000)
        ) + List(140) { i ->
            val x=700f+(i%20)*7; val y=700f+(i/20)*20
            stroke("page-$i",listOf(Vec2(x,y),Vec2(x+16,y+10)),0xff225577,width=5f)
        }
        val full=Bitmap.createBitmap(1600,1600,Bitmap.Config.ARGB_8888)
        try {
            records.forEach { StrokeRasterizer.renderStroke(full,it,onStampBounds={_,_,r ->
                assertTrue(r<VectorViewportAdmission.MARGIN)
            }) }
            val file=File(dir.root,"lineart.avdb")
            DiskVectorStrokeStore.create(file,lineartOnly=true).use { it.append(records) }
            DiskVectorStrokeStore.open(file,lineartOnly=true).use { s ->
                val viewport=DiskVectorViewport(s)
                fun read(left:Int,top:Int,w:Int,h:Int):IntArray {
                    val rendered=viewport.render("v",left,top,w,h,1600,1600)
                    try { return IntArray(w*h).also { NativeRasterPixels.read(rendered,it,w) } }
                    finally { rendered.recycle() }
                }
                val side=DiskVectorViewport.SIDE
                val col=3;val row=3;val left=col*side;val top=row*side
                val a=VectorViewportAdmission.MARGIN
                val x0=left-a;val y0=top-a
                val brute=Bitmap.createBitmap(side+2*a,side+2*a,Bitmap.Config.ARGB_8888)
                try {
                    // Same fixed scratch coordinates, WITHOUT spatial culling or paging.
                    val transform=Matrix().apply { setTranslate(-x0.toFloat(),-y0.toFloat()) }
                    records.forEach { StrokeRasterizer.renderStroke(brute,it,transform=transform) }
                    val expected=IntArray(side*side)
                    NativeRasterPixels.read(brute,expected,side,a,a,side,side)
                    assertArrayEquals(expected,read(left,top,side,side))
                } finally { brute.recycle() }
                val aView=read(700,700,220,220)
                val bView=read(740,750,220,220)
                for(y in 750 until 920) for(x in 740 until 920) {
                    assertEquals(aView[(y-700)*220+x-700],bView[(y-750)*220+x-740])
                }
                // Diagnose (do not claim) equality to conventional full-surface rasterization.
                // Skia coverage on different translated surfaces is not byte-identical.
                val old=IntArray(220*220)
                NativeRasterPixels.read(full,old,220,700,700,220,220)
                var different=0;var maxDelta=0
                for(i in old.indices) {
                    if(old[i]!=aView[i]) different++
                    for(shift in listOf(0,8,16,24)) {
                        val delta=kotlin.math.abs((old[i] ushr shift and 255)-(aView[i] ushr shift and 255))
                        maxDelta=maxOf(maxDelta,delta)
                    }
                }
                println("conventional vs canonical: $different/${old.size} pixels differ; max premul channel delta=$maxDelta")
                // Bound this fixture's known rasterization delta; not a universal compatibility promise.
                assertTrue("premultiplied channel difference unexpectedly increased",maxDelta<=16)
                assertTrue(aView.any { it ushr 24 != 0 })
                val before=read(700,700,220,220)
                s.remove("page-0")
                assertFalse(before.contentEquals(read(700,700,220,220)))
            }
        } finally { full.recycle() }
    }

    @Test fun generalStoresAndUnsupportedStrokesAreRejectedWithoutPartialWrites() {
        val file=File(dir.root,"general.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            assertTrue(runCatching { DiskVectorViewport(s) }.isFailure)
        }
        assertTrue(runCatching { DiskVectorStrokeStore.open(file,lineartOnly=true) }.isFailure)
        val lineart=File(dir.root,"lineart.avdb")
        val ok=stroke("ok",listOf(Vec2(39_900f,39_900f),Vec2(39_950f,39_950f)),0xff332211)
        DiskVectorStrokeStore.create(lineart,lineartOnly=true).use { s ->
            val invalid=ok.copy(strokeId="invalid",style=ok.style.copy(brushType=BrushType.SMUDGE))
            assertTrue(runCatching { s.append(listOf(ok,invalid)) }.isFailure)
            assertTrue(s.read("v").records.isEmpty())
            s.append(listOf(ok))
            assertTrue(runCatching { s.replace(ok.copy(style=ok.style.copy(sizePx=300f))) }.isFailure)
            assertEquals(ok,s.read("v").records.single())
            val result=DiskVectorViewport(s).render("v",39_880,39_880,120,120,40_000,40_000)
            try { assertTrue(result.getPixel(39,39) ushr 24 != 0) } finally { result.recycle() }
        }
        assertTrue(runCatching { DiskVectorStrokeStore.open(lineart) }.isFailure)
    }
}
