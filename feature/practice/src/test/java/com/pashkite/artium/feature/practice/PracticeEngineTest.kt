package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PracticeEngineTest {

    @Test
    fun offlineCroquisPool_hasOver100ClothedPoses_and15MinStagedClass() {
        assertThat(OfflineCroquisPool.ALL_POSES.size).isAtLeast(100)
        assertThat(OfflineCroquisPool.ALL_POSES.all { it.isClothedDefault }).isTrue()

        val staged = OfflineCroquisPool.build15MinuteStagedClass()
        assertThat(staged).hasSize(14)
        assertThat(staged.sumOf { it.durationSeconds }).isEqualTo(900) // Exact 15 minutes

        var fakeClockMs = 1000L
        val timer = MonotonicCroquisTimer(staged) { fakeClockMs }
        assertThat(timer.referenceVisibleWhenPaused).isTrue()
        timer.startOrResume()
        fakeClockMs += 10_000L
        assertThat(timer.remainingSeconds()).isEqualTo(20)
        timer.onAppBackgrounded()
        assertThat(timer.isPaused).isTrue()
        fakeClockMs += 50_000L // Background time must NOT drain timer
        assertThat(timer.remainingSeconds()).isEqualTo(20)
    }

    @Test
    fun copyStudy_distinguishesTracing_andPaperSketchCorrectorWarpsCleanly() {
        val split = CopyStudyState(displayMode = CopyStudyDisplayMode.SPLIT)
        val tracing = CopyStudyState(displayMode = CopyStudyDisplayMode.TRACING)
        assertThat(split.isTracingSession).isFalse()
        assertThat(tracing.isTracingSession).isTrue()

        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val warped = PaperSketchCorrector.correctFourCornerPerspective(
            source = src,
            topLeft = Vec2(10f, 12f),
            topRight = Vec2(118f, 10f),
            bottomRight = Vec2(120f, 118f),
            bottomLeft = Vec2(8f, 116f),
            outputWidth = 64,
            outputHeight = 64,
            rotationDegrees = 90,
        )
        assertThat(warped.width).isEqualTo(64)
        assertThat(warped.height).isEqualTo(64)
    }

    @Test
    fun mannequin3D_includesFingerJoints_enforcesLimits_has20Presets_andRendersBitmap() {
        val skeleton = Mannequin3DEngine.createDefaultSkeleton()
        // Must contain full finger phalanges (B09)
        assertThat(skeleton.size).isAtLeast(50)
        assertThat(skeleton.any { it.id == "index_2_R" }).isTrue()
        assertThat(skeleton.any { it.id == "thumb_3_L" }).isTrue()
        assertThat(Mannequin3DEngine.PRESETS).hasSize(20)

        // Physiological rotation limits enforced
        val elbow = skeleton.first { it.id == "elbow_R" }
        val clamped = elbow.withClampedRotation(rx = -220f, ry = 0f, rz = 0f)
        assertThat(clamped.rotXDeg).isEqualTo(-145f)

        val posed = Mannequin3DEngine.applyPreset(skeleton, Mannequin3DEngine.PRESETS[10])
        val json = Mannequin3DEngine.encodePose(posed)
        val decoded = Mannequin3DEngine.decodePose(json)
        assertThat(decoded).hasSize(skeleton.size)

        val rendered = Mannequin3DEngine.renderToBitmap(posed, MannequinCamera(), 128, 128)
        assertThat(rendered.width).isEqualTo(128)
        assertThat(rendered.height).isEqualTo(128)
    }

    @org.junit.Test
    fun croquisPresets_buildTheAdvertisedSessionLength() {
        for (p in CroquisPreset.entries) {
            val steps = OfflineCroquisPool.buildSession(p)
            assertThat(steps.map { it.durationSeconds }).isEqualTo(p.durations)
            assertThat(steps.sumOf { it.durationSeconds }).isEqualTo(p.totalSeconds)
        }
        assertThat(CroquisPreset.STAGED_15.totalSeconds).isEqualTo(900)
    }
}
