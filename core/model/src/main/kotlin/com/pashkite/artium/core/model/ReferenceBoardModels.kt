package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReferenceBoardItemType {
    IMAGE_ASSET,
    NOTE,
    LINK,
}

@Serializable
data class ReferenceBoardItem(
    val itemId: String,
    val type: ReferenceBoardItemType,
    val assetId: String? = null,
    val text: String? = null,
    val url: String? = null,
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val grayscale: Boolean = false,
    val zIndex: Int = 0,
    val sourceAttribution: String? = null,
    val licenseName: String? = null,
)

@Serializable
data class ReferenceBoard(
    val id: String,
    val name: String,
    val linkedProjectId: String? = null,
    val items: List<ReferenceBoardItem> = emptyList(),
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
