package com.pashkite.artium.core.drawing.input

import android.view.MotionEvent
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * 2D document viewport transform supporting pan, zoom, and rotation around pivot.
 * Keeps all drawing storage strictly in document coordinates.
 */
data class ViewportTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationRadians: Float = 0f,
) {
    init {
        require(scale > 0f && scale.isFinite()) { "Viewport scale must be positive finite, got $scale" }
    }

    fun screenToDocument(screenX: Float, screenY: Float): Vec2 {
        val dx = (screenX - offsetX) / scale
        val dy = (screenY - offsetY) / scale
        if (rotationRadians == 0f) return Vec2(dx, dy)
        val c = cos(-rotationRadians)
        val s = sin(-rotationRadians)
        return Vec2(dx * c - dy * s, dx * s + dy * c)
    }

    fun documentToScreen(docX: Float, docY: Float): Vec2 {
        val rx: Float
        val ry: Float
        if (rotationRadians == 0f) {
            rx = docX
            ry = docY
        } else {
            val c = cos(rotationRadians)
            val s = sin(rotationRadians)
            rx = docX * c - docY * s
            ry = docX * s + docY * c
        }
        return Vec2(rx * scale + offsetX, ry * scale + offsetY)
    }

    fun zoomAt(factor: Float, pivotScreenX: Float, pivotScreenY: Float, minScale: Float = 0.1f, maxScale: Float = 32f): ViewportTransform {
        val newScale = (scale * factor).coerceIn(minScale, maxScale)
        val docPivot = screenToDocument(pivotScreenX, pivotScreenY)
        val after = copy(scale = newScale).documentToScreen(docPivot.x, docPivot.y)
        return copy(
            scale = newScale,
            offsetX = offsetX + (pivotScreenX - after.x),
            offsetY = offsetY + (pivotScreenY - after.y),
        )
    }

    fun panBy(dx: Float, dy: Float): ViewportTransform = copy(offsetX = offsetX + dx, offsetY = offsetY + dy)

    fun fitBounds(
        docWidth: Float,
        docHeight: Float,
        viewWidth: Float,
        viewHeight: Float,
        paddingPx: Float = 32f,
    ): ViewportTransform {
        if (docWidth <= 0f || docHeight <= 0f || viewWidth <= 0f || viewHeight <= 0f) return ViewportTransform()
        val availW = (viewWidth - paddingPx * 2f).coerceAtLeast(1f)
        val availH = (viewHeight - paddingPx * 2f).coerceAtLeast(1f)
        val fitScale = minOf(availW / docWidth, availH / docHeight).coerceIn(0.1f, 32f)
        val ox = (viewWidth - docWidth * fitScale) * 0.5f
        val oy = (viewHeight - docHeight * fitScale) * 0.5f
        return ViewportTransform(offsetX = ox, offsetY = oy, scale = fitScale, rotationRadians = 0f)
    }
}

/**
 * Configurable stylus pressure response curve.
 */
data class PressureCurve(
    val gamma: Float = 1.0f,
    val minOutput: Float = 0.05f,
    val maxOutput: Float = 1.0f,
) {
    fun map(rawPressure: Float): Float {
        val clamped = rawPressure.coerceIn(0f, 1f)
        val shaped = clamped.pow(gamma.coerceIn(0.25f, 4.0f))
        return (minOutput + shaped * (maxOutput - minOutput)).coerceIn(0f, 1f)
    }

    companion object {
        val LINEAR = PressureCurve(gamma = 1.0f)
        val SOFT = PressureCurve(gamma = 0.65f)
        val FIRM = PressureCurve(gamma = 1.55f)
    }
}

/**
 * Hover cursor telemetry for S-Pen air hover preview.
 */
data class HoverCursorState(
    val visible: Boolean = false,
    val documentPosition: Vec2 = Vec2(0f, 0f),
    val toolType: StylusToolType = StylusToolType.STYLUS,
    val distancePx: Float = 0f,
)

/**
 * Palm rejection and input-mode filter policy.
 * Enforces S-Pen-only mode and rejects large palm touch areas or finger touches while stylus is active.
 */
class InputFilterPolicy(
    val inputMode: InputMode = InputMode.STYLUS_AND_TOUCH,
    val sPenOnly: Boolean = false,
    val palmTouchMajorThresholdPx: Float = 96f,
) {
    fun shouldAcceptPointer(
        toolType: StylusToolType,
        touchMajorPx: Float = 0f,
        isStylusActiveOrHovering: Boolean = false,
    ): Boolean {
        val effectiveStylusOnly = sPenOnly || inputMode == InputMode.STYLUS_ONLY
        if (effectiveStylusOnly) {
            return toolType == StylusToolType.STYLUS || toolType == StylusToolType.ERASER
        }
        if (inputMode == InputMode.TOUCH_ONLY && (toolType == StylusToolType.STYLUS || toolType == StylusToolType.ERASER)) {
            return false
        }
        if (toolType == StylusToolType.FINGER) {
            if (isStylusActiveOrHovering) return false
            if (touchMajorPx > palmTouchMajorThresholdPx) return false
        }
        return true
    }

    companion object {
        fun fromMotionToolType(androidToolType: Int): StylusToolType = when (androidToolType) {
            MotionEvent.TOOL_TYPE_STYLUS -> StylusToolType.STYLUS
            MotionEvent.TOOL_TYPE_ERASER -> StylusToolType.ERASER
            MotionEvent.TOOL_TYPE_FINGER -> StylusToolType.FINGER
            MotionEvent.TOOL_TYPE_MOUSE -> StylusToolType.MOUSE
            else -> StylusToolType.UNKNOWN
        }
    }
}

/**
 * Extracts raw document-space stylus telemetry from Android MotionEvent while
 * strictly separating predicted points from committed raw points.
 */
object StylusMotionExtractor {
    fun extractHistoricalAndCurrent(
        event: MotionEvent,
        pointerIndex: Int,
        viewport: ViewportTransform,
    ): List<RawStylusPoint> {
        val toolType = InputFilterPolicy.fromMotionToolType(event.getToolType(pointerIndex))
        val isStylus = toolType == StylusToolType.STYLUS || toolType == StylusToolType.ERASER
        val out = ArrayList<RawStylusPoint>(event.historySize + 1)

        for (h in 0 until event.historySize) {
            val doc = viewport.screenToDocument(
                event.getHistoricalX(pointerIndex, h),
                event.getHistoricalY(pointerIndex, h),
            )
            out += RawStylusPoint(
                x = doc.x,
                y = doc.y,
                t = event.getHistoricalEventTime(h),
                pressure = event.getHistoricalPressure(pointerIndex, h).coerceIn(0f, 1f),
                tilt = event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, h).coerceIn(0f, (PI / 2.0).toFloat()),
                orientation = event.getHistoricalOrientation(pointerIndex, h),
                toolType = toolType,
                pressureSupported = isStylus || event.getHistoricalPressure(pointerIndex, h) > 0f,
                tiltSupported = isStylus,
                orientationSupported = isStylus,
            )
        }

        val currentDoc = viewport.screenToDocument(event.getX(pointerIndex), event.getY(pointerIndex))
        out += RawStylusPoint(
            x = currentDoc.x,
            y = currentDoc.y,
            t = event.eventTime,
            pressure = event.getPressure(pointerIndex).coerceIn(0f, 1f),
            tilt = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex).coerceIn(0f, (PI / 2.0).toFloat()),
            orientation = event.getOrientation(pointerIndex),
            toolType = toolType,
            pressureSupported = isStylus || event.getPressure(pointerIndex) > 0f,
            tiltSupported = isStylus,
            orientationSupported = isStylus,
        )
        return out
    }
}

/**
 * Deterministic stroke stabilizer (0..100) that computes rendered points without ever mutating rawPoints.
 */
object StrokeStabilizer {
    fun stabilize(rawPoints: List<RawStylusPoint>, stabilization: Int): List<Vec2> {
        if (rawPoints.isEmpty()) return emptyList()
        val level = stabilization.coerceIn(0, 100)
        val rawVecs = rawPoints.map { Vec2(it.x, it.y) }
        if (level == 0 || rawVecs.size <= 2) return rawVecs

        // Exponential moving average with weight derived from stabilization level
        val alpha = (1.0f - (level / 100f) * 0.82f).coerceIn(0.15f, 1.0f)
        val smoothed = ArrayList<Vec2>(rawVecs.size)
        var sx = rawVecs[0].x
        var sy = rawVecs[0].y
        smoothed += Vec2(sx, sy)
        for (i in 1 until rawVecs.size) {
            sx = sx + alpha * (rawVecs[i].x - sx)
            sy = sy + alpha * (rawVecs[i].y - sy)
            smoothed += Vec2(sx, sy)
        }
        // Pull final endpoint toward raw endpoint so strokes finish accurately
        val last = rawVecs.last()
        val prev = smoothed.last()
        val pull = 0.6f
        smoothed[smoothed.lastIndex] = Vec2(
            prev.x + (last.x - prev.x) * pull,
            prev.y + (last.y - prev.y) * pull,
        )

        if (level < 35 || smoothed.size < 4) return smoothed
        return catmullRomSubdivide(smoothed, subdivisionsPerSegment = 2)
    }

    fun catmullRomSubdivide(points: List<Vec2>, subdivisionsPerSegment: Int = 3): List<Vec2> {
        if (points.size < 3 || subdivisionsPerSegment <= 1) return points
        val out = ArrayList<Vec2>(points.size * subdivisionsPerSegment)
        out += points.first()
        for (i in 0 until points.lastIndex) {
            val p0 = points[(i - 1).coerceAtLeast(0)]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[(i + 2).coerceAtMost(points.lastIndex)]
            for (step in 1..subdivisionsPerSegment) {
                val t = step.toFloat() / subdivisionsPerSegment.toFloat()
                val t2 = t * t
                val t3 = t2 * t
                val x = 0.5f * (
                    (2f * p1.x) +
                        (-p0.x + p2.x) * t +
                        (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                        (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
                    )
                val y = 0.5f * (
                    (2f * p1.y) +
                        (-p0.y + p2.y) * t +
                        (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                        (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
                    )
                val cand = Vec2(x, y)
                if (hypot(cand.x - out.last().x, cand.y - out.last().y) > 0.05f) {
                    out += cand
                }
            }
        }
        return out
    }
}
