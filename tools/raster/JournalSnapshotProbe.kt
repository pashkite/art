package com.pashkite.artium.core.drawing.engine

fun main() {
    // Deliberately only reference snapshot overhead; no rasterization or command payload.
    for (n in listOf(100_000, 1_000_000, 10_000_000)) {
        val log = AppendOnlyCommandLog<Any>()
        val old = ArrayList<Any>(n)
        val marker = Any()
        repeat(n) { old.add(marker); log.append(marker) }
        var guard = 0L
        fun measure(f: () -> List<Any>, count: Int): Pair<Double, Double> {
            repeat(5) { guard += f().size }
            val times = LongArray(count) {
                val t = System.nanoTime()
                val snap = f()
                guard += snap.size
                System.nanoTime() - t
            }.sorted()
            return times[times.size / 2] / 1e6 to times[(times.size * 95 / 100).coerceAtMost(times.lastIndex)] / 1e6
        }
        println("n=$n copy(p50,p95)="+measure({old.toList()}, 20)+" snapshot(p50,p95)="+measure({log.snapshot()}, 1000)+" guard=$guard")
    }
}
