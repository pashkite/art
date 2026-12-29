package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.DiskVectorStrokeStore
import com.pashkite.artium.core.drawing.vector.VectorRecordCodec
import com.pashkite.artium.core.drawing.layer.MixedOrdering as M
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

    @Test fun decodeMemoIsRevisionBoundAndDoesNotChangePageOrderOrBudget() {
        val file=File(folder.root,"memo.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            val records=List(200) { record(it,250f,250f) }
            s.append(records)
            val memo=s.newDecodeMemo()
            val first=s.read("v",memo=memo)
            assertEquals(records.take(128),first.records)
            assertEquals(128,memo.decoded)
            val next=s.read("v",token=first.next,memo=memo)
            assertEquals(records.drop(128),next.records)
            val localized=s.read("v",DiskVectorStrokeStore.Box(240,240,270,270),memo=memo)
            assertEquals(first.records,localized.records)
            assertEquals(200,memo.decoded)
            assertEquals(128,memo.reused)
            assertEquals(200,memo.size)
            assertTrue(memo.retainedBytes in 1..4*1024*1024)
            val disabled=s.newDecodeMemo(0)
            assertEquals(first.records,s.read("v",memo=disabled).records)
            assertEquals(0,disabled.size)
            assertEquals(0,disabled.retainedBytes)
            val one=s.newDecodeMemo(VectorRecordCodec.encode(records.first()).rawBytes)
            assertEquals(first.records,s.read("v",memo=one).records)
            assertEquals(1,one.size)
            s.replace(records.first().copy(style=style.copy(colorArgb=0xff445566)))
            assertTrue(runCatching { s.read("v",memo=memo) }.isFailure)
            assertEquals(0xff445566L,s.read("v").records.first().style.colorArgb)
        }
        DiskVectorStrokeStore.open(file).use { s ->
            val earlier=s.newDecodeMemo()
            DiskVectorStrokeStore.create(File(folder.root,"other.avdb")).use { other ->
                assertTrue(runCatching { other.read("v",memo=earlier) }.isFailure)
            }
        }
    }

    @Test fun preparedAppendMatchesLegacyCellsRowsAndRollbackWithNullBounds() {
        val rows=List(420) { i -> record(i,(i%19)*241f-300,(i%17)*253f-200,if(i%3==0) "quoted ' 층" else "v") }+
            listOf(record(1000,1f,2f).copy(renderedPoints=emptyList()),
                   record(1001,-10_000f,-10_000f).copy(renderedPoints=listOf(Vec2(-10_000f,-10_000f),Vec2(39_000f,39_000f))))
        val oldPath=File(folder.root,"legacy-writes.avdb")
        val fastPath=File(folder.root,"prepared-writes.avdb")
        for((path,prepared) in listOf(oldPath to false,fastPath to true)) {
            DiskVectorStrokeStore.create(path).use { store ->
                rows.chunked(128).forEach { store.append(it,preparedWrites=prepared) }
                val token=checkNotNull(store.read("v").next)
                assertTrue(runCatching {
                    store.append(listOf(record(1002,5f,5f),rows.first()),preparedWrites=prepared)
                }.isFailure)
                assertEquals(rows.filter { it.layerId=="v" },collect(store,"v"))
                assertEquals(collect(store,"v").drop(128).take(128),store.read("v",token=token).records)
            }
        }
        DiskVectorStrokeStore.open(oldPath).use { old ->
            DiskVectorStrokeStore.open(fastPath).use { fast ->
                for(layer in listOf("v","quoted ' 층")) for(box in listOf(null,
                    DiskVectorStrokeStore.Box(-257,-257,256,256),DiskVectorStrokeStore.Box(245,245,512,512),
                    DiskVectorStrokeStore.Box(0,0,40_000,40_000))) {
                    assertEquals(collect(old,layer,box),collect(fast,layer,box))
                }
            }
        }
    }

    @Test fun coldPagePlanMatchesLegacyPagesAndRejectsStaleOrOverflow() {
        val file=File(folder.root,"cold-plan.avdb")
        val records=List(640) { i ->
            record(i,230f+(i%31)*5,240f+(i%13)*5,if(i%7==0) "other" else "v")
        }
        DiskVectorStrokeStore.create(file,lineartOnly=true,compactPayload=true).use { s ->
            records.chunked(128).forEach(s::append)
            val box=DiskVectorStrokeStore.Box(250,250,320,280)
            val expected=collect(s,"v",box)
            fun collectMode(reuse:Boolean):List<StrokeRecord>{
                val all=ArrayList<StrokeRecord>();var token:DiskVectorStrokeStore.PageToken?=null
                do {val page=s.read("v",box,token,reuseCompactDecoder=reuse);all+=page.records;token=page.next}while(token!=null)
                return all
            }
            assertEquals(expected,collectMode(false));assertEquals(expected,collectMode(true))
            assertTrue(expected.size>128)
            assertNull(s.planColdPages("v",box,rowLimit=128))
            val plan=checkNotNull(s.planColdPages("v",box))
            assertEquals(expected.size,plan.size)
            val memo=s.newDecodeMemo()
            val all=mutableListOf<StrokeRecord>()
            var token:DiskVectorStrokeStore.PageToken?=null
            do {
                val page=s.readPlanned(plan,token,memo,pageByteBudget=VectorRecordCodec.MAX_RAW)
                assertTrue(page.records.size<=128)
                all+=page.records;token=page.next
            } while(token!=null)
            assertEquals(expected,all)
            val slow=ArrayList<StrokeRecord>();var slowToken:DiskVectorStrokeStore.PageToken?=null
            do {val page=s.readPlanned(plan,slowToken,reuseCompactDecoder=false);slow+=page.records;slowToken=page.next}while(slowToken!=null)
            assertEquals(expected,slow)
            assertEquals(expected.size,memo.decoded)
            val empty=checkNotNull(s.planColdPages("empty",box))
            assertEquals(0,empty.size);assertTrue(s.readPlanned(empty).records.isEmpty())
            var calls=0
            assertThrows(java.util.concurrent.CancellationException::class.java) {
                s.planColdPages("v",box,{++calls<5})
            }
            val first=s.readPlanned(plan)
            val otherBox=DiskVectorStrokeStore.Box(0,0,1024,1024)
            val otherToken=checkNotNull(s.read("v",otherBox).next)
            assertThrows(IllegalArgumentException::class.java) { s.readPlanned(plan,otherToken) }
            DiskVectorStrokeStore.create(File(folder.root,"unrelated.avdb"),lineartOnly=true).use { other ->
                assertThrows(IllegalArgumentException::class.java) { other.readPlanned(plan) }
            }
            s.append(listOf(record(1000,260f,260f)))
            assertThrows(IllegalArgumentException::class.java) { s.readPlanned(plan,first.next) }
            assertEquals(collect(s,"v",box).size,checkNotNull(s.planColdPages("v",box)).size)
        }
    }

    @Test fun memoRetentionCapsEntryCountAcrossManyPages() {
        val file=File(folder.root,"memo-limit.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            val records=List(1100) { record(it,250f,250f) }
            records.chunked(512).forEach(s::append)
            val memo=s.newDecodeMemo(8*1024*1024)
            var token:DiskVectorStrokeStore.PageToken?=null
            var offset=0
            do {
                val page=s.read("v",token=token,memo=memo)
                assertEquals(records.drop(offset).take(page.records.size),page.records)
                offset+=page.records.size
                token=page.next
            } while(token!=null)
            assertEquals(1100,offset)
            assertEquals(1024,memo.size)
            assertEquals(1100,memo.decoded)
            assertTrue(memo.retainedBytes in 1..8*1024*1024)
        }
    }

    @Test fun batchedSpatialAdmissionMatchesPagedReadsAcrossLayersAndEdits() {
        val file=File(folder.root,"admission.avdb")
        val ids=(0..143).map { "layer-$it" }.toSet()+setOf("quoted ' 층","long","empty")
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { s ->
            val records=(0..143).map { i ->
                record(i,if(i%3==0) 255f else if(i%3==1) 39_500f else -257f,
                    if(i%3==0) 256f else if(i%3==1) 39_500f else -257f,"layer-$i")
            }+listOf(record(200,256f,256f,"quoted ' 층"),
                record(201,-500f,-500f,"long").copy(renderedPoints=listOf(Vec2(-500f,-500f),Vec2(39_990f,39_990f))))
            s.append(records)
            val boxes=listOf(DiskVectorStrokeStore.Box(-300,-300,-200,-200),
                DiskVectorStrokeStore.Box(250,250,265,265),
                DiskVectorStrokeStore.Box(39_400,39_400,39_999,39_999),
                DiskVectorStrokeStore.Box(1200,1200,1250,1250))
            fun verify() {
                for(box in boxes) {
                    val expected=ids.filter { s.read(it,box).records.isNotEmpty() }.toSet()
                    assertEquals(expected,s.layersWithCandidates(ids,box))
                }
            }
            verify()
            val first=records.first()
            s.replace(first.copy(layerId="empty",renderedPoints=listOf(Vec2(39_900f,39_900f))))
            s.remove("stroke-201")
            verify()
            assertTrue(s.undo()); verify()
            assertTrue(s.undo()); verify()
            assertTrue(s.redo()); verify()
            assertNull(s.layersWithCandidates(ids,DiskVectorStrokeStore.Box(0,0,40_000,40_000)))
            assertEquals(emptySet<String>(),s.layersWithCandidates(emptySet(),boxes.first()))
            var checks=0
            assertTrue(runCatching { s.layersWithCandidates(ids,boxes.first()) { ++checks<2 } }.exceptionOrNull()
                is java.util.concurrent.CancellationException)
            verify()
        }
    }

    @Test fun recordBudgetRejectsOversizedStrokeWithoutPartialBatch() {
        val file=File(folder.root,"test.avdb")
        DiskVectorStrokeStore.create(file).use { s ->
            val large=record(2,1f,2f).copy(renderedPoints=List(50_000) { Vec2(it.toFloat(),it.toFloat()) })
            assertTrue(runCatching { s.append(listOf(record(1,0f,0f),large)) }.isFailure)
            assertTrue(collect(s,"v").isEmpty())
        }
    }
    @Test fun durableUndoRedoPreservesOrderSpatialIndexAndForkAcrossReopen() {
        val file=File(folder.root,"history.avdb")
        val a=record(1,70f,70f);val b=record(2,80f,80f);val c=record(3,90f,90f)
        val moved=b.copy(layerId="other",renderedPoints=listOf(Vec2(39_000f,39_000f),Vec2(39_010f,39_010f)))
        fun open()=DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true)
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { s ->
            assertFalse(s.undo()); assertFalse(s.redo())
            s.append(listOf(a,b,c))
            s.remove(b.strokeId)
            assertEquals(listOf(a,c),collect(s,"v"))
            assertTrue(s.undo())
            assertEquals(listOf(a,b,c),collect(s,"v"))
        }
        open().use { s ->
            assertTrue(s.redo())
            assertEquals(listOf(a,c),collect(s,"v"))
            assertTrue(s.undo())
            s.replace(moved) // fork old removal redo
            assertFalse(s.redo())
            assertEquals(listOf(a,c),collect(s,"v"))
            assertEquals(listOf(moved),collect(s,"other",DiskVectorStrokeStore.Box(38_990,38_990,39_020,39_020)))
            assertTrue(s.undo())
            assertEquals(listOf(a,b,c),collect(s,"v"))
            assertTrue(collect(s,"other").isEmpty())
            val revision=s.currentRevision()
            assertTrue(runCatching { s.append(listOf(record(4,0f,0f),a)) }.isFailure)
            assertEquals(revision,s.currentRevision())
            assertEquals(listOf(a,b,c),collect(s,"v"))
            assertTrue(s.redo()) // failed edit must not discard redo
            assertEquals(listOf(moved),collect(s,"other"))
            assertTrue(s.undo())
            assertTrue(s.undo()) // undo entire original 3-record append
            assertTrue(collect(s,"v").isEmpty())
            assertFalse(s.undo())
        }
        open().use { s ->
            assertTrue(s.redo())
            assertEquals(listOf(a,b,c),collect(s,"v"))
            assertTrue(s.redo())
            assertEquals(listOf(a,c),collect(s,"v"))
            assertEquals(listOf(moved),collect(s,"other"))
            s.append(listOf(record(5,100f,100f)))
            assertEquals(listOf(a,c,record(5,100f,100f)),collect(s,"v"))
        }
        // Older clients and ordinary mode must not accidentally open this private format.
        assertTrue(runCatching { DiskVectorStrokeStore.open(file,lineartOnly=true) }.isFailure)
    }

    @Test fun historyPrunesOnlyOldestActionsAndDoesNotDeleteArt() {
        val file=File(folder.root,"bounded.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { s ->
            for(i in 0..129) s.append(listOf(record(i,i.toFloat(),0f)))
            repeat(128) { assertTrue(s.undo()) }
            assertFalse(s.undo())
            assertEquals(listOf(record(0,0f,0f),record(1,1f,0f)),collect(s,"v"))
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { s ->
            repeat(128) { assertTrue(s.redo()) }
            assertFalse(s.redo())
            assertEquals(List(130) { record(it,it.toFloat(),0f) },collect(s,"v"))
        }
    }

    @Test fun corruptHistoryTargetRollsBackActiveStrokeAndCursor() {
        val file=File(folder.root,"corrupt.avdb")
        val a=record(1,70f,70f)
        val b=a.copy(renderedPoints=listOf(Vec2(200f,200f),Vec2(210f,210f)))
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use {
            it.append(listOf(a));it.replace(b)
        }
        // Damage only the stored predecessor in this disposable test file.
        android.database.sqlite.SQLiteDatabase.openDatabase(file.absolutePath,null,
            android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("UPDATE vector_history_steps SET before_payload=zeroblob(14) WHERE action=2")
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { s ->
            val revision=s.currentRevision()
            repeat(2) {
                assertTrue(runCatching { s.undo() }.isFailure)
                assertEquals(revision,s.currentRevision())
                assertEquals(listOf(b),collect(s,"v"))
                assertFalse(s.redo())
            }
        }
    }

    @Test fun viewportFirstMatchesLegacyAcrossReopenEditsAndLongCells() {
        val file=File(folder.root,"viewport-index.avdb")
        val ids=(0 until 220).map { "v$it" }.toSet()
        val rows=List(200) { i->record(i,if(i%13==0) 250f else 5000f+i*30,250f,"v$i") }
        val unknown=record(2000,0f,0f,"v201").copy(
            renderedPoints=listOf(Vec2(-131_000f,-131_000f),Vec2(131_000f,131_000f)))
        val box=DiskVectorStrokeStore.Box(240,240,270,270)
        fun equal(s:DiskVectorStrokeStore) {
            val expected=s.layersWithCandidates(ids,box,useViewportIndex=false)
            assertEquals(expected,s.layersWithCandidates(ids,box))
            assertTrue(s.lastViewportFirst)
            assertTrue("v201" in expected.orEmpty())
        }
        DiskVectorStrokeStore.create(file,lineartOnly=true,historyEnabled=true).use { s ->
            assertTrue(s.viewportIndexed);s.append(rows+unknown);equal(s)
            s.replace(rows[0].copy(layerId="v202"));equal(s)
            assertTrue(s.undo());equal(s)
            assertTrue(s.redo());equal(s)
            s.remove(rows[13].strokeId);equal(s)
            assertTrue(s.undo());equal(s)
            assertTrue(runCatching { s.layersWithCandidates(ids,box) { false } }.exceptionOrNull()
                is java.util.concurrent.CancellationException)
        }
        DiskVectorStrokeStore.open(file,lineartOnly=true,historyEnabled=true).use { s ->
            assertTrue(s.viewportIndexed);equal(s)
        }
        val legacy=File(folder.root,"legacy.avdb")
        DiskVectorStrokeStore.create(legacy,lineartOnly=true,viewportIndex=false).use { s ->
            s.append(rows+unknown);assertFalse(s.viewportIndexed)
        }
        DiskVectorStrokeStore.open(legacy,lineartOnly=true).use { s ->
            assertFalse(s.viewportIndexed)
            assertEquals(s.layersWithCandidates(ids,box,useViewportIndex=false),s.layersWithCandidates(ids,box))
            assertFalse(s.lastViewportFirst)
        }
    }

    @Test fun crowdedViewportIndexFallsBackWithoutDroppingCandidates() {
        val file=File(folder.root,"crowded.avdb")
        DiskVectorStrokeStore.create(file,lineartOnly=true).use { s ->
            // One layer deliberately exceeds the raw-row admission cap; another
            // matching layer must survive the fallback, along with empty IDs.
            (0 until 16_400).chunked(256).forEach { batch ->
                s.append(batch.map { record(it,20f,20f,"dense") })
            }
            s.append(listOf(record(20_000,21f,20f,"other")))
            val ids=(0 until 150).map { "empty$it" }.toSet()+setOf("dense","other")
            val box=DiskVectorStrokeStore.Box(0,0,100,100)
            assertEquals(setOf("dense","other"),s.layersWithCandidates(ids,box))
            assertFalse(s.lastViewportFirst)
            val fallback=s.layerAdmission(ids,box,withBounds=true)!!
            assertEquals(setOf("dense","other"),fallback.candidates)
            assertTrue(fallback.paintedBounds.isEmpty())
            assertFalse(s.lastViewportFirst)

        }
    }

    @Test fun boundVectorReceiptAtomicallyFollowsEditHistoryAndReopenWithoutMigratingOldFile() {
        val id=java.util.UUID.randomUUID()
        val path=File(folder.root,"receipt.avdb")
        val row=record(1,100f,120f)
        val a=java.util.UUID.randomUUID();val b=java.util.UUID.randomUUID();val c=java.util.UUID.randomUUID()
        val changed=java.util.UUID.randomUUID();val removed=java.util.UUID.randomUUID()
        var final:DiskVectorStrokeStore.CommitReceipt?=null
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
            val created=checkNotNull(store.commitReceipt())
            assertEquals(0L,created.sequence)
            assertFalse(store.undo(a));assertEquals(created,store.commitReceipt())
            store.append(listOf(row),a)
            assertEquals(DiskVectorStrokeStore.CommitReceipt(1L,a),store.commitReceipt())
            // Failed duplicate must roll back stroke history and durable receipt.
            assertTrue(runCatching { store.append(listOf(row),b) }.isFailure)
            assertEquals(DiskVectorStrokeStore.CommitReceipt(1L,a),store.commitReceipt())
            assertTrue(store.undo(b));assertEquals(DiskVectorStrokeStore.CommitReceipt(2L,b),store.commitReceipt())
            assertTrue(store.redo(c));assertEquals(DiskVectorStrokeStore.CommitReceipt(3L,c),store.commitReceipt())
            assertFalse(store.redo());assertEquals(DiskVectorStrokeStore.CommitReceipt(3L,c),store.commitReceipt())
            store.replace(row.copy(style=row.style.copy(colorArgb=0xff224466)),changed)
            assertEquals(DiskVectorStrokeStore.CommitReceipt(4L,changed),store.commitReceipt())
            store.remove(row.strokeId,removed)
            final=DiskVectorStrokeStore.CommitReceipt(5L,removed)
            assertEquals(final,store.commitReceipt())
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
            assertEquals(final,store.commitReceipt());assertTrue(collect(store,"v").isEmpty())
            val previous=checkNotNull(store.commitReceipt())
            assertTrue(runCatching { store.undo(previous.nonce) }.isFailure)
            assertEquals(previous,store.commitReceipt())
            assertTrue(store.undo());assertEquals(6L,store.commitReceipt()!!.sequence)
            assertEquals(1,collect(store,"v").size)
        }
        // Simulate a prior bound edition in this test fixture only. Missing
        // receipt is a legacy capability, never migrated on open.
        android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE mixed_commit_receipt")
            it.execSQL("PRAGMA application_id=1096173618") // 0x41564832, old AVH2
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
            assertNull(store.commitReceipt())
            assertTrue(runCatching { store.append(listOf(record(2,200f,220f)),a) }.isFailure)
            store.append(listOf(record(2,200f,220f)))
            assertNull(store.commitReceipt());assertEquals(2,collect(store,"v").size)
        }
        val missing=File(folder.root,"missing-receipt.avdb")
        DiskVectorStrokeStore.create(missing,lineartOnly=true,historyEnabled=true,boundIdentity=id).close()
        android.database.sqlite.SQLiteDatabase.openDatabase(missing.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE mixed_commit_receipt")
        }
        val missingBytes=missing.readBytes()
        assertTrue(runCatching { DiskVectorStrokeStore.open(missing,lineartOnly=true,historyEnabled=true,boundIdentity=id).close() }.isFailure)
        assertArrayEquals(missingBytes,missing.readBytes())
        val corrupt=File(folder.root,"corrupt-receipt.avdb")
        DiskVectorStrokeStore.create(corrupt,lineartOnly=true,historyEnabled=true,boundIdentity=id).close()
        android.database.sqlite.SQLiteDatabase.openDatabase(corrupt.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("UPDATE mixed_commit_receipt SET nonce='bad'")
        }
        val raw=corrupt.readBytes()
        assertTrue(runCatching { DiskVectorStrokeStore.inspectBoundIdentity(corrupt) }.isFailure)
        assertTrue(runCatching { DiskVectorStrokeStore.open(corrupt,lineartOnly=true,historyEnabled=true,boundIdentity=id).close() }.isFailure)
        assertArrayEquals(raw,corrupt.readBytes())
    }


    @Test fun avh4OrderedLinkIsAtomicRequiresProofAndChecksExactHistoryTarget() {
        val path=File(folder.root,"ordered.avdb");val id=java.util.UUID.randomUUID()
        fun open(create:Boolean=false)=if(create) DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,
            boundIdentity=id,orderedReceipts=true) else DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,
            boundIdentity=id,orderedReceipts=true)
        val other=M.Receipt(1,java.util.UUID.randomUUID())
        val row=record(1,100f,120f)
        lateinit var final:DiskVectorStrokeStore.OrderedState
        open(true).use { store ->
            val initial=store.orderedState()
            assertNull(initial.event);assertEquals(0L,initial.stamp.local.sequence)
            assertTrue(runCatching { store.append(listOf(row)) }.isFailure)
            assertEquals(initial,store.orderedState())
            store.append(listOf(row),counterpart=other)
            val first=store.orderedState()
            assertEquals(first,store.committedOrderedState())
            assertEquals(1L,first.event!!.link.ordinal);assertEquals(other,first.event.link.other)
            assertEquals(0,first.event.kind)
            assertTrue(runCatching { store.append(listOf(row),counterpart=other) }.isFailure)
            assertEquals(first,store.orderedState());assertEquals(listOf(row),collect(store,"v"))
            assertTrue(runCatching { store.undo(counterpart=other,expectedHistoryAction=first.event.historyAction+1) }.isFailure)
            assertEquals(first,store.orderedState())
            assertTrue(runCatching { store.undo(counterpart=other) }.isFailure)
            assertEquals(first,store.orderedState())
            val newer=M.Receipt(5,java.util.UUID.randomUUID())
            assertEquals(first.event.historyAction,store.orderedHistoryTarget(false))
            assertTrue(store.undo(counterpart=newer,expectedHistoryAction=first.event.historyAction))
            val undone=store.orderedState()
            assertEquals(undone,store.committedOrderedState())
            assertEquals(6L,undone.event!!.link.ordinal);assertEquals(1,undone.event.kind)
            assertTrue(collect(store,"v").isEmpty())
            assertTrue(runCatching { store.redo(counterpart=other,expectedHistoryAction=first.event.historyAction) }.isFailure)
            assertEquals(undone,store.orderedState())
            assertTrue(store.redo(counterpart=newer,expectedHistoryAction=first.event.historyAction))
            assertEquals(listOf(row),collect(store,"v"))
            val changed=row.copy(style=row.style.copy(colorArgb=0xff778899))
            store.replace(changed,counterpart=newer)
            assertEquals(listOf(changed),collect(store,"v"))
            store.remove(row.strokeId,counterpart=newer)
            final=store.orderedState()
            assertEquals(final,store.committedOrderedState())
            assertEquals(9L,final.event!!.link.ordinal)
            assertEquals(5L,final.stamp.local.sequence)
            assertTrue(collect(store,"v").isEmpty())
        }
        val bytes=path.readBytes()
        assertTrue(runCatching { DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id).close() }.isFailure)
        assertTrue(runCatching { DiskVectorStrokeStore.inspectBoundIdentity(path) }.isFailure)
        assertArrayEquals(bytes,path.readBytes())
        assertEquals(id,DiskVectorStrokeStore.inspectBoundIdentity(path,requireReceipt=true,orderedReceipts=true))
        open().use { store -> assertEquals(final,store.orderedState());assertTrue(collect(store,"v").isEmpty()) }
        // Missing ordered link is not an AVH3 migration; read-only failure.
        android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DELETE FROM mixed_ordered_link")
        }
        val corrupt=path.readBytes()
        assertTrue(runCatching { open().close() }.isFailure)
        assertArrayEquals(corrupt,path.readBytes())
        val legacy=File(folder.root,"avh3.avdb")
        DiskVectorStrokeStore.create(legacy,lineartOnly=true,historyEnabled=true,boundIdentity=id).use { store ->
            assertTrue(runCatching { store.append(listOf(row),counterpart=other) }.isFailure)
            assertEquals(0L,store.commitReceipt()!!.sequence)
            store.append(listOf(row))
            assertEquals(1L,store.commitReceipt()!!.sequence)
        }
        assertTrue(runCatching { DiskVectorStrokeStore.open(legacy,lineartOnly=true,historyEnabled=true,boundIdentity=id,orderedReceipts=true).close() }.isFailure)
    }

    @Test fun atp4Avh4ActualPairExactHistoryRecoveryAndLegacyRejection() {
        val rasterPath=File(folder.root,"ordered-paint.atj")
        val vectorPath=File(folder.root,"ordered-ink.avdb")
        val rid=java.util.UUID.randomUUID();val vid=java.util.UUID.randomUUID()
        fun raster(create:Boolean=false,fast:Boolean=true)=com.pashkite.artium.core.drawing.layer.SparseTileJournal.open(
            rasterPath,40_000,40_000,premultiplied=true,boundIdentity=rid,createBound=create,receiptEnabled=true,
            orderedReceipts=true,recoveryIndex=fast,recoveryIndexMinBytes=0)
        fun vector(create:Boolean=false)=if(create) DiskVectorStrokeStore.create(vectorPath,lineartOnly=true,historyEnabled=true,
            boundIdentity=vid,orderedReceipts=true) else DiskVectorStrokeStore.open(vectorPath,lineartOnly=true,historyEnabled=true,
            boundIdentity=vid,orderedReceipts=true)
        val key=com.pashkite.artium.core.drawing.layer.SparseTileJournal.Key(0,0,0)
        fun tile(c:Int)=com.pashkite.artium.core.drawing.layer.SparseTileJournal.Edit(key,
            IntArray(com.pashkite.artium.core.drawing.layer.SparseTileJournal.PIXELS){c})
        val row=record(1,100f,120f)
        var firstRasterOffset=0L
        lateinit var olderRaster:ByteArray
        raster(true).use { r -> vector(true).use { v ->
            assertTrue(runCatching { r.commit(listOf(tile(-1)),counterpart=v.orderedState().stamp.local) }.isFailure)
            r.addLayer("Paint")
            assertNull(r.orderedHistoryTarget(false));assertFalse(r.canUndo)
            assertEquals(0L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            assertTrue(runCatching { r.commit(listOf(tile(-1))) }.isFailure)
            val oldVector=v.orderedState().stamp.local
            r.commit(listOf(tile(-1)),counterpart=oldVector)
            firstRasterOffset=r.orderedHistoryTarget(false)!!
            assertEquals(firstRasterOffset,r.lastOrderedEvent()!!.historyOffset)
            assertEquals(1L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            olderRaster=rasterPath.readBytes()
            v.append(listOf(row),counterpart=r.orderedState().local)
            assertEquals(2L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            val before=r.bytesOnDisk;val stamp=r.orderedState()
            assertTrue(runCatching { r.undo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=firstRasterOffset+1) }.isFailure)
            assertEquals(before,r.bytesOnDisk);assertEquals(stamp,r.orderedState())
            assertTrue(r.undo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=firstRasterOffset))
            assertEquals(3L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            assertNull(r.orderedHistoryTarget(false));assertFalse(r.canUndo)
            assertEquals(1,r.lastOrderedEvent()!!.kind)
            assertTrue(runCatching { r.redo(counterpart=oldVector,expectedHistoryOffset=firstRasterOffset) }.isFailure)
            assertTrue(r.redo(counterpart=v.orderedState().stamp.local,expectedHistoryOffset=firstRasterOffset))
            assertEquals(4L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            val result=IntArray(1);r.readRegion(0,0,0,1,1,result);assertEquals(-1,result[0])
        } }
        val prefix=rasterPath.readBytes()
        val index=File(rasterPath.parentFile,rasterPath.name+".recovery-v1")
        val indexBytes=index.readBytes()
        assertTrue(runCatching { com.pashkite.artium.core.drawing.layer.SparseTileJournal.open(rasterPath,40_000,40_000,
            premultiplied=true,boundIdentity=rid,receiptEnabled=true).close() }.isFailure)
        assertArrayEquals(prefix,rasterPath.readBytes())
        raster().use { r -> vector().use { v ->
            assertEquals(prefix.size.toLong(),r.recoveredPrefixBytes)
            assertEquals(4L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            assertEquals(firstRasterOffset,r.lastOrderedEvent()!!.historyOffset)
            assertEquals(2,r.lastOrderedEvent()!!.kind)
            v.undo(counterpart=r.orderedState().local,expectedHistoryAction=v.orderedHistoryTarget(false))
            r.commit(listOf(tile(0xff123456.toInt())),counterpart=v.orderedState().stamp.local)
            assertEquals(6L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            r.abandonRecoveryIndexWrite()
        } }
        assertArrayEquals(indexBytes,index.readBytes())
        raster().use { r -> vector().use { v ->
            assertEquals(prefix.size.toLong(),r.recoveredPrefixBytes)
            assertEquals(6L,M.validatePair(r.orderedState(),v.orderedState().stamp))
            val result=IntArray(1);r.readRegion(0,0,0,1,1,result);assertEquals(0xff123456.toInt(),result[0])
            assertTrue(v.read("v").records.isEmpty())
        } }
        // A corrupted index falls back to full source validation.
        index.writeBytes(byteArrayOf(1,2,3))
        raster().use { r -> vector().use { v ->
            assertEquals(0L,r.recoveredPrefixBytes)
            assertEquals(6L,M.validatePair(r.orderedState(),v.orderedState().stamp))
        } }
        // An older raster file with the newer vector receipt is not an ordered pair.
        rasterPath.writeBytes(olderRaster)
        raster(fast=false).use { r -> vector().use { v ->
            assertTrue(runCatching { M.validatePair(r.orderedState(),v.orderedState().stamp) }.isFailure)
        } }
    }
    @Test fun atp4BootstrapRecoveryIndexDoesNotExposeUndo() {
        val path=File(folder.root,"bootstrap.atj");val id=java.util.UUID.randomUUID()
        fun open(create:Boolean=false)=com.pashkite.artium.core.drawing.layer.SparseTileJournal.open(path,40000,40000,
            premultiplied=true,boundIdentity=id,createBound=create,receiptEnabled=true,orderedReceipts=true,
            recoveryIndex=true,recoveryIndexMinBytes=0)
        open(true).use { r->r.addLayer("Paint");assertFalse(r.canUndo) }
        open().use { r->
            assertEquals(path.length(),r.recoveredPrefixBytes);assertFalse(r.canUndo)
            assertNull(r.orderedState().link);assertEquals(1L,r.orderedState().local.sequence)
            assertEquals(listOf("Paint"),r.layers().map { it.name })
        }
    }

    @Test fun compactLineartModeIsExplicitAndRoundTripsRealPagesWithoutMigration() {
        val path=File(folder.root,"compact.avdb");val legacy=File(folder.root,"legacy.avdb")
        val rows=List(180){i->record(i,(i*13%800).toFloat(),(i*7%700).toFloat())}
        DiskVectorStrokeStore.create(path,lineartOnly=true,compactPayload=true).use{s->
            s.append(rows);assertEquals(rows,collect(s,"v"))
        }
        DiskVectorStrokeStore.create(legacy,lineartOnly=true).use{s->s.append(rows)}
        val before=path.readBytes();val old=legacy.readBytes()
        assertTrue(runCatching{DiskVectorStrokeStore.open(path,lineartOnly=true).close()}.isFailure)
        assertTrue(runCatching{DiskVectorStrokeStore.open(legacy,lineartOnly=true,compactPayload=true).close()}.isFailure)
        assertArrayEquals(before,path.readBytes());assertArrayEquals(old,legacy.readBytes())
        assertTrue(runCatching{DiskVectorStrokeStore.create(File(folder.root,"bad.avdb"),
            lineartOnly=true,historyEnabled=true,compactPayload=true).close()}.isFailure)
        DiskVectorStrokeStore.open(path,lineartOnly=true,compactPayload=true).use{s->
            assertEquals(rows,collect(s,"v"))
            val r=rows[0].copy(renderedPoints=listOf(Vec2(300f,200f),Vec2(301f,201f)))
            s.replace(r);s.remove(rows[1].strokeId)
            assertEquals(listOf(r)+rows.drop(2),collect(s,"v"))
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,compactPayload=true).use{s->assertEquals(179,collect(s,"v").size)}
    }

    @Test fun compactStoreRetainsLegacyFallbackWithoutChangingMode() {
        val path=File(folder.root,"compact-mixed.avdb")
        val first=record(1,10f,20f)
        val points=List(2000){i->RawStylusPoint(20f+i*.25f,30f+i*.125f,i.toLong(),.75f,.2f,.4f,StylusToolType.STYLUS)}
        val long=record(2,20f,30f).copy(rawPoints=points,renderedPoints=points.map{Vec2(it.x,it.y)},vectorWidths=emptyList())
        assertNull(com.pashkite.artium.core.drawing.vector.CompactVectorRecordCodec.tryEncode(long))
        DiskVectorStrokeStore.create(path,lineartOnly=true,compactPayload=true).use{s->
            s.append(listOf(first,long));assertEquals(listOf(first,long),collect(s,"v"))
        }
        android.database.sqlite.SQLiteDatabase.openDatabase(path.absolutePath,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use{db->
            db.rawQuery("SELECT payload FROM strokes ORDER BY seq",null).use{cur->
                assertTrue(cur.moveToNext());assertEquals(0x41565232,java.nio.ByteBuffer.wrap(cur.getBlob(0)).int)
                assertTrue(cur.moveToNext());assertEquals(0x41565231,java.nio.ByteBuffer.wrap(cur.getBlob(0)).int)
                assertFalse(cur.moveToNext())
            }
        }
        DiskVectorStrokeStore.open(path,lineartOnly=true,compactPayload=true).use{s->assertEquals(listOf(first,long),collect(s,"v"))}
    }

    @Test fun compactOrderedVectorHistoryRestoresExactRecordsAndRejectsWrongMode() {
        val path=File(folder.root,"compact-ordered.avdb");val id=java.util.UUID.randomUUID()
        val other=M.Receipt(1,java.util.UUID.randomUUID())
        val row=record(3,44f,55f)
        lateinit var stable:DiskVectorStrokeStore.OrderedState
        DiskVectorStrokeStore.create(path,lineartOnly=true,historyEnabled=true,boundIdentity=id,
            orderedReceipts=true,compactPayload=true).use{s->
            s.append(listOf(row),counterpart=other)
            val action=checkNotNull(s.orderedHistoryTarget(false))
            assertEquals(listOf(row),collect(s,"v"))
            assertTrue(s.undo(counterpart=other,expectedHistoryAction=action))
            assertTrue(collect(s,"v").isEmpty())
            assertTrue(s.redo(counterpart=other,expectedHistoryAction=action))
            assertEquals(listOf(row),collect(s,"v"))
            val changed=row.copy(style=row.style.copy(colorArgb=0xff445566))
            s.replace(changed,counterpart=other)
            s.remove(row.strokeId,counterpart=other)
            assertTrue(collect(s,"v").isEmpty())
            assertTrue(s.undo(counterpart=other,expectedHistoryAction=s.orderedHistoryTarget(false)))
            assertEquals(listOf(changed),collect(s,"v"))
            stable=s.orderedState();assertEquals(6L,stable.stamp.local.sequence)
        }
        val original=path.readBytes()
        assertTrue(runCatching{DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id,orderedReceipts=true).close()}.isFailure)
        assertTrue(runCatching{DiskVectorStrokeStore.inspectOrderedState(path,id)}.isFailure)
        assertArrayEquals(original,path.readBytes())
        assertEquals(stable,DiskVectorStrokeStore.inspectOrderedState(path,id,compactPayload=true))
        DiskVectorStrokeStore.open(path,lineartOnly=true,historyEnabled=true,boundIdentity=id,
            orderedReceipts=true,compactPayload=true).use{s->
            assertEquals(stable,s.orderedState());assertEquals(listOf(row.copy(style=row.style.copy(colorArgb=0xff445566))),collect(s,"v"))
        }
    }

}
