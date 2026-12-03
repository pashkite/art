package com.pashkite.artium.core.drawing

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.timelapse.TimelapseGapLog
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TimelapseGapLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun encodesRanges_andRoundTrips() {
        val ids = setOf(3L, 4L, 5L, 9L, 12L, 13L)
        val text = TimelapseGapLog.encode(ids)
        assertThat(text.lines().filter { it.isNotBlank() && !it.startsWith("#") }).containsExactly("3-5", "9-9", "12-13").inOrder()
        assertThat(TimelapseGapLog.decode(text)).isEqualTo(ids)
    }

    @Test
    fun brokenLastLine_isSkipped_notFatal() {
        assertThat(TimelapseGapLog.decode("# artium timelapse gaps v1\n1-2\n7-")).containsExactly(1L, 2L)
    }

    @Test
    fun writeReadAndClear_besideTheArtworkFile() {
        val art = File(tmp.root, "abc.artium").apply { writeText("x") }
        assertThat(TimelapseGapLog.read(art)).isEmpty()
        assertThat(TimelapseGapLog.write(art, listOf(10L, 11L))).isTrue()
        assertThat(TimelapseGapLog.fileFor(art).name).isEqualTo("abc.timelapse-gaps.txt")
        assertThat(TimelapseGapLog.read(art)).containsExactly(10L, 11L)
        // Nothing unrecorded any more: the side file goes away, the artwork stays.
        assertThat(TimelapseGapLog.write(art, emptyList())).isTrue()
        assertThat(TimelapseGapLog.fileFor(art).exists()).isFalse()
        assertThat(art.exists()).isTrue()
    }
}
