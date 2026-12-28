package com.pashkite.artium.core.drawing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.DiskVectorViewport
import com.pashkite.artium.core.drawing.vector.VectorLabSession
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Android's real SQLite and bitmap implementation, not the Robolectric substitutes. */
@RunWith(AndroidJUnit4::class)
class DeviceDiskVectorTest {
    private val context:Context=ApplicationProvider.getApplicationContext()

    private fun record():StrokeRecord {
        val points=List(21) { i -> Vec2(210f+i*4.5f,220f+i*3.0f) }
        return StrokeRecord("test-touch","lab-lineart",
            points.mapIndexed { i,p -> RawStylusPoint(p.x,p.y,i*16L,
                if(i==points.lastIndex) 0f else 1f,0f,0f,StylusToolType.FINGER,
                pressureSupported=false,tiltSupported=false,orientationSupported=false) },
            points,StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=0xff202124,sizePx=8f),
            isVector=true,createdAtMs=0)
    }
    private fun pixels(b:Bitmap):IntArray = IntArray(b.width*b.height).also {
        NativeRasterPixels.read(b,it,b.width)
    }
    private fun Bitmap.consume():IntArray = try { pixels(this) } finally { recycle() }

    @Test fun deviceIndexedViewportAndLabHistoryPaintActualPixels() {
        val dir=File(context.cacheDir,"vector-device-"+UUID.randomUUID()).apply { check(mkdir()) }
        val r=record()
        try {
            val file=File(dir,"query.avdb")
            DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { store ->
                val view=DiskVectorViewport(store)
                val before=view.render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertTrue("initial transparent viewport", before.all { it==0 })
                store.append(listOf(r))
                assertEquals("unfiltered record",r,store.read(r.layerId).records.single())
                val box=DiskVectorStrokeStore.Box(0,0,512,512)
                assertEquals("spatial query real Android binding",listOf(r),store.read(r.layerId,box).records)
                val direct=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)
                val reference=try {
                    StrokeRasterizer.renderStroke(direct,r,transform=Matrix())
                    val count=pixels(direct).count { it ushr 24 != 0 }
                    assertTrue("direct Android rasterizer produced no ink",count>0)
                    count
                } finally { direct.recycle() }
                val cold=DiskVectorViewport(store,cacheTiles=0).render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertTrue("cold indexed renderer produced no ink",cold.any { it ushr 24!=0 })
                val cached=view.render(r.layerId,0,0,512,512,40_000,40_000).consume()
                assertArrayEquals("dirty cache must match no-cache",cold,cached)
                Log.i("ArtiumDeviceTest","vector device: indexed query=1, direct ink=$reference, cached ink=${cached.count { it ushr 24!=0 }}")
            }

            val labDir=File(dir,"lab")
            val saved=VectorLabSession.open(labDir).use { lab ->
                val before=lab.render(0,0).consume()
                lab.append(r)
                val after=lab.render(0,0).consume()
                assertTrue("lab committed nontransparent pixels",after.any { it ushr 24 != 0 })
                assertTrue(lab.undo())
                assertArrayEquals(before,lab.render(0,0).consume())
                after
            }
            VectorLabSession.open(labDir).use { lab ->
                assertTrue(lab.redo())
                assertArrayEquals(saved,lab.render(0,0).consume())
            }
            VectorLabSession.open(labDir).use { lab ->
                assertArrayEquals(saved,lab.render(0,0).consume())
            }
            Log.i("ArtiumDeviceTest","vector device: lab undo/reopen/redo/reopen pixelIdentical=true")
        } finally { dir.deleteRecursively() }
    }
}
