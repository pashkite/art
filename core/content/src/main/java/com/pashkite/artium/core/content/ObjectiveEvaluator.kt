package com.pashkite.artium.core.content

import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
data class EvaluationResult(
    val score: Int?, // Strictly null when EvaluationPolicy.RUBRIC_ONLY (PRODUCT_SPEC §90)
    val rubricSummaryKo: String,
    val detailsKo: List<String>,
    val rubricJson: String,
    val algorithmVersion: String = "geom-eval-1.0.0",
    val flags: List<String> = emptyList(),
)

/**
 * Honest Objective Geometric Evaluation Engine (PRODUCT_SPEC §18, §90; B02; C07).
 * - Evaluates ONLY `rawPoints` (never stabilized or auto-corrected `renderedPoints`)
 * - Uses uniform arc-length resampling in document coordinates
 * - Applies anti-cheat validation (insufficient points, scribbling, auto-correction flag)
 * - Strictly returns `score = null` for RUBRIC_ONLY / creative / observational exercises
 */
object ObjectiveEvaluator {

    const val ALGORITHM_VERSION = "geom-eval-1.0.0"

    fun evaluate(
        policy: EvaluationPolicy,
        guideSpecJson: String,
        strokes: List<StrokeRecord>,
    ): EvaluationResult {
        if (policy == EvaluationPolicy.RUBRIC_ONLY) {
            val rubric = mapOf(
                "policy" to "RUBRIC_ONLY",
                "strokeCount" to strokes.size.toString(),
                "message" to "관찰·창작 과제는 단일 점수 대신 자가 점검 루브릭을 사용합니다.",
            )
            return EvaluationResult(
                score = null,
                rubricSummaryKo = "이 과제는 객관적 단일 점수 대신 단계별 자가 점검 루브릭으로 평가합니다.",
                detailsKo = listOf(
                    "전체 큰 실루엣과 기준축이 먼저 잡혔는지 확인하세요.",
                    "좌우 반전 보기로 비례 치우침을 점검해 보세요.",
                ),
                rubricJson = ArtiumJson.encodeToString(rubric),
                algorithmVersion = ALGORITHM_VERSION,
            )
        }

        val flags = mutableListOf<String>()
        if (strokes.isEmpty()) {
            return EvaluationResult(
                score = 0,
                rubricSummaryKo = "제출된 획이 없습니다. 캔버스에 목표 선을 그려주세요.",
                detailsKo = listOf("최소 1개 이상의 획이 필요합니다."),
                rubricJson = """{"reason":"EMPTY_STROKES"}""",
                algorithmVersion = ALGORITHM_VERSION,
                flags = listOf("EMPTY_STROKES"),
            )
        }

        if (strokes.any { it.isAutoCorrected }) {
            flags += "AUTO_CORRECTED_RAW_EVALUATED"
        }

        val allRaw = strokes.flatMap { it.rawPoints }
        if (allRaw.size < 4) {
            flags += "INSUFFICIENT_POINTS"
            return EvaluationResult(
                score = 0,
                rubricSummaryKo = "입력 점 개수가 너무 적어 평가할 수 없습니다.",
                detailsKo = listOf("선 끝까지 자연스럽게 획을 그어주세요."),
                rubricJson = """{"reason":"INSUFFICIENT_POINTS"}""",
                algorithmVersion = ALGORITHM_VERSION,
                flags = flags,
            )
        }

        val spec = runCatching { ArtiumJson.parseToJsonElement(guideSpecJson).jsonObject }.getOrNull()
            ?: return EvaluationResult(
                score = null,
                rubricSummaryKo = "기하 기준 스펙을 해석할 수 없어 루브릭 평가로 전환합니다.",
                detailsKo = emptyList(),
                rubricJson = """{"reason":"INVALID_SPEC"}""",
                algorithmVersion = ALGORITHM_VERSION,
                flags = flags + "INVALID_SPEC",
            )

        val targetType = spec["targetType"]?.jsonPrimitive?.content ?: "RUBRIC_COMPOSITION"
        return when (targetType) {
            "LINE_SEGMENTS" -> evaluateLineSegments(spec, strokes, flags)
            "CIRCLE", "ELLIPSE" -> evaluateEllipse(spec, strokes, flags)
            "CURVE_PATH" -> evaluateCurvePath(spec, strokes, flags)
            "VANISHING_POINT" -> evaluateVanishingPoint(spec, strokes, flags)
            "PRESSURE_RAMP" -> evaluatePressureRamp(spec, strokes, flags)
            else -> EvaluationResult(
                score = null,
                rubricSummaryKo = "자가 점검 루브릭 기반 과제입니다.",
                detailsKo = listOf("구조·비례·명암 체크리스트를 확인하세요."),
                rubricJson = """{"policy":"RUBRIC_FALLBACK"}""",
                algorithmVersion = ALGORITHM_VERSION,
                flags = flags,
            )
        }
    }

    private fun evaluateLineSegments(
        spec: JsonObject,
        strokes: List<StrokeRecord>,
        flags: MutableList<String>,
    ): EvaluationResult {
        val tol = spec["tolerancePx"]?.jsonPrimitive?.double?.toFloat() ?: 28f
        val segs = spec["segments"]?.jsonArray.orEmpty().map { el ->
            val o = el.jsonObject
            Pair(
                Vec2(o["x1"]!!.jsonPrimitive.double.toFloat(), o["y1"]!!.jsonPrimitive.double.toFloat()),
                Vec2(o["x2"]!!.jsonPrimitive.double.toFloat(), o["y2"]!!.jsonPrimitive.double.toFloat()),
            )
        }
        if (segs.isEmpty()) return EvaluationResult(null, "목표 세그먼트 없음", emptyList(), "{}", ALGORITHM_VERSION, flags)

        val sampled = strokes.flatMap { resampleUniformArcLength(it.rawPoints.map { p -> Vec2(p.x, p.y) }, 40) }
        val totalLen = strokes.sumOf { polylineLength(it.rawPoints.map { p -> Vec2(p.x, p.y) }).toDouble() }.toFloat()
        val targetLen = segs.sumOf { hypot(it.second.x - it.first.x, it.second.y - it.first.y).toDouble() }.toFloat()

        // Anti-cheat: excessive scribbling (> 2.5x target length)
        if (targetLen > 1f && totalLen > targetLen * 2.5f) {
            flags += "EXCESSIVE_SCRIBBLE"
        }

        val distances = sampled.map { p -> segs.minOf { (a, b) -> distPointToSegment(p, a, b) } }
        val rmse = sqrt(distances.map { it * it }.average()).toFloat()
        val accuracyScore = (100f * (1f - (rmse / (tol * 2.2f))).coerceIn(0f, 1f))
        val coverageRatio = (totalLen / max(1f, targetLen)).coerceIn(0f, 1.3f)
        val coverageScore = if (coverageRatio <= 1f) coverageRatio * 100f else (100f - (coverageRatio - 1f) * 80f).coerceAtLeast(40f)
        var finalScore = (accuracyScore * 0.7f + coverageScore * 0.3f).roundToInt().coerceIn(0, 100)
        if ("EXCESSIVE_SCRIBBLE" in flags) finalScore = min(finalScore, 45)

        val rubric = mapOf(
            "targetType" to "LINE_SEGMENTS",
            "rmsePx" to "%.2f".format(rmse),
            "coverageRatio" to "%.2f".format(coverageRatio),
            "score" to finalScore.toString(),
        )
        return EvaluationResult(
            score = finalScore,
            rubricSummaryKo = "경로 평균 오차(RMSE) ${"%.1f".format(rmse)}px · 길이 충족률 ${(coverageRatio * 100).roundToInt()}%",
            detailsKo = listOf(
                if (rmse <= tol) "목표 직선 경로를 안정적으로 유지했습니다." else "목표 선에서 평균 ${"%.1f".format(rmse)}px 벗어났습니다. 끝점을 보고 한 번에 그어보세요.",
                if (coverageRatio < 0.75f) "목표 길이보다 짧게 끝났습니다. 끝점까지 끝맺음을 연습하세요." else "전체 목표 구간을 충분히 커버했습니다.",
            ),
            rubricJson = ArtiumJson.encodeToString(rubric),
            algorithmVersion = ALGORITHM_VERSION,
            flags = flags,
        )
    }

    private fun evaluateEllipse(
        spec: JsonObject,
        strokes: List<StrokeRecord>,
        flags: MutableList<String>,
    ): EvaluationResult {
        val cx = spec["cx"]?.jsonPrimitive?.double?.toFloat() ?: 540f
        val cy = spec["cy"]?.jsonPrimitive?.double?.toFloat() ?: 540f
        val rx = max(10f, spec["rx"]?.jsonPrimitive?.double?.toFloat() ?: 220f)
        val ry = max(10f, spec["ry"]?.jsonPrimitive?.double?.toFloat() ?: 220f)
        val tol = spec["tolerancePx"]?.jsonPrimitive?.double?.toFloat() ?: 30f

        val sampled = strokes.flatMap { resampleUniformArcLength(it.rawPoints.map { p -> Vec2(p.x, p.y) }, 64) }
        val avgR = (rx + ry) * 0.5f
        val radialErrorsPx = sampled.map { p ->
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            abs(hypot(nx, ny) - 1f) * avgR
        }
        val rmse = sqrt(radialErrorsPx.map { it * it }.average()).toFloat()

        // Angular coverage across 12 sectors (30 deg each)
        val sectors = BooleanArray(12)
        for (p in sampled) {
            val angle = (atan2((p.y - cy).toDouble(), (p.x - cx).toDouble()) + 2.0 * PI) % (2.0 * PI)
            val idx = ((angle / (2.0 * PI)) * 12).toInt().coerceIn(0, 11)
            sectors[idx] = true
        }
        val angularCoverage = sectors.count { it } / 12f
        val accScore = (100f * (1f - (rmse / (tol * 2.2f))).coerceIn(0f, 1f))
        val finalScore = (accScore * 0.65f + angularCoverage * 100f * 0.35f).roundToInt().coerceIn(0, 100)

        val rubric = mapOf(
            "targetType" to (spec["targetType"]?.jsonPrimitive?.content ?: "CIRCLE"),
            "radialRmsePx" to "%.2f".format(rmse),
            "angularCoverage" to "%.2f".format(angularCoverage),
        )
        return EvaluationResult(
            score = finalScore,
            rubricSummaryKo = "반지름 편차 ${"%.1f".format(rmse)}px · 원주 커버리지 ${(angularCoverage * 100).roundToInt()}%",
            detailsKo = listOf(
                if (rmse <= tol) "원/타원의 곡률 균형이 우수합니다." else "반지름 편차가 다소 큽니다. 어깨 회전으로 일정한 궤적을 유지해 보세요.",
                if (angularCoverage < 0.85f) "닫힌 원주가 일부 비어 있습니다." else "전체 360도 구간이 고르게 닫혔습니다.",
            ),
            rubricJson = ArtiumJson.encodeToString(rubric),
            algorithmVersion = ALGORITHM_VERSION,
            flags = flags,
        )
    }

    private fun evaluateCurvePath(
        spec: JsonObject,
        strokes: List<StrokeRecord>,
        flags: MutableList<String>,
    ): EvaluationResult {
        val tol = spec["tolerancePx"]?.jsonPrimitive?.double?.toFloat() ?: 34f
        val cps = spec["controlPoints"]?.jsonArray.orEmpty().map { el ->
            val o = el.jsonObject
            Vec2(o["x"]!!.jsonPrimitive.double.toFloat(), o["y"]!!.jsonPrimitive.double.toFloat())
        }
        if (cps.size < 3) return EvaluationResult(null, "곡선 제어점 부족", emptyList(), "{}", ALGORITHM_VERSION, flags)
        // Sample quadratic Bezier reference
        val refPts = (0..40).map { i ->
            val t = i / 40f
            val u = 1f - t
            Vec2(
                u * u * cps[0].x + 2 * u * t * cps[1].x + t * t * cps[2].x,
                u * u * cps[0].y + 2 * u * t * cps[1].y + t * t * cps[2].y,
            )
        }
        val sampled = strokes.flatMap { resampleUniformArcLength(it.rawPoints.map { p -> Vec2(p.x, p.y) }, 40) }
        val errs = sampled.map { p -> refPts.minOf { r -> hypot(p.x - r.x, p.y - r.y) } }
        val rmse = sqrt(errs.map { it * it }.average()).toFloat()
        val score = (100f * (1f - (rmse / (tol * 2.4f))).coerceIn(0f, 1f)).roundToInt().coerceIn(0, 100)
        return EvaluationResult(
            score = score,
            rubricSummaryKo = "곡선 경로 오차 ${"%.1f".format(rmse)}px",
            detailsKo = listOf("부드러운 손목·팔꿈치 스윙으로 곡선 흐름을 유지하세요."),
            rubricJson = """{"targetType":"CURVE_PATH","rmsePx":${"%.2f".format(rmse)}}""",
            algorithmVersion = ALGORITHM_VERSION,
            flags = flags,
        )
    }

    private fun evaluateVanishingPoint(
        spec: JsonObject,
        strokes: List<StrokeRecord>,
        flags: MutableList<String>,
    ): EvaluationResult {
        val tolDeg = spec["toleranceDeg"]?.jsonPrimitive?.double?.toFloat() ?: 8f
        val vps = spec["vanishingPoints"]?.jsonArray.orEmpty().map { el ->
            val o = el.jsonObject
            Vec2(o["x"]!!.jsonPrimitive.double.toFloat(), o["y"]!!.jsonPrimitive.double.toFloat())
        }
        if (vps.isEmpty()) return EvaluationResult(null, "소실점 정보 없음", emptyList(), "{}", ALGORITHM_VERSION, flags)

        val angErrors = strokes.mapNotNull { s ->
            val pts = s.rawPoints
            if (pts.size < 2) return@mapNotNull null
            val a = Vec2(pts.first().x, pts.first().y)
            val b = Vec2(pts.last().x, pts.last().y)
            if (hypot(b.x - a.x, b.y - a.y) < 15f) return@mapNotNull null
            val strokeAngle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
            // Minimum angular error to any VP ray or pure horizontal/vertical structural line
            val candidateAngles = mutableListOf(0.0, PI / 2.0)
            for (vp in vps) {
                candidateAngles += atan2((vp.y - a.y).toDouble(), (vp.x - a.x).toDouble())
            }
            candidateAngles.minOf { targetA ->
                var diff = abs(strokeAngle - targetA) % PI
                if (diff > PI / 2.0) diff = PI - diff
                Math.toDegrees(diff).toFloat()
            }
        }
        if (angErrors.isEmpty()) {
            return EvaluationResult(0, "유효한 투시선이 부족합니다.", emptyList(), "{}", ALGORITHM_VERSION, flags)
        }
        val meanDeg = angErrors.average().toFloat()
        val score = (100f * (1f - (meanDeg / (tolDeg * 2.5f))).coerceIn(0f, 1f)).roundToInt().coerceIn(0, 100)
        return EvaluationResult(
            score = score,
            rubricSummaryKo = "소실점 수렴 평균 각도 오차 ${"%.1f".format(meanDeg)}°",
            detailsKo = listOf(
                if (meanDeg <= tolDeg) "투시선이 소실점으로 일관되게 수렴합니다." else "일부 투시선이 소실점에서 ${"%.1f".format(meanDeg)}° 벗어났습니다.",
            ),
            rubricJson = """{"targetType":"VANISHING_POINT","meanDeg":${"%.2f".format(meanDeg)}}""",
            algorithmVersion = ALGORITHM_VERSION,
            flags = flags,
        )
    }

    private fun evaluatePressureRamp(
        spec: JsonObject,
        strokes: List<StrokeRecord>,
        flags: MutableList<String>,
    ): EvaluationResult {
        val raw = strokes.flatMap { it.rawPoints }
        val hasPressure = raw.any { it.pressureSupported } && (raw.maxOf { it.pressure } - raw.minOf { it.pressure } > 0.01f)
        if (!hasPressure) {
            flags += "PRESSURE_NOT_SUPPORTED"
            return EvaluationResult(
                score = null,
                rubricSummaryKo = "현재 입력 기기에서 필압 변화가 감지되지 않아 정량 필압 점수를 생략했습니다.",
                detailsKo = listOf("S펜 등 필압 지원 스타일러스에서 약→강→약 필압 변화를 연습해 보세요."),
                rubricJson = """{"targetType":"PRESSURE_RAMP","pressureSupported":false}""",
                algorithmVersion = ALGORITHM_VERSION,
                flags = flags,
            )
        }
        val range = (raw.maxOf { it.pressure } - raw.minOf { it.pressure }).coerceIn(0f, 1f)
        val score = (range * 125f).roundToInt().coerceIn(0, 100)
        return EvaluationResult(
            score = score,
            rubricSummaryKo = "감지된 필압 변화 폭: ${(range * 100).roundToInt()}%",
            detailsKo = listOf("최소 필압과 최대 필압의 대비가 클수록 선의 강약 표현이 풍부해집니다."),
            rubricJson = """{"targetType":"PRESSURE_RAMP","pressureRange":${"%.2f".format(range)}}""",
            algorithmVersion = ALGORITHM_VERSION,
            flags = flags,
        )
    }

    internal fun resampleUniformArcLength(points: List<Vec2>, targetCount: Int): List<Vec2> {
        if (points.size <= 1 || targetCount <= 1) return points
        val totalLen = polylineLength(points)
        if (totalLen < 1e-4f) return listOf(points.first())
        val step = totalLen / (targetCount - 1)
        val out = ArrayList<Vec2>(targetCount)
        out += points.first()
        var accum = 0f
        var nextDist = step
        var i = 0
        while (i < points.lastIndex && out.size < targetCount) {
            val a = points[i]
            val b = points[i + 1]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            if (segLen > 1e-5f && accum + segLen >= nextDist) {
                val t = ((nextDist - accum) / segLen).coerceIn(0f, 1f)
                out += Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                nextDist += step
            } else {
                accum += segLen
                i++
            }
        }
        if (out.size < targetCount) out += points.last()
        return out
    }

    private fun polylineLength(pts: List<Vec2>): Float {
        var total = 0f
        for (i in 0 until pts.lastIndex) {
            total += hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y)
        }
        return total
    }

    private fun distPointToSegment(p: Vec2, a: Vec2, b: Vec2): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }
}

/**
 * Optional 6-task diagnostic recommendation helper (PRODUCT_SPEC §18).
 * NEVER outputs a single "art talent score" and NEVER locks any tracks!
 */
object LevelDiagnosisEngine {
    data class DiagnosisInput(
        val lineScore: Int?,
        val circleScore: Int?,
        val perspectiveScore: Int?,
        val confidenceSelfCheck: Int, // 1..5
        val preferredGoalTrack: String,
    )

    data class DiagnosisRecommendation(
        val recommendedTrackIds: List<String>,
        val rationaleKo: String,
    )

    fun recommend(input: DiagnosisInput): DiagnosisRecommendation {
        val recs = linkedSetOf<String>()
        if ((input.lineScore ?: 60) < 70 || (input.circleScore ?: 60) < 70) {
            recs += "F01"
        }
        if ((input.perspectiveScore ?: 60) < 70) {
            recs += "F03"
            recs += "F04"
        }
        if (input.confidenceSelfCheck <= 2) {
            recs += "F02"
        }
        if (input.preferredGoalTrack.isNotBlank()) {
            recs += input.preferredGoalTrack
        }
        if (recs.isEmpty()) {
            recs += listOf("F02", "H01", "F05")
        }
        return DiagnosisRecommendation(
            recommendedTrackIds = recs.toList(),
            rationaleKo = "진단 결과에 따라 추천 시작 트랙(${recs.joinToString(", ")})을 제안합니다. 모든 20개 트랙은 잠금 없이 언제든 자유롭게 탐색할 수 있습니다.",
        )
    }
}
