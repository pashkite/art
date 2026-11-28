package com.pashkite.artium.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "lessons",
    indices = [
        Index(value = ["trackId"]),
        Index(value = ["trackId", "orderIndex"]),
        Index(value = ["searchText"]),
    ],
)
data class LessonEntity(
    @PrimaryKey val id: String,
    val trackId: String,
    val orderIndex: Int,
    val title: String,
    val summary: String,
    val difficulty: String,
    val estimatedMinutes: Int,
    val skillIdsJson: String,
    val prerequisiteLessonIdsJson: String,
    val theoryMarkdown: String,
    val whyItMatters: String,
    val reviewPrompt: String,
    val stepDiagramAssetIdsJson: String,
    val mistakeDiagramAssetIdsJson: String,
    val demoStrokeAssetId: String?,
    val tagsJson: String,
    val searchText: String,
)
