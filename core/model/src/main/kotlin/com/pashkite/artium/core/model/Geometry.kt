package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Vec2(
    val x: Float,
    val y: Float,
)

@Serializable
data class RectFModel(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * 3x3 affine/projective 2D transformation matrix stored in row-major order (9 elements).
 */
@Serializable
data class Matrix2D(
    val values: List<Float> = listOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f,
    ),
) {
    init {
        require(values.size == 9) { "Matrix2D requires exactly 9 values, got ${values.size}" }
    }

    companion object {
        val IDENTITY = Matrix2D()
    }
}
