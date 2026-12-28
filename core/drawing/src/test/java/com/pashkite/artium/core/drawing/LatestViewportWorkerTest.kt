package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.vector.LatestViewportWorker
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class LatestViewportWorkerTest {
    private fun <R : Any> awaitPoll(worker: LatestViewportWorker<Int, R>, id: Long): LatestViewportWorker.Outcome<R> {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (System.nanoTime() < deadline) {
            worker.poll(id)?.let { return it }
            Thread.sleep(1)
        }
        error("No result for generation $id")
    }

    @Test fun rapidSubmissionsCoalesceAndDisposeSupersededResult() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val rendered = ConcurrentLinkedQueue<Int>()
        val discarded = ConcurrentLinkedQueue<Int>()
        val superseded = AtomicBoolean(false)
        val worker = LatestViewportWorker<Int, Int>(
            render = { query, current ->
                rendered.add(query)
                if (query == 1) {
                    started.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                    superseded.set(!current())
                }
                query
            },
            dispose = { discarded.add(it) },
        )
        try {
            val first = worker.submit(1)
            assertTrue(started.await(5, TimeUnit.SECONDS))
            var last = first
            for (query in 2..10_000) last = worker.submit(query)
            assertNull(worker.poll(first))
            assertNull(worker.poll(last)) // render is still blocked, submissions did not wait for it
            release.countDown()
            assertEquals(LatestViewportWorker.Outcome.Success(10_000), awaitPoll(worker, last))
            assertTrue(superseded.get())
            assertEquals(listOf(1, 10_000), rendered.toList())
            assertEquals(listOf(1), discarded.toList())
            assertNull(worker.poll(last)) // consumer now owns the result
        } finally {
            release.countDown()
            worker.close()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        }
        assertEquals(listOf(1), discarded.toList())
    }

    @Test fun failedRenderReturnsErrorAndLaterRequestCanSucceed() {
        val worker = LatestViewportWorker<Int, Int>(
            render = { query, _ -> if (query == 1) throw IllegalArgumentException("bad viewport") else query },
            dispose = {},
        )
        try {
            val failed = awaitPoll(worker, worker.submit(1))
            assertTrue(failed is LatestViewportWorker.Outcome.Failure)
            assertEquals("bad viewport", (failed as LatestViewportWorker.Outcome.Failure).error.message)
            assertEquals(LatestViewportWorker.Outcome.Success(2), awaitPoll(worker, worker.submit(2)))
        } finally {
            worker.close()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test fun cancelAndCloseDoNotWaitForInFlightRenderAndNeverPublishIt() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val discarded = ConcurrentLinkedQueue<Int>()
        val worker = LatestViewportWorker<Int, Int>(
            render = { query, _ -> started.countDown(); check(release.await(5, TimeUnit.SECONDS)); query },
            dispose = { discarded.add(it) },
        )
        try {
            val first = worker.submit(1)
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val pending = worker.submit(2)
            worker.cancel()
            assertNull(worker.poll(pending))
            worker.close()
            assertFalse(worker.awaitTermination(0, TimeUnit.MILLISECONDS))
            assertNull(worker.poll(first))
            assertThrows(IllegalStateException::class.java) { worker.submit(3) }
        } finally {
            release.countDown()
            worker.close()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        }
        assertEquals(listOf(1), discarded.toList())
    }

    @Test fun unconsumedReadyResultIsDisposedWhenNextRequestArrives() {
        val secondStarted = CountDownLatch(1)
        val discarded = ConcurrentLinkedQueue<Int>()
        val worker = LatestViewportWorker<Int, Int>(
            render = { query, _ -> if (query == 2) secondStarted.countDown(); query },
            dispose = { discarded.add(it) },
        )
        // Synchronize via a ready-state probe without transferring resource ownership.
        try {
            val first = worker.submit(1)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!worker.hasResult(first) && System.nanoTime() < deadline) Thread.sleep(1)
            assertTrue(worker.hasResult(first))
            val second = worker.submit(2)
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS))
            assertNull(worker.poll(first))
            assertEquals(LatestViewportWorker.Outcome.Success(2), awaitPoll(worker, second))
            assertEquals(listOf(1), discarded.toList())
        } finally {
            worker.close()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        }
    }
}
