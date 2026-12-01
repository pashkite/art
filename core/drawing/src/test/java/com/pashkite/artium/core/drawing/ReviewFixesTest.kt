package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.timelapse.EncoderFrameSize
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.drawing.timelapse.VideoFrameSink
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ReviewFixesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun encoderSize_keepsRequestedSizeWhenSupported_elsePadsUpNeverShrinks() {
        val exact = EncoderFrameSize.choose(1920, 1080) { _, _ -> true }
        assertThat(exact).isEqualTo(EncoderFrameSize(1920, 1080, 1920, 1080))

        val padded = EncoderFrameSize.choose(1920, 1080, 16, 16) { w, h -> w % 16 == 0 && h % 16 == 0 }
        assertThat(padded.encodedWidth).isEqualTo(1920)
        assertThat(padded.encodedHeight).isEqualTo(1088) // rounded up, not down to 1072
        assertThat(padded.contentHeight).isEqualTo(1080) // picture kept at the requested size
        assertThat(padded.contentTop).isEqualTo(4)
    }

    @Test
    fun sampleSteps_usesOnlyEligibleSteps() {
        assertThat(TimelapsePlayer.sampleSteps(listOf(2, 5, 9), 10)).containsExactly(2, 5, 9).inOrder()
        val many = TimelapsePlayer.sampleSteps((1..100).toList(), 10)
        assertThat(many).hasSize(10)
        assertThat(many.last()).isEqualTo(100)
        assertThat(TimelapsePlayer.sampleSteps(emptyList(), 10)).isEmpty()
    }

    private fun DrawingEngineController.stroke(id: String) {
        val layerId = state.value.layers.first().id
        execute(
            DocumentCommand.AddStroke(
                sequenceId = nextSeq(),
                timestampMs = 1L,
                layerId = layerId,
                stroke = StrokeRecord(
                    strokeId = id,
                    layerId = layerId,
                    rawPoints = emptyList(),
                    renderedPoints = listOf(Vec2(4f, 4f), Vec2(40f, 30f)),
                    style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xFF000000, sizePx = 4f),
                    createdAtMs = 1L,
                ),
            ),
        )
    }

    @Test
    fun export_samplesOnlyRecordedCommands_butFinalHoldHasTheWholeArtwork() {
        val c = DrawingEngineController(widthPx = 64, heightPx = 64)
        repeat(4) { c.stroke("r$it") }
        repeat(6) { c.stroke("paused$it") }
        val history = c.getCommandHistory()
        val recorded = history.filterIsInstance<DocumentCommand.AddStroke>()
            .filter { it.stroke.strokeId.startsWith("r") }
            .map { it.sequenceId }
            .toSet()

        var frames = 0
        val sink: (File, Int, Int, Int) -> VideoFrameSink = { _, _, _, _ ->
            object : VideoFrameSink {
                override fun writeFrame(frameBitmap: Bitmap, presentationTimeUs: Long) { frames++ }
                override fun finish() = Unit
                override fun close() = Unit
            }
        }
        val config = TimelapseExportConfig(resolution = TimelapseResolution.HD_720P, fps = 12, targetDurationSeconds = 15, finalHoldSeconds = 1.5f)
        val res = TimelapseMp4Exporter.export(64, 64, history, config, File(tempFolder.root, "a.mp4"), sinkFactory = sink, recordedSequenceIds = recorded)
        // 4 recorded strokes -> 4 body frames (paused strokes get none), then the hold.
        assertThat(res.renderedFrames - res.finalHoldFrames).isEqualTo(4)
        assertThat(res.renderedFrames).isEqualTo(frames)

        val whole = TimelapseMp4Exporter.export(64, 64, history, config, File(tempFolder.root, "b.mp4"), sinkFactory = sink)
        assertThat(whole.renderedFrames - whole.finalHoldFrames).isAtLeast(10)
    }

    @Test
    fun saveAtomic_returnsSnapshotRevision_andAdoptSavedCopyKeepsLaterEdits() {
        val c = DrawingEngineController(widthPx = 32, heightPx = 32)
        c.stroke("a")
        val rev = c.saveAtomic(File(tempFolder.root, "copy.artium"), nowMs = 5L, overrideProjectId = "copy", overrideProjectName = "사본")
        c.stroke("b") // drawn while the copy was being written
        c.adoptSavedCopy("copy", "사본", rev, 5L)

        assertThat(c.state.value.projectId).isEqualTo("copy")
        assertThat(c.state.value.isDirty).isTrue() // "b" is not in the saved copy yet
        assertThat(c.getAllRecordedStrokes().map { it.strokeId }).containsExactly("a", "b").inOrder()
    }
}
