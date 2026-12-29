package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.ExperimentalLargeCanvas
import com.pashkite.artium.core.drawing.layer.LargeCanvasSession
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalLargeCanvas::class)
class LargeCanvasSessionTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun newManagedFileAndCheckpointReopenWithoutTouchingOtherFiles() {
        val path = File(folder.root,"new.atj")
        val compact = File(folder.root,"backup.atj")
        val original = File(folder.root,"old.artium")
        val sentinel = byteArrayOf(1,2,3)
        original.writeBytes(sentinel)
        assertThrows(IllegalArgumentException::class.java) { LargeCanvasSession.create(original,40_000,40_000).close() }
        LargeCanvasSession.create(path,40_000,40_000).use { s ->
            assertEquals(40_000,s.width)
            assertEquals(40_000,s.height)
            val second = s.addLayer("second")
            s.updateLayer(s.layers().last().copy(opacity=0.5f,visible=false))
            s.moveLayer(second,0)
            assertTrue(s.undo())
            assertTrue(s.redo())
            s.checkpoint(compact)
        }
        assertArrayEquals(sentinel,original.readBytes())
        assertThrows(IllegalArgumentException::class.java) { LargeCanvasSession.create(path,512,512).close() }
        LargeCanvasSession.open(path).use { s -> assertTrue(s.canUndo); assertEquals("second",s.layers().first().name) }
        LargeCanvasSession.open(compact).use { s ->
            assertFalse(s.canUndo)
            assertEquals("second",s.layers().first().name)
            assertFalse(s.layers().first().visible)
        }
    }

    @Test fun existingEmptyCheckpointReservationIsNeverReinitializedOrDeleted() {
        val empty=File(folder.root,"interrupted.atj").apply { createNewFile() }
        assertThrows(IllegalArgumentException::class.java) { LargeCanvasSession.open(empty).close() }
        assertThrows(IllegalArgumentException::class.java) { LargeCanvasSession.create(empty,512,512).close() }
        assertTrue(empty.exists());assertEquals(0L,empty.length())
    }
}
