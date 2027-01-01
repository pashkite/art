package com.pashkite.artium.feature.studio

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.pashkite.artium.core.drawing.layer.LiveStrokeComposite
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
import com.pashkite.artium.core.drawing.tools.SelectionShapes
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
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

    /** Freehand lasso selection. */
    LASSO,

    SELECT_RECT,
    SELECT_ELLIPSE,

    /** Tap: the connected area of similar colour. */
    SELECT_SIMILAR,

    /** Move / scale / rotate the active layer or its selection. */
    MOVE,
    GRADIENT,
    SHAPE,
    TEXT,

    /** Bend, thicken, cut and join finished vector lines. */
    LINE_EDIT,

    /** Comic panels. */
    PANELS,

    /** Drag to place a ruler (straight, parallel or ellipse; kind chosen in the options bar). */
    RULER,
}

/** The predicted end of the line, for plain brushes only: a grainy or scattered mark cannot be guessed. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAhead(
    to: Offset,
    preview: LiveStrokePreview,
    state: com.pashkite.artium.core.drawing.engine.CanvasState,
    tool: StudioTool,
    vp: ViewportTransform,
) {
    val brush = state.selectedBrush
    val tip = brush.tip
    val plain = tip == null || (tip.shape == com.pashkite.artium.core.model.TipShape.ROUND && tip.hardness > 0.8f && !tip.mixes &&
        tip.grain == com.pashkite.artium.core.model.GrainTexture.NONE && tip.scatter == 0f)
    if (tool != StudioTool.BRUSH || !plain || state.stabilization > 40 || state.brushOpacity < 0.98f) return
    val from = preview.committedRenderedPoints.lastOrNull() ?: return
    val pressure = preview.committedRawPoints.lastOrNull()?.pressure ?: return
    val p = vp.documentToScreen(from.x, from.y)
    // A wild guess is worse than a late line.
    if (hypot(to.x - p.x, to.y - p.y) > 90f) return
    val width = com.pashkite.artium.core.drawing.brush.StrokeRasterizer.pressureWidth(brush, state.brushSizePx, pressure) * vp.scale
    drawLine(Color(state.selectedColorArgb), Offset(p.x, p.y), to, strokeWidth = width.coerceAtLeast(1f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
}

/** Tools whose one-finger drag defines geometry instead of painting a stroke. */
/** Tools that take hold of things on the canvas ([CanvasObjects]). */
internal val OBJECT_TOOLS = setOf(StudioTool.TEXT, StudioTool.LINE_EDIT, StudioTool.PANELS)
internal val SELECTION_TOOLS = setOf(StudioTool.LASSO, StudioTool.SELECT_RECT, StudioTool.SELECT_ELLIPSE, StudioTool.SELECT_SIMILAR)
private val GEOMETRY_TOOLS = SELECTION_TOOLS + OBJECT_TOOLS + setOf(StudioTool.MOVE, StudioTool.GRADIENT, StudioTool.SHAPE, StudioTool.RULER)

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

/** Selection / transform state shown on the canvas and the callbacks of the geometry tools. */
class CanvasEditing(
    val selection: List<Vec2> = emptyList(),
    val transform: TransformSession? = null,
    val shapeKind: ShapeKind = ShapeKind.LINE,
    val onSelection: (List<Vec2>) -> Unit = {},
    val onSelectSimilar: (Vec2) -> Unit = {},
    /** A stroke was made on a layer that has no picture to draw on. */
    val onCannotPaint: () -> Unit = {},
    val onGradient: (Vec2, Vec2) -> Unit = { _, _ -> },
    val onShape: (Vec2, Vec2) -> Unit = { _, _ -> },
    /** What the tools in [OBJECT_TOOLS] work on. */
    val objects: CanvasObjects? = null,
    val onTransformDrag: (Float, Float) -> Unit = { _, _ -> },
    /** The pen came down here; points of the net within the second value can be held. */
    val onTransformHold: (Vec2, Float) -> Unit = { _, _ -> },
    val onRuler: (Vec2, Vec2) -> Unit = { _, _ -> },
)

/** Hold time and travel (px) for a finger long press to open the quick menu. */
internal const val QUICK_MENU_HOLD_MS = 500L
private const val QUICK_MENU_SLOP_PX = 24f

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
    /**
     * "나중에 보정" (ibisPaint's "After" correction): the line is shown as drawn and stabilized only when
     * the pen is lifted. Off (default): stabilized while drawing, and what is shown is what is kept.
     */
    postCorrection: Boolean = false,
    /** Shows the end of the line a frame ahead of the pen. The kept line never contains the guess. */
    penPrediction: Boolean = false,
    onStylusTelemetry: (com.pashkite.artium.core.drawing.input.StylusDebugTelemetry) -> Unit = {},
    onColorPicked: (Long) -> Unit = {},
    onStrokeCommitted: (StrokeRecord) -> Unit = {},
    onCanvasEdited: () -> Unit = {},
    /** True while a stroke (or other drag) is being drawn; the studio dims its floating pills meanwhile. */
    onDrawingActiveChanged: (Boolean) -> Unit = {},
    /**
     * Opens the radial quick menu at a screen point: a finger held still for [QUICK_MENU_HOLD_MS], or a
     * pen touch with the side button held.
     */
    onQuickMenu: (Offset) -> Unit = {},
    viewState: CanvasViewState = rememberCanvasViewState(),
    editing: CanvasEditing = CanvasEditing(),
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsStateWithLifecycle()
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
    // The canvas with the stroke in progress inside its layer (under the layers above it, through its
    // opacity, blend mode, alpha lock, mask and clipping), as it will be once committed.
    val live = remember(state.widthPx, state.heightPx) { LiveStrokeComposite(state.widthPx, state.heightPx) }
    var previewVersion by remember { mutableLongStateOf(0L) }
    val view = androidx.compose.ui.platform.LocalView.current
    val predictor = remember(view, penPrediction) { if (penPrediction) com.pashkite.artium.core.drawing.input.PenPredictor(view) else null }
    var ahead by remember { mutableStateOf<Offset?>(null) }
    // Reused every frame: the guide-snapped line of a tool without a brush preview, and what the
    // transform preview draws with.
    val guidedPath = remember { Path() }
    val guidedLine = remember(guidedPath) {
        GuidedStrokeLine(object : GuidedStrokeLine.Sink {
            override fun reset() = guidedPath.reset()
            override fun moveTo(x: Float, y: Float) = guidedPath.moveTo(x, y)
            override fun lineTo(x: Float, y: Float) = guidedPath.lineTo(x, y)
        })
    }
    val transformPaint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val transformMatrix = remember { android.graphics.Matrix() }
    val transformComposeMatrix = remember { androidx.compose.ui.graphics.Matrix() }

    // Between strokes [live] holds the picture on screen; only the tiles an edit changed are redrawn.
    remember(state.revision, live) { controller.renderScreen(live) }

    viewState.setDocument(state.widthPx, state.heightPx)
    LaunchedEffect(state.projectId, state.widthPx, state.heightPx, viewState.viewWidth, viewState.viewHeight) {
        val key = listOf(state.projectId, state.widthPx, state.heightPx)
        if (viewState.viewWidth > 0f && viewState.fittedKey != key) {
            viewState.fitToScreen()
            viewState.fittedKey = key
        }
    }

    fun emitTelemetryIfEnabled(event: MotionEvent, lastPt: RawStylusPoint, batch: List<RawStylusPoint>) {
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
                batchMaxPressure = batch.maxOfOrNull { it.pressure } ?: lastPt.pressure,
                batchMaxTiltDegrees = Math.toDegrees((batch.maxOfOrNull { it.tilt } ?: lastPt.tilt).toDouble()).toFloat(),
            ),
        )
    }

    /**
     * The style the stroke will be committed with, if it can be shown while drawing. [inLayer]: stamped
     * onto the active layer's working copy (erasers can then be shown too, on raster layers).
     */
    fun previewStyleOrNull(inLayer: Boolean): StrokeStyle? {
        val erasing = activeTool == StudioTool.ERASER
        if (activeTool != StudioTool.BRUSH && !erasing) return null
        // A vector eraser removes whole or partial vector strokes (EraseStroke), not pixels.
        if (erasing && !state.editingMask && state.layers.firstOrNull { it.id == state.activeLayerId }?.type == LayerType.VECTOR) return null
        return state.selectedBrush.toStrokeStyle(
            colorArgb = if (state.editingMask) MASK_INK else state.selectedColorArgb,
            sizePx = state.brushSizePx,
            opacity = state.brushOpacity,
            stabilization = state.stabilization,
        ).let { it.copy(isEraser = erasing || it.brushType.name.startsWith("ERASER")) }.takeIf {
            // Strokes that will be re-shaped on commit (auto shapes, rulers, perspective) show their
            // snapped path instead of the raw brush preview.
            LiveStrokePreview.supports(it, inLayer, copies = state.guides.symmetryMode != SymmetryMode.NONE) && !state.shapeAutoCorrectionEnabled &&
                state.guides.ruler == null && !state.guides.perspective.enabled
        }
    }

    var drawingActive by remember { mutableStateOf(false) }
    fun setDrawingActive(active: Boolean) {
        if (drawingActive != active) {
            drawingActive = active
            onDrawingActiveChanged(active)
        }
    }

    // Long press → quick menu: a finger that stays within the slop for the hold time.
    val scope = rememberCoroutineScope()
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    val longPressStart = remember { FloatArray(2) }
    fun cancelLongPress() {
        longPressJob?.cancel()
        longPressJob = null
    }

    fun cancelActiveStroke() {
        setDrawingActive(false)
        activePointerId = -1
        ahead = null
        activeRawPoints.clear()
        preview.clear()
        live.end()
        if (activeTool in OBJECT_TOOLS) editing.objects?.cancel()
        // Committed: usually nothing is left to change. Cancelled: takes the stroke off the picture.
        controller.renderScreen(live)
        previewVersion = preview.version
    }

    /** Puts the stamps the preview just drew into the live canvas and asks for a redraw. */
    fun showPreviewChanges() {
        if (live.isActive) live.update(preview.dirtyRects)
        previewVersion = preview.version
    }

    /** The points to commit: those already drawn, ended at the pen (null when nothing was previewed). */
    fun finishPreview(): LiveStrokePoints? {
        if (!preview.isActive) return null
        preview.finish(finishLine = true)
        showPreviewChanges()
        return LiveStrokePoints(preview.strokeId, preview.committedRawPoints, preview.committedRenderedPoints)
    }

    /** Extends the drag in progress (stroke, selection, shape, transform) by [pts]. */
    fun followPointer(event: MotionEvent, pts: List<RawStylusPoint>) {
        if (pts.isEmpty()) return
        if (activeTool == StudioTool.MOVE && editing.transform != null && activeRawPoints.isNotEmpty()) {
            val prev = activeRawPoints.last()
            editing.onTransformDrag(pts.last().x - prev.x, pts.last().y - prev.y)
        }
        activeRawPoints.addAll(pts)
        // Not before it is clearly a drag: a tap means something else.
        if (activeTool in OBJECT_TOOLS) editing.objects?.let { o ->
            val a = activeRawPoints.first()
            if (hypot(pts.last().x - a.x, pts.last().y - a.y) * viewState.viewport.scale > 6f) o.drag(Vec2(pts.last().x, pts.last().y))
        }
        emitTelemetryIfEnabled(event, pts.last(), pts)
        if (preview.isActive) {
            preview.add(pts)
            showPreviewChanges()
        }
    }

    /**
     * Follows the pointer to where it was lifted. When the app falls behind, the moves just before the
     * lift may never arrive, and only the lift itself says where the line ends.
     */
    fun followToLift(event: MotionEvent, pointerIndex: Int) {
        val last = activeRawPoints.lastOrNull() ?: return
        if (pointerIndex < 0) return
        val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, pointerIndex, viewState.viewport)
        val lift = pts.last()
        if (hypot(lift.x - last.x, lift.y - last.y) < 0.01f) return
        // A lifted pen usually reports no pressure: that is not a light touch, so keep the last one.
        followPointer(
            event,
            if (lift.pressure > 0f) pts else List(pts.size) { i -> if (i == pts.lastIndex) lift.copy(pressure = last.pressure) else pts[i] },
        )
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
            .background(StudioBlack) // OLED surround: the paper is the only lit area
            .onSizeChanged { size ->
                viewState.viewWidth = size.width.toFloat()
                viewState.viewHeight = size.height.toFloat()
            }
            .pointerInteropFilter { event ->
                val viewport = viewState.viewport
                predictor?.record(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                        val cursor = StylusMotionExtractor.hoverCursor(event, viewport)
                        isStylusActive = cursor.toolType == StylusToolType.STYLUS || cursor.toolType == StylusToolType.ERASER
                        hoverCursor = cursor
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
                        // Pen side button held while touching: open the quick menu instead of drawing.
                        if (tool == StylusToolType.STYLUS && event.isButtonPressed(MotionEvent.BUTTON_STYLUS_PRIMARY)) {
                            activePointerId = -1
                            onQuickMenu(Offset(event.x, event.y))
                            return@pointerInteropFilter true
                        }
                        // A finger held still opens the quick menu (also in S Pen-only mode, where fingers
                        // do not draw); any stroke the finger had started is discarded then.
                        cancelLongPress()
                        if (tool == StylusToolType.FINGER) {
                            longPressStart[0] = event.x
                            longPressStart[1] = event.y
                            longPressJob = scope.launch {
                                delay(QUICK_MENU_HOLD_MS)
                                cancelActiveStroke()
                                longPressJob = null
                                onQuickMenu(Offset(longPressStart[0], longPressStart[1]))
                            }
                        }
                        if (!policy.shouldAcceptPointer(tool, event.getTouchMajor(0), isStylusActive && tool == StylusToolType.FINGER)) {
                            return@pointerInteropFilter true
                        }
                        // Pen samples come as they are made instead of being held back until the next frame.
                        view.requestUnbufferedDispatch(event)
                        activePointerId = event.getPointerId(0)
                        activeRawPoints.clear()
                        setDrawingActive(true)
                        val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, 0, viewport)
                        activeRawPoints.addAll(pts)
                        pts.lastOrNull()?.let { emitTelemetryIfEnabled(event, it, pts) }

                        val docPt = Vec2(pts.last().x, pts.last().y)
                        when (activeTool) {
                            StudioTool.EYEDROPPER -> {
                                ColorMixer.sampleEyedropper(controller.renderScreen(live), docPt.x, docPt.y)?.let { picked ->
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
                            in OBJECT_TOOLS -> editing.objects?.down(docPt, 24f * android.content.res.Resources.getSystem().displayMetrics.density / viewport.scale)
                            StudioTool.SELECT_SIMILAR -> {
                                editing.onSelectSimilar(docPt)
                                activePointerId = -1
                                activeRawPoints.clear()
                            }
                            StudioTool.MOVE -> editing.onTransformHold(docPt, 28f * android.content.res.Resources.getSystem().displayMetrics.density / viewport.scale)
                            StudioTool.LASSO, StudioTool.SELECT_RECT, StudioTool.SELECT_ELLIPSE,
                            StudioTool.GRADIENT, StudioTool.SHAPE, StudioTool.RULER -> Unit
                            else -> {
                                // Prefer drawing the stroke inside its layer; fall back to an overlay.
                                val inLayer = previewStyleOrNull(inLayer = true) != null && editing.transform == null &&
                                    controller.beginLiveStroke(live, controller.renderScreen(live))
                                val style = previewStyleOrNull(inLayer)
                                if (style == null) live.end()
                                if (style != null) {
                                    val guides = state.guides
                                    preview.begin(
                                        style = style,
                                        // With "나중에 보정" the line is shown as drawn and corrected on pen-up.
                                        stabilization = if (postCorrection) 0 else state.stabilization,
                                        clipPolygon = editing.selection,
                                        copies = if (guides.symmetryMode != SymmetryMode.NONE) {
                                            { s: StrokeRecord -> DrawingGuides.generateSymmetryStrokes(s, guides) }
                                        } else {
                                            null
                                        },
                                        // Stamped onto the active layer's working copy, as the commit will.
                                        target = live.strokeTarget,
                                        alphaLock = live.strokeAlphaLock,
                                    )
                                    preview.add(pts)
                                    showPreviewChanges()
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
                        cancelLongPress()
                        maxPointersInGesture = maxOf(maxPointersInGesture, event.pointerCount)
                        // A second finger turns the touch into navigation (or an undo/redo tap): the
                        // finger stroke that had just started is discarded, as before.
                        if (event.pointerCount == 2) startNavigation(event) else if (event.pointerCount > 2) cancelActiveStroke()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (longPressJob != null &&
                            hypot(event.x - longPressStart[0], event.y - longPressStart[1]) > QUICK_MENU_SLOP_PX
                        ) {
                            cancelLongPress()
                        }
                        if (event.pointerCount >= 2 && gestureIds[0] != -1) {
                            continueNavigation(event)
                        } else if (activePointerId != -1) {
                            val idx = event.findPointerIndex(activePointerId)
                            if (idx >= 0) {
                                followPointer(event, StylusMotionExtractor.extractHistoricalAndCurrent(event, idx, viewport))
                                ahead = if (preview.isActive) predictor?.ahead()?.let { Offset(it.first, it.second) } else null
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_UP -> {
                        val liftedId = event.getPointerId(event.actionIndex)
                        if (liftedId == activePointerId) followToLift(event, event.actionIndex)
                        if (liftedId == activePointerId && activeRawPoints.isNotEmpty() && activeTool !in GEOMETRY_TOOLS) {
                            // The pen left the screen before the resting hand did: finish the stroke now.
                            commitActiveStroke(controller, activeTool, activeRawPoints.toList(), onStrokeCommitted, editing.selection, finishPreview(), postCorrection, editing.onCannotPaint)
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
                        cancelLongPress()
                        val tapDuration = event.eventTime - gestureStartTimeMs
                        val wasTap = !gestureMoved
                        var edited = false
                        if (activePointerId != -1) followToLift(event, event.findPointerIndex(activePointerId))
                        if (maxPointersInGesture == 2 && wasTap && tapDuration < 280L && twoFingerUndoEnabled) {
                            edited = controller.undo()
                        } else if (maxPointersInGesture >= 3 && wasTap && tapDuration < 320L && threeFingerRedoEnabled) {
                            edited = controller.redo()
                        } else if (activePointerId != -1 && activeRawPoints.isNotEmpty() && activeTool in GEOMETRY_TOOLS) {
                            val first = Vec2(activeRawPoints.first().x, activeRawPoints.first().y)
                            val last = Vec2(activeRawPoints.last().x, activeRawPoints.last().y)
                            val dragged = hypot(last.x - first.x, last.y - first.y) * viewport.scale > 6f
                            when (activeTool) {
                                StudioTool.LASSO -> editing.onSelection(
                                    if (dragged && activeRawPoints.size >= 3) activeRawPoints.map { Vec2(it.x, it.y) } else emptyList(),
                                )
                                StudioTool.SELECT_RECT -> editing.onSelection(if (dragged) SelectionShapes.rectangle(first, last) else emptyList())
                                StudioTool.SELECT_ELLIPSE -> editing.onSelection(if (dragged) SelectionShapes.ellipse(first, last) else emptyList())
                                StudioTool.GRADIENT -> if (dragged) editing.onGradient(first, last)
                                StudioTool.SHAPE -> if (dragged) editing.onShape(first, last)
                                StudioTool.RULER -> if (dragged) editing.onRuler(first, last)
                                in OBJECT_TOOLS -> editing.objects?.up(dragged)
                                else -> Unit
                            }
                        } else if (activePointerId != -1 && activeRawPoints.isNotEmpty()) {
                            commitActiveStroke(
                                controller = controller,
                                activeTool = activeTool,
                                rawPoints = activeRawPoints.toList(),
                                onStrokeCommitted = onStrokeCommitted,
                                selection = editing.selection,
                                livePoints = finishPreview(),
                                postCorrection = postCorrection,
                                onCannotPaint = editing.onCannotPaint,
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
                        cancelLongPress()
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
                val session = editing.transform
                // While a stroke is drawn, the canvas with that stroke inside its layer (read the version
                // so each new stamp redraws the frame).
                val liveOn = previewVersion >= 0L && live.isActive
                val base = session?.baseComposite ?: live.bitmap
                drawImage(
                    image = base.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(base.width, base.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(docW, docH),
                    filterQuality = quality,
                )
                val surface = session?.surface
                if (session != null && surface != null) {
                    drawIntoCanvas { c ->
                        transformPaint.alpha = (session.floatingAlpha.coerceIn(0f, 1f) * 255).roundToInt()
                        surface.draw(c.nativeCanvas, session.piece!!, transformPaint)
                    }
                } else if (session != null) {
                    // The pixels being moved, drawn through the transform exactly as it will be applied.
                    transformMatrix.setValues(session.matrixValues())
                    val m = transformComposeMatrix
                    m.setFrom(transformMatrix)
                    withTransform({ transform(m) }) {
                        drawImage(
                            image = session.floating.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(session.floating.width, session.floating.height),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(docW, docH),
                            alpha = session.floatingAlpha.coerceIn(0f, 1f),
                            filterQuality = FilterQuality.Low,
                        )
                    }
                }
                // Stroke in progress, drawn with the real brush (read version so the frame refreshes).
                if (!liveOn && previewVersion >= 0L && preview.isActive) {
                    // Fallback when the stroke cannot be shown inside its layer: over the canvas, through the
                    // active layer's opacity and blend mode.
                    val layerProps = state.layers.firstOrNull { it.id == state.activeLayerId }?.props
                    drawImage(
                        image = preview.bitmap.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(preview.widthPx, preview.heightPx),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(docW, docH),
                        alpha = (layerProps?.opacity ?: 1f).coerceIn(0f, 1f),
                        blendMode = previewBlendMode(layerProps?.blendMode),
                        filterQuality = quality,
                    )
                }
            }

            // A guess at the piece of line the pen is drawing right now; gone as soon as the real one is there.
            ahead?.let { to -> if (previewVersion >= 0L) drawAhead(to, preview, state, activeTool, vp) }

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
            fun docLine(x0: Float, y0: Float, x1: Float, y1: Float, color: Color, width: Float = 1f) {
                val p0 = vp.documentToScreen(x0, y0)
                val p1 = vp.documentToScreen(x1, y1)
                drawLine(color, Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = width)
            }
            val guideColor = Color(0x554F46E5)
            if (guides.gridMode == GridMode.RULE_OF_THIRDS) {
                for (k in 1..2) {
                    docLine(docW * k / 3f, 0f, docW * k / 3f, docH.toFloat(), guideColor, 1.5f)
                    docLine(0f, docH * k / 3f, docW.toFloat(), docH * k / 3f, guideColor, 1.5f)
                }
            }
            if (guides.gridMode == GridMode.ISOMETRIC) {
                // Lines at +-30 degrees and verticals, spaced by the grid spacing.
                val step = guides.gridSpacingPx.coerceAtLeast(16f)
                val slope = 0.57735f // tan 30
                val span = docW + docH / slope
                var c = -span
                while (c < span) {
                    docLine(c, 0f, c + docH / slope, docH.toFloat(), guideColor)
                    docLine(c, docH.toFloat(), c + docH / slope, 0f, guideColor)
                    c += step / slope
                }
                var vx = 0f
                while (vx < docW) {
                    docLine(vx, 0f, vx, docH.toFloat(), guideColor)
                    vx += step / slope
                }
            }
            if (guides.symmetryMode == SymmetryMode.RADIAL_6 || guides.symmetryMode == SymmetryMode.RADIAL_8) {
                val n = if (guides.symmetryMode == SymmetryMode.RADIAL_6) 6 else 8
                val c = guides.symmetryCenter
                val r = (docW + docH).toFloat()
                for (k in 0 until n) {
                    val a = 2.0 * Math.PI * k / n
                    docLine(c.x, c.y, c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat(), Color(0x884F46E5), 1.5f)
                }
            }
            if (guides.perspective.enabled && guides.perspective.vanishingPoints.isNotEmpty()) {
                val hy = guides.perspective.horizonY
                docLine(-docW.toFloat(), hy, docW * 2f, hy, Color(0x99E11D48), 1.5f)
                for (vpt in guides.perspective.vanishingPoints) {
                    // A fan of rays toward each vanishing point.
                    for (k in 0..8) {
                        val y = docH * k / 8f
                        docLine(vpt.x, vpt.y, if (vpt.x < docW / 2f) docW.toFloat() else 0f, y, Color(0x33E11D48))
                    }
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
            if (activeRawPoints.size >= 2 && !preview.isActive && activeTool !in GEOMETRY_TOOLS) {
                guidedLine.update(
                    points = activeRawPoints,
                    snapToGuides = activeTool == StudioTool.BRUSH || activeTool == StudioTool.ERASER,
                    ruler = state.guides.ruler,
                    perspective = state.guides.perspective,
                    viewport = vp,
                )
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
                    path = guidedPath,
                    color = if (activeTool == StudioTool.ERASER) {
                        Color(0x88EF4444)
                    } else {
                        Color(state.selectedColorArgb).copy(alpha = (state.brushOpacity * fp.opacityMultiplier).coerceIn(0.2f, 1f))
                    },
                    style = Stroke(width = previewWidth),
                )
            }

            // Ruler.
            state.guides.ruler?.let { r ->
                val rulerColor = Color(0xCC0EA5E9)
                when (r.kind) {
                    com.pashkite.artium.core.drawing.assist.RulerKind.ELLIPSE -> {
                        val pts = ShapeGeometry.outline(ShapeKind.ELLIPSE, r.a, r.b)
                        val path = Path()
                        pts.forEachIndexed { i, p ->
                            val sp = vp.documentToScreen(p.x, p.y)
                            if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                        }
                        drawPath(path, rulerColor, style = Stroke(width = 3f))
                    }
                    else -> {
                        val dx = r.b.x - r.a.x
                        val dy = r.b.y - r.a.y
                        val far = (docW + docH).toFloat()
                        val len = hypot(dx, dy).coerceAtLeast(1f)
                        docLine(r.a.x - dx / len * far, r.a.y - dy / len * far, r.a.x + dx / len * far, r.a.y + dy / len * far, rulerColor, if (r.kind == com.pashkite.artium.core.drawing.assist.RulerKind.STRAIGHT) 3f else 1.5f)
                    }
                }
                for (h in listOf(r.a, r.b)) {
                    val sp = vp.documentToScreen(h.x, h.y)
                    drawCircle(rulerColor, 7f, Offset(sp.x, sp.y))
                }
            }

            // Selection outline (marching-ants style: white dashes over black).
            val session = editing.transform
            val outline = if (session != null && session.selection.size >= 3) session.selection.map { session.mapPoint(it) } else editing.selection
            if (outline.size >= 3) {
                val path = Path()
                for (loop in SelectionShapes.loops(outline)) {
                    loop.forEachIndexed { i, p ->
                        val sp = vp.documentToScreen(p.x, p.y)
                        if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                    }
                    path.close()
                }
                drawPath(path, Color.Black, style = Stroke(width = 1.5f))
                drawPath(path, Color.White, style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
            }

            session?.surface?.let { surface ->
                val n = session.meshCells
                val lines = Path()
                for (k in 0..n) for (across in listOf(true, false)) for (i in 0..n * 8) {
                    val t = i / (n * 8f)
                    val p = if (across) surface.at(t, k / n.toFloat()) else surface.at(k / n.toFloat(), t)
                    val sp = vp.documentToScreen(p.x, p.y)
                    if (i == 0) lines.moveTo(sp.x, sp.y) else lines.lineTo(sp.x, sp.y)
                }
                drawPath(lines, Color(0x99000000), style = Stroke(3f))
                drawPath(lines, Color(0xFF8FB4FF), style = Stroke(1.5f))
                session.mesh.forEachIndexed { i, p ->
                    val sp = vp.documentToScreen(p.x, p.y)
                    drawCircle(Color.White, 7.dp.toPx(), Offset(sp.x, sp.y))
                    drawCircle(Color(0xFF4F46E5), if (i == session.held) 6.dp.toPx() else 4.dp.toPx(), Offset(sp.x, sp.y))
                }
            }

            if (activeTool in OBJECT_TOOLS) editing.objects?.draw(this) { p -> vp.documentToScreen(p.x, p.y).let { Offset(it.x, it.y) } }

            // Geometry tools: show what the drag will make.
            if (activeRawPoints.size >= 2 && activeTool in GEOMETRY_TOOLS && activeTool != StudioTool.MOVE) {
                val a = activeRawPoints.first()
                val b = activeRawPoints.last()
                val accent = Color(0xFF4F46E5)
                when (activeTool) {
                    StudioTool.LASSO -> {
                        val path = Path()
                        activeRawPoints.forEachIndexed { i, p ->
                            val sp = vp.documentToScreen(p.x, p.y)
                            if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                        }
                        drawPath(path, accent, style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
                    }
                    StudioTool.SELECT_RECT, StudioTool.SELECT_ELLIPSE -> {
                        val pts = if (activeTool == StudioTool.SELECT_RECT) SelectionShapes.rectangle(Vec2(a.x, a.y), Vec2(b.x, b.y)) else SelectionShapes.ellipse(Vec2(a.x, a.y), Vec2(b.x, b.y))
                        val path = Path()
                        pts.forEachIndexed { i, p ->
                            val sp = vp.documentToScreen(p.x, p.y)
                            if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                        }
                        path.close()
                        drawPath(path, accent, style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
                    }
                    StudioTool.RULER -> {
                        val sa = vp.documentToScreen(a.x, a.y)
                        val sb = vp.documentToScreen(b.x, b.y)
                        drawLine(Color(0xCC0EA5E9), Offset(sa.x, sa.y), Offset(sb.x, sb.y), strokeWidth = 3f)
                    }
                    StudioTool.GRADIENT -> {
                        val sa = vp.documentToScreen(a.x, a.y)
                        val sb = vp.documentToScreen(b.x, b.y)
                        drawLine(accent, Offset(sa.x, sa.y), Offset(sb.x, sb.y), strokeWidth = 2f)
                        drawCircle(Color(state.selectedColorArgb), 9f, Offset(sa.x, sa.y))
                        drawCircle(accent, 9f, Offset(sa.x, sa.y), style = Stroke(2f))
                        drawCircle(accent, 9f, Offset(sb.x, sb.y), style = Stroke(2f))
                    }
                    StudioTool.SHAPE -> {
                        val pts = ShapeGeometry.outline(editing.shapeKind, Vec2(a.x, a.y), Vec2(b.x, b.y))
                        if (pts.size >= 2) {
                            val path = Path()
                            pts.forEachIndexed { i, p ->
                                val sp = vp.documentToScreen(p.x, p.y)
                                if (i == 0) path.moveTo(sp.x, sp.y) else path.lineTo(sp.x, sp.y)
                            }
                            drawPath(
                                path,
                                Color(state.selectedColorArgb).copy(alpha = 0.8f),
                                style = Stroke(width = (state.brushSizePx * vp.scale).coerceAtLeast(1.5f)),
                            )
                        }
                    }
                    else -> Unit
                }
            }

            // S Pen hover cursor: the brush's footprint at the pen's current tilt (an ellipse for tilt brushes
            // when the pen reports tilt), plus a tick showing which way the pen leans.
            val hover = hoverCursor
            if (hover.visible) {
                val hp = vp.documentToScreen(hover.documentPosition.x, hover.documentPosition.y)
                val shape = hoverCursorShape(hover, state.brushSizePx, vp.scale, state.selectedBrush)
                val center = Offset(hp.x, hp.y)
                rotate(degrees = shape.rotationDegrees, pivot = center) {
                    val outline = androidx.compose.ui.geometry.Size(shape.majorRadius * 2f, shape.minorRadius * 2f)
                    val topLeft = Offset(center.x - shape.majorRadius, center.y - shape.minorRadius)
                    drawOval(Color(0x99000000), topLeft, outline, style = Stroke(width = 3f))
                    drawOval(Color(0xFFE6E6E8), topLeft, outline, style = Stroke(width = 1.5f))
                }
                if (shape.leanLength > 0f) {
                    val end = Offset(
                        center.x + shape.leanLength * kotlin.math.sin(hover.screenOrientationRadians),
                        center.y - shape.leanLength * kotlin.math.cos(hover.screenOrientationRadians),
                    )
                    drawLine(Color(0xFF5B8DEF), center, end, strokeWidth = 2f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                drawCircle(Color(0xFFE6E6E8), radius = 1.5f, center = center)
            }
        }
    }
}

/** Screen-space shape of the hover cursor. */
internal data class HoverCursorShape(
    val majorRadius: Float,
    val minorRadius: Float,
    val rotationDegrees: Float,
    /** Length of the lean tick (0 when the pen reports no tilt or stands upright). */
    val leanLength: Float,
)

/**
 * The brush footprint for a hovering pen, in screen pixels: the brush radius at the current zoom, widened
 * into an ellipse by the same tilt dynamics the strokes use (only for tilt brushes, and only when the pen
 * declares the tilt axis). The lean tick grows with tilt, in the pen's screen orientation.
 */
internal fun hoverCursorShape(
    hover: HoverCursorState,
    brushSizePx: Float,
    viewScale: Float,
    preset: com.pashkite.artium.core.drawing.brush.BrushPreset,
): HoverCursorShape {
    val fp = com.pashkite.artium.core.drawing.brush.BrushTiltDynamics.computeFootprint(
        baseRadiusPx = (brushSizePx * 0.5f).coerceAtLeast(0.5f),
        tiltRad = hover.tiltRadians,
        orientationRad = hover.screenOrientationRadians,
        tiltAxisSupported = hover.tiltSupported,
        preset = preset,
    )
    val major = (fp.majorRadiusPx * viewScale).coerceIn(4f, 160f)
    val minor = (fp.minorRadiusPx * viewScale).coerceIn(3f, major)
    val tiltFraction = if (hover.tiltSupported) (hover.tiltRadians / (Math.PI.toFloat() / 2f)).coerceIn(0f, 1f) else 0f
    val lean = if (tiltFraction > 0.05f) major + 6f + 18f * tiltFraction else 0f
    return HoverCursorShape(major, minor, fp.rotationDegrees, lean)
}

private fun commitActiveStroke(
    controller: DrawingEngineController,
    activeTool: StudioTool,
    rawPoints: List<RawStylusPoint>,
    onStrokeCommitted: (StrokeRecord) -> Unit,
    selection: List<Vec2> = emptyList(),
    /** What the live preview drew; committed as is, so lifting the pen changes nothing. */
    livePoints: LiveStrokePoints? = null,
    /** "나중에 보정": stabilize the line now, after it was shown as drawn. */
    postCorrection: Boolean = false,
    onCannotPaint: () -> Unit = {},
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

    if (!state.editingMask && activeLayer.type != LayerType.RASTER && activeLayer.type != LayerType.REFERENCE && activeLayer.type != LayerType.VECTOR) {
        onCannotPaint()
        return
    }

    if (activeTool == StudioTool.ERASER && activeLayer.type == LayerType.VECTOR && !state.editingMask) {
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

    // Real-time correction (default): the stabilized points shown while drawing are the stroke.
    // "나중에 보정": the line was shown as drawn; it is stabilized now, on pen-up.
    val strokeRaw = livePoints?.rawPoints ?: rawPoints
    var rendered = if (livePoints != null && !postCorrection) {
        livePoints.renderedPoints
    } else {
        StrokeStabilizer.stabilize(strokeRaw, state.stabilization)
    }
    var autoCorrected = false
    if (state.shapeAutoCorrectionEnabled && activeTool == StudioTool.BRUSH) {
        val correction = ShapeAutoCorrector.detectAndCorrect(rawPoints)
        if (correction.detected != com.pashkite.artium.core.drawing.assist.DetectedShapeKind.NONE) {
            rendered = correction.correctedPoints
            autoCorrected = true
        }
    }
    rendered = DrawingGuides.snapToRuler(rendered, state.guides.ruler)
    if (state.guides.perspective.enabled) {
        rendered = DrawingGuides.snapToPerspective(rendered, state.guides.perspective)
    }

    val style = state.selectedBrush.toStrokeStyle(
        colorArgb = if (state.editingMask) MASK_INK else state.selectedColorArgb,
        sizePx = state.brushSizePx,
        opacity = state.brushOpacity,
        stabilization = state.stabilization,
    ).copy(isEraser = activeTool == StudioTool.ERASER || state.selectedBrush.brushType.name.startsWith("ERASER"))

    val baseStroke = StrokeRecord(
        strokeId = livePoints?.strokeId ?: ArtiumId.newUuid(),
        layerId = state.activeLayerId,
        rawPoints = strokeRaw, // raw stylus telemetry (plus the finish-line end point, if one was drawn)
        renderedPoints = rendered,
        style = style,
        isAutoCorrected = autoCorrected,
        isVector = activeLayer.type == LayerType.VECTOR && !state.editingMask,
        createdAtMs = nowMs,
    )

    // The stroke and its symmetry copies are one command (one undo step), confined to the selection.
    val allStrokes = DrawingGuides.generateSymmetryStrokes(baseStroke, state.guides)
    controller.execute(
        DocumentCommand.AddStroke(
            sequenceId = controller.nextSeq(),
            timestampMs = nowMs,
            layerId = state.activeLayerId,
            isPrivateOrReference = activeLayer.isExcludedFromTimelapse(),
            stroke = allStrokes.first(),
            extraStrokes = allStrokes.drop(1),
            clipPolygon = if (selection.size >= 3) selection else emptyList(),
            onMask = state.editingMask,
        ),
    )
    onStrokeCommitted(baseStroke)
}

/** A stroke as the live preview drew it: its id (same grain), stylus points and stabilized path. */
private class LiveStrokePoints(
    val strokeId: String,
    val rawPoints: List<RawStylusPoint>,
    val renderedPoints: List<Vec2>,
)


/** Only how opaque it is matters on a mask. */
private const val MASK_INK = 0xFF000000L

/** Compose knows the same modes under the same names. */
private fun previewBlendMode(mode: com.pashkite.artium.core.model.BlendModeType?): androidx.compose.ui.graphics.BlendMode = when (mode) {
    com.pashkite.artium.core.model.BlendModeType.MULTIPLY -> androidx.compose.ui.graphics.BlendMode.Multiply
    com.pashkite.artium.core.model.BlendModeType.SCREEN -> androidx.compose.ui.graphics.BlendMode.Screen
    com.pashkite.artium.core.model.BlendModeType.OVERLAY -> androidx.compose.ui.graphics.BlendMode.Overlay
    com.pashkite.artium.core.model.BlendModeType.ADD -> androidx.compose.ui.graphics.BlendMode.Plus
    com.pashkite.artium.core.model.BlendModeType.DARKEN -> androidx.compose.ui.graphics.BlendMode.Darken
    com.pashkite.artium.core.model.BlendModeType.COLOR_BURN -> androidx.compose.ui.graphics.BlendMode.ColorBurn
    com.pashkite.artium.core.model.BlendModeType.LIGHTEN -> androidx.compose.ui.graphics.BlendMode.Lighten
    com.pashkite.artium.core.model.BlendModeType.COLOR_DODGE -> androidx.compose.ui.graphics.BlendMode.ColorDodge
    com.pashkite.artium.core.model.BlendModeType.SOFT_LIGHT -> androidx.compose.ui.graphics.BlendMode.Softlight
    com.pashkite.artium.core.model.BlendModeType.HARD_LIGHT -> androidx.compose.ui.graphics.BlendMode.Hardlight
    com.pashkite.artium.core.model.BlendModeType.DIFFERENCE -> androidx.compose.ui.graphics.BlendMode.Difference
    com.pashkite.artium.core.model.BlendModeType.EXCLUSION -> androidx.compose.ui.graphics.BlendMode.Exclusion
    com.pashkite.artium.core.model.BlendModeType.HUE -> androidx.compose.ui.graphics.BlendMode.Hue
    com.pashkite.artium.core.model.BlendModeType.SATURATION -> androidx.compose.ui.graphics.BlendMode.Saturation
    com.pashkite.artium.core.model.BlendModeType.COLOR -> androidx.compose.ui.graphics.BlendMode.Color
    com.pashkite.artium.core.model.BlendModeType.LUMINOSITY -> androidx.compose.ui.graphics.BlendMode.Luminosity
    else -> androidx.compose.ui.graphics.BlendMode.SrcOver
}
