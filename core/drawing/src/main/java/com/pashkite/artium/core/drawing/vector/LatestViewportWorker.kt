package com.pashkite.artium.core.drawing.vector

import java.io.Closeable
import java.util.concurrent.TimeUnit

/**
 * One render in flight, one replaceable pending request, and at most one
 * unconsumed result. The calling thread never executes a renderer or waits for
 * it. Consumers poll only while awaiting a generation; taking a success
 * transfers ownership of its resource to the consumer.
 *
 * Renderers can cooperatively stop at safe boundaries using [isCurrent].
 * The disposer must be thread-safe and nonthrowing.
 */
internal class LatestViewportWorker<Q : Any, R : Any>(
    private val render: (Q, isCurrent: () -> Boolean) -> R,
    private val dispose: (R) -> Unit,
) : Closeable {
    sealed interface Outcome<out R> {
        data class Success<R>(val value: R) : Outcome<R>
        data class Failure(val error: Exception) : Outcome<Nothing>
    }

    private data class Request<Q>(val generation: Long, val query: Q)
    private data class Result<R>(val generation: Long, val outcome: Outcome<R>)
    private val monitor = Object()
    @Volatile private var generation = 0L
    @Volatile private var closed = false
    private var pending: Request<Q>? = null
    private var ready: Result<R>? = null
    private val worker = Thread(::runLoop, "artium-vector-viewport").apply {
        isDaemon = true
        start()
    }

    fun submit(query: Q): Long {
        val (id, discarded) = synchronized(monitor) {
            check(!closed) { "Viewport worker is closed" }
            check(generation < Long.MAX_VALUE)
            val id = ++generation
            pending = Request(id, query)
            val discarded = ready
            ready = null
            monitor.notifyAll()
            id to discarded
        }
        discard(discarded)
        return id
    }

    /** Invalidates all outstanding results, including on committed document edits. */
    fun cancel() {
        val discarded = synchronized(monitor) {
            if (closed) return
            check(generation < Long.MAX_VALUE)
            ++generation
            pending = null
            val old = ready
            ready = null
            old
        }
        discard(discarded)
    }

    fun hasResult(id: Long): Boolean = synchronized(monitor) {
        !closed && id == generation && ready?.generation == id
    }

    /** Does not consume a newer generation's result. */
    fun poll(id: Long): Outcome<R>? = synchronized(monitor) {
        if (closed || id != generation || ready?.generation != id) null
        else ready?.outcome.also { ready = null }
    }

    private fun current(id: Long) = !closed && generation == id

    private fun discard(result: Result<R>?) {
        val outcome = result?.outcome
        if (outcome is Outcome.Success) dispose(outcome.value)
    }

    private fun runLoop() {
        try {
            while (true) {
                val request = synchronized(monitor) {
                    while (!closed && pending == null) monitor.wait()
                    if (closed) return
                    checkNotNull(pending).also { pending = null }
                }
                if (!current(request.generation)) continue
                val outcome = try {
                    Outcome.Success(render(request.query) { current(request.generation) })
                } catch (e: Exception) {
                    Outcome.Failure(e)
                }
                val result = Result(request.generation, outcome)
                val discarded = synchronized(monitor) {
                    if (current(request.generation)) {
                        val old = ready
                        ready = result
                        old
                    } else result
                }
                discard(discarded)
            }
        } finally {
            close()
        }
    }

    /** Nonblocking with respect to the in-flight render. */
    override fun close() {
        val discarded = synchronized(monitor) {
            closed = true
            pending = null
            val old = ready
            ready = null
            monitor.notifyAll()
            old
        }
        discard(discarded)
    }

    /** Only for a background lifecycle owner: close the document after this returns true. */
    fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean {
        check(closed) { "Close the viewport worker before awaiting termination" }
        check(Thread.currentThread() !== worker)
        require(timeout >= 0)
        val nanos = unit.toNanos(timeout)
        if (nanos > 0) worker.join(nanos / 1_000_000L, (nanos % 1_000_000L).toInt())
        return !worker.isAlive
    }
}
