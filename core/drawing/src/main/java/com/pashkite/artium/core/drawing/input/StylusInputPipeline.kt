package com.pashkite.artium.core.drawing.input

import android.view.MotionEvent
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * 2D document viewport: document -> screen is mirror (optional, flips document X), rotate, uniform
 * scale, then offset. All drawing is stored in document coordinates; this only changes the view.
 */
data class ViewportTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationRadians: Float = 0f,
    /** View flipped left-right (a common check for drawing mistakes); the artwork is not changed. */
    val mirrored: Boolean = false,
) {
    init {
        require(scale > 0f && scale.isFinite()) { "Viewport scale must be positive finite, got $scale" }
    }

    fun screenToDocument(screenX: Float, screenY: Float): Vec2 {
        val dx = (screenX - offsetX) / scale
        val dy = (screenY - offsetY) / scale
        var x = dx
        var y = dy
        if (rotationRadians != 0f) {
            val c = cos(-rotationRadians)
            val s = sin(-rotationRadians)
            x = dx * c - dy * s
            y = dx * s + dy * c
        }
        return Vec2(if (mirrored) -x else x, y)
    }

    fun documentToScreen(docX: Float, docY: Float): Vec2 {
        val mx = if (mirrored) -docX else docX
        val rx: Float
        val ry: Float
        if (rotationRadians == 0f) {
            rx = mx
            ry = docY
        } else {
            val c = cos(rotationRadians)
            val s = sin(rotationRadians)
            rx = mx * c - docY * s
            ry = mx * s + docY * c
        }
        return Vec2(rx * scale + offsetX, ry * scale + offsetY)
    }

    /** Rotation in degrees for drawing APIs. */
    val rotationDegrees: Float get() = Math.toDegrees(rotationRadians.toDouble()).toFloat()

    fun zoomAt(factor: Float, pivotScreenX: Float, pivotScreenY: Float, minScale: Float = MIN_SCALE, maxScale: Float = MAX_SCALE): ViewportTransform {
        val newScale = (scale * factor).coerceIn(minScale, maxScale)
        val docPivot = screenToDocument(pivotScreenX, pivotScreenY)
        return copy(scale = newScale).keeping(docPivot, pivotScreenX, pivotScreenY)
    }

    fun panBy(dx: Float, dy: Float): ViewportTransform = copy(offsetX = offsetX + dx, offsetY = offsetY + dy)

    /**
     * Two-finger pinch/twist: the document point that was under the fingers' midpoint follows the
     * midpoint, the view scales by the change in finger distance and turns by the change in angle.
     */
    fun applyTwoFingerGesture(
        prevA: Vec2,
        prevB: Vec2,
        curA: Vec2,
        curB: Vec2,
        allowRotation: Boolean = true,
        minScale: Float = MIN_SCALE,
        maxScale: Float = MAX_SCALE,
    ): ViewportTransform {
        val prevMidX = (prevA.x + prevB.x) * 0.5f
        val prevMidY = (prevA.y + prevB.y) * 0.5f
        val curMidX = (curA.x + curB.x) * 0.5f
        val curMidY = (curA.y + curB.y) * 0.5f
        val prevDist = hypot(prevB.x - prevA.x, prevB.y - prevA.y)
        val curDist = hypot(curB.x - curA.x, curB.y - curA.y)
        val factor = if (prevDist > 1f && curDist > 1f) curDist / prevDist else 1f
        var dAngle = 0f
        if (allowRotation && prevDist > 1f && curDist > 1f) {
            dAngle = normalizeAngle(
                atan2(curB.y - curA.y, curB.x - curA.x) - atan2(prevB.y - prevA.y, prevB.x - prevA.x),
            )
        }
        val docPivot = screenToDocument(prevMidX, prevMidY)
        return copy(
            scale = (scale * factor).coerceIn(minScale, maxScale),
            rotationRadians = normalizeAngle(rotationRadians + dAngle),
        ).keeping(docPivot, curMidX, curMidY)
    }

    /** Turns the view so that it is upright again if it is within [thresholdRadians] of upright. */
    fun snapRotation(pivotScreenX: Float, pivotScreenY: Float, thresholdRadians: Float = SNAP_RADIANS): ViewportTransform {
        if (rotationRadians == 0f || abs(rotationRadians) > thresholdRadians) return this
        return withRotation(0f, pivotScreenX, pivotScreenY)
    }

    fun withRotation(radians: Float, pivotScreenX: Float, pivotScreenY: Float): ViewportTransform {
        val docPivot = screenToDocument(pivotScreenX, pivotScreenY)
        return copy(rotationRadians = normalizeAngle(radians)).keeping(docPivot, pivotScreenX, pivotScreenY)
    }

    /** Flips the view left-right about a screen point, which stays where it is. */
    fun toggleMirror(pivotScreenX: Float, pivotScreenY: Float): ViewportTransform {
        val docPivot = screenToDocument(pivotScreenX, pivotScreenY)
        return copy(mirrored = !mirrored).keeping(docPivot, pivotScreenX, pivotScreenY)
    }

    /** Same view, moved so that document point [doc] appears at screen ([sx], [sy]). */
    private fun keeping(doc: Vec2, sx: Float, sy: Float): ViewportTransform {
        val now = documentToScreen(doc.x, doc.y)
        return copy(offsetX = offsetX + (sx - now.x), offsetY = offsetY + (sy - now.y))
    }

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
        val fitScale = minOf(availW / docWidth, availH / docHeight).coerceIn(MIN_SCALE, MAX_SCALE)
        // Upright, centred; the mirror setting is kept.
        val centred = ViewportTransform(scale = fitScale, mirrored = mirrored)
        return centred.keeping(Vec2(docWidth * 0.5f, docHeight * 0.5f), viewWidth * 0.5f, viewHeight * 0.5f)
    }

    companion object {
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 32f
        val SNAP_RADIANS: Float = (5.0 * PI / 180.0).toFloat()

        fun normalizeAngle(a: Float): Float {
            var r = a % (2f * PI.toFloat())
            if (r > PI) r -= 2f * PI.toFloat()
            if (r < -PI) r += 2f * PI.toFloat()
            return r
        }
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
    /** Pen tilt from upright, radians (0..π/2); 0 when the device does not report tilt. */
    val tiltRadians: Float = 0f,
    /** Pen orientation in screen space, radians (0 = pointing up, π/2 = right), as Android reports it. */
    val screenOrientationRadians: Float = 0f,
    /** Whether the device declares the tilt axis (same check as strokes, see StylusMotionExtractor). */
    val tiltSupported: Boolean = false,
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
 * Debug-only stylus input telemetry snapshot for real-device S-Pen verification (BuildConfig.DEBUG).
 */
data class StylusDebugTelemetry(
    val isStylus: Boolean = false,
    val toolType: StylusToolType = StylusToolType.UNKNOWN,
    val pressure: Float = 0f,
    val tiltRadians: Float = 0f,
    val tiltDegrees: Float = 0f,
    val orientationRadians: Float = 0f,
    val historySize: Int = 0,
    val tiltAxisSupported: Boolean = false,
    val orientationAxisSupported: Boolean = false,
    val brushTiltEnabled: Boolean = false,
    val effectiveMajorPx: Float = 0f,
    val effectiveMinorPx: Float = 0f,
    /** Largest pressure and tilt among all samples of the event (Android batches several pen samples per event). */
    val batchMaxPressure: Float = 0f,
    val batchMaxTiltDegrees: Float = 0f,
)

/**
 * Extracts raw document-space stylus telemetry from Android MotionEvent while
 * strictly separating predicted points from committed raw points.
 * Preserves historical points in chronological order with full pressure, tilt, and orientation.
 */
object StylusMotionExtractor {
    private const val HALF_PI = (PI / 2.0).toFloat()

    internal fun sanitizeTilt(rawTilt: Float): Float {
        if (!rawTilt.isFinite()) return 0f
        return rawTilt.coerceIn(0f, HALF_PI)
    }

    internal fun sanitizeOrientation(rawOrientation: Float, viewportRotationRadians: Float = 0f, mirrored: Boolean = false): Float {
        if (!rawOrientation.isFinite()) return 0f
        val unrotated = rawOrientation - viewportRotationRadians
        // A left-right mirrored view flips the pen's lean direction in document space.
        val adjusted = if (mirrored) -unrotated else unrotated
        return if (adjusted.isFinite()) adjusted else 0f
    }

    internal fun sanitizePressure(rawPressure: Float): Float {
        if (!rawPressure.isFinite()) return 0.5f
        return rawPressure.coerceIn(0f, 1f)
    }

    fun isTiltAxisSupported(event: MotionEvent, toolType: StylusToolType): Boolean =
        axisSupported(event, MotionEvent.AXIS_TILT, toolType)

    fun isOrientationAxisSupported(event: MotionEvent, toolType: StylusToolType): Boolean =
        axisSupported(event, MotionEvent.AXIS_ORIENTATION, toolType)

    /**
     * A real input device declares the axes it reports: trust that, so a pen that sends no tilt (some phone
     * pens) is not treated as tilt-capable and the diagnostics say so. Only an event with no InputDevice at
     * all (synthetic events in tests) falls back to assuming a stylus or eraser reports the axis.
     */
    private fun axisSupported(event: MotionEvent, axis: Int, toolType: StylusToolType): Boolean {
        val device = event.device ?: return toolType == StylusToolType.STYLUS || toolType == StylusToolType.ERASER
        return device.getMotionRange(axis, event.source) != null
    }

    /**
     * Hover cursor for a hovering pen: position in document space, and tilt and screen orientation when
     * the device declares those axes (the same declared-axis check strokes use).
     */
    fun hoverCursor(event: MotionEvent, viewport: ViewportTransform): HoverCursorState {
        val tool = InputFilterPolicy.fromMotionToolType(event.getToolType(0))
        val tiltOk = isTiltAxisSupported(event, tool)
        val orientationOk = isOrientationAxisSupported(event, tool)
        val rawOrientation = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0)
        return HoverCursorState(
            visible = true,
            documentPosition = viewport.screenToDocument(event.x, event.y),
            toolType = tool,
            distancePx = event.getAxisValue(MotionEvent.AXIS_DISTANCE),
            tiltRadians = if (tiltOk) sanitizeTilt(event.getAxisValue(MotionEvent.AXIS_TILT, 0)) else 0f,
            screenOrientationRadians = if (orientationOk && rawOrientation.isFinite()) rawOrientation else 0f,
            tiltSupported = tiltOk,
        )
    }

    fun extractHistoricalAndCurrent(
        event: MotionEvent,
        pointerIndex: Int,
        viewport: ViewportTransform,
    ): List<RawStylusPoint> {
        val toolType = InputFilterPolicy.fromMotionToolType(event.getToolType(pointerIndex))
        val isStylus = toolType == StylusToolType.STYLUS || toolType == StylusToolType.ERASER
        val tiltCapable = isTiltAxisSupported(event, toolType)
        val orientationCapable = isOrientationAxisSupported(event, toolType)
        val out = ArrayList<RawStylusPoint>(event.historySize + 1)

        for (h in 0 until event.historySize) {
            val doc = viewport.screenToDocument(
                event.getHistoricalX(pointerIndex, h),
                event.getHistoricalY(pointerIndex, h),
            )
            val histPressure = sanitizePressure(event.getHistoricalPressure(pointerIndex, h))
            val histTilt = sanitizeTilt(event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, h))
            val histOrientation = sanitizeOrientation(
                event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex, h),
                viewport.rotationRadians,
                viewport.mirrored,
            )
            out += RawStylusPoint(
                x = doc.x,
                y = doc.y,
                t = event.getHistoricalEventTime(h),
                pressure = histPressure,
                tilt = histTilt,
                orientation = histOrientation,
                toolType = toolType,
                pressureSupported = isStylus || histPressure > 0f,
                tiltSupported = tiltCapable,
                orientationSupported = orientationCapable,
            )
        }

        val currentDoc = viewport.screenToDocument(event.getX(pointerIndex), event.getY(pointerIndex))
        val currPressure = sanitizePressure(event.getPressure(pointerIndex))
        val currTilt = sanitizeTilt(event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex))
        val currOrientation = sanitizeOrientation(
            event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex),
            viewport.rotationRadians,
            viewport.mirrored,
        )
        out += RawStylusPoint(
            x = currentDoc.x,
            y = currentDoc.y,
            t = event.eventTime,
            pressure = currPressure,
            tilt = currTilt,
            orientation = currOrientation,
            toolType = toolType,
            pressureSupported = isStylus || currPressure > 0f,
            tiltSupported = tiltCapable,
            orientationSupported = orientationCapable,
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
