package com.pashkite.artium.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EraseMode {
    WHOLE,
    PARTIAL,
    INTERSECTION,
}

@Serializable
enum class FillReferenceMode {
    ACTIVE_LAYER,
    REFERENCE_LAYER,
    VISIBLE_LAYERS,
}

@Serializable
enum class LayerFilterType {
    GAUSSIAN_BLUR,
    SHARPEN,
    NOISE,
    MOSAIC,
    GRAYSCALE,
    INVERT,

    /** Makes pixels transparent (with a selection: erase the selected area). */
    CLEAR,
}

/** Text of a text layer (the drawing module renders it). */
@Serializable
data class TextSpec(
    val text: String,
    val position: Vec2,
    val fontSizePx: Float,
    val colorArgb: Long,
    val bold: Boolean = false,
    val look: TextLook? = null,
)

/**
 * Unified Document Command Journal shared across Undo/Redo, Auto-Save,
 * Crash Recovery, and Edit-Log Timelapse (STUDIO_SPEC T02).
 */
@Serializable
sealed interface DocumentCommand {
    val sequenceId: Long
    val timestampMs: Long
    val brushVersion: Int
    val prngSeed: Long
    val layerId: String
    val isPrivateOrReference: Boolean

    @Serializable
    @SerialName("add_stroke")
    data class AddStroke(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val stroke: StrokeRecord,
        /** Mirrored copies from a symmetry guide; drawn by the same command so one undo removes all. */
        val extraStrokes: List<StrokeRecord> = emptyList(),
        /** Lasso selection the stroke is confined to on raster layers (empty = no limit). */
        val clipPolygon: List<Vec2> = emptyList(),
        /** Painted on the layer's mask: a brush shows, an eraser hides. */
        val onMask: Boolean = false,
    ) : DocumentCommand

    @Serializable
    @SerialName("erase_stroke")
    data class EraseStroke(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val targetStrokeId: String? = null,
        val eraseMode: EraseMode,
        val eraserPath: List<Vec2>,
        val eraserRadiusPx: Float,
        val resultingSegments: List<StrokeRecord> = emptyList(),
    ) : DocumentCommand

    /** Lines in [strokes] take the place of those with the same id; new ones go on top. [removed] go away. */
    @Serializable
    @SerialName("change_lines")
    data class ChangeLines(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val strokes: List<StrokeRecord> = emptyList(),
        val removed: List<String> = emptyList(),
    ) : DocumentCommand

    @Serializable
    @SerialName("edit_vector_control_point")
    data class EditVectorControlPoint(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val strokeId: String,
        val pointIndex: Int,
        val newPosition: Vec2,
        val newWidth: Float? = null,
        val newColorArgb: Long? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("flood_fill")
    data class FloodFill(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val seedPoint: Vec2,
        val colorArgb: Long,
        val tolerance: Int,
        val gapClosePx: Int,
        val expandPx: Int,
        val referenceMode: FillReferenceMode,
        val lassoPolygon: List<Vec2> = emptyList(),
        val affectedTileHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("add_layer")
    data class AddLayer(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val layerType: LayerType,
        val props: LayerProps,
        val insertIndex: Int,
        /** What a new text layer says, and the mask the layer starts with, so that one undo takes all of it away. */
        val text: TextSpec? = null,
        val mask: MaskAction? = null,
        val maskPolygon: List<Vec2> = emptyList(),
    ) : DocumentCommand

    @Serializable
    @SerialName("delete_layer")
    data class DeleteLayer(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val deletedLayerSnapshotHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("reorder_layer")
    data class ReorderLayer(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val fromIndex: Int,
        val toIndex: Int,
        val newParentGroupId: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("update_layer_props")
    data class UpdateLayerProps(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val props: LayerProps,
    ) : DocumentCommand

    @Serializable
    @SerialName("merge_layers")
    data class MergeLayers(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val sourceLayerIds: List<String>,
        val targetLayerId: String,
        val mergedTileHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("transform_selection")
    data class TransformSelection(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val selectionPolygon: List<Vec2>,
        val matrix: Matrix2D,
        val cropBounds: RectFModel? = null,
        val affectedTileHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("liquify_push")
    data class LiquifyPush(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val points: List<Vec2>,
        val radiusPx: Float,
        val strength: Float,
        val affectedTileHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("mesh_warp")
    data class MeshWarp(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val gridCols: Int,
        val gridRows: Int,
        val controlPoints: List<Vec2>,
        /** Left, top, right, bottom of what is bent; empty = the whole layer, in straight pieces, as in older documents. */
        val area: List<Int> = emptyList(),
        val selectionPolygon: List<Vec2> = emptyList(),
        val affectedTileHash: String? = null,
    ) : DocumentCommand

    @Serializable
    @SerialName("color_adjust")
    data class ColorAdjust(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val hueDelta: Float,
        val saturationDelta: Float,
        val brightnessDelta: Float,
        val levelsBlack: Float = 0f,
        val levelsMid: Float = 0.5f,
        val levelsWhite: Float = 1f,
        val useSelectionMask: Boolean = false,
    ) : DocumentCommand

    @Serializable
    @SerialName("layer_mask")
    data class LayerMask(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val action: MaskAction,
        val selectionPolygon: List<Vec2> = emptyList(),
    ) : DocumentCommand

    /** Changes the colours of a layer's own pixels. */
    @Serializable
    @SerialName("apply_adjustment")
    data class ApplyAdjustment(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val adjustment: Adjustment,
        val selectionPolygon: List<Vec2> = emptyList(),
    ) : DocumentCommand

    /** Copies a layer (pixels, vector strokes, text, props) to a new layer at [insertIndex]. */
    @Serializable
    @SerialName("duplicate_layer")
    data class DuplicateLayer(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val newLayerId: String,
        val newName: String,
        val insertIndex: Int,
    ) : DocumentCommand

    /** Erases everything on a layer (pixels and vector strokes); the layer itself stays. */
    @Serializable
    @SerialName("clear_layer")
    data class ClearLayer(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
    ) : DocumentCommand

    /**
     * Adds a new raster layer [layerId] holding an imported picture, drawn with [matrix]
     * (picture pixels -> document). The PNG travels with the command so replay and timelapse work.
     */
    @Serializable
    @SerialName("place_image")
    data class PlaceImage(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val name: String,
        val pngBase64: String,
        val matrix: Matrix2D,
        val insertIndex: Int,
        val asReferenceLayer: Boolean = false,
    ) : DocumentCommand

    /** Image filter on one layer, optionally limited to a lasso selection. */
    @Serializable
    @SerialName("apply_filter")
    data class ApplyFilter(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val filter: LayerFilterType,
        /** Strength: blur radius / sharpen amount / noise amount (0..1) / mosaic cell size; unused otherwise. */
        val amount: Float,
        val selectionPolygon: List<Vec2> = emptyList(),
    ) : DocumentCommand

    /** Linear or radial two-colour gradient painted over a layer (respecting alpha lock), optionally in a selection. */
    @Serializable
    @SerialName("fill_gradient")
    data class FillGradient(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val start: Vec2,
        val end: Vec2,
        val startColorArgb: Long,
        val endColorArgb: Long,
        val radial: Boolean = false,
        val selectionPolygon: List<Vec2> = emptyList(),
    ) : DocumentCommand

    /** Sets the text of a text layer. */
    @Serializable
    @SerialName("set_text")
    data class SetText(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val text: TextSpec,
    ) : DocumentCommand

    @Serializable
    @SerialName("checkpoint_marker")
    data class CheckpointMarker(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val checkpointId: String,
        val label: String? = null,
        val isManualPin: Boolean = false,
        val snapshotPath: String,
        val snapshotSha256: String,
        val excludesPrivateOrReference: Boolean = true,
    ) : DocumentCommand

    @Serializable
    @SerialName("undo_marker")
    data class UndoMarker(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val targetSequenceId: Long,
    ) : DocumentCommand

    @Serializable
    @SerialName("redo_marker")
    data class RedoMarker(
        override val sequenceId: Long,
        override val timestampMs: Long,
        override val brushVersion: Int = 1,
        override val prngSeed: Long = 0L,
        override val layerId: String,
        override val isPrivateOrReference: Boolean = false,
        val targetSequenceId: Long,
    ) : DocumentCommand
}
