package com.pashkite.artium.feature.practice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cuts clothes for a body in its rest pose (ADR-0032). A garment is a part of the skin moved outwards and
 * smoothed, so it hangs rather than sticks; it keeps the skin's bones and therefore follows every pose and
 * every proportion. Each layer is laid over the one below. Skirts are separate rings around the hips.
 */
internal object Wardrobe {
    enum class Dye { TOP, BOTTOM, OUTER, SOCKS, SHOES, RIBBON, SOLE }

    /** [trim] above 0 is dyed [trimDye]. */
    class Garment(val mesh: SkinnedMesh, val dye: Dye, val trim: FloatArray? = null, val trimDye: Dye = dye)

    /** [skin]: triangles of the body that still show. [bare]: above 0 where that is skin and not the suit. */
    class Dressed(val garments: List<Garment>, val skin: ShortArray, val bare: FloatArray)

    private val cache = object : LinkedHashMap<Pair<String, Outfit>, Dressed>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, Outfit>, Dressed>?) = size > 8
    }

    fun dress(meshName: String, body: SkinnedMesh, outfit: Outfit): Dressed {
        val key = meshName to outfit.cut()
        synchronized(cache) { cache[key]?.let { return it } }
        return Tailor(body, key.second).make().also { synchronized(cache) { cache[key] = it } }
    }

    private class Tailor(val body: SkinnedMesh, val o: Outfit) {
        val count = body.vertexCount
        val rest = body.positions
        /** Surface of the outermost layer so far. */
        val top = rest.copyOf()
        /** The last garment that hides this part of the skin and everything between; -1 = none. */
        val hiddenBy = IntArray(count) { -1 }
        val sources = HashMap<Garment, IntArray>()
        val garments = ArrayList<Garment>()
        val arm = BooleanArray(count) { body.parts[it].toInt() == 3 || body.parts[it].toInt() == 5 }
        val armWeight = FloatArray(count).also { out ->
            val arms = body.boneNames.map { n -> !(n in TRUNK || n.startsWith("clavicle") || LEGS.any(n::startsWith)) }
            for (i in 0 until count) for (k in 0 until 4) if (arms[body.boneIndices[i * 4 + k].toInt() and 0xFF]) out[i] += (body.boneWeights[i * 4 + k].toInt() and 0xFF) / 255f
        }
        val next: Array<IntArray> by lazy {
            val sets = Array(count) { LinkedHashSet<Int>() }
            for (t in 0 until body.triangleCount) {
                val (a, b, c) = IntArray(3) { body.triangles[t * 3 + it].toInt() and 0xFFFF }
                sets[a] += b; sets[a] += c; sets[b] += a; sets[b] += c; sets[c] += a; sets[c] += b
            }
            Array(count) { sets[it].toIntArray() }
        }

        /** What [x], [y] and [z] read: the body, or while a layer is being cut the cloth itself, so that hems come out straight. */
        var at = rest
        fun x(i: Int) = at[i * 3]
        fun y(i: Int) = at[i * 3 + 1]
        fun z(i: Int) = at[i * 3 + 2]

        /** An edge that only exists in front. */
        fun front(i: Int, v: Float) = v + 3f * max(0f, 0.015f - z(i))

        val floor = (0 until count).minOf { rest[it * 3 + 1] }
        val shoulder = body.restPositions[body.boneNames.indexOf("shoulder_R")].x

        fun make(): Dressed {
            when (o.legs) {
                LegWear.ANKLE_SOCKS -> layer(Dye.SOCKS, { -0.845f - y(it) }, { 0.003f }, 0)
                LegWear.KNEE_SOCKS -> layer(Dye.SOCKS, { -0.575f - y(it) }, { 0.004f }, 1)
                else -> Unit
            }
            when (o.shoes) {
                ShoeWear.SNEAKERS -> shoe(-0.885f, 0.012f)
                ShoeWear.LOAFERS -> shoe(-0.925f, 0.008f, low = true)
                ShoeWear.BOOTS -> shoe(-0.68f, 0.013f)
                ShoeWear.NONE -> Unit
            }
            if (o.top.tucked) top()
            bottom()
            if (!o.top.tucked && o.top != TopWear.NONE) top()
            outer()
            // What lies under other cloth is left out, so that it cannot come through in a bent pose.
            fun seen(tri: ShortArray, layer: Int, source: (Int) -> Int): ShortArray {
                val left = ArrayList<Short>()
                for (t in tri.indices step 3) if ((0 until 3).any { hiddenBy[source(tri[t + it].toInt() and 0xFFFF)] <= layer }) for (k in 0 until 3) left += tri[t + k]
                return left.toShortArray()
            }
            val worn = garments.mapIndexed { layer, g ->
                val from = sources[g] ?: return@mapIndexed g
                val m = g.mesh
                Garment(SkinnedMesh(m.boneNames, m.restPositions, m.positions, m.normals, m.parts, m.boneIndices, m.boneWeights, seen(m.triangles, layer) { from[it] }), g.dye, g.trim, g.trimDye)
            }.filter { it.mesh.triangleCount > 0 }
            val bare = FloatArray(count) { i ->
                var b = body.bare[i]
                if (o.top != TopWear.NONE) b = max(b, if (arm[i]) 1f else y(i) - 0.3f)
                // The suit always stays on down to the thigh.
                if (o.bottom != BottomWear.NONE && o.legs != LegWear.TIGHTS && !arm[i]) b = max(b, -0.34f - y(i))
                b
            }
            return Dressed(worn, seen(body.triangles, -1) { it }, bare)
        }

        // ---- tops ----

        val hem get() = when (o.top) { TopWear.SHIRT, TopWear.SAILOR, TopWear.SLEEVELESS -> 0.10f; TopWear.TSHIRT -> -0.035f; else -> -0.05f }

        /** Below the neckline: lower in front than behind, by [drop] at the middle. */
        fun collar(i: Int, height: Float, drop: Float) = height - drop * smooth(-0.04f, 0.09f, z(i)) * (1f - smooth(0.03f, 0.13f, abs(x(i)))) - y(i)

        fun sleeve(i: Int, end: Float) = if (arm[i]) y(i) - end else 1f

        fun top() {
            fun trunk(i: Int) = if (arm[i]) 1f else y(i) - hem
            when (o.top) {
                TopWear.NONE -> Unit
                TopWear.SLEEVELESS -> layer(Dye.TOP, { i -> min(min(trunk(i), 0.80f * shoulder + (if (arm[i]) 0f else 0.07f * smooth(0.57f, 0.47f, y(i))) - abs(x(i))), min(collar(i, 0.740f, 0.10f), if (arm[i]) 0.5f * (y(i) - 0.5f) else 1f)) }, { 0.007f }, 4)
                TopWear.TSHIRT -> layer(Dye.TOP, { i -> min(min(trunk(i), sleeve(i, 0.455f)), collar(i, 0.752f, 0.055f)) }, { i -> if (arm[i]) 0.012f + 0.09f * max(0f, 0.6f - y(i)) else 0.011f + 0.05f * max(0f, 0.2f - y(i)) }, 14)
                TopWear.SHIRT -> {
                    layer(Dye.TOP, { i -> min(min(trunk(i), sleeve(i, 0.115f)), collar(i, 0.755f, 0.03f)) }, { i -> if (arm[i]) 0.012f - 0.007f * smooth(0.18f, 0.14f, y(i)) else 0.010f }, 8)
                    // The folded collar, open in front.
                    layer(Dye.TOP, { i -> if (arm[i]) -1f else min(min(min(0.775f - y(i), 0.086f - abs(x(i))), y(i) - (0.722f - 0.045f * smooth(0f, 0.06f, z(i)))), front(i, abs(x(i)) - 0.006f - 0.45f * max(0f, 0.735f - y(i)))) }, { i -> 0.006f + 0.16f * max(0f, 0.775f - y(i)) }, 0)
                }
                TopWear.SAILOR -> {
                    fun vee(i: Int) = front(i, abs(x(i)) - 0.42f * (y(i) - 0.575f))
                    layer(Dye.TOP, { i -> min(min(trunk(i), sleeve(i, 0.455f)), min(0.752f - y(i), vee(i))) }, { i -> if (arm[i]) 0.012f + 0.08f * max(0f, 0.6f - y(i)) else 0.010f }, 8)
                    layer(Dye.BOTTOM, { i -> min(min(0.756f - y(i), vee(i) + 0.005f), if (z(i) > 0f) min(0.62f * (y(i) - 0.535f) - abs(x(i)), y(i) - 0.535f) else min(y(i) - 0.52f, 0.115f - abs(x(i)))) }, { 0.006f }, 0)
                    ribbon(0.545f)
                }
                TopWear.SWEATER, TopWear.HOODIE -> {
                    val hood = o.top == TopWear.HOODIE
                    layer(Dye.TOP, { i -> min(min(trunk(i), sleeve(i, 0.095f)), collar(i, 0.762f, 0.03f)) }, { i ->
                        val sleeve = mix(0.007f, 0.022f, smooth(0.13f, 0.19f, y(i))) * mix(1f, 0.6f, smooth(0.5f, 0.66f, y(i)))
                        val trunk = mix(0.012f, 0.026f, smooth(hem + 0.03f, hem + 0.09f, y(i))) * mix(1f, 0.5f, smooth(0.55f, 0.70f, y(i)))
                        mix(trunk, sleeve, armWeight[i])
                    }, 18)
                    // The hood lies folded behind the neck and meets under the chin.
                    if (hood) layer(Dye.TOP, { i -> if (arm[i]) -1f else min(min(0.800f - 0.045f * smooth(-0.03f, 0.06f, z(i)) - y(i), 0.135f - abs(x(i))), y(i) - 0.600f - 0.115f * smooth(-0.03f, 0.06f, z(i))) }, { i ->
                        0.012f + 0.055f * bump(y(i), 0.70f, 0.13f) * smooth(0.06f, -0.04f, z(i))
                    }, 3)
                }
            }
        }

        fun ribbon(height: Float) {
            val front = (0 until count).filter { !arm[it] && abs(x(it)) < 0.03f && abs(y(it) - height) < 0.03f && z(it) > 0f }.maxOfOrNull { top[it * 3 + 2] } ?: return
            val b = Builder()
            fun ball(cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float) {
                val rows = 8; val seg = 12
                val at = b.size
                val c = cos(tilt); val s = sin(tilt)
                for (r in 0..rows) for (k in 0..seg) {
                    val a = PI.toFloat() * r / rows; val e = 2 * PI.toFloat() * k / seg
                    val px = rx * cos(a); val py = ry * sin(a) * cos(e)
                    b.point(cx + c * px - s * py, cy + s * px + c * py, front + 0.004f + 0.010f * sin(a) * sin(e), CHEST, 2)
                }
                for (r in 0 until rows) for (k in 0 until seg) b.quad(at + r * (seg + 1) + k, at + r * (seg + 1) + k + 1, at + (r + 1) * (seg + 1) + k + 1, at + (r + 1) * (seg + 1) + k)
            }
            for (k in intArrayOf(-1, 1)) {
                ball(k * 0.034f, height + 0.004f, 0.030f, 0.017f, k * 0.25f)
                ball(k * 0.018f, height - 0.040f, 0.036f, 0.009f, k * -1.15f)
            }
            ball(0f, height, 0.010f, 0.011f, 0f)
            garments += Garment(b.mesh(), Dye.RIBBON)
        }

        // ---- trousers, skirts ----

        /** Where trousers and skirts end at the top: at the waist, or just inside a loose top. */
        val waist get() = if (o.top.tucked || o.top == TopWear.NONE) 0.165f else hem + 0.03f

        fun bottom() {
            fun legs(i: Int, end: Float) = if (arm[i]) -1f else min(waist - y(i), y(i) - end)
            when (o.bottom) {
                BottomWear.NONE -> Unit
                BottomWear.SHORTS -> layer(Dye.BOTTOM, { legs(it, -0.35f) }, { i -> 0.008f + 0.07f * max(0f, -0.05f - y(i)) }, 10)
                BottomWear.TROUSERS -> layer(Dye.BOTTOM, { legs(it, -0.905f) }, { i -> 0.008f + 0.012f * smooth(-0.2f, -0.8f, y(i)) }, 10)
                BottomWear.WIDE -> layer(Dye.BOTTOM, { legs(it, -0.935f) }, { i -> 0.008f + 0.046f * smooth(-0.02f, -0.75f, y(i)) }, 24)
                BottomWear.PLEATED -> skirt(-0.42f, 0.30f, 22)
                BottomWear.SKIRT -> skirt(-0.46f, 0.32f, 0)
                BottomWear.LONG_SKIRT -> skirt(-0.86f, 0.17f, 0)
            }
        }

        fun skirt(end: Float, flare: Float, pleats: Int) {
            // Straight as far as a jacket or coat lies over it.
            ring(Dye.BOTTOM, waist, end, flare, pleats, flareFrom = when (o.outer) { OuterWear.NONE -> 0.04f; OuterWear.BLAZER -> -0.06f; OuterWear.COAT -> -0.25f })
            for (i in 0 until count) if (!arm[i] && y(i) < waist) for (k in 0 until 3) top[i * 3 + k] += 0.018f * body.normals[i * 3 + k]
        }

        /** Cloth all around the hips, widening by [flare] below [flareFrom]; [gapAngle] each side of the front stays open. */
        fun ring(dye: Dye, waist: Float, end: Float, flare: Float, pleats: Int, flareFrom: Float, gapAngle: Float = 0f, extra: Float = 0f) {
            val rows = ((waist - end) / 0.03f).toInt() + 2
            val dirs = 72
            // The outline of the body at each height, as seen from above: what a cloth stretched around it would follow.
            val radius = Array(rows + 1) { FloatArray(dirs) }
            val close = Array(rows + 1) { FloatArray(dirs) }
            val h = FloatArray(dirs)
            for (r in 0..rows) {
                val yy = mix(waist, end, r.toFloat() / rows)
                h.fill(0f)
                for (i in 0 until count) if (!arm[i] && abs(y(i) - yy) < 0.022f) for (d in 0 until dirs) {
                    h[d] = max(h[d], top[i * 3] * SIN[d] + top[i * 3 + 2] * COS[d])
                }
                for (d in 0 until dirs) {
                    var near = Float.MAX_VALUE
                    for (e in -15..15) near = min(near, h[(d + e + dirs) % dirs] / cos(2 * PI.toFloat() * e / dirs))
                    val snug = near + 0.010f + extra
                    close[r][d] = snug
                    radius[r][d] = if (r == 0) snug else max(snug, radius[r - 1][d] + (if (yy < flareFrom) flare else 0f) * (waist - end) / rows)
                }
            }
            fun at(a: Float, r: Int): Float {
                val f = ((a / (2 * PI.toFloat())) * dirs + dirs) % dirs
                return mix(radius[r][f.toInt() % dirs], radius[r][(f.toInt() + 1) % dirs], f - f.toInt())
            }
            val b = Builder()
            val loose = flareFrom + 0.05f
            val panels = if (pleats > 0) pleats else 1
            val cols = if (pleats > 0) 4 else dirs
            for (p in 0 until panels) {
                val first = b.size
                // One column more than the panel is wide: the step under the next panel.
                val last = if (pleats > 0) cols + 1 else cols
                for (r in 0..rows) for (c in 0..last) {
                    val u = min(c, cols).toFloat() / cols
                    val a = gapAngle + (2 * PI.toFloat() - 2 * gapAngle) * (p + u) / panels
                    val yy = mix(waist, end, r.toFloat() / rows)
                    val open = smooth(loose, loose - 0.3f, yy)
                    // Knife pleats: every panel starts under the one before it.
                    val fold = if (pleats > 0) 0.018f * open * (if (c > cols) 0f else u) else 0.008f * smooth(-0.05f, -0.4f, yy) * cos(9 * a) + 0.006f
                    val rr = at(a, r) + fold
                    val snug = close[r][(a / (2 * PI.toFloat()) * dirs).toInt() % dirs] + 0.006f
                    b.point(rr * sin(a), yy, rr * cos(a), skirtBones(rr * sin(a), yy, rr * cos(a)), if (pleats > 0) 40 + p % 2 else 4, max(0f, rr - snug).let { Vec3(it * sin(a), 0f, it * cos(a)) })
                }
                for (r in 0 until rows) for (c in 0 until last) (first + r * (last + 1) + c).let { q -> b.quad(q, q + last + 1, q + last + 2, q + 1) }
            }
            garments += Garment(b.mesh(), dye)
        }

        private val hips by lazy { (0 until count).filter { !arm[it] && rest[it * 3 + 1] in -0.30f..0.24f }.toIntArray() }

        /**
         * At the hips cloth bends exactly as the skin under it does, or the skin would come through; from
         * there down it goes with the leg on its side, between the legs with both.
         */
        fun skirtBones(x: Float, y: Float, z: Float): Map<String, Float> {
            val right = smooth(-0.085f, 0.085f, x)
            val shin = 0.85f * smooth(-0.43f, -0.60f, y)
            val free = smooth(-0.12f, -0.26f, y)
            val out = HashMap<String, Float>()
            out["hip_R"] = free * right * (1f - shin); out["hip_L"] = free * (1f - right) * (1f - shin)
            out["knee_R"] = free * right * shin; out["knee_L"] = free * (1f - right) * shin
            if (free < 1f) {
                fun far(i: Int): Float { val a = rest[i * 3] - x; val b = rest[i * 3 + 1] - y; val c = rest[i * 3 + 2] - z; return a * a + b * b + c * c }
                // Several neighbours, so that the cloth does not pick up the grain of the mesh.
                val near = IntArray(NEIGHBOURS) { -1 }
                val gap = FloatArray(NEIGHBOURS) { Float.MAX_VALUE }
                for (i in hips) {
                    var d = far(i)
                    if (d >= gap[NEIGHBOURS - 1]) continue
                    var v = i
                    for (k in 0 until NEIGHBOURS) if (d < gap[k]) { val a = gap[k]; val b = near[k]; gap[k] = d; near[k] = v; d = a; v = b }
                }
                for (v in near) for (k in 0 until 4) {
                    val w = (body.boneWeights[v * 4 + k].toInt() and 0xFF) / 255f
                    if (w > 0f) out.merge(body.boneNames[body.boneIndices[v * 4 + k].toInt() and 0xFF], w * (1f - free) / NEIGHBOURS, Float::plus)
                }
            }
            return out
        }

        // ---- the rest ----

        fun outer() {
            if (o.outer == OuterWear.NONE) return
            val coat = o.outer == OuterWear.COAT
            val end = if (coat) 0.13f else -0.075f
            val button = if (coat) 0.30f else 0.33f
            // Open at the chest and again below the button.
            fun gap(i: Int) = if (y(i) > button) min(0.066f, 0.24f * (y(i) - button)) else 0.10f * (button - y(i))
            fun open(i: Int) = if (arm[i] || coat && y(i) < button) 1f else front(i, abs(x(i)) - 0.004f - gap(i))
            layer(Dye.OUTER, { i -> min(min(if (arm[i]) 1f else y(i) - end, sleeve(i, 0.125f)), min(0.762f - y(i), open(i))) }, { i -> if (arm[i]) 0.012f else 0.010f + 0.05f * max(0f, 0.15f - y(i)) }, 12)
            layer(Dye.OUTER, { i -> if (arm[i]) -1f else min(min(open(i) + 0.004f, 0.768f - y(i)), mix(y(i) - 0.715f, min(gap(i) + 0.045f * smooth(button, button + 0.16f, y(i)) - abs(x(i)), y(i) - button - 0.02f), smooth(-0.01f, 0.02f, z(i)))) }, { 0.005f }, 0)
            if (coat) {
                ring(Dye.OUTER, 0.175f, -0.62f, 0.20f, 0, flareFrom = 0.02f, gapAngle = 0.05f)
                ring(Dye.OUTER, 0.195f, 0.145f, 0f, 0, flareFrom = -1f, extra = 0.005f)
            }
        }

        fun shoe(end: Float, thick: Float, low: Boolean = false) {
            // A low shoe leaves the instep free.
            layer(Dye.SHOES, { i -> end - y(i) + if (low) -0.03f * smooth(0.02f, 0.07f, z(i)) * (1f - smooth(0.10f, 0.14f, z(i))) else 0f }, { thick }, 3, trim = { floor + 0.020f - y(it) }, trimDye = Dye.SOLE)
        }

        /**
         * One layer: where [covers] is above 0 (roughly a distance to the edge), [gap] away from what is
         * already worn, smoothed [rounds] times but never closer than [keep] of the gap.
         */
        fun layer(
            dye: Dye, covers: (Int) -> Float, gap: (Int) -> Float, rounds: Int, keep: Float = 0.6f,
            trim: ((Int) -> Float)? = null, trimDye: Dye = dye,
        ) {
            at = rest
            var s = FloatArray(count, covers)
            val active = BooleanArray(count) { s[it] > -0.06f }
            val n = body.normals
            var g = top.copyOf()
            val want = FloatArray(count) { if (active[it]) gap(it) else 0f }
            for (i in 0 until count) if (active[i]) for (k in 0 until 3) g[i * 3 + k] += n[i * 3 + k] * want[i]
            repeat(rounds) {
                val old = g
                g = old.copyOf()
                for (i in 0 until count) {
                    if (!active[i] || next[i].any { !active[it] }) continue
                    for (k in 0 until 3) {
                        var sum = 0f
                        for (j in next[i]) sum += old[j * 3 + k]
                        g[i * 3 + k] = (old[i * 3 + k] + sum / next[i].size) / 2
                    }
                }
            }
            for (i in 0 until count) if (active[i]) {
                var d = 0f
                for (k in 0 until 3) d += (g[i * 3 + k] - top[i * 3 + k]) * n[i * 3 + k]
                val short = want[i] * keep - d
                if (short > 0f) for (k in 0 until 3) g[i * 3 + k] += n[i * 3 + k] * short
                g[i * 3 + 1] = max(g[i * 3 + 1], floor)
                // The legs of wide trousers must not pass through each other.
                if (y(i) < -0.14f && !arm[i]) g[i * 3] = if (x(i) > 0f) max(g[i * 3], 0.002f) else min(g[i * 3], -0.002f)
            }
            // Cut where the cloth is now, not where the skin under it is.
            at = g
            s = FloatArray(count) { if (active[it]) covers(it) else -1f }
            val b = Builder()
            val trims = ArrayList<Float>()
            val kept = IntArray(count) { -1 }
            val cut = HashMap<Long, Int>()
            fun whole(i: Int): Int {
                if (kept[i] < 0) {
                    kept[i] = b.size
                    b.copy(g, i, i, 0f)
                    trim?.let { trims += it(i) }
                }
                return kept[i]
            }
            fun between(i: Int, j: Int): Int = cut.getOrPut(min(i, j).toLong() * count + max(i, j)) {
                val t = s[i] / (s[i] - s[j])
                b.copy(g, i, j, t)
                trim?.let { trims += mix(it(i), it(j), t) }
                b.size - 1
            }
            val poly = ArrayList<Int>(4)
            for (t in 0 until body.triangleCount) {
                val v = IntArray(3) { body.triangles[t * 3 + it].toInt() and 0xFFFF }
                if (v.all { s[it] <= 0f }) continue
                poly.clear()
                for (k in 0 until 3) {
                    val i = v[k]; val j = v[(k + 1) % 3]
                    if (s[i] > 0f) poly += whole(i)
                    if ((s[i] > 0f) != (s[j] > 0f)) poly += between(i, j)
                }
                for (k in 1 until poly.size - 1) b.triangle(poly[0], poly[k], poly[k + 1])
            }
            // A little past the edge too, so that a layer cut along the same edge does not sink there.
            for (i in 0 until count) if (s[i] > -0.025f && active[i]) {
                for (k in 0 until 3) top[i * 3 + k] = g[i * 3 + k]
                if (s[i] > 0.035f && b.size > 0) hiddenBy[i] = garments.size
            }
            at = rest
            if (b.size > 0) garments += Garment(b.mesh(), dye, trim?.let { trims.toFloatArray() }, trimDye).also { sources[it] = b.source.toIntArray() }
        }

        /** Collects points with their bones, then works out the normals. */
        inner class Builder {
            private val pos = ArrayList<Float>()
            private val part = ArrayList<Byte>()
            private val bone = ArrayList<Byte>()
            private val weight = ArrayList<Byte>()
            private val tri = ArrayList<Short>()
            private val slack = ArrayList<Float>()
            val size get() = part.size
            val source = ArrayList<Int>()

            fun point(x: Float, y: Float, z: Float, bones: Map<String, Float>, partOf: Int, loose: Vec3? = null) {
                if (loose != null) { slack += loose.x; slack += loose.y; slack += loose.z }
                pos += x; pos += y; pos += z
                part += partOf.toByte()
                bones(bones.entries.associate { body.boneNames.indexOf(it.key) to it.value })
            }

            /** The point [t] of the way from vertex [i] to [j] of the body, at the positions [g]. */
            fun copy(g: FloatArray, i: Int, j: Int, t: Float) {
                for (k in 0 until 3) pos += mix(g[i * 3 + k], g[j * 3 + k], t)
                part += body.parts[i]
                source += i
                val w = HashMap<Int, Float>()
                for (k in 0 until 4) {
                    w.merge(body.boneIndices[i * 4 + k].toInt() and 0xFF, (body.boneWeights[i * 4 + k].toInt() and 0xFF) * (1f - t), Float::plus)
                    if (t > 0f) w.merge(body.boneIndices[j * 4 + k].toInt() and 0xFF, (body.boneWeights[j * 4 + k].toInt() and 0xFF) * t, Float::plus)
                }
                bones(w)
            }

            private fun bones(w: Map<Int, Float>) {
                val best = w.entries.filter { it.value > 0f }.sortedByDescending { it.value }.take(4)
                val total = best.sumOf { it.value.toDouble() }.toFloat()
                val parts = IntArray(4) { k -> best.getOrNull(k)?.let { (it.value / total * 255f).toInt() } ?: 0 }
                parts[0] += 255 - parts.sum()
                for (k in 0 until 4) { bone += (best.getOrNull(k)?.key ?: 0).toByte(); weight += parts[k].toByte() }
            }

            fun triangle(a: Int, b: Int, c: Int) { tri += a.toShort(); tri += b.toShort(); tri += c.toShort() }
            fun quad(a: Int, b: Int, c: Int, d: Int) { triangle(a, b, c); triangle(a, c, d) }

            fun mesh(): SkinnedMesh {
                val p = pos.toFloatArray()
                val n = FloatArray(p.size)
                for (t in 0 until tri.size / 3) {
                    val (a, b, c) = IntArray(3) { (tri[t * 3 + it].toInt() and 0xFFFF) * 3 }
                    val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
                    val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
                    val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
                    for (q in intArrayOf(a, b, c)) { n[q] += nx; n[q + 1] += ny; n[q + 2] += nz }
                }
                for (i in 0 until p.size / 3) {
                    val l = max(1e-12f, sqrt(n[i * 3] * n[i * 3] + n[i * 3 + 1] * n[i * 3 + 1] + n[i * 3 + 2] * n[i * 3 + 2]))
                    for (k in 0 until 3) n[i * 3 + k] /= l
                }
                return SkinnedMesh(body.boneNames, body.restPositions, p, n, part.toByteArray(), bone.toByteArray(), weight.toByteArray(), tri.toShortArray(), slack = if (slack.isEmpty()) null else slack.toFloatArray())
            }
        }
    }

    private const val NEIGHBOURS = 6
    private val TRUNK = setOf("pelvis", "spine", "chest", "neck", "head")
    private val LEGS = listOf("hip", "knee", "ankle", "foot")
    private val CHEST = mapOf("chest" to 1f)
    private val SIN = FloatArray(72) { sin(2 * PI * it / 72).toFloat() }
    private val COS = FloatArray(72) { cos(2 * PI * it / 72).toFloat() }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun smooth(from: Float, to: Float, v: Float): Float = ((v - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun bump(v: Float, middle: Float, half: Float) = max(0f, 1f - ((v - middle) / half).let { it * it }).let { it * it }
}
