package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "assets",
    indices = [
        Index(value = ["tagsText"]),
        Index(value = ["searchText"]),
        Index(value = ["canonicalUrl"]),
        Index(value = ["sha256"]),
        Index(value = ["provider"]),
        Index(value = ["category"]),
        Index(value = ["rightsStatus"]),
    ],
)
data class AssetEntity(
    @PrimaryKey val id: String,
    val title: String,
    val provider: String,
    val category: String,
    val acquisitionMode: String,
    val rightsStatus: String,
    val licenseName: String,
    val licenseUrl: String?,
    val author: String?,
    val canonicalUrl: String?,
    val localPath: String?,
    val thumbnailPath: String?,
    val sha256: String?,
    val mimeType: String?,
    val widthPx: Int?,
    val heightPx: Int?,
    val isClothedSafe: Boolean,
    val isFavorite: Boolean,
    val tagsJson: String,
    val tagsText: String,
    val searchText: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
