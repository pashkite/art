package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LayerType {
    RASTER,
    VECTOR,
    REFERENCE,
    TEXT,
    GROUP,

    /** Has no picture of its own: it changes the colours of the layers below (ADR-0036). */
    ADJUSTMENT,

    /** Screentone, focus or speed lines from settings (ADR-0037). */
    TONE,

    /** Comic panels (ADR-0037). */
    PANELS,
}

@Serializable
enum class BlendModeType {
    NORMAL,
    MULTIPLY,
    SCREEN,
    OVERLAY,
    ADD,
    DARKEN,
    COLOR_BURN,
    LIGHTEN,
    COLOR_DODGE,
    SOFT_LIGHT,
    HARD_LIGHT,
    DIFFERENCE,
    EXCLUSION,
    HUE,
    SATURATION,
    COLOR,
    LUMINOSITY,
}

@Serializable
data class LayerProps(
    val name: String,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: BlendModeType = BlendModeType.NORMAL,
    val alphaLock: Boolean = false,
    val clippingMask: Boolean = false,
    val hasLayerMask: Boolean = false,
    val isReferenceLayer: Boolean = false,
    val isLocked: Boolean = false,
    val parentGroupId: String? = null,
    /** Only for an adjustment layer. */
    val adjustment: Adjustment? = null,
    /** Only for a tone layer. */
    val tone: ToneSpec? = null,
    /** Only for a panel layer. */
    val panels: PanelSpec? = null,
) {
    init {
        require(opacity in 0f..1f) { "Layer opacity must be in 0f..1f, got $opacity" }
    }
}

@Serializable
enum class ProjectType {
    FREE_DRAWING,
    LEARNING_EXERCISE,
    CROQUIS,
    COPY_STUDY,
    SKETCHBOARD,
    WEBTOON,
    ANIMATION,
}
