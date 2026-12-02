package com.pashkite.artium.feature.studio

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.GridMode
import com.pashkite.artium.core.drawing.assist.ShapeAutoCorrector
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.ColorMixer
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.input.HoverCursorState
import com.pashkite.artium.core.drawing.input.InputFilterPolicy
import com.pashkite.artium.core.drawing.input.StrokeStabilizer
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.input.StylusMotionExtractor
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
import kotlin.math.roundToInt

enum class StudioTool {
    BRUSH,
    ERASER,
    SMART_FILL,
    EYEDROPPER,
    LIQUIFY,
}

/**
 * Reusable Compose drawing canvas widget shared across Studio (UI06),
 * Learning Exercises (UI04), Croquis (UI08), and Copy Study (UI10).
 * Captures raw MotionEvent stylus telemetry (pressure/tilt/orientation/hover),
 * enforces palm rejection & S-Pen-only mode, supports 2/3-finger Undo/Redo,
 * and preserves `rawPoints` separately from stabilized/auto-corrected `renderedPoints`.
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
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val policy = remember(inputMode, sPenOnly) { InputFilterPolicy(inputMode = inputMode, sPenOnly = sPenOnly) }

    val activeRawPoints = remember { mutableStateListOf<RawStylusPoint>() }
    var activePointerId by remember { mutableStateOf(-1) }
    var maxPointersInGesture by remember { mutableStateOf(0) }
    var gestureStartTimeMs by remember { mutableStateOf(0L) }
    var isStylusActive by remember { mutableStateOf(false) }

    // Live layer: the active stroke is stamped here with the real brush (pressure, tilt, texture)
    // while the pen moves, in screen pixels, so drawing appears immediately for S Pen and finger alike.
    // On pen-up the same stroke is written into the document layer and this layer is cleared.
    var liveBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var liveStrokeId by remember { mutableStateOf("") }
    var liveSegmentsDone by remember { mutableStateOf(0) }
    var liveVersion by remember { mutableStateOf(0) }

    fun stampLive(final: Boolean) {
        val bmp = liveBitmap ?: return
        if (activeTool != StudioTool.BRUSH || activeRawPoints.size < 2) return
        val raw = activeRawPoints.toList()
        val pts = StrokeStabilizer.stabilize(raw, state.stabilization)
        // The stabilizer's last few points still move as new input arrives; stamp them on pen-up.
        val stableEnd = if (final) pts.lastIndex else (pts.lastIndex - 6).coerceAtLeast(0)
        if (stableEnd <= liveSegmentsDone) return
        val stroke = StrokeRecord(
            strokeId = liveStrokeId,
            layerId = state.activeLayerId,
            rawPoints = raw,
            renderedPoints = pts,
            style = state.selectedBrush.toStrokeStyle(
                colorArgb = state.selectedColorArgb,
                sizePx = state.brushSizePx,
                opacity = state.brushOpacity,
                stabilization = state.stabilization,
            ),
            createdAtMs = 0L,
        )
        val vp = state.viewport
        // Exact document -> screen affine map (scale, rotation, offset) from three mapped points.
        val o = vp.documentToScreen(0f, 0f)
        val ax = vp.documentToScreen(100f, 0f)
        val ay = vp.documentToScreen(0f, 100f)
        val m = android.graphics.Matrix().apply {
            setPolyToPoly(floatArrayOf(0f, 0f, 100f, 0f, 0f, 100f), 0, floatArrayOf(o.x, o.y, ax.x, ax.y, ay.x, ay.y), 0, 3)
        }
        StrokeRasterizer.renderStroke(
            target = bmp,
            stroke = stroke,
            pressureCurve = state.pressureCurve,
            transform = m,
            segmentFrom = liveSegmentsDone,
            segmentTo = stableEnd,
        )
        liveSegmentsDone = stableEnd
        liveVersion++
    }

    fun clearLive() {
        liveBitmap?.eraseColor(android.graphics.Color.TRANSPARENT)
        liveSegmentsDone = 0
        liveVersion++
    }

    val compositeBitmap = remember(state.revision) {
        controller.renderComposite(excludePrivateAndRef = false)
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFEAECEF))
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0 &&
                    (liveBitmap?.width != size.width || liveBitmap?.height != size.height)
                ) {
                    liveBitmap = android.graphics.Bitmap.createBitmap(size.width, size.height, android.graphics.Bitmap.Config.ARGB_8888)
                }
                if (size.width > 0 && size.height > 0 && state.viewport.scale == 1f && state.viewport.offsetX == 0f) {
                    controller.updateViewport(
                        state.viewport.fitBounds(
                            docWidth = state.widthPx.toFloat(),
                            docHeight = state.heightPx.toFloat(),
                            viewWidth = size.width.toFloat(),
                            viewHeight = size.height.toFloat(),
                        ),
                    )
                }
            }
            .pointerInteropFilter { event ->
                val action = event.actionMasked
                when (action) {
                    MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                        val tool = InputFilterPolicy.fromMotionToolType(event.getToolType(0))
                        val doc = state.viewport.screenToDocument(event.x, event.y)
                        isStylusActive = tool == StylusToolType.STYLUS || tool == StylusToolType.ERASER
                        controller.updateHoverCursor(
                            HoverCursorState(
                                visible = true,
                                documentPosition = doc,
                                toolType = tool,
                                distancePx = event.getAxisValue(MotionEvent.AXIS_DISTANCE),
                            ),
                        )
                        true
                    }
                    MotionEvent.ACTION_HOVER_EXIT -> {
                        isStylusActive = false
                        controller.updateHoverCursor(state.hoverCursor.copy(visible = false))
                        true
                    }
                    MotionEvent.ACTION_DOWN -> {
                        maxPointersInGesture = 1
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
                        clearLive()
                        liveStrokeId = ArtiumId.newUuid()
                        val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, 0, state.viewport)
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
                                activePointerId = -1
                                activeRawPoints.clear()
                            }
                            else -> Unit
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        maxPointersInGesture = maxOf(maxPointersInGesture, event.pointerCount)
                        // Cancel active stroke if multi-finger gesture begins
                        if (event.pointerCount >= 2) {
                            activePointerId = -1
                            activeRawPoints.clear()
                            clearLive()
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (activePointerId != -1) {
                            val idx = event.findPointerIndex(activePointerId)
                            if (idx >= 0) {
                                val pts = StylusMotionExtractor.extractHistoricalAndCurrent(event, idx, state.viewport)
                                activeRawPoints.addAll(pts)
                                pts.lastOrNull()?.let { emitTelemetryIfEnabled(event, it) }
                                stampLive(final = false)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val tapDuration = event.eventTime - gestureStartTimeMs
                        if (maxPointersInGesture == 2 && tapDuration < 280L && twoFingerUndoEnabled) {
                            controller.undo()
                        } else if (maxPointersInGesture >= 3 && tapDuration < 320L && threeFingerRedoEnabled) {
                            controller.redo()
                        } else if (activePointerId != -1 && activeRawPoints.isNotEmpty()) {
                            commitActiveStroke(
                                controller = controller,
                                activeTool = activeTool,
                                rawPoints = activeRawPoints.toList(),
                                onStrokeCommitted = onStrokeCommitted,
                                strokeId = liveStrokeId,
                            )
                        }
                        activePointerId = -1
                        activeRawPoints.clear()
                        clearLive()
                        maxPointersInGesture = 0
                        isStylusActive = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        // Cleanly discard cancelled strokes (e.g., palm rejection / OS interrupt)
                        activePointerId = -1
                        activeRawPoints.clear()
                        clearLive()
                        maxPointersInGesture = 0
                        isStylusActive = false
                        true
                    }
                    else -> false
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val vp = state.viewport
            val topLeft = vp.documentToScreen(0f, 0f)
            val drawW = (state.widthPx * vp.scale).roundToInt().coerceAtLeast(1)
            val drawH = (state.heightPx * vp.scale).roundToInt().coerceAtLeast(1)

            // Draw composited canvas bitmap
            drawImage(
                image = compositeBitmap.asImageBitmap(),
                dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                dstSize = IntSize(drawW, drawH),
            )

            // Draw grid / symmetry / perspective guide overlays (never persisted to canvas)
            val guides = state.guides
            if (guides.gridMode == GridMode.SQUARE) {
                val step = guides.gridSpacingPx.coerceAtLeast(16f)
                var gx = step
                while (gx < state.widthPx) {
                    val p0 = vp.documentToScreen(gx, 0f)
                    val p1 = vp.documentToScreen(gx, state.heightPx.toFloat())
                    drawLine(Color(0x334F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 1f)
                    gx += step
                }
                var gy = step
                while (gy < state.heightPx) {
                    val p0 = vp.documentToScreen(0f, gy)
                    val p1 = vp.documentToScreen(state.widthPx.toFloat(), gy)
                    drawLine(Color(0x334F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 1f)
                    gy += step
                }
            }
            if (guides.symmetryMode == SymmetryMode.VERTICAL || guides.symmetryMode == SymmetryMode.QUADRANT) {
                val p0 = vp.documentToScreen(guides.symmetryCenter.x, 0f)
                val p1 = vp.documentToScreen(guides.symmetryCenter.x, state.heightPx.toFloat())
                drawLine(Color(0x994F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 2f)
            }
            if (guides.symmetryMode == SymmetryMode.HORIZONTAL || guides.symmetryMode == SymmetryMode.QUADRANT) {
                val p0 = vp.documentToScreen(0f, guides.symmetryCenter.y)
                val p1 = vp.documentToScreen(state.widthPx.toFloat(), guides.symmetryCenter.y)
                drawLine(Color(0x994F46E5), Offset(p0.x, p0.y), Offset(p1.x, p1.y), strokeWidth = 2f)
            }

            // Live layer with the stroke being drawn (real brush). Reading liveVersion redraws it.
            val liveLayerOpacity = state.layers.firstOrNull { it.id == state.activeLayerId }?.props?.opacity ?: 1f
            if (liveVersion >= 0 && activeRawPoints.isNotEmpty() && activeTool == StudioTool.BRUSH) {
                liveBitmap?.let { drawImage(it.asImageBitmap(), alpha = liveLayerOpacity) }
            }
            // Tools whose result is not a brush mark (eraser, liquify, lasso…) show their path.
            if (activeRawPoints.size >= 2 && activeTool != StudioTool.BRUSH) {
                for (i in 0 until activeRawPoints.lastIndex) {
                    val a = vp.documentToScreen(activeRawPoints[i].x, activeRawPoints[i].y)
                    val b = vp.documentToScreen(activeRawPoints[i + 1].x, activeRawPoints[i + 1].y)
                    drawLine(
                        color = Color(0x88EF4444),
                        start = Offset(a.x, a.y),
                        end = Offset(b.x, b.y),
                        strokeWidth = (state.brushSizePx * vp.scale).coerceAtLeast(2f),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
            }

            // S-Pen hover cursor ring
            if (state.hoverCursor.visible) {
                val hp = vp.documentToScreen(state.hoverCursor.documentPosition.x, state.hoverCursor.documentPosition.y)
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
    strokeId: String = ArtiumId.newUuid(),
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
        strokeId = strokeId.ifBlank { ArtiumId.newUuid() },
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
