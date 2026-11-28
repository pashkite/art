package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class FeedbackDecision {
    PENDING,
    ACCEPTED,
    DISMISSED,
}

@Serializable
data class Feedback(
    val id: String,
    val attemptId: String? = null,
    val provider: String, // "local" or external AI provider ID
    val summary: String,
    val payloadJson: String,
    val decision: FeedbackDecision = FeedbackDecision.PENDING,
    val isAiGenerated: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
