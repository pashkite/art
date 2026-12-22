package com.pashkite.artium.core.drawing.codec

import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicDocumentFileTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun failedWriteOrMoveKeepsPreviousBytesAndAllowsRetry() {
        val file = folder.newFile("artwork.artium")
        file.writeText("old")
        assertThrows(IOException::class.java) {
            writeDocumentAtomically(file) { it.write(1); throw IOException("disk full") }
        }
        assertEquals("old", file.readText())
        assertThrows(IOException::class.java) {
            writeDocumentAtomically(file, publish = { staged, target ->
                assertEquals("old", target.readText())
                assertEquals("new", staged.readText())
                throw IOException("atomic move unavailable")
            }) { it.write("new".toByteArray()) }
        }
        assertEquals("old", file.readText())
        assertEquals(listOf(file), folder.root.listFiles()!!.toList())
        writeDocumentAtomically(file) { it.write("retry".toByteArray()) }
        assertEquals("retry", file.readText())
    }
}
