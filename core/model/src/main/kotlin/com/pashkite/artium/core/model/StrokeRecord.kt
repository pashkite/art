package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class StylusToolType {
    STYLUS,
    ERASER,
    FINGER,
    MOUSE,
    UNKNOWN,
}

@Serializable
data class RawStylusPoint(
    val x: Float,
    val y: Float,
    val t: Long,
    val pressure: Float,
    val tilt: Float,
    val orientation: Float,
    val toolType: StylusToolType,
    val pressureSupported: Boolean = true,
    val tiltSupported: Boolean = true,
    val orientationSupported: Boolean = true,
)

@Serializable
enum class BrushType {
    PENCIL,
    INK_PEN,
    ROUND_BRUSH,
    MARKER,
    AIRBRUSH,
    TEXTURE,
    WATERCOLOR_STYLE,
    OIL_STYLE,
    SMUDGE,
    ERASER_STROKE,
    ERASER_PARTIAL,
    ERASER_INTERSECTION,
}

@Serializable
data class StrokeStyle(
    val brushId: String,
    val brushType: BrushType,
    val brushVersion: Int = 1,
    val colorArgb: Long,
    val sizePx: Float,
    val opacity: Float = 1f,
    val stabilization: Int = 0,
    val pressureSensitivity: Float = 1f,
    val isEraser: Boolean = false,
    /**
     * Brush settings in effect for this stroke, so a stroke re-renders the same after the user
     * changes the brush or deletes a custom brush. Null = the built-in brush's value (older strokes).
     */
    val baseBrushId: String? = null,
    val spacingRatio: Float? = null,
    val pressureSizeInfluence: Float? = null,
    val pressureOpacityInfluence: Float? = null,
    val pressureGamma: Float? = null,
    val tiltWidthInfluence: Float? = null,
    /** Settings of the mark-by-mark engine; null = the earlier engine (older strokes, pencils). */
    val tip: BrushTip? = null,
    val wetness: Float? = null,
) {
    init {
        require(stabilization in 0..100) { "stabilization must be in 0..100, got $stabilization" }
        require(opacity in 0f..1f) { "opacity must be in 0f..1f, got $opacity" }
        require(sizePx > 0f) { "sizePx must be > 0, got $sizePx" }
    }
}

/**
 * Dual stroke record preserving raw stylus telemetry ([rawPoints]) independently from
 * stabilized/auto-corrected/vector-edited [renderedPoints].
 */
@Serializable
data class StrokeRecord(
    val strokeId: String,
    val layerId: String,
    val rawPoints: List<RawStylusPoint>,
    val renderedPoints: List<Vec2>,
    val style: StrokeStyle,
    val isAutoCorrected: Boolean = false,
    val isVector: Boolean = false,
    val vectorWidths: List<Float> = emptyList(),
    val createdAtMs: Long,
    /** Selection the stroke was drawn in; it is only ever painted inside (empty = no limit). */
    val clipPolygon: List<Vec2> = emptyList(),
)
