package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class MasteryLevel(val rank: Int) {
    UNLEARNED(0),
    EXPOSED(1),
    PRACTICING(2),
    PROFICIENT(3),
    REVIEW_DUE(4),
}

@Serializable
enum class StudyEventType {
    LESSON_VIEWED,
    EXERCISE_COMPLETED,
    CROQUIS_SESSION,
    COPY_STUDY,
    FREE_DRAWING,
    CRITIQUE_REVIEW,
    DIAGNOSIS,
}

@Serializable
data class Lesson(
    val id: String,
    val trackId: String,
    val orderIndex: Int,
    val title: String,
    val summary: String,
    val difficulty: LessonDifficulty,
    val estimatedMinutes: Int,
    val skillIds: List<String>,
    val prerequisiteLessonIds: List<String> = emptyList(),
    val theoryMarkdown: String,
    val whyItMatters: String,
    val reviewPrompt: String,
    val stepDiagramAssetIds: List<String> = emptyList(),
    val mistakeDiagramAssetIds: List<String> = emptyList(),
    val demoStrokeAssetId: String? = null,
    val tags: List<String> = emptyList(),
)

@Serializable
data class Skill(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
)

@Serializable
data class Exercise(
    val id: String,
    val lessonId: String,
    val kind: ExerciseKind,
    val title: String,
    val instructions: String,
    val defaultGuideLevel: GuideLevel,
    val guideSpecJson: String,
    val referenceAssetIds: List<String> = emptyList(),
    val demoStrokeAssetId: String? = null,
    val evaluationPolicy: EvaluationPolicy,
    val targetSkillIds: List<String> = emptyList(),
)

@Serializable
data class Attempt(
    val id: String,
    val exerciseId: String,
    val projectId: String? = null,
    val guideLevelUsed: GuideLevel,
    val durationSeconds: Int,
    val objectiveScore: Int? = null,
    val rubricJson: String? = null,
    val algorithmVersion: String? = null,
    val flags: List<String> = emptyList(),
    val createdAtMs: Long,
)

@Serializable
data class SkillProgress(
    val skillId: String,
    val level: MasteryLevel,
    val attemptCount: Int = 0,
    val lastPracticedAtMs: Long? = null,
    val reviewDueAtMs: Long? = null,
    val intervalDays: Int = 1,
    val updatedAtMs: Long,
)

@Serializable
data class StudyEvent(
    val id: String,
    val type: StudyEventType,
    val relatedId: String? = null,
    val durationSeconds: Int,
    val timestampMs: Long,
    val localDateKey: String,
    val notes: String? = null,
)
