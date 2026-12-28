package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/**
 * Opt-in native SQLite synthetic vector storage benchmark, not a pen/render test.
 * Run using the same compiled core + Robolectric native runtime as the core tests.
 * Set -Dartium.vector.probe.count=1000000 (max 10M) and a temp volume with enough disk.
 * Only the test-owned temporary file is written; every record has unique ID/telemetry.
 */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [35])
class DiskVectorProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun insertAndQueryActualRecords() {
        val count=System.getProperty("artium.vector.probe.count","100000").toInt()
        require(count in 10_000..10_000_000)
        val file=File(folder.root,"probe.avdb")
        val style=StrokeStyle("round",BrushType.ROUND_BRUSH,colorArgb=0xff123456,sizePx=4f)
        val random=Random(20261228)
        val start=System.nanoTime()
        DiskVectorStrokeStore.create(file, diskBudget=16L shl 30).use { store ->
            for(begin in 0 until count step 512) {
                store.append((begin until minOf(begin+512,count)).map { i ->
                    val x=random.nextInt(39_980).toFloat(); val y=random.nextInt(39_980).toFloat()
                    val pressure=.2f+random.nextFloat()*.8f
                    StrokeRecord("s$i","l${i%10}",listOf(RawStylusPoint(x,y,i.toLong(),pressure,.3f,.12f,StylusToolType.STYLUS),
                        RawStylusPoint(x+5,y+2,i+1L,.6f,.1f,.3f,StylusToolType.STYLUS)),
                        listOf(Vec2(x,y),Vec2(x+5,y+2)),style,isVector=true,vectorWidths=listOf(2f+pressure,4f),createdAtMs=i.toLong())
                })
            }
        }
        val elapsed=(System.nanoTime()-start)/1e9
        val reopenStart=System.nanoTime()
        DiskVectorStrokeStore.open(file,diskBudget=16L shl 30).use { store ->
            val reopen=(System.nanoTime()-reopenStart)/1e6
            val samples=LongArray(1000)
            var decoded=0L
            repeat(samples.size) { i ->
                val x=random.nextInt(39_488); val y=random.nextInt(39_488)
                val box=DiskVectorStrokeStore.Box(x,y,x+511,y+511)
                val layer="l${i%10}"
                val t=System.nanoTime()
                var token: DiskVectorStrokeStore.PageToken?=null
                do {
                    val page=store.read(layer,box,token)
                    decoded+=page.records.size
                    token=page.next
                } while(token!=null)
                samples[i]=System.nanoTime()-t
            }
            samples.sort()
            assertTrue(decoded>0)
            println("distinct=$count bytes=${file.length()} write_s=$elapsed reopen_ms=$reopen query512_p50_ms=${samples[499]/1e6} p95_ms=${samples[949]/1e6} decoded=$decoded")
        }
    }
}
