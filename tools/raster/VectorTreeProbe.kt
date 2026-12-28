package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.*
import java.lang.management.ManagementFactory

/**
 * JVM-only append microbenchmark. Uses the actual vector index with repeated stroke references;
 * the legacy comparator copies the same number of leaf references and the tail. No rasterization,
 * input latency, disk I/O or real stroke payload allocation is measured.
 */
fun main() {
    val stroke = StrokeRecord("s", "v", emptyList(), listOf(Vec2(1f, 1f)),
        StrokeStyle("round", BrushType.ROUND_BRUSH, colorArgb = 0xff000000, sizePx = 2f),
        isVector = true, createdAtMs = 1)
    val meter = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    var guard = 0L
    fun measure(iterations: Int, f: () -> Int): Triple<Double, Double, Long> {
        repeat(300) { guard += f() }
        val before = meter.currentThreadAllocatedBytes
        val times = LongArray(iterations) {
            val start = System.nanoTime()
            guard += f()
            System.nanoTime() - start
        }.sorted()
        return Triple(times[times.size / 2] / 1e6, times[(times.size * 95 / 100).coerceAtMost(times.lastIndex)] / 1e6,
            (meter.currentThreadAllocatedBytes - before) / iterations)
    }
    for (n in listOf(100_000, 1_000_000, 10_000_000)) {
        val base = VectorStrokeList.from(List(n) { stroke })
        // Exact old flat block-list shape for append, without duplicating all Entry/Bounds objects.
        val blocks = List((n + 127) / 128) { i -> List(minOf(128, n - i * 128)) { stroke } }
        val old = measure(300) {
            val next = blocks.toMutableList()
            if (n % 128 == 0) next.add(listOf(stroke)) else next[next.lastIndex] = next.last() + stroke
            next.size + next.last().size
        }
        val tree = measure(1000) {
            val next = VectorStrokeList.append(base, listOf(stroke))
            check(next.last() === stroke)
            next.size
        }
        println("n=$n flat(p50ms,p95ms,bytes/op)=$old tree=$tree guard=$guard")
    }
}
