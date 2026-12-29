package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.drawing.layer.MixedOrdering as M
import com.pashkite.artium.core.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.util.UUID

/** Actual AVH3 versus AVH4 single-store ordered append; synthetic fixed counterpart, no pair/display claim. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class OrderedVectorReceiptProbe {
    @get:Rule val folder=TemporaryFolder()
    @Test fun compareOrderedAppendReceipt() {
        val oldFile=File(folder.root,"prior.avdb");val newFile=File(folder.root,"receipt.avdb")
        val oldId=UUID.randomUUID();val newId=UUID.randomUUID()
        DiskVectorStrokeStore.create(oldFile,lineartOnly=true,historyEnabled=true,boundIdentity=oldId).close()
        val counterpart=M.Receipt(1L,UUID.randomUUID())
        val oldTimes=ArrayList<Double>();val newTimes=ArrayList<Double>()
        DiskVectorStrokeStore.open(oldFile,lineartOnly=true,historyEnabled=true,boundIdentity=oldId).use { old ->
            DiskVectorStrokeStore.create(newFile,lineartOnly=true,historyEnabled=true,boundIdentity=newId,orderedReceipts=true).use { next ->
                repeat(240) { i ->
                    val x=(i%20*60+20).toFloat();val y=(i/20*50+30).toFloat()
                    val pts=List(24) { j->Vec2(x+j*.8f,y+kotlin.math.sin(j*.4f)*5f) }
                    val stroke=StrokeRecord("r-$i","ink",pts.mapIndexed { j,p->RawStylusPoint(p.x,p.y,j*8L,.7f,0f,0f,StylusToolType.STYLUS) },
                        pts,StrokeStyle("brush_ink_gpen",BrushType.INK_PEN,brushVersion=2,colorArgb=0xff223344,sizePx=5f),
                        isVector=true,createdAtMs=i.toLong())
                    val id=UUID.randomUUID()
                    fun baseline() { val start=System.nanoTime();old.append(listOf(stroke),id);oldTimes+=(System.nanoTime()-start)/1e6 }
                    fun receipt() { val start=System.nanoTime();next.append(listOf(stroke),id,counterpart);newTimes+=(System.nanoTime()-start)/1e6 }
                    if(i%2==0) { baseline();receipt() } else { receipt();baseline() }
                    assertEquals(DiskVectorStrokeStore.CommitReceipt(i+1L,id),next.commitReceipt())
                    assertEquals(i+1L,next.orderedState().event!!.link.ordinal)
                }
                fun all(store:DiskVectorStrokeStore):List<StrokeRecord> {
                    val rows=ArrayList<StrokeRecord>(); var token:DiskVectorStrokeStore.PageToken?=null
                    do { val page=store.read("ink",token=token);rows+=page.records;token=page.next } while(token!=null)
                    return rows
                }
                assertEquals(all(old),all(next));assertEquals(240,all(next).size)
                assertEquals(old.commitReceipt(),next.commitReceipt())
            }
        }
        DiskVectorStrokeStore.open(newFile,lineartOnly=true,historyEnabled=true,boundIdentity=newId,orderedReceipts=true).use {
            assertEquals(240L,it.commitReceipt()!!.sequence);assertEquals(240L,it.orderedState().event!!.link.ordinal)
        }
        fun p(v:List<Double>,q:Double)=v.sorted()[(kotlin.math.ceil(v.size*q).toInt()-1).coerceAtLeast(0)]
        println("AVH3/AVH4 actual 240 pairs exact rows old p50=${p(oldTimes,.5)} p95=${p(oldTimes,.95)} new p50=${p(newTimes,.5)} p95=${p(newTimes,.95)} ms")
    }
}
