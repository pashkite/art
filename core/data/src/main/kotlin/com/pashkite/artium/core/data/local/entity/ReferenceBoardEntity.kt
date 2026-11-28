package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "reference_boards",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedProjectId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["linkedProjectId"]),
        Index(value = ["updatedAtMs"]),
    ],
)
data class ReferenceBoardEntity(
    @PrimaryKey val id: String,
    val name: String,
    val linkedProjectId: String?,
    val itemsJson: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
