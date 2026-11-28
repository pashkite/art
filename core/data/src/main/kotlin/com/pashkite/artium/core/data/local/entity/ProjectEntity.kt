package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "projects",
    indices = [
        Index(value = ["deletedAtMs"]),
        Index(value = ["updatedAtMs"]),
        Index(value = ["tagsText"]),
        Index(value = ["name"]),
    ],
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    val filePath: String,
    val thumbnailPath: String?,
    val timelapseEnabled: Boolean,
    val timelapseLogPath: String?,
    val tagsJson: String,
    val tagsText: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val deletedAtMs: Long?,
)
