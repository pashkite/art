package com.pashkite.artium.core.drawing.engine

import android.graphics.Bitmap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/**
 * Makes the private copy the next raster command draws on ahead of time, between strokes (ADR-0028).
 *
 * A published layer bitmap is never drawn on again, so every stroke, undo and redo needs a copy of the
 * whole layer; at 4096x4096 that is most of what the pen-up costs. The source cannot change while it is
 * copied, and nobody else sees the copy until a command takes it. At most one copy is kept.
 */
internal class LayerCopyAhead(private val executor: Executor = SHARED) {
    private var source: Bitmap? = null
    private var task: FutureTask<Bitmap?>? = null
    private var enabled = true

    /** Bytes of the copy that is held or being made. */
    val retainedBytes: Long
        @Synchronized get() = if (task != null) source?.allocationByteCount?.toLong() ?: 0L else 0L

    /** Starts copying [next] unless that is already done; null, or a small bitmap, only drops the old copy. */
    @Synchronized
    fun prepare(next: Bitmap?) {
        if (next != null && next === source) return
        drop()
        if (next == null || !enabled || next.allocationByteCount < MIN_BYTES) return
        val copying = FutureTask {
            // Only a shortcut: with too little memory for a spare copy, commands copy as they need to.
            try { next.copy(Bitmap.Config.ARGB_8888, true) } catch (_: OutOfMemoryError) { null }
        }
        source = next
        task = copying
        executor.execute(copying)
    }

    /** A new mutable copy of [bitmap] that the caller owns: the prepared one if there is one. */
    @Synchronized
    fun copyOf(bitmap: Bitmap): Bitmap {
        val prepared = task.takeIf { source === bitmap }
        if (prepared != null) {
            source = null
            task = null
            prepared.run() // Here and now if the other thread has not begun; otherwise get() waits for the rest.
            prepared.get()?.let { return it }
            enabled = false
        }
        return bitmap.copy(Bitmap.Config.ARGB_8888, true)
    }

    @Synchronized
    fun clear() {
        drop()
        enabled = true
    }

    private fun drop() {
        val old = task
        source = null
        task = null
        // Finished and never handed out, so its memory can go at once; an unfinished one is left to the GC.
        if (old != null && !old.cancel(false)) executor.execute { runCatching { old.get()?.recycle() } }
    }

    private companion object {
        /** Below this (about 1400x1400) a copy takes around a millisecond. */
        const val MIN_BYTES = 8 * 1024 * 1024

        val SHARED: Executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "artium-layer-copy").apply { isDaemon = true }
        }
    }
}
