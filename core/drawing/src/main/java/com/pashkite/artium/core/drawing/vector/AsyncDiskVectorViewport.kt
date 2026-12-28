package com.pashkite.artium.core.drawing.vector

import android.graphics.Bitmap
import java.io.Closeable
import java.util.concurrent.TimeUnit

/**
 * Experimental, private asynchronous viewport. The owner must submit after
 * every committed edit or cancel the old generation, and must not close the
 * store until [awaitTermination] succeeds on a background thread.
 * The store's writer is still serialized with rendering; keep it off the UI.
 */
internal class AsyncDiskVectorViewport(store: DiskVectorStrokeStore, cacheTiles: Int = 32) : Closeable {
    data class Query(
        val layer: String, val left: Int, val top: Int, val width: Int, val height: Int,
        val documentWidth: Int, val documentHeight: Int,
    )

    private val viewport = DiskVectorViewport(store, cacheTiles)
    private val worker = LatestViewportWorker<Query, Bitmap>(
        render = { q, current ->
            viewport.render(q.layer, q.left, q.top, q.width, q.height, q.documentWidth, q.documentHeight, current)
        },
        dispose = { it.recycle() },
    )

    fun submit(query: Query): Long = worker.submit(query)
    fun poll(id: Long): LatestViewportWorker.Outcome<Bitmap>? = worker.poll(id)
    fun cancel() = worker.cancel()
    override fun close() = worker.close()
    fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = worker.awaitTermination(timeout, unit)
}
