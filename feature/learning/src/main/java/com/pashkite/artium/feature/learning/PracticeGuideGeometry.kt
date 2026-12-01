package com.pashkite.artium.feature.learning

import com.pashkite.artium.core.content.ObjectiveEvaluator
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Exercise canvas space: every guide spec is authored in a 1080 x 1080 document. */
const val PRACTICE_CANVAS_PX = 1080

/**
 * What the practice canvas shows for a guide spec at a given [GuideLevel] (PRODUCT_SPEC §1:
 * 완전 가이드 → 주요 지점만 → 없음). Guides are drawn on top of the canvas and are never part
 * of the learner's strokes or the evaluation input.
 */
data class GuideOverlay(
    val paths: List<List<Vec2>> = emptyList(),
    val keyPoints: List<Vec2> = emptyList(),
    /** The model to observe (spec "reference"); shown at every guide level, never evaluated. */
    val reference: List<List<Vec2>> = emptyList(),
    /** Memory exercises: the model disappears as soon as the learner starts drawing. */
    val hideReferenceWhileDrawing: Boolean = false,
) {
    /** True when there is no target guide to show (the reference model is separate). */
    val isEmpty: Boolean get() = paths.isEmpty() && keyPoints.isEmpty()
}

object PracticeGuideGeometry {

    fun build(guideSpecJson: String, level: GuideLevel): GuideOverlay {
        val spec = runCatching { ArtiumJson.parseToJsonElement(guideSpecJson).jsonObject }.getOrNull()
            ?: return GuideOverlay()
        // Reference polylines are flat [x0, y0, x1, y1, …] arrays in exercise space.
        val reference = runCatching {
            spec["reference"]?.jsonArray?.map { poly ->
                poly.jsonArray.map { it.jsonPrimitive.double.toFloat() }.chunked(2).filter { it.size == 2 }.map { Vec2(it[0], it[1]) }
            }
        }.getOrNull().orEmpty().filter { it.size >= 2 }
        val hide = spec["hideReferenceWhileDrawing"]?.jsonPrimitive?.content == "true"
        val base = GuideOverlay(reference = reference, hideReferenceWhileDrawing = hide)
        if (level == GuideLevel.NONE) return base

        val full = runCatching { fullOverlay(spec) }.getOrDefault(GuideOverlay())
        // Authored key points (spec "keyPoints") replace the automatic ones, e.g. only the two anchors.
        val authoredKeys = runCatching { spec["keyPoints"]?.jsonArray?.let { points(it) } }.getOrNull()
        val keys = authoredKeys ?: full.keyPoints
        return if (level == GuideLevel.FULL) {
            base.copy(paths = full.paths, keyPoints = keys)
        } else {
            base.copy(keyPoints = keys)
        }
    }

    private fun num(o: JsonObject, key: String, default: Float = 0f): Float =
        o[key]?.jsonPrimitive?.double?.toFloat() ?: default

    private fun points(arr: kotlinx.serialization.json.JsonArray): List<Vec2> =
        arr.map { val o = it.jsonObject; Vec2(num(o, "x"), num(o, "y")) }

    private fun fullOverlay(spec: JsonObject): GuideOverlay =
        when (spec["targetType"]?.jsonPrimitive?.content) {
            "LINE_SEGMENTS" -> {
                val segs = spec["segments"]?.jsonArray.orEmpty().map {
                    val o = it.jsonObject
                    Vec2(num(o, "x1"), num(o, "y1")) to Vec2(num(o, "x2"), num(o, "y2"))
                }
                // Consecutive segments that share an endpoint become one polyline.
                val paths = mutableListOf<MutableList<Vec2>>()
                for ((a, b) in segs) {
                    val last = paths.lastOrNull()
                    if (last != null && last.last() == a) last += b else paths += mutableListOf(a, b)
                }
                GuideOverlay(paths, paths.flatMap { listOf(it.first(), it.last()) + it.drop(1).dropLast(1) }.distinct())
            }
            "CURVE_PATH" -> {
                val curves = spec["curves"]?.jsonArray?.map { points(it.jsonArray) }
                    ?: listOfNotNull(spec["controlPoints"]?.jsonArray?.let { points(it) })
                val valid = curves.filter { it.size in 3..4 }
                GuideOverlay(
                    paths = valid.map { ObjectiveEvaluator.sampleBezier(it, 48) },
                    keyPoints = valid.flatMap { c ->
                        val s = ObjectiveEvaluator.sampleBezier(c, 48)
                        listOf(s.first(), s[s.size / 2], s.last())
                    }.distinct(),
                )
            }
            "CIRCLE", "ELLIPSE" -> {
                val cx = num(spec, "cx", 540f)
                val cy = num(spec, "cy", 540f)
                val rx = num(spec, "rx", 220f)
                val ry = num(spec, "ry", rx)
                val rot = Math.toRadians((spec["rotationDeg"]?.jsonPrimitive?.double ?: 0.0)).toFloat()
                fun at(x: Float, y: Float) = Vec2(cx + x * cos(rot) - y * sin(rot), cy + x * sin(rot) + y * cos(rot))
                GuideOverlay(
                    paths = listOf((0..72).map { i -> val a = (i / 72f) * 2f * PI.toFloat(); at(rx * cos(a), ry * sin(a)) }),
                    keyPoints = listOf(Vec2(cx, cy), at(rx, 0f), at(-rx, 0f), at(0f, ry), at(0f, -ry)),
                )
            }
            "PRESSURE_RAMP" -> {
                val s = spec["start"]!!.jsonObject
                val e = spec["end"]!!.jsonObject
                val a = Vec2(num(s, "x"), num(s, "y"))
                val b = Vec2(num(e, "x"), num(e, "y"))
                GuideOverlay(listOf(listOf(a, b)), listOf(a, b))
            }
            "VANISHING_POINT" -> {
                val horizon = num(spec, "horizonY", 540f)
                val vps = spec["vanishingPoints"]?.jsonArray?.let { points(it) }.orEmpty()
                GuideOverlay(listOf(listOf(Vec2(0f, horizon), Vec2(PRACTICE_CANVAS_PX.toFloat(), horizon))), vps)
            }
            else -> GuideOverlay() // Rubric exercises have no geometric target to show.
        }
}

/** Builds the stored record for a practice stroke: raw input is kept untouched for evaluation. */
object PracticeStrokeFactory {
    private val PRACTICE_STYLE = StrokeStyle(
        brushId = "practice_pencil",
        brushType = BrushType.PENCIL,
        colorArgb = 0xFF1E293B,
        sizePx = 6f,
    )

    fun fromRaw(strokeId: String, raw: List<RawStylusPoint>, nowMs: Long): StrokeRecord? {
        if (raw.size < 2) return null
        return StrokeRecord(
            strokeId = strokeId,
            layerId = "practice",
            rawPoints = raw,
            renderedPoints = raw.map { Vec2(it.x, it.y) },
            style = PRACTICE_STYLE,
            createdAtMs = nowMs,
        )
    }
}
