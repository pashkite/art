package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.VectorRecordCodec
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

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [35])
class DiskVectorStrokeStoreTest {
    @get:Rule val folder=TemporaryFolder()
    private val style=StrokeStyle("round",BrushType.ROUND_BRUSH,colorArgb=0xff123456,sizePx=5f)
    private fun record(i: Int,x: Float,y: Float,layer: String="v")=StrokeRecord(
        "stroke-$i",layer,listOf(RawStylusPoint(x,y,i.toLong(),.42f,.18f,.1f,StylusToolType.STYLUS),
            RawStylusPoint(x+5,y+2,i+1L,.85f,.32f,.05f,StylusToolType.STYLUS)),
        listOf(Vec2(x,y),Vec2(x+5,y+2)),style,isVector=true,vectorWidths=listOf(2f,4f),createdAtMs=i.toLong())
    private fun collect(s: DiskVectorStrokeStore,layer: String,box: DiskVectorStrokeStore.Box?=null): List<StrokeRecord> {
        val all=mutableListOf<StrokeRecord>()
        var token: DiskVectorStrokeStore.PageToken?=null
        do {
            val page=s.read(layer,box,token)
            assertTrue(page.records.size<=128)
            all+=page.records; token=page.next
        } while(token!=null)
        return all
    }

    @Test fun actualDistinctRecordsAccuratePagedSpatialQueryAcrossGridEdgesAndReopen() {
        val file=File(folder.root,"test.avdb")
        val random=Random(43)
        val strokes=List(6000) { i ->
            record(i,random.nextInt(-200,40_000).toFloat(),random.nextInt(-200,40_000).toFloat(),if(i%3==0) "a" else "v")
        }+listOf(record(7001,255f,255f),record(7002,-257f,-257f),
            record(7003,-10_000f,-10_000f).copy(renderedPoints=listOf(Vec2(-10_000f,-10_000f),Vec2(39_000f,39_000f))),
            record(7004,0f,0f).copy(renderedPoints=emptyList()))
        DiskVectorStrokeStore.create(file).use { s ->
            strokes.chunked(256).forEach(s::append)
            assertEquals(strokes.filter { it.layerId=="v" },collect(s,"v"))
        }
        DiskVectorStrokeStore.open(file).use { s ->
            for (box in listOf(DiskVectorStrokeStore.Box(-260,-260,-249,-249),
                DiskVectorStrokeStore.Box(256,256,258,258), DiskVectorStrokeStore.Box(0,0,512,512),
                DiskVectorStrokeStore.Box(0,0,40_000,40_000),DiskVectorStrokeStore.Box(39_200,39_200,39_999,39_999))) {
                val expected=strokes.filter { r ->
                    r.layerId=="v" && (r.renderedPoints.isEmpty() || (r.renderedPoints.minOf{it.x}<=box.right &&
                        r.renderedPoints.maxOf{it.x}>=box.left && r.renderedPoints.minOf{it.y}<=box.bottom &&
                        r.renderedPoints.maxOf{it.y}>=box.top))
                }
                assertEquals(expected,collect(s,"v",box))
            }
        }
    }

    @Test fun mutationInvalidatesPageAndDuplicateBatchRollsBackAtomically() {
        val file=File(folder.root,"test.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            val records=List(200) { record(it,it.toFloat(),4f) }
            s.append(records)
            val token=checkNotNull(s.read("v").next)
            assertTrue(runCatching { s.append(listOf(record(400,10f,10f),records.first())) }.isFailure)
            assertEquals(records,collect(s,"v"))
            assertEquals(records.drop(128),s.read("v",token=token).records)
            val replacement=records[10].copy(renderedPoints=listOf(Vec2(10_000f,10_000f)))
            s.replace(replacement)
            assertTrue(runCatching { s.read("v",token=token) }.isFailure)
            assertEquals(replacement,collect(s,"v")[10])
            assertEquals(listOf(replacement),collect(s,"v",DiskVectorStrokeStore.Box(9999,9999,10001,10001)))
            s.remove(replacement.strokeId)
            assertTrue(collect(s,"v").none { it.strokeId==replacement.strokeId })
        }
        DiskVectorStrokeStore.open(file).use { s -> assertEquals(199,collect(s,"v").size) }
    }

    @Test fun recordBudgetRejectsOversizedStrokeWithoutPartialBatch() {
        val file=File(folder.root,"test.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            val large=record(2,1f,2f).copy(renderedPoints=List(50_000) { Vec2(it.toFloat(),it.toFloat()) })
            assertTrue(runCatching { s.append(listOf(record(1,0f,0f),large)) }.isFailure)
            assertTrue(collect(s,"v").isEmpty())
        }
    }
}
