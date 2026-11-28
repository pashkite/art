package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "study_events",
    indices = [
        Index(value = ["timestampMs"]),
        Index(value = ["localDateKey"]),
        Index(value = ["type"]),
    ],
)
data class StudyEventEntity(
    @PrimaryKey val id: String,
    val type: String,
    val relatedId: String?,
    val durationSeconds: Int,
    val timestampMs: Long,
    val localDateKey: String,
    val notes: String?,
)
