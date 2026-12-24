package com.pashkite.artium.core.drawing.tools

import android.graphics.Bitmap
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class SelectionMode(val labelKo: String) { NEW("새로"), ADD("더하기"), SUBTRACT("빼기") }

/**
 * Makes selections (ADR-0036). A selection is one closed line, as the lasso draws it. Several areas and
 * holes are joined into one line by going to the next loop and back along the same way, which encloses nothing.
 */
object SelectionShapes {
    fun rectangle(a: Vec2, b: Vec2): List<Vec2> {
        val l = min(a.x, b.x); val r = max(a.x, b.x); val t = min(a.y, b.y); val bo = max(a.y, b.y)
        return if (r - l < 1f || bo - t < 1f) emptyList() else listOf(Vec2(l, t), Vec2(r, t), Vec2(r, bo), Vec2(l, bo))
    }

    fun ellipse(a: Vec2, b: Vec2): List<Vec2> {
        val rx = abs(b.x - a.x) / 2; val ry = abs(b.y - a.y) / 2
        if (rx < 1f || ry < 1f) return emptyList()
        val n = (max(rx, ry) * 0.8f).toInt().coerceIn(24, 240)
        return List(n) { i -> val t = 2 * PI.toFloat() * i / n; Vec2((a.x + b.x) / 2 + rx * cos(t), (a.y + b.y) / 2 + ry * sin(t)) }
    }

    /** The connected area around [seed] whose colours are within [tolerance] of it, [expand] pixels larger. */
    fun similar(picture: Bitmap, seed: Vec2, tolerance: Int, expand: Int = 0): List<Vec2> {
        val w = picture.width; val h = picture.height
        val sx = seed.x.toInt(); val sy = seed.y.toInt()
        if (sx !in 0 until w || sy !in 0 until h) return emptyList()
        val px = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
        val want = px[sy * w + sx]
        val wa = want ushr 24
        fun near(c: Int): Boolean {
            val a = c ushr 24
            // Colour counts as much as it is visible: two empty pixels are alike whatever colour they hide.
            fun d(s: Int) = abs((c shr s and 255) * a - (want shr s and 255) * wa) / 255
            return abs(a - wa) <= tolerance && d(16) <= tolerance && d(8) <= tolerance && d(0) <= tolerance
        }
        var on = BooleanArray(w * h)
        var stack = IntArray(1024); var n = 0
        fun push(i: Int) { if (n == stack.size) stack = stack.copyOf(n * 2); stack[n++] = i }
        push(sy * w + sx)
        while (n > 0) {
            val i = stack[--n]
            if (on[i]) continue
            val y = i / w
            var l = i; while (l > y * w && !on[l - 1] && near(px[l - 1])) l--
            var r = i; while (r < y * w + w - 1 && !on[r + 1] && near(px[r + 1])) r++
            for (k in l..r) on[k] = true
            for (row in intArrayOf(y - 1, y + 1)) if (row in 0 until h) {
                var inRun = false
                for (k in l..r) { val q = row * w + k - y * w; val ok = !on[q] && near(px[q]); if (ok && !inRun) push(q); inRun = ok }
            }
        }
        repeat(expand.coerceIn(0, 20)) { step ->
            val was = on; on = was.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (was[i]) continue
                // A cross and a square in turn come close to a circle.
                val straight = x > 0 && was[i - 1] || x < w - 1 && was[i + 1] || y > 0 && was[i - w] || y < h - 1 && was[i + w]
                val corner = step % 2 == 1 && (x > 0 && y > 0 && was[i - w - 1] || x < w - 1 && y > 0 && was[i - w + 1] || x > 0 && y < h - 1 && was[i + w - 1] || x < w - 1 && y < h - 1 && was[i + w + 1])
                if (straight || corner) on[i] = true
            }
        }
        return outline(on, w, h)
    }

    fun combine(w: Int, h: Int, now: List<Vec2>, more: List<Vec2>, mode: SelectionMode): List<Vec2> {
        if (mode == SelectionMode.NEW) return more
        if (now.size < 3) return if (mode == SelectionMode.ADD) more else emptyList()
        if (more.size < 3) return now
        val a = SelectionMask.lasso(w, h, now).selected
        val b = SelectionMask.lasso(w, h, more).selected
        for (i in a.indices) a[i] = if (mode == SelectionMode.ADD) a[i] || b[i] else a[i] && !b[i]
        return outline(a, w, h)
    }

    fun inverse(w: Int, h: Int, now: List<Vec2>): List<Vec2> {
        if (now.size < 3) return emptyList()
        val a = SelectionMask.lasso(w, h, now).selected
        for (i in a.indices) a[i] = !a[i]
        return outline(a, w, h)
    }

    /** The line around everything that is on. Specks of a few pixels are left out if there is anything larger. */
    fun outline(on: BooleanArray, w: Int, h: Int): List<Vec2> {
        fun at(x: Int, y: Int) = x in 0 until w && y in 0 until h && on[y * w + x]
        // Walk along pixel edges with the inside on the right: right, down, left, up.
        val used = BooleanArray((w + 1) * (h + 1))
        val loops = ArrayList<Pair<Float, List<Vec2>>>()
        for (y0 in 0 until h) for (x0 in 0 until w) {
            // Every loop has a leftmost of its topmost edges going right.
            if (!at(x0, y0) || at(x0, y0 - 1) || used[y0 * (w + 1) + x0]) continue
            val pts = ArrayList<Vec2>()
            var x = x0; var y = y0; var dir = 0
            do {
                if (dir == 0) used[y * (w + 1) + x] = true
                when (dir) { 0 -> x++; 1 -> y++; 2 -> x--; else -> y-- }
                val before = dir
                // Turn left if possible, then straight on, then right: pixels touching only at a corner stay apart.
                val left: Boolean; val ahead: Boolean
                when (dir) {
                    0 -> { left = at(x, y - 1); ahead = at(x, y) }
                    1 -> { left = at(x, y); ahead = at(x - 1, y) }
                    2 -> { left = at(x - 1, y); ahead = at(x - 1, y - 1) }
                    else -> { left = at(x - 1, y - 1); ahead = at(x, y - 1) }
                }
                dir = if (!ahead) (dir + 1) % 4 else if (left) (dir + 3) % 4 else dir
                if (dir != before) pts += Vec2(x.toFloat(), y.toFloat())
            } while (x != x0 || y != y0 || dir != 0)
            var area = 0f
            for (k in pts.indices) { val p = pts[k]; val q = pts[(k + 1) % pts.size]; area += p.x * q.y - q.x * p.y }
            loops += abs(area) / 2 to pts
        }
        if (loops.isEmpty()) return emptyList()
        loops.sortByDescending { it.first }
        val kept = loops.filterIndexed { i, l -> i == 0 || l.first >= 6f }.take(400).map { simplify(it.second) }.filter { it.size >= 3 }
        if (kept.isEmpty()) return emptyList()
        val out = ArrayList<Vec2>(kept[0])
        val home = kept[0][0]
        for (k in 1 until kept.size) { out += home; out += kept[k]; out += kept[k][0] }
        if (kept.size > 1) out += home
        return out
    }

    /** Several separate areas as one line. */
    fun joined(areas: List<List<Vec2>>): List<Vec2> {
        if (areas.size <= 1) return areas.firstOrNull().orEmpty()
        val home = areas[0][0]
        return areas[0] + areas.drop(1).flatMap { listOf(home) + it + it[0] } + home
    }

    /** The separate loops of a joined line, for drawing them without the ways between them. */
    fun loops(line: List<Vec2>): List<List<Vec2>> {
        if (line.size < 3) return emptyList()
        val out = ArrayList<List<Vec2>>()
        var part = ArrayList<Vec2>().apply { add(line[0]) }
        for (k in 1 until line.size) {
            if (line[k] == line[0]) { out += part; part = ArrayList() } else part += line[k]
        }
        out += part
        return out.map { p -> if (p.size > 1 && p.first() == p.last()) p.dropLast(1) else p }.filter { it.size >= 3 }
    }

    /** Fewer points, none of the line moved by more than about a pixel, so that stairs become slopes. */
    private fun simplify(p: List<Vec2>): List<Vec2> {
        if (p.size <= 4) return p
        val keep = BooleanArray(p.size)
        val far = p.indices.maxBy { hypot(p[it].x - p[0].x, p[it].y - p[0].y) }
        keep[0] = true; keep[far] = true
        val todo = ArrayDeque(listOf(0 to far, far to p.size))
        while (todo.isNotEmpty()) {
            val (a, b) = todo.removeLast()
            val q = p[a]; val s = p[b % p.size]
            val dx = s.x - q.x; val dy = s.y - q.y; val len = hypot(dx, dy)
            var worst = 0f; var at = -1
            for (i in a + 1 until b) {
                val d = if (len < 1e-3f) hypot(p[i].x - q.x, p[i].y - q.y) else abs((p[i].x - q.x) * dy - (p[i].y - q.y) * dx) / len
                if (d > worst) { worst = d; at = i }
            }
            if (worst > 0.75f) { keep[at] = true; todo += a to at; todo += at to b }
        }
        return p.filterIndexed { i, _ -> keep[i] }
    }
}
