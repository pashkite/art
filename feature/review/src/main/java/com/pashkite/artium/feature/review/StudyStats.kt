package com.pashkite.artium.feature.review

import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StudyEventType
import java.time.LocalDate

/** Figures for the records screen, computed only from recorded study events (nothing estimated). */
object StudyStats {
    /** Minutes per day for the [days] days ending on [today], oldest first. */
    fun minutesPerDay(events: List<StudyEvent>, today: LocalDate, days: Int = 14): List<Pair<LocalDate, Int>> {
        val byDay = events.groupBy { it.localDateKey }.mapValues { (_, v) -> v.sumOf { it.durationSeconds } }
        return (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            d to ((byDay[d.toString()] ?: 0) + 30) / 60
        }
    }

    /** Consecutive days with any study, ending today (or yesterday, if today has nothing yet). */
    fun streakDays(events: List<StudyEvent>, today: LocalDate): Int {
        val days = events.mapNotNull { runCatching { LocalDate.parse(it.localDateKey) }.getOrNull() }.toSet()
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    fun labelKo(type: StudyEventType): String = when (type) {
        StudyEventType.LESSON_VIEWED -> "단원 학습"
        StudyEventType.EXERCISE_COMPLETED -> "연습 과제"
        StudyEventType.CROQUIS_SESSION -> "크로키"
        StudyEventType.COPY_STUDY -> "모작"
        StudyEventType.FREE_DRAWING -> "자유 그리기"
        StudyEventType.CRITIQUE_REVIEW -> "자가 점검"
        StudyEventType.DIAGNOSIS -> "실력 확인"
    }
}
