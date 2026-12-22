package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import java.util.IdentityHashMap
import java.util.RandomAccess

/** Centreline bounds, never a tight estimate of the brush footprint. Unknown geometry must pass. */
internal class StrokeBounds(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
) {
    fun overlaps(other: StrokeBounds): Boolean =
        left <= other.right && other.left <= right && top <= other.bottom && other.top <= bottom

    companion object {
        fun of(points: List<Vec2>, margin: Float = 0f): StrokeBounds? {
            if (points.isEmpty() || !margin.isFinite() || margin < 0f) return null
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            for (p in points) {
                // Fall back to exact testing outside the coordinate range used by this index.
                if (p.x !in -131072f..131072f || p.y !in -131072f..131072f) return null
                left = minOf(left, p.x)
                top = minOf(top, p.y)
                right = maxOf(right, p.x)
                bottom = maxOf(bottom, p.y)
            }
            return StrokeBounds(left - margin, top - margin, right + margin, bottom + margin)
        }
    }
}

/**
 * Immutable snapshots share completed blocks. The identity token proves one direct append
 * without holding a reference to the preceding snapshot or retaining discarded undo history.
 */
internal class VectorStrokeList private constructor(
    private val blocks: List<List<Entry>>,
    override val size: Int,
    private val parentToken: Any?,
) : AbstractList<StrokeRecord>(), RandomAccess {
    private class Entry(val stroke: StrokeRecord) {
        val bounds = StrokeBounds.of(stroke.renderedPoints)
    }

    private val token = Any()

    private fun entry(i: Int): Entry {
        if (i !in indices) throw IndexOutOfBoundsException(i.toString())
        return blocks[i / BLOCK][i % BLOCK]
    }

    override fun get(index: Int): StrokeRecord = entry(index).stroke

    fun mayOverlap(index: Int, box: StrokeBounds): Boolean =
        entry(index).bounds?.overlaps(box) ?: true

    fun directlyExtends(previous: List<StrokeRecord>): Boolean =
        previous is VectorStrokeList && parentToken === previous.token

    companion object {
        private const val BLOCK = 128

        fun from(strokes: List<StrokeRecord>): VectorStrokeList =
            strokes as? VectorStrokeList ?: VectorStrokeList(
                strokes.chunked(BLOCK) { chunk -> chunk.map(::Entry) }, strokes.size, null,
            )

        /** Retain bounds of untouched records across control edits and split/erase operations. */
        fun rebuild(previous: List<StrokeRecord>, next: List<StrokeRecord>): VectorStrokeList {
            if (previous !is VectorStrokeList) return from(next)
            if (next.size == previous.size && next.indices.all { previous[it] === next[it] }) return previous
            val retained = IdentityHashMap<StrokeRecord, Entry>(previous.size)
            for (block in previous.blocks) for (entry in block) retained[entry.stroke] = entry
            return VectorStrokeList(
                next.chunked(BLOCK) { chunk -> chunk.map { retained[it] ?: Entry(it) } }, next.size, null,
            )
        }

        fun append(previous: List<StrokeRecord>, added: List<StrokeRecord>): VectorStrokeList {
            val base = from(previous)
            if (added.isEmpty()) return base
            val blocks = base.blocks.toMutableList()
            var offset = 0
            val used = base.size % BLOCK
            if (used != 0) {
                offset = minOf(added.size, BLOCK - used)
                blocks[blocks.lastIndex] = blocks.last() + added.subList(0, offset).map(::Entry)
            }
            while (offset < added.size) {
                val end = minOf(added.size, offset + BLOCK)
                blocks.add(added.subList(offset, end).map(::Entry))
                offset = end
            }
            return VectorStrokeList(blocks, base.size + added.size, base.token)
        }
    }
}
