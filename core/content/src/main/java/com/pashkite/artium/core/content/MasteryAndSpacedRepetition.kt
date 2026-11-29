package com.pashkite.artium.core.content

import com.pashkite.artium.core.model.MasteryLevel
import com.pashkite.artium.core.model.SkillProgress

/**
 * 5-level mastery progression and 1/3/7/14-day spaced repetition scheduler (PRODUCT_SPEC §19, §21-22; B01, B05).
 * Explicitly implements ZERO streak-break penalty: missing days only schedules a gentle review,
 * never resets mastery or penalizes the learner.
 */
object MasteryScheduler {
    private val INTERVAL_LADDER_DAYS = listOf(1, 3, 7, 14)
    private const val DAY_MS = 86_400_000L

    fun onLessonViewed(existing: SkillProgress?, skillId: String, nowMs: Long): SkillProgress {
        if (existing == null || existing.level == MasteryLevel.UNLEARNED) {
            return SkillProgress(
                skillId = skillId,
                level = MasteryLevel.EXPOSED,
                attemptCount = existing?.attemptCount ?: 0,
                lastPracticedAtMs = existing?.lastPracticedAtMs,
                reviewDueAtMs = nowMs + DAY_MS,
                intervalDays = 1,
                updatedAtMs = nowMs,
            )
        }
        return existing.copy(updatedAtMs = nowMs)
    }

    fun onExerciseCompleted(
        existing: SkillProgress?,
        skillId: String,
        objectiveScore: Int?, // null for RUBRIC_ONLY -> counts as successful practice completion
        nowMs: Long,
    ): SkillProgress {
        val prevAttempts = existing?.attemptCount ?: 0
        val newAttempts = prevAttempts + 1
        val passed = objectiveScore == null || objectiveScore >= 70

        val currentIntervalIdx = INTERVAL_LADDER_DAYS.indexOf(existing?.intervalDays ?: 1).coerceAtLeast(0)
        val nextIntervalIdx = if (passed) {
            (currentIntervalIdx + 1).coerceAtMost(INTERVAL_LADDER_DAYS.lastIndex)
        } else {
            0 // revisit next day without punitive reset
        }
        val nextIntervalDays = INTERVAL_LADDER_DAYS[nextIntervalIdx]

        val nextLevel = when {
            passed && newAttempts >= 2 -> MasteryLevel.PROFICIENT
            else -> MasteryLevel.PRACTICING
        }

        return SkillProgress(
            skillId = skillId,
            level = nextLevel,
            attemptCount = newAttempts,
            lastPracticedAtMs = nowMs,
            reviewDueAtMs = nowMs + nextIntervalDays * DAY_MS,
            intervalDays = nextIntervalDays,
            updatedAtMs = nowMs,
        )
    }

    fun resolveEffectiveLevel(progress: SkillProgress, nowMs: Long): MasteryLevel {
        val due = progress.reviewDueAtMs ?: return progress.level
        return if (progress.level == MasteryLevel.PROFICIENT && nowMs >= due) {
            MasteryLevel.REVIEW_DUE
        } else {
            progress.level
        }
    }
}
