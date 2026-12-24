package com.pashkite.artium.core.drawing.brush

import com.pashkite.artium.core.model.GrainTexture
import com.pashkite.artium.core.model.TipShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Shapes and surfaces of the brush engine, drawn by formula: nothing here comes from another program or a photo. */
internal object TipTextures {
    const val GRAIN_SIDE = 256
    private const val SIDE = 128

    /** A mark at several sizes, each half of the one before, so that a small brush does not flicker. */
    class Mips(val levels: List<FloatArray>) {
        /** Coverage at ([u], [v]) in -1..1 when the mark is about [px] pixels wide. */
        fun at(u: Float, v: Float, level: Int): Float {
            val a = levels[level]
            val side = SIDE shr level
            val x = (u * 0.5f + 0.5f) * side - 0.5f
            val y = (v * 0.5f + 0.5f) * side - 0.5f
            val ix = floorInt(x); val iy = floorInt(y)
            val fx = x - ix; val fy = y - iy
            fun p(i: Int, j: Int) = if (i < 0 || j < 0 || i >= side || j >= side) 0f else a[j * side + i]
            return (p(ix, iy) * (1 - fx) + p(ix + 1, iy) * fx) * (1 - fy) + (p(ix, iy + 1) * (1 - fx) + p(ix + 1, iy + 1) * fx) * fy
        }

        fun levelFor(px: Float): Int {
            var level = 0
            while (level < levels.size - 1 && (SIDE shr (level + 1)) >= px) level++
            return level
        }
    }

    private val tips = HashMap<TipShape, Mips>()
    private val grains = HashMap<GrainTexture, FloatArray>()

    fun tip(shape: TipShape): Mips = synchronized(tips) {
        tips.getOrPut(shape) {
            val levels = ArrayList<FloatArray>()
            levels += FloatArray(SIDE * SIDE) { i -> tipAt(shape, ((i % SIDE) + 0.5f) / SIDE * 2 - 1, ((i / SIDE) + 0.5f) / SIDE * 2 - 1).coerceIn(0f, 1f) }
            var side = SIDE
            while (side > 8) {
                val from = levels.last(); val n = side / 2; val w = side
                levels += FloatArray(n * n) { i -> val x = i % n * 2; val y = i / n * 2; (from[y * w + x] + from[y * w + x + 1] + from[(y + 1) * w + x] + from[(y + 1) * w + x + 1]) / 4 }
                side = n
            }
            Mips(levels)
        }
    }

    /** Height of the surface, 0..1 with an even spread, repeating every [GRAIN_SIDE] pixels. */
    fun grain(texture: GrainTexture): FloatArray = synchronized(grains) {
        grains.getOrPut(texture) {
            val raw = FloatArray(GRAIN_SIDE * GRAIN_SIDE) { i -> grainAt(texture, i % GRAIN_SIDE, i / GRAIN_SIDE) }
            // Spread evenly, so that a given strength covers about the same share of every surface.
            val order = raw.indices.sortedBy { raw[it] }
            FloatArray(raw.size).also { out -> order.forEachIndexed { rank, i -> out[i] = rank / (raw.size - 1f) } }
        }
    }

    private fun grainAt(t: GrainTexture, x: Int, y: Int): Float = when (t) {
        GrainTexture.NONE -> 1f
        GrainTexture.PAPER -> 0.65f * noise(x, y, 2) + 0.35f * noise(x, y, 8)
        GrainTexture.WATERCOLOR -> 0.55f * noise(x, y, 8) + 0.30f * noise(x, y, 4) + 0.15f * noise(x, y, 32)
        GrainTexture.CANVAS -> {
            val a = abs(sin(PI.toFloat() * x / 4)); val b = abs(sin(PI.toFloat() * y / 4))
            0.75f * (if ((x / 4 + y / 4) % 2 == 0) a else b) + 0.25f * noise(x, y, 4)
        }
        GrainTexture.ROUGH -> abs(noise(x, y, 16) - 0.5f) * 1.2f + 0.4f * noise(x, y, 4)
    }

    /** Smooth noise with bumps [cell] pixels wide that joins up at the edges of the tile. */
    private fun noise(x: Int, y: Int, cell: Int): Float {
        val n = GRAIN_SIDE / cell
        val ix = x / cell; val iy = y / cell
        val fx = (x % cell) / cell.toFloat(); val fy = (y % cell) / cell.toFloat()
        val sx = fx * fx * (3 - 2 * fx); val sy = fy * fy * (3 - 2 * fy)
        fun h(i: Int, j: Int) = hash(i % n + cell * 7919, j % n)
        return (h(ix, iy) * (1 - sx) + h(ix + 1, iy) * sx) * (1 - sy) + (h(ix, iy + 1) * (1 - sx) + h(ix + 1, iy + 1) * sx) * sy
    }

    private fun soft(u: Float, v: Float, cell: Float, seed: Int): Float {
        val x = (u + 1) / cell; val y = (v + 1) / cell
        val ix = floorInt(x); val iy = floorInt(y)
        val fx = x - ix; val fy = y - iy
        val sx = fx * fx * (3 - 2 * fx); val sy = fy * fy * (3 - 2 * fy)
        fun h(i: Int, j: Int) = hash(i + seed * 131, j)
        return (h(ix, iy) * (1 - sx) + h(ix + 1, iy) * sx) * (1 - sy) + (h(ix, iy + 1) * (1 - sx) + h(ix + 1, iy + 1) * sx) * sy
    }

    private fun step(from: Float, to: Float, v: Float) = ((v - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun dots(u: Float, v: Float, n: Int, seed: Int, spread: Float, small: Float, large: Float): Float {
        var best = 0f
        for (k in 0 until n) {
            val a = hash(k, seed) * 2 * PI.toFloat(); val d = sqrt(hash(k, seed + 1)) * spread
            val r = small + (large - small) * hash(k, seed + 2).pow(2)
            best = max(best, step(r, r * 0.7f, hypot(u - d * cos(a), v - d * sin(a))))
        }
        return best
    }

    private fun tipAt(shape: TipShape, u: Float, v: Float): Float {
        val r = hypot(u, v)
        return when (shape) {
            TipShape.ROUND -> step(1f, 0.97f, r)
            TipShape.SQUARE -> step(0.98f, 0.94f, max(abs(u), abs(v)))
            // Rows of hairs across the stroke (v), short along it (u).
            TipShape.BRISTLE -> step(1f, 0.8f, hypot(u * 2.6f, v)) * step(0.28f, 0.62f, soft(0f, v, 0.055f, 3) * 0.75f + soft(u, v, 0.12f, 4) * 0.35f)
            TipShape.CHALK -> step(1f, 0.72f, r + 0.22f * (soft(u, v, 0.22f, 5) - 0.5f)) * step(0.22f, 0.62f, 0.6f * soft(u, v, 0.07f, 6) + 0.4f * soft(u, v, 0.25f, 7))
            TipShape.SPONGE -> step(1f, 0.75f, r + 0.3f * (soft(u, v, 0.3f, 8) - 0.5f)) * step(0.42f, 0.55f, 0.55f * soft(u, v, 0.16f, 9) + 0.45f * soft(u, v, 0.4f, 10))
            TipShape.SPLATTER -> dots(u, v, 34, 11, 0.9f, 0.015f, 0.17f)
            TipShape.CLOUD -> {
                val d = r + 0.75f * (0.6f * soft(u, v, 0.5f, 12) + 0.4f * soft(u, v, 0.2f, 13) - 0.5f)
                step(0.95f, 0.15f, d) * (0.6f + 0.4f * soft(u, v, 0.3f, 14))
            }
            TipShape.LEAF -> {
                val half = 0.46f * sin(PI.toFloat() * ((u + 1) / 2).pow(0.8f))
                step(0f, 0.03f, half - abs(v)) * (1f - 0.55f * exp(-(v * v) / 0.0006f))
            }
            TipShape.GRASS -> {
                var a = 0f
                for (k in -3..3) {
                    val t = (1 - v) / 2 // 0 at the foot, 1 at the tip
                    val x = k * 0.11f + k * 0.17f * t * t
                    val reach = 1f - 0.12f * abs(k) - 0.15f * hash(k + 9, 15)
                    if (t < reach) a = max(a, step(0f, 0.025f, 0.075f * (1 - t / reach) + 0.01f - abs(u - x)))
                }
                a
            }
            TipShape.PETAL -> {
                val x = u + 0.05f
                val half = 0.62f * sqrt(max(0f, 1 - x * x)) * (0.55f + 0.45f * step(-1f, 0.5f, x))
                val notch = step(0.0f, 0.05f, abs(v) * 1.6f + (0.93f - u) - 0.16f)
                step(0f, 0.04f, half - abs(v)) * notch * (0.82f + 0.18f * step(-0.9f, 0.8f, u))
            }
            TipShape.SPARKLE -> {
                val star = max(0f, 1 - r) * (exp(-abs(u) * 34f) + exp(-abs(v) * 34f))
                min(1f, star + exp(-r * r / 0.012f))
            }
            TipShape.HAIR -> {
                var a = 0f
                for (k in 0 until 9) {
                    val y = -0.88f + 0.22f * k + 0.07f * (hash(k, 16) - 0.5f)
                    val w = 0.018f + 0.05f * hash(k, 17)
                    a = max(a, step(w, w * 0.4f, hypot(u * 0.35f, v - y)))
                }
                a
            }
        }
    }
}

internal fun floorInt(v: Float): Int { val i = v.toInt(); return if (v < i) i - 1 else i }

/** An even spread of 0..1 for a pair of whole numbers. */
internal fun hash(x: Int, y: Int): Float {
    var h = x * 374761393 + y * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xFFFFFF) / 16777215f
}
