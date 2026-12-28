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
 * Immutable, balanced 32-way index over 128-entry leaves. A new version copies only
 * its rightmost path, not a list of every preceding block. Undo branches share all
 * untouched nodes. Bounds are conservative (null = unknown, always visited).
 */
internal class VectorStrokeList private constructor(
    private val root: Node?,
    private val depth: Int,
    override val size: Int,
    private val parentToken: Any?,
) : AbstractList<StrokeRecord>(), RandomAccess {
    private class Entry(val stroke: StrokeRecord) {
        val bounds = StrokeBounds.of(stroke.renderedPoints)
    }

    private sealed class Node(val count: Int, val bounds: StrokeBounds?)
    private class Leaf(val values: List<Entry>) : Node(values.size, combined(values) { it.bounds })
    private class Branch(val children: List<Node>) : Node(children.sumOf { it.count }, combined(children) { it.bounds })

    private val token = Any()

    private fun entry(i: Int): Entry {
        if (i !in indices) throw IndexOutOfBoundsException(i.toString())
        var node = checkNotNull(root)
        var index = i
        var level = depth
        while (node is Branch) {
            val capacity = capacity(level - 1)
            val child = (index / capacity).toInt()
            index = (index % capacity).toInt()
            node = node.children[child]
            level--
        }
        return (node as Leaf).values[index]
    }

    override fun get(index: Int): StrokeRecord = entry(index).stroke

    fun mayOverlap(index: Int, box: StrokeBounds): Boolean =
        entry(index).bounds?.overlaps(box) ?: true

    /** In document order (or reverse z-order); no list of all matching indices is allocated. */
    fun candidates(box: StrokeBounds, reverse: Boolean = false): Sequence<Int> = sequence {
        suspend fun SequenceScope<Int>.visit(node: Node, offset: Int) {
            if (node.bounds?.overlaps(box) == false) return
            when (node) {
                is Leaf -> {
                    val order = if (reverse) node.values.indices.reversed() else node.values.indices
                    for (i in order) if (node.values[i].bounds?.overlaps(box) != false) yield(offset + i)
                }
                is Branch -> {
                    if (reverse) {
                        var start = offset + node.count
                        for (child in node.children.asReversed()) { start -= child.count; visit(child, start) }
                    } else {
                        var start = offset
                        for (child in node.children) { visit(child, start); start += child.count }
                    }
                }
            }
        }
        root?.let { visit(it, 0) }
    }

    fun directlyExtends(previous: List<StrokeRecord>): Boolean =
        previous is VectorStrokeList && parentToken === previous.token

    companion object {
        private const val BLOCK = 128
        private const val FANOUT = 32

        private fun capacity(depth: Int): Long {
            var value = BLOCK.toLong()
            repeat(depth) { value *= FANOUT }
            return value
        }

        private inline fun <T> combined(values: List<T>, bounds: (T) -> StrokeBounds?): StrokeBounds? {
            if (values.isEmpty()) return null
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            for (value in values) {
                val box = bounds(value) ?: return null
                left = minOf(left, box.left)
                top = minOf(top, box.top)
                right = maxOf(right, box.right)
                bottom = maxOf(bottom, box.bottom)
            }
            return StrokeBounds(left, top, right, bottom)
        }

        private fun built(leaves: List<Node>, size: Int): VectorStrokeList {
            var nodes = leaves
            var depth = 0
            while (nodes.size > 1) {
                nodes = nodes.chunked(FANOUT) { Branch(it.toList()) }
                depth++
            }
            return VectorStrokeList(nodes.singleOrNull(), depth, size, null)
        }

        fun from(strokes: List<StrokeRecord>): VectorStrokeList =
            strokes as? VectorStrokeList ?: built(strokes.chunked(BLOCK) { Leaf(it.map(::Entry)) }, strokes.size)

        /** Retain bounds of untouched records across control edits and split/erase operations. */
        fun rebuild(previous: List<StrokeRecord>, next: List<StrokeRecord>): VectorStrokeList {
            if (previous !is VectorStrokeList) return from(next)
            if (next === previous) return previous
            if (next.size == previous.size && next.indices.all { previous[it] === next[it] }) return previous
            val retained = IdentityHashMap<StrokeRecord, Entry>(previous.size)
            for (i in previous.indices) previous.entry(i).let { retained[it.stroke] = it }
            return built(next.chunked(BLOCK) { Leaf(it.map { s -> retained[s] ?: Entry(s) }) }, next.size)
        }

        private fun appendInto(node: Node, depth: Int, added: List<Entry>): Node {
            check(added.isNotEmpty() && node.count.toLong() + added.size <= capacity(depth))
            if (node is Leaf) return Leaf(node.values + added)
            node as Branch
            val children = node.children.toMutableList()
            val last = children.last()
            val room = capacity(depth - 1) - last.count
            if (room > 0) {
                check(added.size <= room)
                children[children.lastIndex] = appendInto(last, depth - 1, added)
            } else children.add(path(depth - 1, added))
            return Branch(children)
        }

        private fun path(depth: Int, values: List<Entry>): Node =
            if (depth == 0) Leaf(values) else Branch(listOf(path(depth - 1, values)))

        fun append(previous: List<StrokeRecord>, added: List<StrokeRecord>): VectorStrokeList {
            val base = from(previous)
            if (added.isEmpty()) return base
            require(added.size <= Int.MAX_VALUE - base.size) { "Too many vector strokes" }
            var root = base.root
            var depth = base.depth
            var size = base.size
            var offset = 0
            while (offset < added.size) {
                val take = minOf(added.size - offset, BLOCK - size % BLOCK)
                val values = added.subList(offset, offset + take).map(::Entry)
                root = when {
                    root == null -> Leaf(values)
                    size.toLong() == capacity(depth) -> Branch(listOf(root, path(depth, values))).also { depth++ }
                    else -> appendInto(root, depth, values)
                }
                size += take
                offset += take
            }
            return VectorStrokeList(root, depth, size, base.token)
        }
    }
}
