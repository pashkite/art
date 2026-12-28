package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.layer.SparseTileJournal
import com.pashkite.artium.core.drawing.layer.SparseTileJournal.Edit
import com.pashkite.artium.core.drawing.layer.SparseTileJournal.Key
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SparseManagedLayersTest {
    @get:Rule val folder = TemporaryFolder()
    private fun open(path: File) = SparseTileJournal.open(path,40_000,40_000)
    private fun tile(c: Int) = IntArray(SparseTileJournal.PIXELS) { c }
    private fun pixel(store: SparseTileJournal, id: Long) =
        IntArray(1).also { store.readRegion(id,39_999,39_999,1,1,it) }.single()

    @Test fun layerOrderPropertiesTilesAndUndoShareOnePersistentHistory() {
        val f = File(folder.root,"managed.atj")
        open(f).use { s ->
            val a = s.addLayer("스케치")
            val b = s.addLayer("채색")
            assertEquals(0L,a); assertEquals(1L,b)
            s.commit(listOf(Edit(Key(a,156,156),tile(-1)), Edit(Key(b,156,156),tile(0xff112233.toInt()))))
            s.moveLayer(a,1)
            s.updateLayer(s.layers().last().copy(opacity=0.4f,visible=false,name="수정"))
            assertEquals(listOf(b,a),s.layers().map { it.id })
            s.removeLayer(b)
            assertEquals(listOf(a),s.layers().map { it.id })
            assertThrows(IllegalArgumentException::class.java) { pixel(s,b) }
            assertThrows(IllegalArgumentException::class.java) { s.commit(listOf(Edit(Key(9,0,0),tile(-1)))) }
        }
        open(f).use { s ->
            assertTrue(s.undo())
            assertEquals(listOf(1L,0L),s.layers().map { it.id })
            assertEquals(0xff112233.toInt(),pixel(s,1))
            assertTrue(s.undo())
            assertEquals("스케치",s.layers().last().name)
            assertEquals(1f,s.layers().last().opacity,0f)
            assertTrue(s.layers().last().visible)
            assertTrue(s.undo())
            assertEquals(listOf(0L,1L),s.layers().map { it.id })
            assertTrue(s.undo())
            assertEquals(0,s.tileCount)
            assertTrue(s.redo())
            assertEquals(-1,pixel(s,0))
            assertTrue(s.redo())
        }
        open(f).use { s ->
            assertEquals(listOf(1L,0L),s.layers().map { it.id })
            assertTrue(s.canRedo)
            assertTrue(s.redo())
            assertFalse(s.layers().last().visible)
            assertTrue(s.redo())
            assertEquals(1,s.layers().size)
        }
    }

    @Test fun compactCheckpointOmitsRemovedTilesWithoutReusingIdsOrReopeningHistory() {
        val f = File(folder.root,"source.atj")
        val compact = File(folder.root,"compact.atj")
        open(f).use { s ->
            val a = s.addLayer("remove")
            val b = s.addLayer("keep")
            val c = s.addLayer("also remove")
            s.commit(listOf(Edit(Key(a,156,156),tile(-1)), Edit(Key(b,156,156),tile(0xff779933.toInt())),
                Edit(Key(c,156,156),tile(-1))))
            s.removeLayer(a); s.removeLayer(c)
            s.checkpoint(compact)
        }
        open(compact).use { s ->
            assertEquals(listOf(1L),s.layers().map { it.id })
            assertEquals(1,s.tileCount)
            assertEquals(0xff779933.toInt(),pixel(s,1))
            assertFalse(s.canUndo)
            assertEquals(3L,s.addLayer("new"))
            assertEquals(0,pixel(s,3))
            assertTrue(s.undo())
            assertEquals(4L,s.addLayer("branch"))
        }
        open(compact).use { s -> assertEquals(listOf(1L,4L),s.layers().map { it.id }) }
    }

    @Test fun emptyManagedCheckpointStillPreservesHighWaterAndRefusesRawTileWrites() {
        val f = File(folder.root,"empty.atj")
        val compact = File(folder.root,"compact.atj")
        open(f).use { s -> val id=s.addLayer("one"); s.removeLayer(id); s.checkpoint(compact) }
        open(compact).use { s ->
            assertEquals(0,s.layers().size)
            assertThrows(IllegalArgumentException::class.java) { s.commit(listOf(Edit(Key(0,0,0),tile(-1)))) }
            assertEquals(1L,s.addLayer("새 레이어"))
        }
    }

    @Test fun validatesEditsAndRefusesSilentConversionOfRawTileDocument() {
        val f = File(folder.root,"raw.atj")
        open(f).use { s ->
            s.commit(listOf(Edit(Key(8,0,0),tile(-1))))
            val length=f.length()
            assertThrows(IllegalArgumentException::class.java) { s.addLayer("not a conversion") }
            assertEquals(length,f.length())
        }
        val g = File(folder.root,"managed-invalid.atj")
        open(g).use { s ->
            assertThrows(IllegalArgumentException::class.java) { s.addLayer(" ") }
            val id=s.addLayer("valid")
            val length=g.length()
            assertThrows(IllegalArgumentException::class.java) { s.moveLayer(id,2) }
            assertThrows(IllegalArgumentException::class.java) { s.updateLayer(s.layers().single().copy(opacity=Float.NaN)) }
            assertEquals(length,g.length())
            assertEquals("valid",s.layers().single().name)
        }
    }
    @Test fun occupancyPrunesOffscreenAndHiddenLayersInOrderAfterUndoAndReopen() {
        val f = File(folder.root,"viewport.atj")
        open(f).use { s ->
            val ids = List(256) { s.addLayer("layer-$it") }
            s.commit(listOf(Edit(Key(ids[1],0,0),tile(-1)),
                Edit(Key(ids[128],156,156),tile(-1)),
                Edit(Key(ids[250],156,156),tile(-1))))
            assertEquals(listOf(ids[128],ids[250]),s.visibleLayersInRegion(39_950,39_950,50,50).map { it.id })
            s.moveLayer(ids[250],0)
            assertEquals(listOf(ids[250],ids[128]),s.visibleLayersInRegion(39_950,39_950,50,50).map { it.id })
            s.updateLayer(s.layers().first().copy(visible=false))
            assertEquals(listOf(ids[128]),s.visibleLayersInRegion(39_950,39_950,50,50).map { it.id })
        }
        open(f).use { s ->
            assertEquals(listOf(128L),s.visibleLayersInRegion(39_950,39_950,50,50).map { it.id })
            assertTrue(s.undo())
            assertEquals(listOf(250L,128L),s.visibleLayersInRegion(39_950,39_950,50,50).map { it.id })
            assertTrue(s.undo())
            assertTrue(s.undo())
            assertTrue(s.visibleLayersInRegion(39_950,39_950,50,50).isEmpty())
        }
    }
    @Test fun tornMetadataKeepsPriorOrderAndHighWaterAndCompleteCorruptionFailsClosed() {
        val f = File(folder.root,"metadata-tear.atj")
        var start = 0L
        open(f).use { s ->
            s.addLayer("first")
            start = f.length()
            s.addLayer("second")
        }
        val complete=f.readBytes()
        for (cut in listOf(start+1,start+19,start+20,complete.size.toLong()-1)) {
            f.writeBytes(complete.copyOf(cut.toInt()))
            open(f).use { s ->
                assertEquals(start,f.length())
                assertEquals(listOf("first"),s.layers().map { it.name })
                assertEquals(1L,s.addLayer("replacement"))
            }
        }
        f.writeBytes(complete)
        java.io.RandomAccessFile(f,"rw").use { io ->
            io.seek(start+20); val v=io.readByte(); io.seek(start+20); io.writeByte(v.toInt() xor 1)
        }
        assertThrows(IllegalArgumentException::class.java) { open(f).close() }
        assertEquals(complete.size.toLong(),f.length())
    }
}
