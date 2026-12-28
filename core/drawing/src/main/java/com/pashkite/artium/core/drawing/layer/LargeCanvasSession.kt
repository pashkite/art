package com.pashkite.artium.core.drawing.layer

import android.graphics.Bitmap
import com.pashkite.artium.core.model.StrokeRecord
import java.io.Closeable
import java.io.File

/** Opt-in integration boundary. This is not a replacement for Studio or .artium v1. */
@RequiresOptIn(message = "Private experimental raster-only large-canvas format; do not open existing .artium projects with it.")
@Retention(AnnotationRetention.BINARY)
annotation class ExperimentalLargeCanvas

/**
 * A managed large raster document, suitable for an isolated experimental editor.
 * All operations involving IO or Bitmap work must run on a worker thread. The caller
 * owns returned viewport bitmaps and the session lifetime; no user .artium file may
 * be passed in. Brushes supporting cross-tile sampling and custom tips are not yet
 * accepted. Only normal opacity/visibility layers; no selection transforms or PSD.
 */
@ExperimentalLargeCanvas
class LargeCanvasSession private constructor(private val store: SparseTileJournal) : Closeable {
    data class Layer(val id: Long, val name: String, val opacity: Float, val visible: Boolean)

    val width: Int get() = store.width
    val height: Int get() = store.height
    val canUndo: Boolean get() = store.canUndo
    val canRedo: Boolean get() = store.canRedo
    val storageBytes: Long get() = store.bytesOnDisk
    private val engine = SparseTileBrushEngine(store)

    companion object {
        /** New private staging file only; no replacement of an existing path. */
        fun create(path: File, width: Int, height: Int, cacheBytes: Long = 16L * SparseTileJournal.BYTES,
                   diskBudget: Long = 8L shl 30): LargeCanvasSession {
            require(path.extension == "atj") { "Use a private .atj file" }
            require(width in 1..65_536 && height in 1..65_536)
            path.absoluteFile.parentFile?.mkdirs()
            require(path.createNewFile()) { "Cannot replace an existing document" }
            var journal: SparseTileJournal? = null
            try {
                journal = SparseTileJournal.open(path, width, height, cacheBytes, diskBudget, premultiplied = true)
                journal.addLayer("레이어 1")
                return LargeCanvasSession(journal)
            } catch (t: Throwable) {
                journal?.close()
                // Preserve any initialized bytes for diagnosis/recovery; only clean an empty reservation.
                if (path.length() == 0L) path.delete()
                throw t
            }
        }

        fun open(path: File, cacheBytes: Long = 16L * SparseTileJournal.BYTES,
                 diskBudget: Long = 8L shl 30): LargeCanvasSession {
            require(path.extension == "atj" && path.isFile && path.length() >= 12)
            val (w, h) = SparseTileJournal.dimensions(path, premultiplied = true)
            val journal = SparseTileJournal.open(path, w, h, cacheBytes, diskBudget, premultiplied = true)
            if (!journal.isManaged) {
                journal.close()
                error("Not a managed raster document")
            }
            return LargeCanvasSession(journal)
        }
    }

    fun layers(): List<Layer> = store.layers().map { Layer(it.id, it.name, it.opacity, it.visible) }

    fun addLayer(name: String): Long = store.addLayer(name)
    fun addLayer(name: String, position: Int): Long = store.addLayer(name, position)
    fun moveLayer(id: Long, position: Int) = store.moveLayer(id, position)
    fun removeLayer(id: Long) = store.removeLayer(id)
    fun updateLayer(layer: Layer) = store.updateLayer(
        SparseTileJournal.RasterLayer(layer.id, layer.name, layer.opacity, layer.visible))
    fun undo(): Boolean = store.undo()
    fun redo(): Boolean = store.redo()

    fun paint(layerId: Long, stroke: StrokeRecord, seed: Long = 0L): Int = synchronized(store) {
        require(store.hasLayer(layerId)) { "Layer is not active" }
        engine.paint(layerId, stroke.copy(layerId = layerId.toString()), seed)
    }

    /** Document pixel coordinates, not the entire document; returns a caller-owned bitmap. */
    fun viewport(left: Int, top: Int, width: Int, height: Int, background: Int = 0): Bitmap = synchronized(store) {
        val visible = store.visibleLayersInRegion(left, top, width, height)
            .map { SparseTileBrushEngine.LayerView(it.id, it.opacity) }
        engine.viewport(left, top, width, height, visible, background)
    }

    /** Compact the current document into a separate, new staging file; history stays in source. */
    fun checkpoint(path: File) {
        require(path.extension == "atj")
        store.checkpoint(path)
    }

    fun exportPng(path: File, background: Int = 0, isCancelled: () -> Boolean = { false }) {
        require(path.extension.equals("png", ignoreCase = true))
        SparseTilePngExporter.export(store, path, emptyList(), background, isCancelled, useManagedIndex = true)
    }

    override fun close() = store.close()
}
