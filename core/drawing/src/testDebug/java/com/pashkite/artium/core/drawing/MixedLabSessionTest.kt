package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.layer.*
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
class MixedLabSessionTest {
    @get:Rule val folder=TemporaryFolder()
    private fun pixels(b:Bitmap)=IntArray(b.width*b.height).also { NativeRasterPixels.read(b,it,b.width) }
    @Test fun mixedDebugSessionPaintAndVectorTouchCoordinatesReopenExactly() {
        val path=File(folder.root,"debug.mixlab")
        fun sample(id:String,x:Float,y:Float,color:Long):StrokeRecord {
            val points=listOf(Vec2(x,y),Vec2(x+80,y+30))
            return StrokeRecord(id,"ignored",points.mapIndexed { i,p ->
                RawStylusPoint(p.x,p.y,i*8L,1f,0f,0f,StylusToolType.STYLUS)
            },points,StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=color,sizePx=8f),
                createdAtMs=0)
        }
        fun frame(s:MixedLabSession,x:Int):IntArray {
            val bitmap=s.render(x,0)
            return try { pixels(bitmap) } finally { bitmap.recycle() }
        }
        val blank=IntArray(512*512)
        var mixed=IntArray(0);var far=IntArray(0)
        MixedLabSession.open(path).use { session ->
            assertArrayEquals(blank,frame(session,0))
            session.append(MixedLabSession.Mode.RASTER,sample("paint",40f,50f,0xff1976d2))
            val paint=frame(session,0)
            assertTrue(paint.any { it!=0 }); assertTrue(paint.any { it==0xff1976d2.toInt() })
            session.append(MixedLabSession.Mode.VECTOR,sample("ink",220f,270f,0xff202124))
            mixed=frame(session,0)
            assertTrue(mixed.count { it!=0 }>paint.count { it!=0 })
            assertEquals(paint.count { it==0xff1976d2.toInt() },mixed.count { it==0xff1976d2.toInt() })
            assertTrue(mixed.any { it==0xff202124.toInt() })
            assertArrayEquals(blank,frame(session,512))
            session.append(MixedLabSession.Mode.VECTOR,sample("far",590f,90f,0xff202124))
            far=frame(session,512)
            assertTrue(far.any { it!=0 })
            assertArrayEquals(mixed,frame(session,0))
            assertTrue(runCatching { session.append(MixedLabSession.Mode.RASTER,sample("invalid",-1f,50f,0xff1976d2)) }.isFailure)
            assertArrayEquals(mixed,frame(session,0))
        }
        MixedLabSession.open(path).use { session ->
            assertArrayEquals(mixed,frame(session,0));assertArrayEquals(far,frame(session,512))
        }
        val incomplete=File(folder.root,"damaged.mixlab").apply { mkdir() }
        val sentinel=File(incomplete,"existing").apply { writeText("preserve") }
        assertTrue(runCatching { MixedLabSession.open(incomplete).close() }.isFailure)
        assertEquals("preserve",sentinel.readText())
        assertEquals(1,incomplete.listFiles()!!.size)
    }


    @Test fun supersededDisplayDoesNotCancelDurableAcceptedStroke() {
        val path=File(folder.root,"coalesced.mixlab")
        fun sample(id:String,x:Float,y:Float,color:Long):StrokeRecord {
            val points=listOf(Vec2(x,y),Vec2(x+40,y+25))
            return StrokeRecord(id,"ignored",points.mapIndexed { i,p ->
                RawStylusPoint(p.x,p.y,i*8L,1f,0f,0f,StylusToolType.STYLUS)
            },points,StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=color,sizePx=8f),createdAtMs=0)
        }
        var expected=IntArray(0)
        MixedLabSession.open(path).use { session ->
            session.append(MixedLabSession.Mode.RASTER,sample("queued-paint",40f,50f,0xff1976d2))
            assertTrue(runCatching { session.render(0,0){false} }.exceptionOrNull() is java.util.concurrent.CancellationException)
            session.append(MixedLabSession.Mode.VECTOR,sample("queued-ink",220f,240f,0xff202124))
            assertTrue(runCatching { session.render(0,0){false} }.exceptionOrNull() is java.util.concurrent.CancellationException)
            session.append(MixedLabSession.Mode.VECTOR,sample("queued-ink2",360f,360f,0xff202124))
            val final=session.render(0,0)
            try {
                expected=pixels(final)
                assertTrue(expected.any { it==0xff1976d2.toInt() })
                assertTrue(expected.slice(240*512 until 265*512).any { it==0xff202124.toInt() })
                assertTrue(expected.slice(360*512 until 385*512).any { it==0xff202124.toInt() })
            } finally { final.recycle() }
        }
        MixedLabSession.open(path).use { session ->
            val final=session.render(0,0)
            try { assertArrayEquals(expected,pixels(final)) } finally { final.recycle() }
        }
    }

    @Test fun optimizedDebugLabUsesOnlyNewCompactPairAndRestoresDerivedTiles() {
        val path=File(folder.root,"optimized.mixlab");val original=File(folder.root,"legacy.mixlab")
        fun sample(id:String,x:Float,y:Float,color:Long):StrokeRecord {
            val pts=listOf(Vec2(x,y),Vec2(x+80,y+30))
            return StrokeRecord(id,"ignored",pts.mapIndexed{i,p->RawStylusPoint(p.x,p.y,i*8L,1f,0f,0f,StylusToolType.STYLUS)},
                pts,StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=color,sizePx=8f),createdAtMs=0)
        }
        fun frame(s:MixedLabSession,x:Int):IntArray {
            val b=s.render(x,0);return try{pixels(b)}finally{b.recycle()}
        }
        lateinit var expected:IntArray;lateinit var far:IntArray
        MixedLabSession.open(original).use{a->
          MixedLabSession.open(path,optimized=true).use{b->
            for(s in listOf(a,b)){
                s.append(MixedLabSession.Mode.RASTER,sample("paint",40f,50f,0xff1976d2))
                s.append(MixedLabSession.Mode.VECTOR,sample("ink",220f,270f,0xff202124))
                s.append(MixedLabSession.Mode.VECTOR,sample("far",590f,90f,0xff202124))
            }
            expected=frame(a,0);far=frame(a,512)
            assertArrayEquals(expected,frame(b,0));assertArrayEquals(far,frame(b,512))
          }
        }
        assertTrue(File(path,"vector.vtc").length()>0)
        val oldBinding=File(original,"binding.amb").readBytes();val newBinding=File(path,"binding.amb").readBytes()
        val oldVector=File(original,"ink.avdb").readBytes();val newVector=File(path,"ink.avdb").readBytes()
        assertTrue(runCatching{MixedLabSession.open(original,optimized=true).close()}.isFailure)
        assertTrue(runCatching{MixedLabSession.open(path).close()}.isFailure)
        assertArrayEquals(oldBinding,File(original,"binding.amb").readBytes())
        assertArrayEquals(newBinding,File(path,"binding.amb").readBytes())
        assertArrayEquals(oldVector,File(original,"ink.avdb").readBytes())
        assertArrayEquals(newVector,File(path,"ink.avdb").readBytes())
        MixedLabSession.open(path,optimized=true).use{b->
            assertArrayEquals(expected,frame(b,0));assertTrue(b.restoredVectorTiles()>0)
            assertArrayEquals(far,frame(b,512))
        }
    }

}
