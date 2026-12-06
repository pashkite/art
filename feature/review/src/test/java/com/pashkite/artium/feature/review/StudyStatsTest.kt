package com.pashkite.artium.feature.review

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StudyEventType
import org.junit.Test
import java.time.LocalDate

class StudyStatsTest {
    private val today = LocalDate.of(2026, 12, 2)

    private fun ev(day: String, sec: Int) = StudyEvent(
        id = "$day-$sec", type = StudyEventType.CROQUIS_SESSION, durationSeconds = sec, timestampMs = 0L, localDateKey = day,
    )

    @Test
    fun minutesPerDay_sumsEachDay_andFillsGapsWithZero() {
        val r = StudyStats.minutesPerDay(listOf(ev("2026-12-02", 600), ev("2026-12-02", 300), ev("2026-11-30", 120)), today, days = 3)
        assertThat(r.map { it.first.toString() }).containsExactly("2026-11-30", "2026-12-01", "2026-12-02").inOrder()
        assertThat(r.map { it.second }).containsExactly(2, 0, 15).inOrder()
    }

    @Test
    fun streak_countsBackFromTodayOrYesterday() {
        val e = listOf(ev("2026-12-01", 60), ev("2026-11-30", 60), ev("2026-11-28", 60))
        assertThat(StudyStats.streakDays(e, today)).isEqualTo(2)
        assertThat(StudyStats.streakDays(e + ev("2026-12-02", 60), today)).isEqualTo(3)
        assertThat(StudyStats.streakDays(listOf(ev("2026-11-20", 60)), today)).isEqualTo(0)
    }
}
