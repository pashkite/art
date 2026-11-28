package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class LessonDifficulty {
    BEGINNER,
    PRACTICE,
    APPLIED,
}

object ArtiumId {
    val TRACK_IDS: List<String> = listOf(
        "F01", "F02", "F03", "F04", "F05", "F06", "F07",
        "H01", "H02", "H03", "H04", "H05",
        "S01", "S02", "S03",
        "A01", "A02", "A03", "A04", "A05",
    )

    val LESSON_ID_REGEX: Regex = Regex("^(F0[1-7]|H0[1-5]|S0[1-3]|A0[1-5])-(0[1-9]|1[0-5])$")
    val EXERCISE_ID_REGEX: Regex = Regex("^(F0[1-7]|H0[1-5]|S0[1-3]|A0[1-5])-(0[1-9]|1[0-5])-(G|I)$")

    fun newUuid(): String = UUID.randomUUID().toString()

    fun isValidUuid(value: String): Boolean = runCatching {
        UUID.fromString(value)
        true
    }.getOrDefault(false)

    fun isValidTrackId(value: String): Boolean = value in TRACK_IDS

    fun isValidLessonId(value: String): Boolean = LESSON_ID_REGEX.matches(value)

    fun isValidExerciseId(value: String): Boolean = EXERCISE_ID_REGEX.matches(value)

    fun trackIdFromLessonId(lessonId: String): String {
        require(isValidLessonId(lessonId)) { "Invalid lessonId: $lessonId" }
        return lessonId.substringBefore('-')
    }

    fun orderIndexFromLessonId(lessonId: String): Int {
        require(isValidLessonId(lessonId)) { "Invalid lessonId: $lessonId" }
        return lessonId.substringAfter('-').toInt()
    }

    fun difficultyForLessonId(lessonId: String): LessonDifficulty {
        val order = orderIndexFromLessonId(lessonId)
        return when (order) {
            in 1..5 -> LessonDifficulty.BEGINNER
            in 6..10 -> LessonDifficulty.PRACTICE
            in 11..15 -> LessonDifficulty.APPLIED
            else -> error("Unreachable lesson order: $order")
        }
    }

    fun guidedExerciseId(lessonId: String): String {
        require(isValidLessonId(lessonId)) { "Invalid lessonId: $lessonId" }
        return "$lessonId-G"
    }

    fun independentExerciseId(lessonId: String): String {
        require(isValidLessonId(lessonId)) { "Invalid lessonId: $lessonId" }
        return "$lessonId-I"
    }
}
