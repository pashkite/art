package com.pashkite.artium.core.drawing.vector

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

/** Opt-in actual native viewport pixel generation, no physical GPU or pen-display timing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[35])
class DiskVectorViewportProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun coldAndWarmViewport() {
        val count=System.getProperty("artium.vector.render.count","100000").toInt()
        require(count in 10_000..1_000_000)
        val file=File(folder.root,"probe.avdb")
        val rng=Random(414)
        val style=StrokeStyle("round",BrushType.ROUND_BRUSH,brushVersion=2,colorArgb=0xff112233,sizePx=4f)
        DiskVectorStrokeStore.create(file,lineartOnly=true).use { s ->
            for(begin in 0 until count step 512) {
                s.append((begin until minOf(count,begin+512)).map { i ->
                    val x=rng.nextInt(39_980).toFloat();val y=rng.nextInt(39_980).toFloat()
                    StrokeRecord("s$i","v",listOf(RawStylusPoint(x,y,i.toLong(),.6f,.2f,0f,StylusToolType.STYLUS),
                        RawStylusPoint(x+9,y+4,i+1L,.8f,.3f,0f,StylusToolType.STYLUS)),
                        listOf(Vec2(x,y),Vec2(x+9,y+4)),style,isVector=true,vectorWidths=listOf(2f,4f),createdAtMs=i.toLong())
                })
            }
            val renderer=DiskVectorViewport(s)
            var nonempty=0
            val cold=LongArray(100)
            val warm=LongArray(100)
            repeat(cold.size) { i ->
                val x=rng.nextInt(39_488);val y=rng.nextInt(39_488)
                var t=System.nanoTime()
                val first=renderer.render("v",x,y,512,512,40_000,40_000)
                cold[i]=System.nanoTime()-t
                val px=IntArray(512*512);first.getPixels(px,0,512,0,0,512,512);first.recycle()
                if(px.any { it ushr 24 != 0 }) nonempty++
                t=System.nanoTime()
                val second=renderer.render("v",x,y,512,512,40_000,40_000)
                warm[i]=System.nanoTime()-t
                val px2=IntArray(512*512);second.getPixels(px2,0,512,0,0,512,512);second.recycle()
                assertArrayEquals(px,px2)
            }
            cold.sort();warm.sort()
            println("actual distinct=$count single-layer nonempty=$nonempty/100 cold p50=${cold[49]/1e6} p95=${cold[94]/1e6} ms, warm p50=${warm[49]/1e6} p95=${warm[94]/1e6} ms")
            assertTrue(nonempty>0)
        }
    }
}
