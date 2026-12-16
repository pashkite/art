package com.pashkite.artium.core.drawing

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed
import org.junit.Test

class TimelapseSpeedTest {
    @Test
    fun drawingTime_capsLongBreaks() {
        // 4 edits a second apart, then a 10-minute break, then 2 more edits a second apart.
        val t = listOf(0L, 1_000L, 2_000L, 3_000L, 603_000L, 604_000L)
        assertThat(TimelapseSpeed.activeDrawingMs(t)).isEqualTo(3_000L + TimelapseSpeed.IDLE_CAP_MS + 1_000L)
        assertThat(TimelapseSpeed.activeDrawingMs(t.reversed())).isEqualTo(TimelapseSpeed.activeDrawingMs(t))
        assertThat(TimelapseSpeed.activeDrawingMs(listOf(5L))).isEqualTo(0L)
    }

    @Test
    fun speed_setsTheVideoLength_withinTheExporterRange() {
        val twentyMinutes = 20 * 60_000L
        assertThat(TimelapseSpeed.durationSeconds(twentyMinutes, null)).isEqualTo(TimelapseSpeed.AUTO_SECONDS)
        assertThat(TimelapseSpeed.durationSeconds(twentyMinutes, 30)).isEqualTo(40)
        assertThat(TimelapseSpeed.durationSeconds(twentyMinutes, 10)).isEqualTo(120)
        assertThat(TimelapseSpeed.durationSeconds(twentyMinutes, 300)).isEqualTo(5) // 4 s rounds up to the 5 s minimum
        assertThat(TimelapseSpeed.durationSeconds(10 * 3_600_000L, 10)).isEqualTo(300) // capped at 5 minutes
        assertThat(TimelapseSpeed.label(60)).isEqualTo("60배속")
    }
}
