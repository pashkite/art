package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AcquisitionMode {
    BUNDLED,
    IMPORTED_FILE,
    API_DOWNLOAD,
    LINK,
}

@Serializable
enum class RightsStatus {
    VERIFIED_REUSABLE,
    USER_OWNED,
    LINK_ONLY,
    UNVERIFIED,
}

@Serializable
data class Asset(
    val id: String,
    val title: String,
    val provider: String,
    val category: String,
    val acquisitionMode: AcquisitionMode,
    val rightsStatus: RightsStatus,
    val licenseName: String,
    val licenseUrl: String? = null,
    val author: String? = null,
    val canonicalUrl: String? = null,
    val localPath: String? = null,
    val thumbnailPath: String? = null,
    val sha256: String? = null,
    val mimeType: String? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val isClothedSafe: Boolean = true,
    val isFavorite: Boolean = false,
    val tags: List<String> = emptyList(),
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Serializable
data class AssetCollection(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
