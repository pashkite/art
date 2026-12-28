package com.pashkite.artium.core.drawing.engine

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.brush.StrokeDamage
import android.graphics.Color
import com.pashkite.artium.core.drawing.assist.GuideSettings
import com.pashkite.artium.core.drawing.brush.BrushPreset
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.brush.StrokeRasterizer
import com.pashkite.artium.core.drawing.codec.ArtiumArchiveManifest
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.input.PressureCurve
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.layer.LayerMasks
import com.pashkite.artium.core.drawing.layer.RasterChange
import com.pashkite.artium.core.drawing.layer.VectorLayerCache
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportResult
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapseRecorder
import com.pashkite.artium.core.drawing.tools.LayerFilters
import com.pashkite.artium.core.drawing.tools.SelectionMask
import com.pashkite.artium.core.drawing.tools.SmartFillEngine
import com.pashkite.artium.core.drawing.tools.TransformAndDeformEngine
import com.pashkite.artium.core.drawing.vector.VectorLineartEngine
import com.pashkite.artium.core.drawing.vector.VectorStrokeList
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.DocumentCommandHistory
import com.pashkite.artium.core.model.FillReferenceMode
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.StrokeRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.security.MessageDigest

data class RecoveryCheckpoint(
    val checkpointId: String,
    val label: String,
    val file: File,
    val sha256: String,
    val createdAtMs: Long,
    val isManualPin: Boolean,
)

data class CanvasState(
    val projectId: String,
    val projectName: String,
    val widthPx: Int,
    val heightPx: Int,
    val layers: List<DrawingLayer>,
    val activeLayerId: String,
    val selectedBrush: BrushPreset = DefaultBrushes.ALL.first(),
    val selectedColorArgb: Long = 0xFF1A1A1A,
    val brushSizePx: Float = 8f,
    val brushOpacity: Float = 1f,
    /** Strokes go onto the mask of the active layer. */
    val editingMask: Boolean = false,
    val stabilization: Int = 15,
    val shapeAutoCorrectionEnabled: Boolean = false,
    val guides: GuideSettings = GuideSettings(),
    val viewport: ViewportTransform = ViewportTransform(),
    val pressureCurve: PressureCurve = PressureCurve.LINEAR,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoDepth: Int = 0,
    val redoDepth: Int = 0,
    val isDirty: Boolean = false,
    val lastSavedAtMs: Long = 0L,
    val commandCount: Int = 0,
    val revision: Long = 0L,
    val checkpoints: List<RecoveryCheckpoint> = emptyList(),
)

/**
 * Deterministic applier for all 16 DocumentCommand variants.
 * Used identically by DrawingEngineController (live canvas) and TimelapsePlayer (clean replay).
 */
object DocumentCommandApplier {

    fun applyInPlace(
        layers: MutableList<DrawingLayer>,
        command: DocumentCommand,
        canvasWidthPx: Int,
        canvasHeightPx: Int,
        damage: StrokeDamage? = null,
    ) {
        when (command) {
            is DocumentCommand.AddLayer -> {
                val raster = if (command.layerType == LayerType.RASTER || command.layerType == LayerType.REFERENCE) {
                    Bitmap.createBitmap(canvasWidthPx, canvasHeightPx, Bitmap.Config.ARGB_8888)
                } else {
                    null
                }
                val newLayer = DrawingLayer(
                    id = command.layerId,
                    type = command.layerType,
                    props = command.props,
                    rasterBitmap = raster,
                    isPrivate = command.isPrivateOrReference,
                    textContent = command.text?.let(::contentOf),
                ).let { l -> command.mask?.let { LayerMasks.change(l, it, command.maskPolygon, canvasWidthPx, canvasHeightPx) } ?: l }
                val idx = command.insertIndex.coerceIn(0, layers.size)
                layers.add(idx, newLayer)
            }

            is DocumentCommand.DeleteLayer -> {
                layers.removeAll { it.id == command.layerId }
            }

            is DocumentCommand.ReorderLayer -> {
                val from = command.fromIndex
                if (from in layers.indices) {
                    val moved = layers.removeAt(from)
                    val updated = moved.copy(props = moved.props.copy(parentGroupId = command.newParentGroupId))
                    val to = command.toIndex.coerceIn(0, layers.size)
                    layers.add(to, updated)
                }
            }

            is DocumentCommand.UpdateLayerProps -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0) {
                    layers[idx] = layers[idx].copy(props = command.props)
                }
            }

            is DocumentCommand.MergeLayers -> {
                val sources = layers.filter { it.id in command.sourceLayerIds }
                if (sources.isNotEmpty()) {
                    val mergedBmp = LayerCompositor.composite(
                        widthPx = canvasWidthPx,
                        heightPx = canvasHeightPx,
                        layers = sources,
                        backgroundColorArgb = Color.TRANSPARENT,
                        excludePrivateAndRef = false,
                    )
                    val targetIdx = layers.indexOfFirst { it.id == command.targetLayerId }.takeIf { it >= 0 } ?: 0
                    // Each source's opacity and blend are already baked into the merged pixels, so the
                    // result is drawn at full opacity; only the target's name, visibility and grouping stay.
                    val targetProps = (layers.getOrNull(targetIdx)?.props ?: LayerProps(name = "병합된 레이어")).copy(
                        opacity = 1f,
                        blendMode = com.pashkite.artium.core.model.BlendModeType.NORMAL,
                        clippingMask = false,
                        alphaLock = false,
                        hasLayerMask = false,
                    )
                    layers.removeAll { it.id in command.sourceLayerIds }
                    val insertIdx = targetIdx.coerceIn(0, layers.size)
                    layers.add(
                        insertIdx,
                        DrawingLayer(
                            id = command.targetLayerId,
                            type = LayerType.RASTER,
                            props = targetProps,
                            rasterBitmap = mergedBmp,
                        ),
                    )
                }
            }

            is DocumentCommand.LayerMask -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0) layers[idx] = LayerMasks.change(layers[idx], command.action, command.selectionPolygon, canvasWidthPx, canvasHeightPx)
            }

            is DocumentCommand.ApplyAdjustment -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                val bmp = layers.getOrNull(idx)?.rasterBitmap
                if (bmp != null) {
                    val out = checkNotNull(bmp.copy(Bitmap.Config.ARGB_8888, true))
                    val within = if (command.selectionPolygon.size >= 3) LayerMasks.of(bmp.width, bmp.height, command.selectionPolygon) else null
                    com.pashkite.artium.core.drawing.tools.PixelAdjust(command.adjustment).paint(out, android.graphics.Rect(0, 0, bmp.width, bmp.height), 255, within, null)
                    layers[idx] = layers[idx].copy(rasterBitmap = out)
                }
            }

            is DocumentCommand.AddStroke -> if (command.onMask) {
                val mask = layers.firstOrNull { it.id == command.layerId }?.maskBitmap
                if (mask != null) for (stroke in listOf(command.stroke) + command.extraStrokes) {
                    StrokeRasterizer.renderStroke(target = mask, stroke = stroke, prngSeed = command.prngSeed, clipPolygon = command.clipPolygon, damage = damage)
                }
            } else {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0) {
                    val layer = layers[idx]
                    when (layer.type) {
                        LayerType.VECTOR -> {
                            // Vector strokes stay editable; the selection travels with each stroke and limits
                            // where it is painted whenever the layer is drawn.
                            val added = (listOf(command.stroke) + command.extraStrokes).map {
                                it.copy(isVector = true, clipPolygon = if (command.clipPolygon.size >= 3) command.clipPolygon else it.clipPolygon)
                            }
                            layers[idx] = layer.copy(vectorStrokes = VectorStrokeList.append(layer.vectorStrokes, added))
                        }
                        LayerType.RASTER, LayerType.REFERENCE -> {
                            val bmp = layer.rasterBitmap
                                ?: Bitmap.createBitmap(canvasWidthPx, canvasHeightPx, Bitmap.Config.ARGB_8888)
                            for (stroke in listOf(command.stroke) + command.extraStrokes) {
                                StrokeRasterizer.renderStroke(
                                    target = bmp,
                                    stroke = stroke,
                                    prngSeed = command.prngSeed,
                                    alphaLock = layer.props.alphaLock,
                                    clipPolygon = command.clipPolygon,
                                    damage = damage,
                                )
                            }
                            layers[idx] = layer.copy(rasterBitmap = bmp)
                        }
                        else -> Unit
                    }
                }
            }

            is DocumentCommand.EraseStroke -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].type == LayerType.VECTOR) {
                    val layer = layers[idx]
                    val remaining = VectorLineartEngine.eraseVectorStrokes(
                        layerStrokes = layer.vectorStrokes,
                        eraserPath = command.eraserPath,
                        eraserRadiusPx = command.eraserRadiusPx,
                        mode = command.eraseMode,
                    )
                    layers[idx] = layer.copy(vectorStrokes = VectorStrokeList.rebuild(layer.vectorStrokes, remaining))
                }
            }

            is DocumentCommand.ChangeLines -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].type == LayerType.VECTOR) layers[idx] = changeLines(layers[idx], command.strokes, command.removed)
            }

            is DocumentCommand.EditVectorControlPoint -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].type == LayerType.VECTOR) {
                    val layer = layers[idx]
                    val edited = layer.vectorStrokes.map { stroke ->
                        if (stroke.strokeId == command.strokeId) {
                            VectorLineartEngine.editControlPoint(
                                stroke = stroke,
                                pointIndex = command.pointIndex,
                                newPosition = command.newPosition,
                                newWidth = command.newWidth,
                                newColorArgb = command.newColorArgb,
                            )
                        } else {
                            stroke
                        }
                    }
                    layers[idx] = layer.copy(vectorStrokes = VectorStrokeList.rebuild(layer.vectorStrokes, edited))
                }
            }

            is DocumentCommand.FloodFill -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].type == LayerType.RASTER) {
                    val targetLayer = layers[idx]
                    val targetBmp = targetLayer.rasterBitmap
                        ?: Bitmap.createBitmap(canvasWidthPx, canvasHeightPx, Bitmap.Config.ARGB_8888)

                    if (command.lassoPolygon.size >= 3) {
                        SmartFillEngine.lassoFill(
                            targetBitmap = targetBmp,
                            polygon = command.lassoPolygon,
                            fillColorArgb = command.colorArgb,
                            alphaLock = targetLayer.props.alphaLock,
                        )
                    } else {
                        val refBmp = when (command.referenceMode) {
                            FillReferenceMode.ACTIVE_LAYER -> targetBmp
                            FillReferenceMode.REFERENCE_LAYER -> {
                                val refLayers = layers.filter { it.props.isReferenceLayer || it.type == LayerType.REFERENCE }
                                if (refLayers.isEmpty()) {
                                    targetBmp
                                } else {
                                    LayerCompositor.composite(
                                        widthPx = canvasWidthPx,
                                        heightPx = canvasHeightPx,
                                        layers = refLayers,
                                        backgroundColorArgb = Color.TRANSPARENT,
                                        excludePrivateAndRef = false,
                                    )
                                }
                            }
                            FillReferenceMode.VISIBLE_LAYERS -> {
                                LayerCompositor.composite(
                                    widthPx = canvasWidthPx,
                                    heightPx = canvasHeightPx,
                                    layers = layers,
                                    backgroundColorArgb = Color.TRANSPARENT,
                                    excludePrivateAndRef = false,
                                )
                            }
                        }
                        SmartFillEngine.floodFill(
                            targetBitmap = targetBmp,
                            referenceBitmap = refBmp,
                            seed = command.seedPoint,
                            fillColorArgb = command.colorArgb,
                            tolerance = command.tolerance,
                            gapClosePx = command.gapClosePx,
                            expandPx = command.expandPx,
                            alphaLock = targetLayer.props.alphaLock,
                        )
                        if (refBmp !== targetBmp) refBmp.recycle()
                    }
                    layers[idx] = targetLayer.copy(rasterBitmap = targetBmp)
                }
            }

            is DocumentCommand.TransformSelection -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].rasterBitmap != null) {
                    val layer = layers[idx]
                    val sel = if (command.selectionPolygon.size >= 3) {
                        SelectionMask.lasso(canvasWidthPx, canvasHeightPx, command.selectionPolygon)
                    } else {
                        null
                    }
                    val transformed = TransformAndDeformEngine.transformBitmap(
                        source = layer.rasterBitmap!!,
                        matrix2D = command.matrix,
                        selection = sel,
                    )
                    layers[idx] = layer.copy(rasterBitmap = transformed)
                }
            }

            is DocumentCommand.LiquifyPush -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].rasterBitmap != null) {
                    val layer = layers[idx]
                    val pushed = TransformAndDeformEngine.applyLiquifyPush(
                        source = layer.rasterBitmap!!,
                        points = command.points,
                        radiusPx = command.radiusPx,
                        strength = command.strength,
                    )
                    layers[idx] = layer.copy(rasterBitmap = pushed)
                }
            }

            is DocumentCommand.MeshWarp -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].rasterBitmap != null) {
                    val layer = layers[idx]
                    val a = command.area
                    val valid = a.size == 4 && a[2] > a[0] && a[3] > a[1] && command.gridCols > 0 && command.gridRows > 0 &&
                        command.controlPoints.size == (command.gridCols + 1) * (command.gridRows + 1)
                    val warped = if (valid) com.pashkite.artium.core.drawing.tools.MeshSurface.warp(
                        layer.rasterBitmap!!, command.selectionPolygon, android.graphics.Rect(a[0], a[1], a[2], a[3]), command.gridCols, command.gridRows, command.controlPoints,
                    ) else TransformAndDeformEngine.applyMeshWarp(
                        source = layer.rasterBitmap!!,
                        gridCols = command.gridCols,
                        gridRows = command.gridRows,
                        controlPoints = command.controlPoints,
                    )
                    layers[idx] = layer.copy(rasterBitmap = warped)
                }
            }

            is DocumentCommand.ColorAdjust -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0 && layers[idx].rasterBitmap != null) {
                    val layer = layers[idx]
                    val adjusted = TransformAndDeformEngine.applyColorAdjust(
                        source = layer.rasterBitmap!!,
                        hueDelta = command.hueDelta,
                        saturationDelta = command.saturationDelta,
                        brightnessDelta = command.brightnessDelta,
                        levelsBlack = command.levelsBlack,
                        levelsMid = command.levelsMid,
                        levelsWhite = command.levelsWhite,
                    )
                    layers[idx] = layer.copy(rasterBitmap = adjusted)
                }
            }

            is DocumentCommand.DuplicateLayer -> {
                val src = layers.firstOrNull { it.id == command.layerId }
                if (src != null) {
                    val copy = src.copy(
                        id = command.newLayerId,
                        props = src.props.copy(name = command.newName),
                        rasterBitmap = src.rasterBitmap?.copy(Bitmap.Config.ARGB_8888, true),
                        maskBitmap = src.maskBitmap?.copy(Bitmap.Config.ARGB_8888, true),
                    )
                    layers.add(command.insertIndex.coerceIn(0, layers.size), copy)
                }
            }

            is DocumentCommand.ClearLayer -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0) {
                    val layer = layers[idx]
                    layers[idx] = layer.copy(
                        rasterBitmap = layer.rasterBitmap?.let { Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888) },
                        vectorStrokes = emptyList(),
                        textContent = null,
                    )
                }
            }

            is DocumentCommand.PlaceImage -> {
                val bmp = LayerFilters.placeImage(command.pngBase64, command.matrix, canvasWidthPx, canvasHeightPx)
                val layer = DrawingLayer(
                    id = command.layerId,
                    type = if (command.asReferenceLayer) LayerType.REFERENCE else LayerType.RASTER,
                    props = LayerProps(name = command.name, isReferenceLayer = command.asReferenceLayer),
                    rasterBitmap = bmp,
                    isPrivate = command.isPrivateOrReference,
                )
                layers.add(command.insertIndex.coerceIn(0, layers.size), layer)
            }

            is DocumentCommand.ApplyFilter -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                val bmp = layers.getOrNull(idx)?.rasterBitmap
                if (bmp != null) {
                    layers[idx] = layers[idx].copy(
                        rasterBitmap = LayerFilters.applyFilter(bmp, command.filter, command.amount, command.selectionPolygon, command.prngSeed),
                    )
                }
            }

            is DocumentCommand.FillGradient -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                val layer = layers.getOrNull(idx)
                if (layer != null && (layer.type == LayerType.RASTER || layer.type == LayerType.REFERENCE)) {
                    val base = layer.rasterBitmap ?: Bitmap.createBitmap(canvasWidthPx, canvasHeightPx, Bitmap.Config.ARGB_8888)
                    layers[idx] = layer.copy(
                        rasterBitmap = LayerFilters.gradientFill(
                            source = base,
                            start = command.start,
                            end = command.end,
                            startColorArgb = command.startColorArgb,
                            endColorArgb = command.endColorArgb,
                            radial = command.radial,
                            alphaLock = layer.props.alphaLock,
                            selectionPolygon = command.selectionPolygon,
                        ),
                    )
                }
            }

            is DocumentCommand.SetText -> {
                val idx = layers.indexOfFirst { it.id == command.layerId }
                if (idx >= 0) layers[idx] = layers[idx].copy(textContent = contentOf(command.text))
            }

            is DocumentCommand.CheckpointMarker,
            is DocumentCommand.UndoMarker,
            is DocumentCommand.RedoMarker,
            -> Unit
        }
    }
}

/**
 * Unified DrawingEngineController (PROJECT.md §Interface Contracts):
 * - Exposes `StateFlow<CanvasState>`
 * - Executes all 16 `DocumentCommand`s
 * - Supports >=100-step Undo/Redo (depth 200, memory-bounded: see [LayerUndoHistory])
 * - Atomic `.artium` save, >=5 versioned recovery checkpoints + manual pin + copy-on-restore (B07)
 * - Edit-log Timelapse recording & streaming MP4 export (T01-T08)
 */
class DrawingEngineController(
    projectId: String = ArtiumId.newUuid(),
    projectName: String = "새 작품",
    val widthPx: Int = 1024,
    val heightPx: Int = 1024,
    private val maxUndoDepth: Int = 200,
    private val maxAutoCheckpoints: Int = 5,
    private val timelapseRecorder: TimelapseRecorder? = null,
    /** Native memory the undo/redo history may hold (pixel patches and removed layers). */
    private val maxUndoBytes: Long = DEFAULT_MAX_UNDO_BYTES,
) {
    private var nextSequenceId: Long = 1L
    // The document lock protects publication of layers, revision and journal as one edit.
    // Rasterization, file writing and journal traversal always happen outside it.
    private val documentLock = Any()
    private var commandHistory = AppendOnlyCommandLog<DocumentCommand>()

    internal data class ArtworkSnapshot(val state: CanvasState, val commands: List<DocumentCommand>, val extras: Map<String, ByteArray>)

    internal fun captureArtworkSnapshot(): ArtworkSnapshot = synchronized(documentLock) {
        val current = _state.value
        val committed = beforePreview?.let { current.copy(layers = it) } ?: current
        ArtworkSnapshot(committed, commandHistory.snapshot(), documentExtras)
    }
    private val copyAhead = LayerCopyAhead()
    private val history = LayerUndoHistory(maxDepth = maxUndoDepth, maxBytes = maxUndoBytes, copyBitmap = { copyAhead.copyOf(it) })
    private val vectorCache = VectorLayerCache()

    /** Where the pixels of a raster layer changed in the last command, undo or redo ([renderScreen]). */
    private var lastRasterChange: RasterChange? = null

    /**
     * Extra parts saved with the document (animation frames, webtoon layout), set by the screen that
     * owns them; written by [saveAtomic] and filled by [loadDocument].
     */
    @Volatile
    var documentExtras: Map<String, ByteArray> = emptyMap()

    private val initialLayerId = ArtiumId.newUuid()
    private val initialLayers = mutableListOf(
        DrawingLayer(
            id = initialLayerId,
            type = LayerType.RASTER,
            props = LayerProps(name = "레이어 1"),
            rasterBitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888),
        ),
    )

    private val _state = MutableStateFlow(
        CanvasState(
            projectId = projectId,
            projectName = projectName,
            widthPx = widthPx,
            heightPx = heightPx,
            layers = initialLayers.toList(),
            activeLayerId = initialLayerId,
        ),
    )
    val state: StateFlow<CanvasState> = _state.asStateFlow()

    init {
        // Record initial AddLayer command so timelapse replay starts with the same base layer
        val initCmd = DocumentCommand.AddLayer(
            sequenceId = nextSequenceId++,
            timestampMs = System.currentTimeMillis(),
            layerId = initialLayerId,
            layerType = LayerType.RASTER,
            props = LayerProps(name = "레이어 1"),
            insertIndex = 0,
        )
        commandHistory.append(initCmd)
        _state.value = _state.value.copy(commandCount = commandHistory.size)
        timelapseRecorder?.record(initCmd)
    }

    fun nextSeq(): Long = nextSequenceId++

    /**
     * Applies [command] to the canvas.
     *
     * Invariant relied on by undo, saving and rendering: a bitmap published in [CanvasState.layers] is
     * never drawn on again. Commands that draw in place (strokes and fills) get a private copy of the
     * target layer's bitmap; every other command produces new bitmaps or changes metadata only.
     */
    fun execute(command: DocumentCommand) {
        endPreview()
        val current = _state.value
        val working = current.layers.toMutableList()
        var damage: StrokeDamage? = null
        if (command is DocumentCommand.AddStroke || command is DocumentCommand.FloodFill) {
            val idx = working.indexOfFirst { it.id == command.layerId }
            val onMask = command is DocumentCommand.AddStroke && command.onMask
            val bmp = working.getOrNull(idx)?.let { if (onMask) it.maskBitmap else it.rasterBitmap }
            if (bmp != null) {
                val copy = copyAhead.copyOf(bmp)
                working[idx] = if (onMask) working[idx].copy(maskBitmap = copy) else working[idx].copy(rasterBitmap = copy)
                if (command is DocumentCommand.AddStroke && bmp.config == Bitmap.Config.ARGB_8888) {
                    damage = StrokeDamage(bmp, copy)
                }
            }
        }
        DocumentCommandApplier.applyInPlace(working, command, current.widthPx, current.heightPx, damage)
        history.record(
            before = current.layers,
            after = working,
            commandSequenceId = command.sequenceId,
            commandIsPrivate = command.isPrivateOrReference,
            damage = damage,
        )
        lastRasterChange = history.peekUndo()?.let { RasterChange.of(it, current.layers, working) }

        timelapseRecorder?.record(command)

        val activeId = if (working.any { it.id == current.activeLayerId }) {
            current.activeLayerId
        } else {
            working.lastOrNull()?.id ?: ""
        }

        synchronized(documentLock) {
            commandHistory.append(command)
            _state.update { latest -> latest.copy(
                layers = working.toList(),
                activeLayerId = activeId,
                editingMask = current.editingMask && maskOf(working, activeId) != null,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                undoDepth = history.undoDepth,
                redoDepth = history.redoDepth,
                isDirty = true,
                commandCount = commandHistory.size,
                revision = latest.revision + 1,
            ) }
        }
    }

    private fun maskOf(layers: List<DrawingLayer>, id: String) = layers.firstOrNull { it.id == id }?.takeIf { it.props.hasLayerMask }?.maskBitmap

    /** Whether strokes go onto the active layer's mask; stays off if it has none. */
    fun setEditingMask(on: Boolean) {
        val s = _state.value
        _state.value = s.copy(editingMask = on && maskOf(s.layers, s.activeLayerId) != null)
    }

    private var beforePreview: List<DrawingLayer>? = null

    /** Shows any change of a layer, without a step in the history; see [previewLayerProps]. */
    fun previewLayer(layerId: String, change: (DrawingLayer) -> DrawingLayer) {
        val s = _state.value
        val base = beforePreview ?: s.layers
        val preview = base.map { if (it.id == layerId) change(it) else it }
        synchronized(documentLock) {
            beforePreview = base
            _state.update { it.copy(layers = preview, revision = it.revision + 1) }
        }
    }

    fun previewLines(layerId: String, strokes: List<com.pashkite.artium.core.model.StrokeRecord>) = previewLayer(layerId) { changeLines(it, strokes, emptyList()) }

    /**
     * Shows [props] on a layer while a slider moves, without a step in the history. The next command, undo
     * or [endPreview] takes it back first.
     */
    fun previewLayerProps(layerId: String, props: LayerProps) {
        previewLayer(layerId) { it.copy(props = props) }
    }

    fun endPreview() {
        synchronized(documentLock) {
            val base = beforePreview ?: return
            beforePreview = null
            _state.update { it.copy(layers = base, revision = it.revision + 1) }
        }
    }

    fun undo(): Boolean {
        endPreview()
        val current = _state.value
        val (step, prevLayers) = history.undo(current.layers) ?: return false
        // The marker names the command it undoes and shares its privacy, so a timelapse log that
        // drops private commands also drops the markers that refer to them.
        val marker = DocumentCommand.UndoMarker(
            sequenceId = nextSeq(),
            timestampMs = System.currentTimeMillis(),
            layerId = current.activeLayerId,
            isPrivateOrReference = step.commandIsPrivate,
            targetSequenceId = step.commandSequenceId,
        )
        timelapseRecorder?.record(marker)
        lastRasterChange = RasterChange.of(step, current.layers, prevLayers)
        synchronized(documentLock) {
            commandHistory.append(marker)
            publishHistoryMove(current, prevLayers)
        }
        return true
    }

    fun redo(): Boolean {
        endPreview()
        val current = _state.value
        val (step, nextLayers) = history.redo(current.layers) ?: return false
        val marker = DocumentCommand.RedoMarker(
            sequenceId = nextSeq(),
            timestampMs = System.currentTimeMillis(),
            layerId = current.activeLayerId,
            isPrivateOrReference = step.commandIsPrivate,
            targetSequenceId = step.commandSequenceId,
        )
        timelapseRecorder?.record(marker)
        lastRasterChange = RasterChange.of(step, current.layers, nextLayers)
        synchronized(documentLock) {
            commandHistory.append(marker)
            publishHistoryMove(current, nextLayers)
        }
        return true
    }

    private fun publishHistoryMove(current: CanvasState, layers: List<DrawingLayer>) {
        val activeId = layers.firstOrNull { it.id == current.activeLayerId }?.id ?: layers.lastOrNull()?.id.orEmpty()
        _state.update { latest -> latest.copy(
            layers = layers,
            activeLayerId = activeId,
            editingMask = current.editingMask && maskOf(layers, activeId) != null,
            canUndo = history.canUndo,
            canRedo = history.canRedo,
            undoDepth = history.undoDepth,
            redoDepth = history.redoDepth,
            isDirty = true,
            commandCount = commandHistory.size,
            revision = latest.revision + 1,
        ) }
    }

    /** Native memory currently held by the undo/redo history, for diagnostics and tests. */
    fun undoHistoryRetainedBytes(): Long = history.retainedBytes

    /**
     * 1-tap "Add Raster Layer" helper for coloring beneath vector lineart (STUDIO_SPEC S05; B14).
     */
    fun addRasterLayerForColoring(name: String = "채색 레이어"): String? {
        val current = _state.value
        // Match the .artium v1 admission limit; never create an artwork that cannot be reopened.
        if (current.layers.size >= 64) return null
        val activeIdx = current.layers.indexOfFirst { it.id == current.activeLayerId }.coerceAtLeast(0)
        val newId = ArtiumId.newUuid()
        execute(
            DocumentCommand.AddLayer(
                sequenceId = nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = newId,
                layerType = LayerType.RASTER,
                props = LayerProps(name = name),
                insertIndex = activeIdx, // insert directly beneath active vector layer
            ),
        )
        selectLayer(newId)
        return newId
    }

    fun selectLayer(layerId: String) {
        val current = _state.value
        if (current.layers.any { it.id == layerId }) {
            _state.value = current.copy(activeLayerId = layerId, editingMask = current.editingMask && layerId == current.activeLayerId)
        }
    }

    fun selectBrush(preset: BrushPreset) {
        _state.value = _state.value.copy(
            selectedBrush = preset,
            brushSizePx = preset.defaultSizePx,
            brushOpacity = preset.defaultOpacity,
            stabilization = preset.defaultStabilization,
        )
    }

    /** Changes the selected brush's settings, keeping the current size, opacity and stabilization. */
    fun updateSelectedBrush(preset: BrushPreset) {
        _state.value = _state.value.copy(selectedBrush = preset)
    }

    fun setBrushColor(colorArgb: Long) {
        _state.value = _state.value.copy(selectedColorArgb = colorArgb)
    }

    fun setBrushSize(sizePx: Float) {
        _state.value = _state.value.copy(brushSizePx = sizePx.coerceIn(1f, 300f))
    }

    fun setBrushOpacity(opacity: Float) {
        _state.value = _state.value.copy(brushOpacity = opacity.coerceIn(0.01f, 1f))
    }

    fun setStabilization(level: Int) {
        _state.value = _state.value.copy(stabilization = level.coerceIn(0, 100))
    }

    fun setShapeAutoCorrection(enabled: Boolean) {
        _state.value = _state.value.copy(shapeAutoCorrectionEnabled = enabled)
    }

    fun updateGuides(guides: GuideSettings) {
        _state.value = _state.value.copy(guides = guides)
    }

    fun updateViewport(viewport: ViewportTransform) {
        _state.value = _state.value.copy(viewport = viewport)
    }

    /** Strokes that are part of the artwork now: undone strokes are excluded, redone ones included. */
    fun getAllRecordedStrokes(): List<StrokeRecord> =
        DocumentCommandHistory.effectiveCommands(getCommandHistory())
            .filterIsInstance<DocumentCommand.AddStroke>()
            .flatMap { listOf(it.stroke) + it.extraStrokes }

    fun getCommandHistory(): List<DocumentCommand> = synchronized(documentLock) { commandHistory.snapshot() }

    /**
     * After "Save As": the open document now *is* the saved copy. Identity switches in place
     * (no reload), so edits made while the copy was being written stay on the canvas and in undo;
     * the document is dirty only if it changed after the snapshot at [savedRevision].
     */
    fun adoptSavedCopy(projectId: String, projectName: String, savedRevision: Long, savedAtMs: Long) {
        _state.value = _state.value.copy(
            projectId = projectId,
            projectName = projectName,
            isDirty = _state.value.revision != savedRevision,
            lastSavedAtMs = savedAtMs,
        )
    }

    /** Edits to saved extras (webtoon/animation) need the same autosave and revision protection as ink. */
    fun markDocumentExtrasDirty() {
        _state.update { it.copy(isDirty = true, revision = it.revision + 1) }
    }

    fun renameProject(newName: String) {
        val cleaned = newName.trim().ifBlank { "새 작품" }
        _state.update { if (it.projectName == cleaned) it else it.copy(projectName = cleaned, isDirty = true, revision = it.revision + 1) }
    }

    fun resetNewDocument(
        projectId: String = ArtiumId.newUuid(),
        projectName: String = "새 작품",
        newWidthPx: Int = 1080,
        newHeightPx: Int = 1080,
    ) {
        history.clear()
        lastRasterChange = null
        copyAhead.clear()
        vectorCache.clear()
        nextSequenceId = 1L

        val baseId = ArtiumId.newUuid()
        val baseLayer = DrawingLayer(
            id = baseId,
            type = LayerType.RASTER,
            props = LayerProps(name = "레이어 1"),
            rasterBitmap = Bitmap.createBitmap(newWidthPx, newHeightPx, Bitmap.Config.ARGB_8888),
        )
        val initCmd = DocumentCommand.AddLayer(
            sequenceId = nextSequenceId++,
            timestampMs = System.currentTimeMillis(),
            layerId = baseId,
            layerType = LayerType.RASTER,
            props = LayerProps(name = "레이어 1"),
            insertIndex = 0,
        )
        val newHistory = AppendOnlyCommandLog<DocumentCommand>().apply { append(initCmd) }
        timelapseRecorder?.record(initCmd)
        synchronized(documentLock) {
            beforePreview = null
            commandHistory = newHistory
            documentExtras = emptyMap()
            _state.value = _state.value.copy(
                projectId = projectId,
                projectName = projectName,
                widthPx = newWidthPx,
                heightPx = newHeightPx,
                layers = listOf(baseLayer),
                activeLayerId = baseId,
                viewport = ViewportTransform(),
                canUndo = false,
                canRedo = false,
                undoDepth = 0,
                redoDepth = 0,
                isDirty = false,
                commandCount = commandHistory.size,
                revision = _state.value.revision + 1,
            )
        }
    }

    fun loadDocument(data: com.pashkite.artium.core.drawing.codec.ArtiumDocumentData) {
        history.clear()
        lastRasterChange = null
        copyAhead.clear()
        vectorCache.clear()
        val newHistory = AppendOnlyCommandLog<DocumentCommand>().apply { appendAll(data.commands) }
        nextSequenceId = (data.commands.maxOfOrNull { it.sequenceId } ?: 0L) + 1L

        val loadedLayers = if (data.layers.isNotEmpty()) {
            data.layers.map { layer ->
                if (layer.type == LayerType.VECTOR) {
                    layer.copy(vectorStrokes = VectorStrokeList.from(layer.vectorStrokes))
                } else layer
            }
        } else {
            listOf(
                DrawingLayer(
                    id = ArtiumId.newUuid(),
                    type = LayerType.RASTER,
                    props = LayerProps(name = "레이어 1"),
                    rasterBitmap = Bitmap.createBitmap(data.manifest.widthPx, data.manifest.heightPx, Bitmap.Config.ARGB_8888),
                ),
            )
        }

        synchronized(documentLock) {
            beforePreview = null
            commandHistory = newHistory
            documentExtras = data.extras
            _state.value = _state.value.copy(
                projectId = data.manifest.projectId,
                projectName = data.manifest.name,
                widthPx = data.manifest.widthPx,
                heightPx = data.manifest.heightPx,
                layers = loadedLayers,
                activeLayerId = loadedLayers.last().id,
                viewport = ViewportTransform(),
                canUndo = false,
                canRedo = false,
                undoDepth = 0,
                redoDepth = 0,
                isDirty = false,
                lastSavedAtMs = data.manifest.updatedAtMs,
                commandCount = commandHistory.size,
                revision = _state.value.revision + 1,
            )
        }
    }

    fun renderComposite(
        excludePrivateAndRef: Boolean = false,
        transparentBackground: Boolean = false,
    ): Bitmap {
        val s = _state.value
        vectorCache.retainOnly(s.layers.mapTo(HashSet()) { it.id })
        vectorCache.setActiveLayer(s.activeLayerId)
        val screen = !transparentBackground && !excludePrivateAndRef
        val top = s.layers.lastOrNull()?.id == s.activeLayerId
        if (screen && (!top || !LayerCompositor.canReuseBelowTop(s.layers))) vectorCache.dropBackdrop()
        return LayerCompositor.composite(
            widthPx = s.widthPx,
            heightPx = s.heightPx,
            layers = s.layers,
            backgroundColorArgb = if (transparentBackground) Color.TRANSPARENT else Color.WHITE,
            excludePrivateAndRef = excludePrivateAndRef,
            vectorCache = vectorCache,
            cacheBelowTop = screen && top,
        )
    }

    /**
     * Brings the picture in [live] up to date and returns it: the canvas as the screen shows it, the
     * same as [renderComposite] with its defaults. Unlike that, it changes the bitmap already shown and
     * redraws only the tiles that differ, when it can tell which (ADR-0027). The bitmap belongs to
     * [live] and changes with the next call or stroke; use [renderComposite] for a picture to keep.
     * Call it on the thread that draws. While a stroke is in progress nothing is changed.
     */
    fun renderScreen(live: com.pashkite.artium.core.drawing.layer.LiveStrokeComposite): Bitmap {
        val s = _state.value
        if (live.widthPx != s.widthPx || live.heightPx != s.heightPx) return renderComposite()
        if (live.isActive) return live.bitmap
        vectorCache.retainOnly(s.layers.mapTo(HashSet()) { it.id })
        vectorCache.setActiveLayer(s.activeLayerId)
        if (!live.refresh(s.layers, s.activeLayerId, vectorCache, lastRasterChange)) {
            live.show(renderComposite(), s.layers, s.activeLayerId, vectorCache)
        }
        // Only a document on screen gets the next stroke soon enough to be worth a spare copy.
        copyAhead.prepare(s.layers.firstOrNull { it.id == s.activeLayerId }?.let { if (s.editingMask) it.maskBitmap else it.rasterBitmap })
        return live.bitmap
    }

    /**
     * Starts showing a stroke in progress inside the active layer ([LiveStrokeComposite]), starting
     * from [current], the composite the view shows now. False if it cannot (e.g. a text layer).
     */
    fun beginLiveStroke(live: com.pashkite.artium.core.drawing.layer.LiveStrokeComposite, current: Bitmap): Boolean {
        val s = _state.value
        vectorCache.setActiveLayer(s.activeLayerId)
        return live.begin(
            layers = s.layers,
            activeLayerId = s.activeLayerId,
            current = current,
            vectorCache = vectorCache,
            onMask = s.editingMask,
        )
    }

    fun exportThumbnail(targetFile: File, maxDimPx: Int = 360) {
        targetFile.parentFile?.mkdirs()
        val full = renderComposite(excludePrivateAndRef = true, transparentBackground = false)
        val scale = minOf(maxDimPx.toFloat() / full.width, maxDimPx.toFloat() / full.height, 1f)
        val tw = (full.width * scale).toInt().coerceAtLeast(1)
        val th = (full.height * scale).toInt().coerceAtLeast(1)
        val thumb = if (tw != full.width || th != full.height) {
            Bitmap.createScaledBitmap(full, tw, th, true)
        } else {
            full
        }
        val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp.${System.nanoTime()}")
        try {
            java.io.FileOutputStream(tmp).use { fos ->
                thumb.compress(Bitmap.CompressFormat.PNG, 90, fos)
                fos.flush()
            }
            if (!tmp.renameTo(targetFile)) {
                tmp.copyTo(targetFile, overwrite = true)
                tmp.delete()
            }
        } finally {
            if (thumb !== full) thumb.recycle()
            full.recycle()
            if (tmp.exists()) tmp.delete()
        }
    }

    fun saveAtomic(
        targetFile: File,
        nowMs: Long = System.currentTimeMillis(),
        overrideProjectId: String? = null,
        overrideProjectName: String? = null,
        extrasRevision: Long? = null,
        markSaved: Boolean = true,
    ): Long {
        val snapshot = captureArtworkSnapshot()
        val s = snapshot.state
        val savedRevision = minOf(s.revision, extrasRevision ?: s.revision)
        val extrasSnapshot = snapshot.extras
        // Committed layers and the append-only log prefix belong to the same revision.
        val layersSnapshot = s.layers
        val commandsSnapshot = snapshot.commands
        val effectiveId = overrideProjectId ?: s.projectId
        val effectiveName = overrideProjectName ?: s.projectName
        val preview = LayerCompositor.composite(
            widthPx = s.widthPx,
            heightPx = s.heightPx,
            layers = layersSnapshot,
            backgroundColorArgb = Color.WHITE,
            excludePrivateAndRef = true,
            vectorCache = vectorCache,
        )
        try {
            val manifest = ArtiumArchiveManifest(
                projectId = effectiveId,
                name = effectiveName,
                widthPx = s.widthPx,
                heightPx = s.heightPx,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
                layerCount = layersSnapshot.size,
                commandCount = commandsSnapshot.size,
            )
            ArtiumDocumentCodec.saveAtomic(
                targetFile = targetFile,
                manifest = manifest,
                layers = layersSnapshot,
                commands = commandsSnapshot,
                previewBitmap = preview,
                extras = extrasSnapshot,
            )
            if (overrideProjectId == null && markSaved) {
                // CAS rather than overwriting an edit arriving between the read and the write.
                _state.update { latest ->
                    if (latest.projectId != s.projectId) latest else latest.copy(
                        isDirty = latest.revision != savedRevision,
                        lastSavedAtMs = nowMs,
                    )
                }
            }
            return savedRevision
        } finally {
            preview.recycle()
        }
    }

    /**
     * Creates a versioned recovery checkpoint (retains >=5 automatic checkpoints + unlimited manual pins, B07).
     */
    fun createCheckpoint(
        checkpointDir: File,
        label: String? = null,
        isManualPin: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): RecoveryCheckpoint {
        checkpointDir.mkdirs()
        val id = ArtiumId.newUuid()
        val file = File(checkpointDir, "checkpoint_${nowMs}_$id.artium")
        saveAtomic(file, nowMs, markSaved = false)
        val hash = sha256File(file)
        val cp = RecoveryCheckpoint(
            checkpointId = id,
            label = label ?: if (isManualPin) "수동 고정 시점" else "자동 복구 시점",
            file = file,
            sha256 = hash,
            createdAtMs = nowMs,
            isManualPin = isManualPin,
        )

        val current = _state.value
        val updated = (current.checkpoints + cp).toMutableList()
        val autoCheckpoints = updated.filterNot { it.isManualPin }
        if (autoCheckpoints.size > maxAutoCheckpoints) {
            val toPrune = autoCheckpoints.dropLast(maxAutoCheckpoints)
            toPrune.forEach { it.file.delete() }
            updated.removeAll(toPrune.toSet())
        }

        _state.update { latest ->
            if (latest.projectId != current.projectId) latest else latest.copy(checkpoints = updated.toList())
        }
        return cp
    }

    /**
     * Copy-on-restore from a recovery checkpoint without overwriting the current work (B07).
     */
    fun restoreCheckpointAsCopy(checkpoint: RecoveryCheckpoint, newProjectId: String = ArtiumId.newUuid()): DrawingEngineController {
        val loaded = ArtiumDocumentCodec.load(checkpoint.file)
        val restored = DrawingEngineController(
            projectId = newProjectId,
            projectName = "${loaded.manifest.name} (복구본)",
            widthPx = loaded.manifest.widthPx,
            heightPx = loaded.manifest.heightPx,
            maxUndoDepth = maxUndoDepth,
            maxAutoCheckpoints = maxAutoCheckpoints,
            maxUndoBytes = maxUndoBytes,
        )
        restored._state.value = restored._state.value.copy(
            layers = loaded.layers,
            activeLayerId = loaded.layers.lastOrNull()?.id.orEmpty(),
            isDirty = true,
            commandCount = loaded.commands.size,
            revision = 1L,
        )
        restored.commandHistory = AppendOnlyCommandLog<DocumentCommand>().apply { appendAll(loaded.commands) }
        restored.nextSequenceId = (loaded.commands.maxOfOrNull { it.sequenceId } ?: 0L) + 1L
        restored.documentExtras = loaded.extras
        return restored
    }

    fun exportTimelapseMp4(
        config: TimelapseExportConfig,
        outputFile: File,
        onProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): TimelapseExportResult {
        val snapshot = captureArtworkSnapshot()
        return TimelapseMp4Exporter.export(
            canvasWidthPx = snapshot.state.widthPx,
            canvasHeightPx = snapshot.state.heightPx,
            commands = snapshot.commands,
            config = config,
            outputFile = outputFile,
            onProgress = onProgress,
            isCancelled = isCancelled,
        )
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        /**
         * 256 MB of pixel patches. A typical stroke patch is its bounding box twice (before and after),
         * so this keeps the 200-step depth for ordinary drawing while capping worst-case growth.
         */
        const val DEFAULT_MAX_UNDO_BYTES: Long = 256L * 1024L * 1024L
    }
}

internal fun changeLines(layer: DrawingLayer, strokes: List<com.pashkite.artium.core.model.StrokeRecord>, removed: List<String>): DrawingLayer {
    val put = strokes.associateBy { it.strokeId }
    val old = layer.vectorStrokes.mapTo(HashSet()) { it.strokeId }
    val gone = removed.toSet()
    val next = layer.vectorStrokes.mapNotNull { if (it.strokeId in gone) null else put[it.strokeId] ?: it } + strokes.filter { it.strokeId !in old }
    return layer.copy(vectorStrokes = VectorStrokeList.rebuild(layer.vectorStrokes, next.map { if (it.isVector) it else it.copy(isVector = true) }))
}

private fun contentOf(t: com.pashkite.artium.core.model.TextSpec) = com.pashkite.artium.core.drawing.layer.TextLayerContent(
    text = t.text, position = t.position, fontSizePx = t.fontSizePx, colorArgb = t.colorArgb, bold = t.bold, look = t.look,
)
