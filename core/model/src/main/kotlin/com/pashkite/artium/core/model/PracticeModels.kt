package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SessionType {
    CROQUIS_STANDARD,
    CROQUIS_CLASS,
    COPY_STUDY_SPLIT,
    COPY_STUDY_OVERLAY,
    COPY_STUDY_TRACING,
    PERSPECTIVE_DRILL,
    COLOR_VALUE_DRILL,
    PAPER_SKETCH,
}

@Serializable
enum class SessionStatus {
    IN_PROGRESS,
    PAUSED,
    COMPLETED,
    ABANDONED,
}

@Serializable
data class PracticeSession(
    val id: String,
    val type: SessionType,
    val status: SessionStatus,
    val title: String,
    val configJson: String = "{}",
    val currentItemIndex: Int = 0,
    val elapsedMillis: Long = 0L,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
)

@Serializable
data class PracticeSessionItem(
    val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val assetId: String? = null,
    val projectId: String? = null,
    val targetDurationSeconds: Int,
    val actualDurationSeconds: Int = 0,
    val isTracing: Boolean = false,
    val completed: Boolean = false,
    val completedAtMs: Long? = null,
)
