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

/**
 * Unified 16-command Document Command Journal shared across Undo/Redo, Auto-Save,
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
