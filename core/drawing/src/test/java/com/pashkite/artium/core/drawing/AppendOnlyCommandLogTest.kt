package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.engine.AppendOnlyCommandLog
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AppendOnlyCommandLogTest {
    @Test fun snapshotsKeepExactPrefixAcrossBlocksAndConcurrentAppend() {
        val log = AppendOnlyCommandLog<Int>()
        assertTrue(log.snapshot().isEmpty())
        repeat(1023) { log.append(it) }
        val first = log.snapshot()
        log.append(1023)
        val full = log.snapshot()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val read = executor.submit<Boolean> {
                first.size == 1023 && first.indices.all { first[it] == it } &&
                    full.size == 1024 && full.indices.all { full[it] == it }
            }
            repeat(99_000) { log.append(it + 1024) }
            assertTrue(read.get(5, TimeUnit.SECONDS))
            assertEquals(100_024, log.snapshot().size)
            assertEquals(1022, first.last())
            assertEquals(1023, full.last())
            assertEquals(100_023, log.snapshot().last())
        } finally { executor.shutdownNow() }
    }

    @Test fun millionEntriesSnapshotSizesAndIndexedReadsRemainStable() {
        val log = AppendOnlyCommandLog<Int>()
        repeat(1_000_000) { log.append(it) }
        val prefix = log.snapshot()
        repeat(4096) { log.append(1_000_000 + it) }
        assertEquals(1_000_000, prefix.size)
        assertEquals(999_999, prefix.last())
        assertEquals(listOf(1022, 1023, 1024, 1025), prefix.subList(1022, 1026))
        assertEquals(1_004_096, log.snapshot().size)
        assertThrows(IndexOutOfBoundsException::class.java) { prefix[1_000_000] }
    }
}
