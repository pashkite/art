package com.pashkite.artium.core.drawing.engine

import java.util.RandomAccess

/**
 * Single-writer append-only log. A snapshot captures only its tail and length; the writer
 * never changes an already published slot. Readers can index their stable prefix while
 * new edits append, without copying the entire command list on the editor thread.
 * The caller must safely publish snapshots (the controller uses its document lock).
 */
internal class AppendOnlyCommandLog<T : Any> {
    private class Block(val previous: Block?) {
        val values = arrayOfNulls<Any>(BLOCK_SIZE)
    }

    private var tail: Block? = null
    var size: Int = 0
        private set

    fun append(value: T) {
        val position = size % BLOCK_SIZE
        if (position == 0) tail = Block(tail)
        checkNotNull(tail).values[position] = value
        size++
    }

    fun appendAll(values: Iterable<T>) { for (value in values) append(value) }

    fun snapshot(): List<T> = Snapshot(tail, size)

    private class Snapshot<T : Any>(tail: Block?, override val size: Int) : AbstractList<T>(), RandomAccess {
        // Build the small block index only if a reader actually accesses the list, never on capture.
        private val blocks: Array<Block?> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val result = arrayOfNulls<Block>(if (size == 0) 0 else (size - 1) / BLOCK_SIZE + 1)
            var cursor = tail
            for (i in result.indices.reversed()) {
                val block = checkNotNull(cursor)
                result[i] = block
                cursor = block.previous
            }
            result
        }

        @Suppress("UNCHECKED_CAST")
        override fun get(index: Int): T {
            if (index !in indices) throw IndexOutOfBoundsException(index.toString())
            return checkNotNull(checkNotNull(blocks[index / BLOCK_SIZE]).values[index % BLOCK_SIZE]) as T
        }
    }

    private companion object { const val BLOCK_SIZE = 1024 }
}
