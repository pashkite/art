package com.pashkite.artium.core.drawing.vector

import android.graphics.Bitmap
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.drawing.layer.NativeRasterPixels
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/** Debug variant only. All methods must run on the same dedicated background worker. */
class VectorLabSession private constructor(
    private val store: DiskVectorStrokeStore,
    private val lockFile: RandomAccessFile,
    private val lock: FileLock,
) : Closeable {
    private val viewport = DiskVectorViewport(store)
    private val owner = Thread.currentThread()
    private var closed = false

    companion object {
        const val DOCUMENT_SIDE = 40_000
        const val VIEW_SIDE = 512
        private const val LAYER = "lab-lineart"
        fun open(directory: File): VectorLabSession {
            check(directory.isDirectory || directory.mkdirs())
            val file = File(directory, "lineart-v1.avdb")
            val handle = RandomAccessFile(File(directory, "lineart-v1.lock"), "rw")
            try {
                val lock = checkNotNull(handle.channel.tryLock()) { "Vector lab already open" }
                try {
                    val store = if (file.exists()) DiskVectorStrokeStore.open(file, lineartOnly=true, historyEnabled=true)
                        else DiskVectorStrokeStore.create(file, lineartOnly=true, historyEnabled=true)
                    return VectorLabSession(store, handle, lock)
                } catch (e: Throwable) {
                    lock.release()
                    throw e
                }
            } catch (e: Throwable) {
                handle.close()
                throw e
            }
        }
    }

    private fun checkOwner() {
        check(Thread.currentThread() === owner && !closed)
    }

    fun append(record: StrokeRecord) {
        checkOwner()
        require(record.isVector && record.rawPoints.size in 1..8192 &&
            record.renderedPoints.size in 1..8192)
        require(record.renderedPoints.all { it.x >= 0f && it.x < DOCUMENT_SIDE && it.y >= 0f && it.y < DOCUMENT_SIDE })
        store.append(listOf(record.copy(layerId=LAYER)))
    }

    fun undo(): Boolean { checkOwner(); return store.undo() }
    fun redo(): Boolean { checkOwner(); return store.redo() }

    fun render(x:Int, y:Int): Bitmap {
        checkOwner()
        return viewport.render(LAYER,x,y,VIEW_SIDE,VIEW_SIDE,DOCUMENT_SIDE,DOCUMENT_SIDE)
    }

    /** Premultiplied pixels: same representation used by the canonical tile renderer. */
    fun readPixels(bitmap: Bitmap): IntArray {
        checkOwner()
        return IntArray(bitmap.width * bitmap.height).also {
            NativeRasterPixels.read(bitmap,it,bitmap.width)
        }
    }

    override fun close() {
        checkOwner()
        closed=true
        try { store.close() }
        finally { try { lock.release() } finally { lockFile.close() } }
    }
}
