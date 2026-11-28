package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "skill_progress",
    foreignKeys = [
        ForeignKey(
            entity = SkillEntity::class,
            parentColumns = ["id"],
            childColumns = ["skillId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["reviewDueAtMs"]),
        Index(value = ["level"]),
    ],
)
data class SkillProgressEntity(
    @PrimaryKey val skillId: String,
    val level: String,
    val attemptCount: Int,
    val lastPracticedAtMs: Long?,
    val reviewDueAtMs: Long?,
    val intervalDays: Int,
    val updatedAtMs: Long,
)
