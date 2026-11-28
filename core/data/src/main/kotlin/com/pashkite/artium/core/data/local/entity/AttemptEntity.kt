package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "attempts",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["exerciseId"]),
        Index(value = ["projectId"]),
        Index(value = ["createdAtMs"]),
    ],
)
data class AttemptEntity(
    @PrimaryKey val id: String,
    val exerciseId: String,
    val projectId: String?,
    val guideLevelUsed: String,
    val durationSeconds: Int,
    val objectiveScore: Int?,
    val rubricJson: String?,
    val algorithmVersion: String?,
    val flagsJson: String,
    val createdAtMs: Long,
)
