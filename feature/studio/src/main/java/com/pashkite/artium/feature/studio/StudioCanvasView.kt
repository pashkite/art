package com.pashkite.artium.feature.studio

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.GridMode
import com.pashkite.artium.core.drawing.assist.ShapeAutoCorrector
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.ColorMixer
import com.pashkite.artium.core.drawing.brush.LiveStrokePreview
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.input.HoverCursorState
import com.pashkite.artium.core.drawing.input.InputFilterPolicy
import com.pashkite.artium.core.drawing.input.StrokeStabilizer
import com.pashkite.artium.core.drawing.input.StylusMotionExtractor
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.EraseMode
import com.pashkite.artium.core.model.FillReferenceMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class StudioTool {
    BRUSH,
    ERASER,
    SMART_FILL,
    EYEDROPPER,
    LIQUIFY,
}

/**
 * How the canvas is shown on screen (zoom, pan, rotation, left-right mirror). Kept outside
 * [com.pashkite.artium.core.drawing.engine.CanvasState] so a pinch gesture redraws only the canvas
 * instead of recomposing the whole studio every frame. Hoisted so toolbar buttons can reset it.
 */
@Stable
class CanvasViewState {
    var viewport by mutableStateOf(ViewportTransform())
    var viewWidth by mutableStateOf(0f)
        internal set
    var viewHeight by mutableStateOf(0f)
        internal set
    internal var fittedKey: Any? = null
    private var docWidth = 0f
    private var docHeight = 0f

    internal fun setDocument(widthPx: Int, heightPx: Int) {
        docWidth = widthPx.toFloat()
        docHeight = heightPx.toFloat()
    }

    /** Whole canvas visible, upright and centred (mirror setting kept). */
    fun fitToScreen() {
        if (viewWidth <= 0f || docWidth <= 0f) return
        viewport = viewport.fitBounds(docWidth, docHeight, viewWidth, viewHeight)
    }

    fun resetRotation() {
        viewport = viewport.withRotation(0f, viewWidth * 0.5f, viewHeight * 0.5f)
    }

    fun rotateBy(degrees: Float) {
        viewport = viewport.withRotation(
            viewport.rotationRadians + Math.toRadians(degrees.toDouble()).toFloat(),
            viewWidth * 0.5f,
            viewHeight * 0.5f,
        )
    }

    fun zoomBy(factor: Float) {
        viewport = viewport.zoomAt(factor, viewWidth * 0.5f, viewHeight * 0.5f)
    }

    /** 100% = one document pixel per screen pixel. */
    fun zoomToActualPixels() {
        zoomBy(1f / viewport.scale)
    }

    fun toggleMirror() {
        viewport = viewport.toggleMirror(viewWidth * 0.5f, viewHeight * 0.5f)
    }
}

@Composable
fun rememberCanvasViewState(): CanvasViewState = remember { CanvasViewState() }

/** Finger travel (px) or twist below which a two/three-finger touch still counts as a tap (undo/redo). */
private const val TAP_SLOP_PX = 24f
private const val TAP_TWIST_RAD = 0.08f

/**
 * Reusable Compose drawing canvas widget (UI06).
 * Captures raw MotionEvent stylus telemetry (pressure/tilt/orientation/hover), enforces palm
 * rejection & S-Pen-only mode, two-finger pinch zoom / pan / rotate, 2/3-finger tap Undo/Redo, and
 * shows the stroke in progress with the real brush. `rawPoints` stay separate from the
 * stabilized/auto-corrected `renderedPoints`.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun StudioCanvasView(
    controller: DrawingEngineController,
    activeTool: StudioTool = StudioTool.BRUSH,
    inputMode: InputMode = InputMode.STYLUS_AND_TOUCH,
    sPenOnly: Boolean = false,
    twoFingerUndoEnabled: Boolean = true,
    threeFingerRedoEnabled: Boolean = true,
    debugTelemetryEnabled: Boolean = false,
    onStylusTelemetry: (com.pashkite.artium.core.drawing.input.StylusDebugTelemetry) -> Unit = {},
    onColorPicked: (Long) -> Unit = {},
    onStrokeCommitted: (StrokeRecord) -> Unit = {},
    onCanvasEdited: () -> Unit = {},
    viewState: CanvasViewState = rememberCanvasViewState(),
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val policy = remember(inputMode, sPenOnly) { InputFilterPolicy(inputMode = inputMode, sPenOnly = sPenOnly) }

    val activeRawPoints = remember { mutableStateListOf<RawStylusPoint>() }
    var activePointerId by remember { mutableStateOf(-1) }
    var maxPointersInGesture by remember { mutableStateOf(0) }
    var gestureStartTimeMs by remember { mutableStateOf(0L) }
    var isStylusActive by remember { mutableStateOf(false) }
    // S Pen hover arrives at display rate. It is kept here and read only while drawing, so a hovering
    // pen redraws the canvas but no longer pushes a new CanvasState that recomposes the whole studio.
    var hoverCursor by remember { mutableStateOf(HoverCursorState()) }

    // Two-finger navigation: last positions of the two tracked pointers and whether the fingers moved
    // enough that the touch is a pinch rather than an undo tap.
    val gestureIds = remember { IntArray(2) { -1 } }
    val gestureLast = remember { FloatArray(4) }
    val gestureStart = remember { FloatArray(4) }
    var gestureMoved by remember { mutableStateOf(false) }

    val preview = remember(state.widthPx, state.heightPx) { LiveStrokePreview(state.widthPx, state.heightPx) }
    var previewVersion by remember { mutableLongStateOf(0L) }

    val compositeBitmap = remember(state.revision) {
        controller.renderComposite(excludePrivateAndRef = false)
    }

    viewState.setDocument(state.widthPx, state.heightPx)
    LaunchedEffect(state.projectId, state.widthPx, state.heightPx, viewState.viewWidth, viewState.viewHeight) {
        val key = listOf(state.projectId, state.widthPx, state.heightPx)
        if (viewState.viewWidth > 0f && viewState.fittedKey != key) {
            viewState.fitToScreen()
            viewState.fittedKey = key
        }
    }

    fun emitTelemetryIfEnabled(event: MotionEvent, lastPt: RawStylusPoint) {
        if (!debugTelemetryEnabled) return
        val baseRadius = (state.brushSizePx * 0.5f).coerceAtLeast(0.5f)
        val fp = com.pashkite.artium.core.drawing.brush.BrushTiltDynamics.computeFootprint(
            baseRadiusPx = baseRadius,
            tiltRad = lastPt.tilt,
            orientationRad = lastPt.orientation,
            tiltAxisSupported = lastPt.tiltSupported,
            preset = state.selectedBrush,
        )
        onStylusTelemetry(
            com.pashkite.artium.core.drawing.input.StylusDebugTelemetry(
                isStylus = lastPt.toolType == StylusToolType.STYLUS || lastPt.toolType == StylusToolType.ERASER,
                toolType = lastPt.toolType,
                pressure = lastPt.pressure,
                tiltRadians = lastPt.tilt,
                tiltDegrees = Math.toDegrees(lastPt.tilt.toDouble()).toFloat(),
                orientationRadians = lastPt.orientation,
                historySize = event.historySize,
                tiltAxisSupported = lastPt.tiltSupported,
                orientationAxisSupported = lastPt.orientationSupported,
                brushTiltEnabled = state.selectedBrush.tiltSupported,
                effectiveMajorPx = fp.majorRadiusPx * 2f,
                effectiveMinorPx = fp.minorRadiusPx * 2f,
            ),
        )
    }

    fun previewStyleOrNull() = if (activeTool == StudioTool.BRUSH) {
        state.selectedBrush.toStrokeStyle(
            colorArgb = state.selectedColorArgb,
            sizePx = state.brushSizePx,
            opacity = state.brushOpacity,
            stabilization = state.stabilization,
        ).takeIf { LiveStrokePreview.supports(it) && !state.shapeAutoCorrectionEnabled }
    } else {
        null
    }

    fun cancelActiveStroke() {
        activePointerId = -1
        activeRawPoints.clear()
        preview.clear()
        previewVersion = preview.version
    }

    fun startNavigation(event: MotionEvent) {
        cancelActiveStroke()
        for (k in 0..1) {
            gestureIds[k] = event.getPointerId(k)
            gestureLast[k * 2] = event.getX(k)
            gestureLast[k * 2 + 1] = event.getY(k)
        }
        gestureLast.copyInto(gestureStart)
    }

    fun continueNavigation(event: MotionEvent) {
        val ia = event.findPointerIndex(gestureIds[0])
        val ib = event.findPointerIndex(gestureIds[1])
        if (ia < 0 || ib < 0) return
        val ax = event.getX(ia); val ay = event.getY(ia)
        val bx = event.getX(ib); val by = event.getY(ib)
        viewState.viewport = viewState.viewport.applyTwoFingerGesture(
            prevA = Vec2(gestureLast[0], gestureLast[1]),
            prevB = Vec2(gestureLast[2], gestureLast[3]),
            curA = Vec2(ax, ay),
            curB = Vec2(bx, by),
        )
        gestureLast[0] = ax; gestureLast[1] = ay; gestureLast[2] = bx; gestureLast[3] = by
        if (!gestureMoved) {
            val travel = maxOf(
                hypot(ax - gestureStart[0], ay - gestureStart[1]),
                hypot(bx - gestureStart[2], by - gestureStart[3]),
            )
            val startAngle = kotlin.math.atan2(gestureStart[3] - gestureStart[1], gestureStart[2] - gestureStart[0])
            val angle = kotlin.math.atan2(by - ay, bx - ax)
            val twist = abs(ViewportTransform.normalizeAngle(angle - startAngle))
            if (travel > TAP_SLOP_PX || twist > TAP_TWIST_RAD) gestureMoved = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFEAECEF))
            .onSizeChanged { size ->
                viewState.viewWidth = size.width.toFloat()
                viewState.viewHeight = size.height.toFloat()
            }
            .pointerInteropFilter { event ->
                val viewport = viewState.viewport
                when (event.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                        val tool = InputFilterPolicy.fromMotionToolType(event.getToolType(0))
                        val doc = viewport.screenToDocument(event.x, event.y)
                        isStylusActive = tool == StylusToolType.STYLUS || tool == StylusToolType.ERASER
                        hoverCursor = HoverCursorState(
                            visible = true,
                            documentPosition = doc,
                            toolType = tool,
                            distancePx = event.getAxisValue(MotionEvent.AXIS_DISTANCE),
                        )
                        true
                    }
                    MotionEvent.ACTION_HOVER_EXIT -> {
                        isStylusActive = false
                        hoverCursor = hoverCursor.copy(visible = false)
                        true
                    }
                    MotionEvent.ACTION_DOWN -> {
                        maxPointersInGesture = 1
                        gestureMoved = false
                        gestureStartTimeMs = event.eventTime
                        val tool = InputFilterPolicy.fromMotionToolType(event.getToolType(0))
                        if (tool == StylusToolType.STYLUS || tool == StylusToolType.ERASER) {
                            isStylusActive = true
                        }
                        if (!policy.shouldAcceptPointer(tool, event.getTouchMajor(0), isStylusActive && tool == StylusToolType.FINGER)) {
                            return@pointerInteropFilter true
                        }
                        activePointerId = event.getPointerId(0)
                        activeRawPoints.clear()
                        val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, 0, viewport)
                        activeRawPoints.addAll(pts)
                        pts.lastOrNull()?.let { emitTelemetryIfEnabled(event, it) }

                        val docPt = Vec2(pts.last().x, pts.last().y)
                        when (activeTool) {
                            StudioTool.EYEDROPPER -> {
                                ColorMixer.sampleEyedropper(compositeBitmap, docPt.x, docPt.y)?.let { picked ->
                                    controller.setBrushColor(picked)
                                    onColorPicked(picked)
                                }
                                activePointerId = -1
                                activeRawPoints.clear()
                            }
                            StudioTool.SMART_FILL -> {
                                controller.execute(
                                    DocumentCommand.FloodFill(
                                        sequenceId = controller.nextSeq(),
                                        timestampMs = System.currentTimeMillis(),
                                        layerId = state.activeLayerId,
                                        seedPoint = docPt,
                                        colorArgb = state.selectedColorArgb,
                                        tolerance = 28,
                                        gapClosePx = 2,
                                        expandPx = 1,
                                        referenceMode = FillReferenceMode.VISIBLE_LAYERS,
                                    ),
                                )
                                onCanvasEdited()
                                activePointerId = -1
                                activeRawPoints.clear()
                            }
                            else -> {
                                val style = previewStyleOrNull()
                                if (style != null) {
                                    preview.begin(style, state.stabilization)
                                    preview.add(pts)
                                    previewVersion = preview.version
                                }
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        val activeIdx = if (activePointerId != -1) event.findPointerIndex(activePointerId) else -1
                        val activeToolType = if (activeIdx >= 0) InputFilterPolicy.fromMotionToolType(event.getToolType(activeIdx)) else null
                        if (activeToolType == StylusToolType.STYLUS || activeToolType == StylusToolType.ERASER) {
                            // A hand resting on the screen while the S Pen draws must not stop the stroke.
                            return@pointerInteropFilter true
                        }
                        maxPointersInGesture = maxOf(maxPointersInGesture, event.pointerCount)
                        // A second finger turns the touch into navigation (or an undo/redo tap): the
                        // finger stroke that had just started is discarded, as before.
                        if (event.pointerCount == 2) startNavigation(event) else if (event.pointerCount > 2) cancelActiveStroke()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.pointerCount >= 2 && gestureIds[0] != -1) {
                            continueNavigation(event)
                        } else if (activePointerId != -1) {
                            val idx = event.findPointerIndex(activePointerId)
                            if (idx >= 0) {
                                val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, idx, viewport)
                                activeRawPoints.addAll(pts)
                                pts.lastOrNull()?.let { emitTelemetryIfEnabled(event, it) }
                                if (preview.isActive) {
                                    preview.add(pts)
                                    previewVersion = preview.version
                                }
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_UP -> {
                        val liftedId = event.getPointerId(event.actionIndex)
                        if (liftedId == activePointerId && activeRawPoints.isNotEmpty()) {
                            // The pen left the screen before the resting hand did: finish the stroke now.
                            commitActiveStroke(controller, activeTool, activeRawPoints.toList(), onStrokeCommitted)
                            onCanvasEdited()
                            cancelActiveStroke()
                        }
                        // Lifting one of the navigation fingers ends navigation; the rest of the touch is ignored.
                        if (liftedId == gestureIds[0] || liftedId == gestureIds[1]) {
                            gestureIds[0] = -1
                            gestureIds[1] = -1
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val tapDuration = event.eventTime - gestureStartTimeMs
                        val wasTap = !gestureMoved
                        var edited = false
                        if (maxPointersInGesture == 2 && wasTap && tapDuration < 280L && twoFingerUndoEnabled) {
                            edited = controller.undo()
                        } else if (maxPointersInGesture >= 3 && wasTap && tapDuration < 320L && threeFingerRedoEnabled) {
                            edited = controller.redo()
                        } else if (activePointerId != -1 && activeRawPoints.isNotEmpty()) {
                            commitActiveStroke(
                                controller = controller,
                                activeTool = activeTool,
                                rawPoints = activeRawPoints.toList(),
                                onStrokeCommitted = onStrokeCommitted,
                            )
                            edited = true
                        }
                        if (maxPointersInGesture >= 2 && gestureMoved) {
                            viewState.viewport = viewState.viewport.snapRotation(viewState.viewWidth * 0.5f, viewState.viewHeight * 0.5f)
                        }
                        if (edited) onCanvasEdited()
                        cancelActiveStroke()
                        gestureIds[0] = -1
                        gestureIds[1] = -1
                        maxPointersInGesture = 0
                        isStylusActive = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        // Cleanly discard cancelled strokes (e.g., palm rejection / OS interrupt)
                        cancelActiveStroke()
                        gestureIds[0] = -1
                        gestureIds[1] = -1
                        maxPointersInGesture = 0
                        isStylusActive = false
                        true
                    }
                    else -> false
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val vp = viewState.viewport
            val docW = state.widthPx
            val docH = state.heightPx
            // Pixel-exact when zoomed in far enough to see individual pixels.
            val quality = if (vp.scale >= 2f) FilterQuality.None else FilterQuality.Low
            withTransform({
                translate(vp.offsetX, vp.offsetY)
                rotate(vp.rotationDegrees, pivot = Offset.Zero)
                scale(if (vp.mirrored) -vp.scale else vp.scale, vp.scale, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = compositeBitmap.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(compositeBitmap.width, compositeBitmap.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(docW, docH),
                    filterQuality = quality,
                )
                // Stroke in progress, drawn with the real brush (read version so the frame refreshes).
                if (previewVersion >= 0L && preview.isActive) {
                    drawImage(
                        image = preview.bitmap.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(preview.widthPx, preview.heightPx),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(docW, docH),
                        filterQuality = quality,
                    )
                }
            }

            // Draw grid / symmetry / perspective guide overlays (never persisted to canvas)
            val guides = state.guides
            if (guides.gridMode == GridMode.SQUARE) {
                val step = guides.gridSpacingPx.coerceAtLeast(16f)
                var gx = step
                while (gx < docW) {
                    val p0 = vp.documentToScreen(gx, 0f)
                    val p1 = vp.documentToScreen(gx, docH.toFloat())
                    drawLine(Color(0x334F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 1f)
                    gx += step
                }
                var gy = step
                while (gy < docH) {
                    val p0 = vp.documentToScreen(0f, gy)
                    val p1 = vp.documentToScreen(docW.toFloat(), gy)
                    drawLine(Color(0x334F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 1f)
                    gy += step
                }
            }
            if (guides.symmetryMode == SymmetryMode.VERTICAL || guides.symmetryMode == SymmetryMode.QUADRANT) {
                val p0 = vp.documentToScreen(guides.symmetryCenter.x, 0f)
                val p1 = vp.documentToScreen(guides.symmetryCenter.x, docH.toFloat())
                drawLine(Color(0x994F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 2f)
            }
            if (guides.symmetryMode == SymmetryMode.HORIZONTAL || guides.symmetryMode == SymmetryMode.QUADRANT) {
                val p0 = vp.documentToScreen(0f, guides.symmetryCenter.y)
                val p1 = vp.documentToScreen(docW.toFloat(), guides.symmetryCenter.y)
                drawLine(Color(0x994F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 2f)
            }

            // Tools without a brush preview (eraser, liquify, smudge-type brushes) show the path.
            if (activeRawPoints.size >= 2 && !preview.isActive) {
                val path = Path()
                val first = vp.documentToScreen(activeRawPoints[0].x, activeRawPoints[0].y)
                path.moveTo(first.x, first.y)
                for (i in 1 until activeRawPoints.size) {
                    val p = vp.documentToScreen(activeRawPoints[i].x, activeRawPoints[i].y)
                    path.lineTo(p.x, p.y)
                }
                val latest = activeRawPoints.last()
                val fp = com.pashkite.artium.core.drawing.brush.BrushTiltDynamics.computeFootprint(
                    baseRadiusPx = state.brushSizePx * 0.5f,
                    tiltRad = latest.tilt,
                    orientationRad = latest.orientation,
                    tiltAxisSupported = latest.tiltSupported,
                    preset = state.selectedBrush,
                )
                val previewWidth = (fp.majorRadiusPx * 2f * vp.scale).coerceAtLeast(2f)
                drawPath(
                    path = path,
                    color = if (activeTool == StudioTool.ERASER) {
                        Color(0x88EF4444)
                    } else {
                        Color(state.selectedColorArgb).copy(alpha = (state.brushOpacity * fp.opacityMultiplier).coerceIn(0.2f, 1f))
                    },
                    style = Stroke(width = previewWidth),
                )
            }

            // S-Pen hover cursor ring
            val hover = hoverCursor
            if (hover.visible) {
                val hp = vp.documentToScreen(hover.documentPosition.x, hover.documentPosition.y)
                drawCircle(
                    color = Color(0xAA4F46E5),
                    radius = (state.brushSizePx * 0.5f * vp.scale).coerceIn(4f, 80f),
                    center = Offset(hp.x, hp.y),
                    style = Stroke(width = 1.5f),
                )
            }
        }
    }
}

private fun commitActiveStroke(
    controller: DrawingEngineController,
    activeTool: StudioTool,
    rawPoints: List<RawStylusPoint>,
    onStrokeCommitted: (StrokeRecord) -> Unit,
) {
    val state = controller.state.value
    val activeLayer = state.layers.firstOrNull { it.id == state.activeLayerId } ?: return
    val nowMs = System.currentTimeMillis()

    if (activeTool == StudioTool.LIQUIFY) {
        controller.execute(
            DocumentCommand.LiquifyPush(
                sequenceId = controller.nextSeq(),
                timestampMs = nowMs,
                layerId = state.activeLayerId,
                points = rawPoints.map { Vec2(it.x, it.y) },
                radiusPx = (state.brushSizePx * 2f).coerceIn(16f, 160f),
                strength = 0.45f,
            ),
        )
        return
    }

    if (activeTool == StudioTool.ERASER && activeLayer.type == LayerType.VECTOR) {
        val eraseMode = when (state.selectedBrush.brushType) {
            BrushType.ERASER_INTERSECTION -> EraseMode.INTERSECTION
            BrushType.ERASER_STROKE -> EraseMode.WHOLE
            else -> EraseMode.PARTIAL
        }
        controller.execute(
            DocumentCommand.EraseStroke(
                sequenceId = controller.nextSeq(),
                timestampMs = nowMs,
                layerId = state.activeLayerId,
                eraseMode = eraseMode,
                eraserPath = rawPoints.map { Vec2(it.x, it.y) },
                eraserRadiusPx = state.brushSizePx,
            ),
        )
        return
    }

    var rendered = StrokeStabilizer.stabilize(rawPoints, state.stabilization)
    var autoCorrected = false
    if (state.shapeAutoCorrectionEnabled && activeTool == StudioTool.BRUSH) {
        val correction = ShapeAutoCorrector.detectAndCorrect(rawPoints)
        if (correction.detected != com.pashkite.artium.core.drawing.assist.DetectedShapeKind.NONE) {
            rendered = correction.correctedPoints
            autoCorrected = true
        }
    }
    if (state.guides.perspective.enabled) {
        rendered = DrawingGuides.snapToPerspective(rendered, state.guides.perspective)
    }

    val style = state.selectedBrush.toStrokeStyle(
        colorArgb = state.selectedColorArgb,
        sizePx = state.brushSizePx,
        opacity = state.brushOpacity,
        stabilization = state.stabilization,
    ).copy(isEraser = activeTool == StudioTool.ERASER || state.selectedBrush.brushType.name.startsWith("ERASER"))

    val baseStroke = StrokeRecord(
        strokeId = ArtiumId.newUuid(),
        layerId = state.activeLayerId,
        rawPoints = rawPoints, // raw stylus telemetry preserved untouched
        renderedPoints = rendered,
        style = style,
        isAutoCorrected = autoCorrected,
        isVector = activeLayer.type == LayerType.VECTOR,
        createdAtMs = nowMs,
    )

    val allStrokes = DrawingGuides.generateSymmetryStrokes(baseStroke, state.guides)
    for (s in allStrokes) {
        controller.execute(
            DocumentCommand.AddStroke(
                sequenceId = controller.nextSeq(),
                timestampMs = nowMs,
                layerId = state.activeLayerId,
                isPrivateOrReference = activeLayer.isExcludedFromTimelapse(),
                stroke = s,
            ),
        )
    }
    onStrokeCommitted(baseStroke)
}
