package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Project(
    val id: String,
    val name: String,
    val type: ProjectType,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int = 300,
    val filePath: String,
    val thumbnailPath: String? = null,
    val timelapseEnabled: Boolean = false,
    val timelapseLogPath: String? = null,
    val tags: List<String> = emptyList(),
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long? = null,
) {
    val isTrashed: Boolean get() = deletedAtMs != null
}
