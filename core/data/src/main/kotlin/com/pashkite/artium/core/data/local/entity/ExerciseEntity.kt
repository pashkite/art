package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "exercises",
    foreignKeys = [
        ForeignKey(
            entity = LessonEntity::class,
            parentColumns = ["id"],
            childColumns = ["lessonId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["lessonId"]),
        Index(value = ["kind"]),
    ],
)
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val lessonId: String,
    val kind: String,
    val title: String,
    val instructions: String,
    val defaultGuideLevel: String,
    val guideSpecJson: String,
    val referenceAssetIdsJson: String,
    val demoStrokeAssetId: String?,
    val evaluationPolicy: String,
    val targetSkillIdsJson: String,
)
