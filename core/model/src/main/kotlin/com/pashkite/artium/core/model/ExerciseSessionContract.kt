package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ExerciseKind {
    GUIDED,
    INDEPENDENT,
}

@Serializable
enum class GuideLevel {
    FULL,
    KEY_POINTS,
    NONE,
}

@Serializable
enum class EvaluationPolicy {
    OBJECTIVE,
    RUBRIC_ONLY,
}

@Serializable
data class ExerciseSessionContract(
    val lessonId: String,
    val exerciseId: String,
    val kind: ExerciseKind,
    val guideLevel: GuideLevel,
    val guideSpecJson: String,
    val referenceAssetIds: List<String> = emptyList(),
    val demoStrokeAssetId: String? = null,
    val evaluationPolicy: EvaluationPolicy,
)
