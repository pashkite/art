package com.pashkite.artium.core.content

import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.StrokeRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * COLOR_REGIONS: the learner paints given regions (polygons in exercise space) with chosen colours.
 * Each region is sampled on a grid; a sample takes the colour of the last stroke whose brush covers it
 * (later paint lies on top), and the region's colour is the one covering most of its samples. Per region we measure how much is painted and the painted colour's hue,
 * saturation, lightness or distance to a target colour against the region's rule; relations compare two
 * regions (lighter, warmer, hue difference...). Score = 15% coverage + 85% mean of all colour checks, each
 * check scaled by its region's coverage factor, so a fully painted wrong colour earns little and a region
 * without its own rule is still judged through its relations. Only colour and coverage are judged here —
 * brushwork quality is not scored.
 */
internal object ColorRegionEvaluator {

    private const val SAMPLE_STEP = 18f
    private const val MIN_PAINTED = 0.05

    private class Region(
        val id: String,
        val labelKo: String,
        val polygon: List<Pair<Float, Float>>,
        /** Areas cut out of the region (e.g. a kite in the sky), not painted as part of it. */
        val holes: List<List<Pair<Float, Float>>>,
        val rule: JsonObject,
    ) {
        fun contains(x: Float, y: Float) =
            ColorRegionEvaluator.inside(polygon, x, y) && holes.none { ColorRegionEvaluator.inside(it, x, y) }
    }

    private class Measured(val coverage: Double, val color: ColorScience.Measured?)

    fun evaluate(spec: JsonObject, strokes: List<StrokeRecord>, flags: MutableList<String>): EvaluationResult {
        val regions = spec["regions"]?.jsonArray?.map { el ->
            val o = el.jsonObject
            Region(
                id = o["id"]!!.jsonPrimitive.content,
                labelKo = o["labelKo"]?.jsonPrimitive?.content ?: o["id"]!!.jsonPrimitive.content,
                polygon = points(o["polygon"]!!),
                holes = o["holes"]?.jsonArray?.map { points(it) }.orEmpty(),
                rule = o,
            )
        }.orEmpty()
        if (regions.isEmpty()) {
            return EvaluationResult(null, "색 영역 정의가 없어 평가할 수 없습니다.", emptyList(), """{"reason":"NO_REGIONS"}""",
                flags = flags + "INVALID_SPEC")
        }
        val minCoverage = spec["minCoverage"]?.jsonPrimitive?.double ?: 0.6
        val paint = strokes.filter { !it.style.isEraser }
        val measured = regions.associate { it.id to measureRegion(it, paint) }

        val details = mutableListOf<String>()
        fun coverageFactor(id: String) = measured.getValue(id).let { if (it.color == null || it.coverage < MIN_PAINTED) 0.0 else min(1.0, it.coverage / minCoverage) }
        val ruleKeys = listOf("hue", "saturation", "lightness", "matchColor")
        // Every colour check (a region rule or a relation) is one item, weighted by how fully its
        // region(s) are painted; regions without own rules are judged only through their relations.
        val ruleItems = regions.flatMap { r ->
            val m = measured.getValue(r.id)
            val c = m.color
            if (m.coverage < MIN_PAINTED || c == null) {
                details += "${r.labelKo}: 칠하지 않음(0%)"
                return@flatMap List(ruleKeys.count { r.rule.containsKey(it) }) { 0.0 }
            }
            val parts = mutableListOf<String>()
            val credits = mutableListOf<Double>()
            r.rule["hue"]?.jsonObject?.let { h ->
                val from = h["from"]!!.jsonPrimitive.double
                val to = h["to"]!!.jsonPrimitive.double
                val credit = if (c.isNeutral) 0.0 else falloff(ColorScience.hueDistanceToRange(c.hueDeg, from, to), 30.0)
                credits += credit
                parts += if (c.isNeutral) "색상 없음(무채색, 목표 ${from.toInt()}~${to.toInt()}°) ✗"
                else "색상 ${c.hueDeg.roundToInt()}°(목표 ${from.toInt()}~${to.toInt()}°) ${mark(credit)}"
            }
            r.rule["saturation"]?.jsonObject?.let { s ->
                val credit = rangeCredit(c.saturation, s, 0.15)
                credits += credit
                parts += "채도 ${pct(c.saturation)}(목표 ${rangeText(s)}) ${mark(credit)}"
            }
            r.rule["lightness"]?.jsonObject?.let { l ->
                val credit = rangeCredit(c.lightness, l, 0.1)
                credits += credit
                parts += "명도 ${pct(c.lightness)}(목표 ${rangeText(l)}) ${mark(credit)}"
            }
            r.rule["matchColor"]?.jsonPrimitive?.content?.let { hex ->
                val maxDe = r.rule["maxDeltaE"]?.jsonPrimitive?.double ?: 8.0
                val de = ColorScience.deltaE(c, ColorScience.measure(ColorScience.parseHex(hex)))
                val credit = if (de <= maxDe) 1.0 else falloff(de - maxDe, 15.0)
                credits += credit
                parts += "목표 색과의 차이 ${de.roundToInt()}(허용 ${maxDe.roundToInt()} 이하) ${mark(credit)}"
            }
            details += "${r.labelKo}: 칠한 비율 ${pct(m.coverage)}" + (if (parts.isEmpty()) "" else ", " + parts.joinToString(", "))
            val cf = coverageFactor(r.id)
            credits.map { it * cf }
        }

        val relationCredits = spec["relations"]?.jsonArray?.mapNotNull { el ->
            val o = el.jsonObject
            val a = regions.firstOrNull { it.id == o["a"]!!.jsonPrimitive.content } ?: return@mapNotNull null
            val b = regions.firstOrNull { it.id == o["b"]!!.jsonPrimitive.content } ?: return@mapNotNull null
            val ca = measured.getValue(a.id).color
            val cb = measured.getValue(b.id).color
            val type = o["type"]!!.jsonPrimitive.content
            val minDiff = o["min"]?.jsonPrimitive?.double
            val maxDiff = o["max"]?.jsonPrimitive?.double
            if (ca == null || cb == null) {
                details += "${relationText(type, a.labelKo, b.labelKo)}: 두 영역을 모두 칠해야 비교할 수 있음 ✗"
                return@mapNotNull 0.0
            }
            val (value, tol, shown) = when (type) {
                "LIGHTER" -> Triple(ca.lightness - cb.lightness, 0.1, "명도 차 ${signedPct(ca.lightness - cb.lightness)}")
                "MORE_SATURATED" -> Triple(ca.saturation - cb.saturation, 0.15, "채도 차 ${signedPct(ca.saturation - cb.saturation)}")
                "WARMER" -> Triple(ca.warmth - cb.warmth, 0.15, "따뜻함 차 ${signedPct(ca.warmth - cb.warmth)}")
                "HUE_DIFF" -> {
                    val d = if (ca.isNeutral || cb.isNeutral) -1.0 else ColorScience.hueDistance(ca.hueDeg, cb.hueDeg)
                    Triple(d, 30.0, if (d < 0) "무채색이라 색상 비교 불가" else "색상 차 ${d.roundToInt()}°")
                }
                "SIMILAR_LIGHTNESS" -> Triple(kotlin.math.abs(ca.lightness - cb.lightness), 0.1, "명도 차 ${pct(kotlin.math.abs(ca.lightness - cb.lightness))}")
                else -> return@mapNotNull null
            }
            val credit = when {
                type == "HUE_DIFF" && value < 0 -> 0.0
                else -> {
                    // Below a minimum the credit reaches 0 by the time the difference vanishes (tolerance
                    // capped at the threshold), so identical colours never pass a "must differ" relation.
                    val below = if (minDiff != null && value < minDiff) falloff(minDiff - value, max(min(tol, minDiff), tol * 0.25)) else 1.0
                    val above = if (maxDiff != null && value > maxDiff) falloff(value - maxDiff, tol) else 1.0
                    min(below, above)
                }
            }
            val goal = listOfNotNull(minDiff?.let { "≥ ${fmt(type, it)}" }, maxDiff?.let { "≤ ${fmt(type, it)}" }).joinToString(", ")
            details += "${relationText(type, a.labelKo, b.labelKo)}: $shown(목표 $goal) ${mark(credit)}"
            credit * min(coverageFactor(a.id), coverageFactor(b.id))
        }.orEmpty()

        val coverage = regions.map { coverageFactor(it.id) }.average()
        val items = ruleItems + relationCredits
        val total = if (items.isEmpty()) coverage else 0.15 * coverage + 0.85 * items.average()
        val score = (total * 100).roundToInt().coerceIn(0, 100)
        val rubric = mapOf(
            "type" to "COLOR_REGIONS",
            "ruleCredits" to ruleItems.joinToString(",") { "%.3f".format(it) },
            "relationCredits" to relationCredits.joinToString(",") { "%.3f".format(it) },
            "coverage" to regions.joinToString(",") { "${it.id}=%.3f".format(measured.getValue(it.id).coverage) },
        )
        return EvaluationResult(
            score = score,
            rubricSummaryKo = when {
                score >= 85 -> "색 선택이 목표 조건을 잘 지켰습니다."
                score >= 60 -> "대부분 맞았습니다. ✗ 표시된 항목의 색을 조정해 보세요."
                else -> "목표 색 조건과 차이가 큽니다. 영역별 조건을 다시 확인하세요."
            },
            detailsKo = details,
            rubricJson = ArtiumJson.encodeToString(rubric),
            flags = flags,
        )
    }

    private fun measureRegion(region: Region, strokes: List<StrokeRecord>): Measured {
        val xs = region.polygon.map { it.first }
        val ys = region.polygon.map { it.second }
        val samples = mutableListOf<Pair<Float, Float>>()
        var y = ys.min() + SAMPLE_STEP / 2
        while (y < ys.max()) {
            var x = xs.min() + SAMPLE_STEP / 2
            while (x < xs.max()) {
                if (region.contains(x, y)) samples += x to y
                x += SAMPLE_STEP
            }
            y += SAMPLE_STEP
        }
        if (samples.isEmpty()) return Measured(0.0, null)
        val painted = samples.mapNotNull { (sx, sy) ->
            // Topmost stroke wins: walk from the last stroke backwards.
            for (i in strokes.indices.reversed()) {
                if (covers(strokes[i], sx, sy)) return@mapNotNull strokes[i].style.colorArgb and 0xFFFFFFL
            }
            null
        }
        val coverage = painted.size.toDouble() / samples.size
        // The region's colour is the paint covering most of it: a marker spilling a little over the edge of a
        // neighbouring region is brushwork, which is not scored, and must not shift that region's colour.
        val dominant = painted.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return Measured(coverage, dominant?.let { ColorScience.measure(0xFF000000L or it) })
    }

    private fun covers(stroke: StrokeRecord, x: Float, y: Float): Boolean {
        val r = max(stroke.style.sizePx / 2f, 4f)
        val pts = stroke.rawPoints
        if (pts.size == 1) return (pts[0].x - x) * (pts[0].x - x) + (pts[0].y - y) * (pts[0].y - y) <= r * r
        for (i in 1 until pts.size) {
            val ax = pts[i - 1].x
            val ay = pts[i - 1].y
            val bx = pts[i].x
            val by = pts[i].y
            if (x < min(ax, bx) - r || x > max(ax, bx) + r || y < min(ay, by) - r || y > max(ay, by) + r) continue
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 < 1e-6f) 0f else (((x - ax) * dx + (y - ay) * dy) / len2).coerceIn(0f, 1f)
            val px = ax + t * dx - x
            val py = ay + t * dy - y
            if (px * px + py * py <= r * r) return true
        }
        return false
    }

    private fun points(el: kotlinx.serialization.json.JsonElement): List<Pair<Float, Float>> =
        el.jsonArray.map { it.jsonPrimitive.double.toFloat() }.chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }

    internal fun inside(poly: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var c = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val (xi, yi) = poly[i]
            val (xj, yj) = poly[j]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    private fun falloff(distance: Double, tolerance: Double): Double = max(0.0, 1.0 - distance / tolerance)

    private fun rangeCredit(v: Double, range: JsonObject, tol: Double): Double {
        val lo = range["min"]?.jsonPrimitive?.double ?: 0.0
        val hi = range["max"]?.jsonPrimitive?.double ?: 1.0
        return falloff(max(lo - v, v - hi).coerceAtLeast(0.0), tol)
    }

    private fun rangeText(range: JsonObject): String {
        val lo = range["min"]?.jsonPrimitive?.double ?: 0.0
        val hi = range["max"]?.jsonPrimitive?.double ?: 1.0
        return "${pct(lo)}~${pct(hi)}"
    }

    private fun mark(credit: Double) = when {
        credit >= 0.999 -> "✓"
        credit > 0.0 -> "△"
        else -> "✗"
    }

    private fun pct(v: Double) = "${(v * 100).roundToInt()}%"
    private fun signedPct(v: Double) = (if (v >= 0) "+" else "") + pct(v)
    private fun fmt(type: String, v: Double) = if (type == "HUE_DIFF") "${v.roundToInt()}°" else pct(v)

    private fun relationText(type: String, a: String, b: String) = when (type) {
        "LIGHTER" -> "$a 이(가) $b 보다 밝음"
        "MORE_SATURATED" -> "$a 이(가) $b 보다 채도 높음"
        "WARMER" -> "$a 이(가) $b 보다 따뜻함"
        "HUE_DIFF" -> "$a·$b 색상 차"
        "SIMILAR_LIGHTNESS" -> "$a·$b 명도 비슷함"
        else -> type
    }
}
