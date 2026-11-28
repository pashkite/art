package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LayerType {
    RASTER,
    VECTOR,
    REFERENCE,
    TEXT,
    GROUP,
}

@Serializable
enum class BlendModeType {
    NORMAL,
    MULTIPLY,
    SCREEN,
    OVERLAY,
    ADD,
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
