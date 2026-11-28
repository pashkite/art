package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "feedbacks",
    foreignKeys = [
        ForeignKey(
            entity = AttemptEntity::class,
            parentColumns = ["id"],
            childColumns = ["attemptId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["attemptId"]),
        Index(value = ["provider"]),
        Index(value = ["createdAtMs"]),
    ],
)
data class FeedbackEntity(
    @PrimaryKey val id: String,
    val attemptId: String?,
    val provider: String,
    val summary: String,
    val payloadJson: String,
    val decision: String,
    val isAiGenerated: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
