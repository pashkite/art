package com.pashkite.artium.feature.learning

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.input.InputFilterPolicy
import com.pashkite.artium.core.drawing.input.StylusMotionExtractor
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType

private val GuideColor = Color(0xFF60A5FA)
private val ReferenceColor = Color(0xFF94A3B8)

/**
 * Square practice canvas for lesson exercises (UI04). Input is captured in the 1080 x 1080
 * exercise space with full stylus telemetry (pressure, tilt, historical points) so the
 * evaluator sees the learner's original strokes; palm touches are rejected while a stylus is
 * in use, and a second finger cancels the stroke in progress.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PracticeCanvas(
    strokes: List<StrokeRecord>,
    guide: GuideOverlay,
    onStrokeFinished: (List<RawStylusPoint>) -> Unit,
    modifier: Modifier = Modifier,
    /** View-only horizontal flip to check proportions (F02-13). Drawing is paused while flipped. */
    mirrored: Boolean = false,
    /** Colour and width (exercise px) of the stroke being drawn; finished strokes use their own style. */
    activeColorArgb: Long = PracticeStrokeFactory.INK_ARGB,
    activeSizePx: Float = PracticeStrokeFactory.PENCIL_PX,
) {
    var viewSizePx by remember { mutableIntStateOf(0) }
    val active = remember { mutableStateListOf<RawStylusPoint>() }
    var activePointerId by remember { mutableIntStateOf(-1) }
    // True only while a pen is touching or hovering: palm touches are rejected then, and finger
    // drawing works again once the pen leaves (not "a pen was used once").
    var stylusNear by remember { mutableStateOf(false) }
    val policy = remember { InputFilterPolicy() }

    fun viewport(): ViewportTransform =
        ViewportTransform(scale = (viewSizePx.toFloat() / PRACTICE_CANVAS_PX).coerceAtLeast(0.01f))

    Canvas(
        // Largest square that fits the space the caller gives it.
        modifier = modifier
            .aspectRatio(1f)
            .clipToBounds()
            .background(Color.White)
            .border(1.dp, Color(0xFFCBD5E1))
            .onSizeChanged { viewSizePx = it.width }
            .testTag("practice_canvas")
            .pointerInteropFilter { event ->
                if (viewSizePx <= 0 || mirrored) return@pointerInteropFilter false
                fun isPen(index: Int): Boolean {
                    val t = InputFilterPolicy.fromMotionToolType(event.getToolType(index))
                    return t == StylusToolType.STYLUS || t == StylusToolType.ERASER
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                        stylusNear = isPen(0)
                        true
                    }
                    MotionEvent.ACTION_HOVER_EXIT -> {
                        stylusNear = false
                        true
                    }
                    MotionEvent.ACTION_DOWN -> {
                        val tool = InputFilterPolicy.fromMotionToolType(event.getToolType(0))
                        if (isPen(0)) stylusNear = true
                        val accept = policy.shouldAcceptPointer(
                            toolType = tool,
                            touchMajorPx = event.getTouchMajor(0),
                            isStylusActiveOrHovering = stylusNear && tool == StylusToolType.FINGER,
                        )
                        active.clear()
                        if (accept) {
                            activePointerId = event.getPointerId(0)
                            active.addAll(StylusMotionExtractor.extractHistoricalAndCurrent(event, 0, viewport()))
                        } else {
                            activePointerId = -1
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        activePointerId = -1
                        active.clear()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (activePointerId != -1) {
                            val idx = event.findPointerIndex(activePointerId)
                            if (idx >= 0) active.addAll(StylusMotionExtractor.extractHistoricalAndCurrent(event, idx, viewport()))
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (activePointerId != -1) {
                            val idx = event.findPointerIndex(activePointerId)
                            if (idx >= 0) active.addAll(StylusMotionExtractor.extractHistoricalAndCurrent(event, idx, viewport()))
                            if (active.size >= 2) onStrokeFinished(active.toList())
                        }
                        // A lifted pen usually reports HOVER_ENTER next; if it leaves range instead,
                        // nothing else would clear the flag, so finger input must not stay blocked.
                        if (isPen(0)) stylusNear = false
                        activePointerId = -1
                        active.clear()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        stylusNear = false
                        activePointerId = -1
                        active.clear()
                        true
                    }
                    else -> false
                }
            },
    ) {
        val k = size.width / PRACTICE_CANVAS_PX
        val drawing = strokes.isNotEmpty() || active.isNotEmpty()
        withTransform({ if (mirrored) scale(-1f, 1f, pivot = center) }) {
            drawRegionHints(guide.regionHints, k)
            strokes.forEach { drawRawStroke(it.rawPoints, k, it.style.colorArgb, it.style.sizePx) }
            if (active.size >= 2) drawRawStroke(active, k, activeColorArgb, activeSizePx)
            // Outlines and guides stay on top of paint so regions remain readable.
            if (!(guide.hideReferenceWhileDrawing && drawing)) drawReference(guide.reference, k)
            drawGuide(guide, k)
        }
    }
}

private fun DrawScope.drawReference(reference: List<List<com.pashkite.artium.core.model.Vec2>>, k: Float) {
    for (poly in reference) {
        val p = Path().apply {
            moveTo(poly[0].x * k, poly[0].y * k)
            for (i in 1 until poly.size) lineTo(poly[i].x * k, poly[i].y * k)
        }
        drawPath(p, ReferenceColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawGuide(guide: GuideOverlay, k: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
    for (path in guide.paths) {
        if (path.size < 2) continue
        val p = Path().apply {
            moveTo(path[0].x * k, path[0].y * k)
            for (i in 1 until path.size) lineTo(path[i].x * k, path[i].y * k)
        }
        drawPath(p, GuideColor.copy(alpha = 0.55f), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash))
    }
    for (pt in guide.keyPoints) {
        drawCircle(GuideColor, radius = 5.dp.toPx(), center = Offset(pt.x * k, pt.y * k))
    }
}

private fun DrawScope.drawRegionHints(hints: List<RegionHint>, k: Float) {
    for (h in hints) {
        val color = Color(h.argb.toInt())
        if (h.filled) {
            // Even-odd fill leaves the region's holes (e.g. a kite cut out of the sky) unfilled.
            val p = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                for (loop in listOf(h.polygon) + h.holes) {
                    moveTo(loop[0].x * k, loop[0].y * k)
                    for (i in 1 until loop.size) lineTo(loop[i].x * k, loop[i].y * k)
                    close()
                }
            }
            drawPath(p, color.copy(alpha = 0.28f))
        } else {
            val cx = h.polygon.sumOf { it.x.toDouble() }.toFloat() / h.polygon.size
            val cy = h.polygon.sumOf { it.y.toDouble() }.toFloat() / h.polygon.size
            drawCircle(color, radius = 9.dp.toPx(), center = Offset(cx * k, cy * k))
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(cx * k, cy * k), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

private fun DrawScope.drawRawStroke(points: List<RawStylusPoint>, k: Float, argb: Long, sizePx: Float) {
    if (points.size < 2) return
    val color = Color(argb.toInt())
    if (sizePx > PracticeStrokeFactory.PENCIL_PX) {
        // Colour marker: constant width equal to the width the colour evaluator assumes, so what is
        // seen as painted is exactly what is scored as painted.
        val p = Path().apply {
            moveTo(points[0].x * k, points[0].y * k)
            for (i in 1 until points.size) lineTo(points[i].x * k, points[i].y * k)
        }
        drawPath(p, color, style = Stroke(width = sizePx * k, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        return
    }
    val base = 1.2.dp.toPx()
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        // Width follows pressure when the device reports it; otherwise a steady line.
        val pressure = if (b.pressureSupported) b.pressure.coerceIn(0.05f, 1f) else 0.6f
        drawLine(
            color = color,
            start = Offset(a.x * k, a.y * k),
            end = Offset(b.x * k, b.y * k),
            strokeWidth = base + pressure * 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
