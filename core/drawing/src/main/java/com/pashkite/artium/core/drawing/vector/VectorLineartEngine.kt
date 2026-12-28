package com.pashkite.artium.core.drawing.vector

import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.EraseMode
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Editable vector lineart operations: control point drag, per-point width adjustment,
 * stroke recoloring, and exact intersection-aware erasing (STUDIO_SPEC S07, S08; B14).
 */
object VectorLineartEngine {

    fun editControlPoint(
        stroke: StrokeRecord,
        pointIndex: Int,
        newPosition: Vec2,
        newWidth: Float? = null,
        newColorArgb: Long? = null,
    ): StrokeRecord {
        val pts = stroke.renderedPoints.toMutableList()
        if (pointIndex in pts.indices) {
            pts[pointIndex] = newPosition
        }
        val widths = if (stroke.vectorWidths.size == pts.size) {
            stroke.vectorWidths.toMutableList()
        } else {
            MutableList(pts.size) { stroke.style.sizePx }
        }
        if (newWidth != null && pointIndex in widths.indices) {
            widths[pointIndex] = newWidth.coerceIn(0.5f, 300f)
        }
        val updatedStyle = if (newColorArgb != null) {
            stroke.style.copy(colorArgb = newColorArgb)
        } else {
            stroke.style
        }
        return stroke.copy(
            renderedPoints = pts,
            vectorWidths = widths,
            style = updatedStyle,
            isVector = true,
        )
    }

    /**
     * Erases vector strokes on a layer according to [EraseMode]:
     * - WHOLE: removes any stroke touched by [eraserPath] within [eraserRadiusPx].
     * - PARTIAL: removes only vertices/sub-segments inside [eraserRadiusPx], splitting into remaining segments.
     * - INTERSECTION: removes the sub-segment of the touched stroke strictly bounded by the nearest
     *   intersection points with other strokes on the same layer (S08).
     */
    fun eraseVectorStrokes(
        layerStrokes: List<StrokeRecord>,
        eraserPath: List<Vec2>,
        eraserRadiusPx: Float,
        mode: EraseMode,
    ): List<StrokeRecord> {
        if (layerStrokes.isEmpty() || eraserPath.isEmpty()) return layerStrokes
        // One pixel of slack covers float projection rounding at document coordinates.
        // Never use the eraser window to discard potential cutters of a touched stroke.
        val box = StrokeBounds.of(eraserPath, eraserRadiusPx + 1f)
        val indexed = layerStrokes as? VectorStrokeList
        if (box != null && indexed != null && indexed.candidates(box).none()) return layerStrokes
        fun candidate(i: Int) = box == null || indexed == null || indexed.mayOverlap(i, box)
        return when (mode) {
            EraseMode.WHOLE -> layerStrokes.filterIndexed { i, stroke ->
                !candidate(i) || !strokeTouchesPath(stroke.renderedPoints, eraserPath, eraserRadiusPx)
            }
            EraseMode.PARTIAL -> layerStrokes.flatMapIndexed { i, stroke ->
                if (candidate(i)) erasePartialStroke(stroke, eraserPath, eraserRadiusPx) else listOf(stroke)
            }
            EraseMode.INTERSECTION -> eraseToIntersection(layerStrokes, eraserPath, eraserRadiusPx, ::candidate)
        }
    }

    private fun erasePartialStroke(
        stroke: StrokeRecord,
        eraserPath: List<Vec2>,
        radius: Float,
    ): List<StrokeRecord> {
        val pts = stroke.renderedPoints
        if (pts.isEmpty()) return emptyList()
        val keptRuns = mutableListOf<MutableList<Int>>()
        var current = mutableListOf<Int>()
        for (i in pts.indices) {
            val hit = pointTouchesPath(pts[i], eraserPath, radius)
            if (!hit) {
                current += i
            } else if (current.isNotEmpty()) {
                keptRuns += current
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) keptRuns += current

        if (keptRuns.size == 1 && keptRuns[0].size == pts.size) return listOf(stroke)
        return keptRuns.filter { it.size >= 2 }.mapIndexed { idx, run ->
            // The rest stays as thick and as dark as it was.
            LineEditing.part(stroke, run.first(), run.last(), if (idx == 0) stroke.strokeId else ArtiumId.newUuid())
        }
    }

    private fun eraseToIntersection(
        layerStrokes: List<StrokeRecord>,
        eraserPath: List<Vec2>,
        radius: Float,
        candidate: (Int) -> Boolean,
    ): List<StrokeRecord> {
        val result = mutableListOf<StrokeRecord>()
        for ((strokeIndex, stroke) in layerStrokes.withIndex()) {
            if (!candidate(strokeIndex)) {
                result += stroke
                continue
            }
            val pts = stroke.renderedPoints
            if (pts.size < 2) {
                if (!strokeTouchesPath(pts, eraserPath, radius)) result += stroke
                continue
            }
            val hitParam = findFirstHitArcParam(pts, eraserPath, radius)
            if (hitParam == null) {
                result += stroke
                continue
            }

            // Collect all intersection arc-length parameters along this stroke against all OTHER strokes
            // A cutter can be far from the eraser but must overlap the touched line.
            // Query the entire line's bounds (with rounding slack), not the eraser window.
            val target = StrokeBounds.of(pts, 1f)
            val candidates = if (target != null && layerStrokes is VectorStrokeList) layerStrokes.candidates(target)
                else layerStrokes.indices.asSequence()
            val otherStrokes = candidates.filter { it != strokeIndex }.map { layerStrokes[it] }
            val intersections = collectIntersectionArcParams(pts, otherStrokes).sorted()
            val totalLength = polylineLength(pts)

            // Find nearest intersection before and after hitParam
            val prevCut = intersections.lastOrNull { it < hitParam - 1e-3f } ?: 0f
            val nextCut = intersections.firstOrNull { it > hitParam + 1e-3f } ?: totalLength

            if (prevCut <= 1e-3f && nextCut >= totalLength - 1e-3f) {
                // No bounding intersections: whole stroke erased
                continue
            }

            if (prevCut > 1e-3f) {
                val leftPts = slicePolylineByArcLength(pts, 0f, prevCut)
                if (leftPts.size >= 2) {
                    result += slice(stroke, leftPts, 0f)
                }
            }
            if (nextCut < totalLength - 1e-3f) {
                val rightPts = slicePolylineByArcLength(pts, nextCut, totalLength)
                if (rightPts.size >= 2) {
                    result += slice(stroke, rightPts, nextCut)
                }
            }
        }
        return result
    }

    /** [pts], which begin [start] along [stroke], as thick and as dark as the line was there. */
    private fun slice(stroke: StrokeRecord, pts: List<Vec2>, start: Float): StrokeRecord {
        val old = stroke.renderedPoints
        val widths = LineEditing.widths(stroke)
        val along = FloatArray(old.size)
        for (i in 1 until old.size) along[i] = along[i - 1] + hypot(old[i].x - old[i - 1].x, old[i].y - old[i - 1].y)
        var at = start
        var k = 0
        val newWidths = ArrayList<Float>(pts.size)
        val raws = ArrayList<com.pashkite.artium.core.model.RawStylusPoint>(pts.size)
        for (i in pts.indices) {
            if (i > 0) at += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            while (k < old.size - 2 && along[k + 1] < at) k++
            val span = along[k + 1] - along[k]
            val t = if (span > 1e-6f) ((at - along[k]) / span).coerceIn(0f, 1f) else 0f
            newWidths += widths[k] + (widths[k + 1] - widths[k]) * t
            if (stroke.rawPoints.isNotEmpty()) raws += stroke.rawPoints[com.pashkite.artium.core.drawing.brush.StrokeRasterizer.rawIndexFor(if (t < 0.5f) k else k + 1, old.size, stroke.rawPoints.size)]
        }
        return stroke.copy(strokeId = ArtiumId.newUuid(), renderedPoints = pts, vectorWidths = newWidths, rawPoints = raws)
    }

    internal fun segmentIntersection(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Pair<Float, Vec2>? {
        val rX = a2.x - a1.x
        val rY = a2.y - a1.y
        val sX = b2.x - b1.x
        val sY = b2.y - b1.y
        val denom = rX * sY - rY * sX
        if (abs(denom) < 1e-6f) return null
        val qpx = b1.x - a1.x
        val qpy = b1.y - a1.y
        val t = (qpx * sY - qpy * sX) / denom
        val u = (qpx * rY - qpy * rX) / denom
        if (t in 0f..1f && u in 0f..1f) {
            return t to Vec2(a1.x + t * rX, a1.y + t * rY)
        }
        return null
    }

    private fun collectIntersectionArcParams(
        targetPts: List<Vec2>,
        otherStrokes: Sequence<StrokeRecord>,
    ): List<Float> {
        val cuts = mutableListOf<Float>()
        val along = FloatArray(targetPts.size)
        val lengths = FloatArray(targetPts.lastIndex.coerceAtLeast(0))
        for (i in lengths.indices) {
            lengths[i] = hypot(targetPts[i + 1].x - targetPts[i].x, targetPts[i + 1].y - targetPts[i].y)
            along[i + 1] = along[i] + lengths[i]
        }
        // Visit candidate strokes once. The caller sorts arc positions, so traversal
        // order is immaterial; cumulative distances retain the original float operations.
        for (other in otherStrokes) {
            val oPts = other.renderedPoints
            for (i in lengths.indices) {
                for (j in 0 until oPts.lastIndex) {
                    val hit = segmentIntersection(targetPts[i], targetPts[i + 1], oPts[j], oPts[j + 1])
                    if (hit != null) cuts += along[i] + hit.first * lengths[i]
                }
            }
        }
        return cuts
    }

    private fun findFirstHitArcParam(
        pts: List<Vec2>,
        eraserPath: List<Vec2>,
        radius: Float,
    ): Float? {
        var accumLen = 0f
        for (i in 0 until pts.lastIndex) {
            val a = pts[i]
            val b = pts[i + 1]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            for (e in eraserPath) {
                val (dist, projT) = distancePointToSegmentWithT(e, a, b)
                if (dist <= radius) {
                    return accumLen + projT * segLen
                }
            }
            accumLen += segLen
        }
        return null
    }

    private fun slicePolylineByArcLength(pts: List<Vec2>, startDist: Float, endDist: Float): List<Vec2> {
        if (endDist <= startDist + 1e-3f) return emptyList()
        val out = mutableListOf<Vec2>()
        var accum = 0f
        for (i in 0 until pts.lastIndex) {
            val a = pts[i]
            val b = pts[i + 1]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            if (segLen < 1e-6f) continue
            val segStart = accum
            val segEnd = accum + segLen
            if (segEnd >= startDist && segStart <= endDist) {
                val t0 = ((max(segStart, startDist) - segStart) / segLen).coerceIn(0f, 1f)
                val t1 = ((min(segEnd, endDist) - segStart) / segLen).coerceIn(0f, 1f)
                val p0 = Vec2(a.x + (b.x - a.x) * t0, a.y + (b.y - a.y) * t0)
                val p1 = Vec2(a.x + (b.x - a.x) * t1, a.y + (b.y - a.y) * t1)
                if (out.isEmpty() || hypot(p0.x - out.last().x, p0.y - out.last().y) > 0.05f) {
                    out += p0
                }
                if (hypot(p1.x - out.last().x, p1.y - out.last().y) > 0.05f) {
                    out += p1
                }
            }
            accum = segEnd
        }
        return out
    }

    private fun polylineLength(pts: List<Vec2>): Float {
        var total = 0f
        for (i in 0 until pts.lastIndex) {
            total += hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y)
        }
        return total
    }

    private fun strokeTouchesPath(pts: List<Vec2>, eraserPath: List<Vec2>, radius: Float): Boolean {
        if (pts.size == 1) return pointTouchesPath(pts[0], eraserPath, radius)
        for (i in 0 until pts.lastIndex) {
            for (e in eraserPath) {
                if (distancePointToSegmentWithT(e, pts[i], pts[i + 1]).first <= radius) return true
            }
        }
        return false
    }

    private fun pointTouchesPath(p: Vec2, path: List<Vec2>, radius: Float): Boolean {
        if (path.size == 1) return hypot(p.x - path[0].x, p.y - path[0].y) <= radius
        for (i in 0 until path.lastIndex) {
            if (distancePointToSegmentWithT(p, path[i], path[i + 1]).first <= radius) return true
        }
        return false
    }

    private fun distancePointToSegmentWithT(p: Vec2, a: Vec2, b: Vec2): Pair<Float, Float> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot(p.x - a.x, p.y - a.y) to 0f
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY) to t
    }
}
