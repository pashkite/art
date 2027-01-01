package com.pashkite.artium.core.drawing.assist

import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class DetectedShapeKind {
    NONE,
    LINE,
    CIRCLE,
    ELLIPSE,
    RECTANGLE,
    TRIANGLE,
}

data class ShapeCorrectionResult(
    val detected: DetectedShapeKind,
    val correctedPoints: List<Vec2>,
)

/**
 * Automatic shape recognizer & generator (line, circle, ellipse, rectangle, triangle).
 * Produces clean `renderedPoints` while NEVER mutating `rawPoints` (B08).
 */
object ShapeAutoCorrector {

    fun detectAndCorrect(rawPoints: List<RawStylusPoint>): ShapeCorrectionResult {
        if (rawPoints.size < 4) return ShapeCorrectionResult(DetectedShapeKind.NONE, rawPoints.map { Vec2(it.x, it.y) })
        val pts = rawPoints.map { Vec2(it.x, it.y) }
        val start = pts.first()
        val end = pts.last()
        val chord = hypot(end.x - start.x, end.y - start.y)
        val totalLen = polylineLength(pts)
        if (totalLen < 12f) return ShapeCorrectionResult(DetectedShapeKind.NONE, pts)

        // 1. Line detection: chord is nearly equal to total arc length
        if (chord > 15f && totalLen / chord < 1.07f) {
            val maxDev = maxDistanceToSegment(pts, start, end)
            if (maxDev / chord < 0.06f) {
                return ShapeCorrectionResult(DetectedShapeKind.LINE, listOf(start, end))
            }
        }

        // 2. Closed-shape checks
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val bw = max(1f, maxX - minX)
        val bh = max(1f, maxY - minY)
        val diag = hypot(bw, bh)
        val isClosed = chord < diag * 0.25f

        if (isClosed && diag > 20f) {
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val rx = bw * 0.5f
            val ry = bh * 0.5f

            // Check ellipse / circle fit
            val radialErrors = pts.map { p ->
                val nx = (p.x - cx) / max(1f, rx)
                val ny = (p.y - cy) / max(1f, ry)
                abs(hypot(nx, ny) - 1f)
            }
            val meanRadialErr = radialErrors.average().toFloat()
            if (meanRadialErr < 0.16f) {
                val aspect = min(rx, ry) / max(rx, ry)
                return if (aspect >= 0.82f) {
                    val r = (rx + ry) * 0.5f
                    ShapeCorrectionResult(DetectedShapeKind.CIRCLE, sampleEllipse(cx, cy, r, r, 64))
                } else {
                    ShapeCorrectionResult(DetectedShapeKind.ELLIPSE, sampleEllipse(cx, cy, rx, ry, 64))
                }
            }

            // Check rectangle fit (points close to bounding box perimeter)
            val rectErrors = pts.map { p ->
                minOf(abs(p.x - minX), abs(p.x - maxX), abs(p.y - minY), abs(p.y - maxY))
            }
            val meanRectErr = rectErrors.average().toFloat()
            if (meanRectErr < diag * 0.07f) {
                return ShapeCorrectionResult(
                    DetectedShapeKind.RECTANGLE,
                    listOf(
                        Vec2(minX, minY),
                        Vec2(maxX, minY),
                        Vec2(maxX, maxY),
                        Vec2(minX, maxY),
                        Vec2(minX, minY),
                    ),
                )
            }
        }

        return ShapeCorrectionResult(DetectedShapeKind.NONE, pts)
    }

    private fun sampleEllipse(cx: Float, cy: Float, rx: Float, ry: Float, segments: Int): List<Vec2> =
        (0..segments).map { i ->
            val a = (i.toDouble() / segments) * 2.0 * PI
            Vec2(cx + (cos(a) * rx).toFloat(), cy + (sin(a) * ry).toFloat())
        }

    private fun polylineLength(pts: List<Vec2>): Float {
        var total = 0f
        for (i in 0 until pts.lastIndex) {
            total += hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y)
        }
        return total
    }

    private fun maxDistanceToSegment(pts: List<Vec2>, a: Vec2, b: Vec2): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = max(1e-6f, dx * dx + dy * dy)
        return pts.maxOf { p ->
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
            hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
        }
    }
}

@Serializable
enum class SymmetryMode {
    NONE,
    VERTICAL,
    HORIZONTAL,
    QUADRANT,
    RADIAL_6,
    RADIAL_8,
}

@Serializable
enum class GridMode {
    NONE,
    SQUARE,
    ISOMETRIC,
    RULE_OF_THIRDS,
}

@Serializable
data class PerspectiveGuideConfig(
    val enabled: Boolean = false,
    val vanishingPoints: List<Vec2> = emptyList(), // 1, 2, or 3 vanishing points
    val horizonY: Float = 540f,
    val snapEnabled: Boolean = true,
)

@Serializable
enum class RulerKind {
    /** Strokes are laid onto the ruler line itself. */
    STRAIGHT,

    /** Strokes become straight lines parallel to the ruler, wherever they start (speed lines, hatching). */
    PARALLEL,

    /** Strokes are laid onto the ellipse inscribed in the ruler's rectangle (a to b). */
    ELLIPSE,
}

@Serializable
data class RulerGuide(
    val a: Vec2,
    val b: Vec2,
    val kind: RulerKind = RulerKind.STRAIGHT,
)

@Serializable
data class GuideSettings(
    val symmetryMode: SymmetryMode = SymmetryMode.NONE,
    val symmetryCenter: Vec2 = Vec2(512f, 512f),
    val gridMode: GridMode = GridMode.NONE,
    val gridSpacingPx: Float = 64f,
    val perspective: PerspectiveGuideConfig = PerspectiveGuideConfig(),
    /** Active ruler, or null. */
    val ruler: RulerGuide? = null,
)

/**
 * Generates mirrored symmetry strokes and perspective-snapped strokes.
 */
object DrawingGuides {

    fun generateSymmetryStrokes(stroke: StrokeRecord, settings: GuideSettings): List<StrokeRecord> {
        if (settings.symmetryMode == SymmetryMode.NONE) return listOf(stroke)
        val cx = settings.symmetryCenter.x
        val cy = settings.symmetryCenter.y

        fun transformPoints(pts: List<Vec2>, fn: (Vec2) -> Vec2): List<Vec2> = pts.map(fn)

        val variants = mutableListOf<List<Vec2>>()
        variants += stroke.renderedPoints

        when (settings.symmetryMode) {
            SymmetryMode.NONE -> Unit
            SymmetryMode.VERTICAL -> {
                variants += transformPoints(stroke.renderedPoints) { Vec2(2f * cx - it.x, it.y) }
            }
            SymmetryMode.HORIZONTAL -> {
                variants += transformPoints(stroke.renderedPoints) { Vec2(it.x, 2f * cy - it.y) }
            }
            SymmetryMode.QUADRANT -> {
                variants += transformPoints(stroke.renderedPoints) { Vec2(2f * cx - it.x, it.y) }
                variants += transformPoints(stroke.renderedPoints) { Vec2(it.x, 2f * cy - it.y) }
                variants += transformPoints(stroke.renderedPoints) { Vec2(2f * cx - it.x, 2f * cy - it.y) }
            }
            SymmetryMode.RADIAL_6, SymmetryMode.RADIAL_8 -> {
                val folds = if (settings.symmetryMode == SymmetryMode.RADIAL_6) 6 else 8
                for (k in 1 until folds) {
                    val angle = (2.0 * PI * k / folds).toFloat()
                    val c = cos(angle)
                    val s = sin(angle)
                    variants += transformPoints(stroke.renderedPoints) { p ->
                        val dx = p.x - cx
                        val dy = p.y - cy
                        Vec2(cx + dx * c - dy * s, cy + dx * s + dy * c)
                    }
                }
            }
        }

        return variants.mapIndexed { idx, pts ->
            if (idx == 0) stroke else stroke.copy(
                strokeId = "${stroke.strokeId}_sym_$idx",
                renderedPoints = pts,
            )
        }
    }

    /**
     * Lays a stroke onto a ruler: each point is moved to the nearest point of the ruler line
     * (straight), of the line through the stroke's start parallel to the ruler (parallel), or of the
     * ruler ellipse (ellipse). The stroke keeps its own extent along the ruler.
     */
    fun snapToRuler(points: List<Vec2>, ruler: RulerGuide?): List<Vec2> {
        if (ruler == null || points.isEmpty()) return points
        val snap = RulerSnap.of(ruler, points.first()) ?: return points
        return points.map(snap::snap)
    }

    /**
     * Snaps a stroke's rendered points onto the closest vanishing-point ray (or horizontal/vertical axis).
     */
    fun snapToPerspective(points: List<Vec2>, config: PerspectiveGuideConfig): List<Vec2> {
        if (points.size < 2) return points
        val origin = points.first()
        val dir = perspectiveSnapDirection(origin, points.last(), config) ?: return points
        return points.map { p -> snapAlong(p, origin, dir) }
    }

    /**
     * The direction [snapToPerspective] lays a stroke from [origin] to [end] along (toward a
     * vanishing point, or horizontal/vertical), or null when it leaves the stroke as it is.
     */
    fun perspectiveSnapDirection(origin: Vec2, end: Vec2, config: PerspectiveGuideConfig): Vec2? {
        if (!config.enabled || !config.snapEnabled || config.vanishingPoints.isEmpty()) return null
        val strokeDx = end.x - origin.x
        val strokeDy = end.y - origin.y
        val strokeLen = hypot(strokeDx, strokeDy)
        if (strokeLen < 4f) return null

        val ux = strokeDx / strokeLen
        val uy = strokeDy / strokeLen

        // Candidate unit direction vectors: toward each vanishing point + horizontal + vertical
        val candidates = mutableListOf(Vec2(1f, 0f), Vec2(0f, 1f))
        for (vp in config.vanishingPoints) {
            val vx = vp.x - origin.x
            val vy = vp.y - origin.y
            val vLen = hypot(vx, vy)
            if (vLen > 1f) candidates += Vec2(vx / vLen, vy / vLen)
        }

        val bestDir = candidates.maxBy { c -> abs(c.x * ux + c.y * uy) }
        val sign = if (bestDir.x * ux + bestDir.y * uy >= 0f) 1f else -1f
        return Vec2(bestDir.x * sign, bestDir.y * sign)
    }

    /** [p] moved onto the line through [origin] along [dir] (a [perspectiveSnapDirection]). */
    fun snapAlong(p: Vec2, origin: Vec2, dir: Vec2): Vec2 {
        val proj = (p.x - origin.x) * dir.x + (p.y - origin.y) * dir.y
        return Vec2(origin.x + dir.x * proj, origin.y + dir.y * proj)
    }
}

/**
 * [DrawingGuides.snapToRuler] one point at a time, set up once for a stroke that began at a given
 * point (the line a parallel ruler goes through), so a stroke in progress can snap only its new points.
 */
class RulerSnap private constructor(
    private val kind: RulerKind,
    private val ax: Float,
    private val ay: Float,
    private val ux: Float,
    private val uy: Float,
    private val rx: Float,
    private val ry: Float,
) {
    fun snap(p: Vec2): Vec2 = when (kind) {
        RulerKind.STRAIGHT, RulerKind.PARALLEL -> {
            val t = (p.x - ax) * ux + (p.y - ay) * uy
            Vec2(ax + ux * t, ay + uy * t)
        }
        RulerKind.ELLIPSE -> {
            // Point on the ellipse in the direction of p (exact on circles, close on ellipses).
            val a = kotlin.math.atan2((p.y - ay) / ry, (p.x - ax) / rx)
            Vec2(ax + rx * cos(a), ay + ry * sin(a))
        }
    }

    companion object {
        /** The snap for a stroke starting at [strokeStart], or null when [ruler] leaves points where they are. */
        fun of(ruler: RulerGuide?, strokeStart: Vec2): RulerSnap? {
            if (ruler == null) return null
            return when (ruler.kind) {
                RulerKind.STRAIGHT, RulerKind.PARALLEL -> {
                    val dx = ruler.b.x - ruler.a.x
                    val dy = ruler.b.y - ruler.a.y
                    val len = hypot(dx, dy)
                    if (len < 1f) return null
                    val origin = if (ruler.kind == RulerKind.STRAIGHT) ruler.a else strokeStart
                    RulerSnap(ruler.kind, origin.x, origin.y, dx / len, dy / len, 0f, 0f)
                }
                RulerKind.ELLIPSE -> {
                    val cx = (ruler.a.x + ruler.b.x) / 2f
                    val cy = (ruler.a.y + ruler.b.y) / 2f
                    val rx = abs(ruler.b.x - ruler.a.x) / 2f
                    val ry = abs(ruler.b.y - ruler.a.y) / 2f
                    if (rx < 1f || ry < 1f) return null
                    RulerSnap(RulerKind.ELLIPSE, cx, cy, 0f, 0f, rx, ry)
                }
            }
        }
    }
}

/**
 * Coordinate-based Expandable Sketchboard helper (STUDIO_SPEC S16; B18).
 * Computes dynamic bounding boxes over unbounded stroke coordinates, zoom-to-fit, and origin reset.
 */
object ExpandableSketchboard {
    fun computeContentBounds(strokes: List<StrokeRecord>, paddingPx: Float = 64f): RectFModel {
        val allPts = strokes.flatMap { it.renderedPoints }
        if (allPts.isEmpty()) return RectFModel(0f, 0f, 1024f, 1024f)
        val minX = allPts.minOf { it.x } - paddingPx
        val maxX = allPts.maxOf { it.x } + paddingPx
        val minY = allPts.minOf { it.y } - paddingPx
        val maxY = allPts.maxOf { it.y } + paddingPx
        return RectFModel(minX, minY, max(minX + 64f, maxX), max(minY + 64f, maxY))
    }
}
