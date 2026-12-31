package com.pashkite.artium.core.drawing.layer

import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MixedActionIntentLogTest {
    @get:Rule val folder=TemporaryFolder()
    private fun id()=MixedActionIntentLog.Identity(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID())
    private fun state()=MixedActionIntentLog.State(MixedActionIntentLog.Receipt(1,UUID.randomUUID()),MixedActionIntentLog.Receipt(0,UUID.randomUUID()))
    @Test fun oneFsyncIntentRecoversCommittedAndAbortedMutations() {
        val file=File(folder.root,"actions.amj");val id=id();val initial=state()
        var committed=initial
        MixedActionIntentLog.create(file,id,initial).use { log ->
            val raster=log.begin(initial,MixedActionIntentLog.Target.RASTER)
            assertTrue(runCatching { log.begin(initial,MixedActionIntentLog.Target.VECTOR) }.isFailure)
            committed=raster.after()
            assertTrue(log.finish(raster,committed))
            val pending=log.begin(committed,MixedActionIntentLog.Target.VECTOR)
            // No selected store committed before process exited.
            assertEquals(committed,pending.before)
        }
        MixedActionIntentLog.open(file,id,committed).use { log ->
            assertEquals(committed,log.observedState())
            val vector=log.begin(committed,MixedActionIntentLog.Target.VECTOR)
            committed=vector.after()
            // Store committed, but process died before finish: no second
            // coordinator write required to identify the result after reopen.
        }
        MixedActionIntentLog.open(file,id,committed).use { log ->
            val noOp=log.begin(committed,MixedActionIntentLog.Target.RASTER)
            assertFalse(log.finish(noOp,committed))
            val before=file.length()
            assertTrue(runCatching { log.begin(state(),MixedActionIntentLog.Target.RASTER) }.isFailure)
            assertEquals(before,file.length())
        }
        MixedActionIntentLog.open(file,id,committed).use { assertEquals(committed,it.observedState()) }
    }

    @Test fun tornIntentRejectedMismatchAndCompleteCorruptionPreserveBytes() {
        val file=File(folder.root,"actions.amj");val id=id();val initial=state()
        lateinit var next:MixedActionIntentLog.State
        var boundary=0L
        MixedActionIntentLog.create(file,id,initial).use { log ->
            val r=log.begin(initial,MixedActionIntentLog.Target.RASTER)
            next=r.after()
            assertTrue(log.finish(r,next));boundary=file.length()
            log.begin(next,MixedActionIntentLog.Target.VECTOR)
        }
        val complete=file.readBytes()
        for(n in listOf(1,4,23,72,79)) {
            val truncated=complete.copyOf(boundary.toInt()+n)
            file.writeBytes(truncated)
            assertTrue(runCatching { MixedActionIntentLog.open(file,id,state()).close() }.isFailure)
            assertArrayEquals(truncated,file.readBytes())
            MixedActionIntentLog.open(file,id,next).use { assertEquals(next,it.observedState()) }
            assertEquals(boundary,file.length())
        }
        for(n in listOf(0,12,52,75,79)) {
            val corrupt=complete.copyOf().apply { this[boundary.toInt()+n]=(this[boundary.toInt()+n].toInt() xor 1).toByte() }
            file.writeBytes(corrupt)
            assertTrue(runCatching { MixedActionIntentLog.preflight(file,id) }.isFailure)
            assertTrue(runCatching { MixedActionIntentLog.open(file,id,next).close() }.isFailure)
            assertArrayEquals(corrupt,file.readBytes())
        }
        file.writeBytes(complete)
        assertTrue(runCatching { MixedActionIntentLog.open(file,id(),next).close() }.isFailure)
        assertArrayEquals(complete,file.readBytes())
        MixedActionIntentLog.open(file,id,next).use { assertEquals(next,it.observedState()) }
    }

    @Test fun bothStoreChangesAndExhaustionFailClosed() {
        val file=File(folder.root,"actions.amj");val id=id();val initial=state()
        MixedActionIntentLog.create(file,id,initial,diskBudget=184).use { log ->
            val r=log.begin(initial,MixedActionIntentLog.Target.RASTER)
            val bad=r.after().copy(vector=initial.vector.after(UUID.randomUUID()))
            assertTrue(runCatching { log.finish(r,bad) }.isFailure)
            assertTrue(runCatching { log.begin(initial,MixedActionIntentLog.Target.VECTOR) }.isFailure)
        }
        val bytes=file.readBytes()
        MixedActionIntentLog.open(file,id,initial,diskBudget=184).use { log ->
            assertTrue(runCatching { log.begin(initial,MixedActionIntentLog.Target.VECTOR) }.isFailure)
        }
        assertArrayEquals(bytes,file.readBytes())
    }
}
