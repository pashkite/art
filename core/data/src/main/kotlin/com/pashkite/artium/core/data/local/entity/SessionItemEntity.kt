package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "session_items",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["assetId"]),
        Index(value = ["projectId"]),
    ],
)
data class SessionItemEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val assetId: String?,
    val projectId: String?,
    val targetDurationSeconds: Int,
    val actualDurationSeconds: Int,
    val isTracing: Boolean,
    val completed: Boolean,
    val completedAtMs: Long?,
)
