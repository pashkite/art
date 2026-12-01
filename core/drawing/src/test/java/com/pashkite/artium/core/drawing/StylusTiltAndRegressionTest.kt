package com.pashkite.artium.core.drawing

import android.view.MotionEvent
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.BrushTiltDynamics
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.input.InputFilterPolicy
import com.pashkite.artium.core.drawing.input.StrokeStabilizer
import com.pashkite.artium.core.drawing.input.StylusMotionExtractor
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.StylusToolType
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.PI

@RunWith(RobolectricTestRunner::class)
class StylusTiltAndRegressionTest {

    private fun buildStylusEvent(
        action: Int,
        x: Float,
        y: Float,
        t: Long,
        pressure: Float,
        tiltRad: Float,
        orientationRad: Float,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
    ): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                this.toolType = toolType
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                this.pressure = pressure
                setAxisValue(MotionEvent.AXIS_TILT, tiltRad)
                setAxisValue(MotionEvent.AXIS_ORIENTATION, orientationRad)
            },
        )
        return MotionEvent.obtain(
            t, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0,
        )
    }

    @Test
    fun stylusMotionExtractor_capturesTiltOrientationAndHistoricalPointsChronologically() {
        val ev = buildStylusEvent(
            action = MotionEvent.ACTION_MOVE,
            x = 100f,
            y = 100f,
            t = 1000L,
            pressure = 0.5f,
            tiltRad = 0.35f,
            orientationRad = 0.25f,
        )
        val batchCoords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = 120f
                y = 110f
                pressure = 0.7f
                setAxisValue(MotionEvent.AXIS_TILT, 0.85f)
                setAxisValue(MotionEvent.AXIS_ORIENTATION, 0.90f)
            },
        )
        ev.addBatch(1012L, batchCoords, 0)

        val vp = ViewportTransform(offsetX = 0f, offsetY = 0f, scale = 1f, rotationRadians = 0f)
        val extracted = StylusMotionExtractor.extractHistoricalAndCurrent(ev, 0, vp)
        ev.recycle()

        assertThat(extracted).hasSize(2)
        // Chronological order preserved
        assertThat(extracted[0].t).isEqualTo(1000L)
        assertThat(extracted[1].t).isEqualTo(1012L)
        // Historical tilt & orientation preserved
        assertThat(extracted[0].tilt).isWithin(0.01f).of(0.35f)
        assertThat(extracted[0].orientation).isWithin(0.01f).of(0.25f)
        assertThat(extracted[1].tilt).isWithin(0.01f).of(0.85f)
        assertThat(extracted[1].orientation).isWithin(0.01f).of(0.90f)
        assertThat(extracted[0].tiltSupported).isTrue()
        assertThat(extracted[1].tiltSupported).isTrue()
    }

    @Test
    fun stylusMotionExtractor_handlesZeroTiltAsSupported_andSanitizesNaNAndInfinite() {
        val uprightEvent = buildStylusEvent(
            action = MotionEvent.ACTION_DOWN,
            x = 50f,
            y = 50f,
            t = 100L,
            pressure = 0.6f,
            tiltRad = 0f,
            orientationRad = 0f,
        )
        val pts = StylusMotionExtractor.extractHistoricalAndCurrent(uprightEvent, 0, ViewportTransform())
        uprightEvent.recycle()

        // Tilt == 0 on stylus must NOT be treated as unsupported
        assertThat(pts.single().tilt).isEqualTo(0f)
        assertThat(pts.single().tiltSupported).isTrue()

        // NaN / Infinity sanitization
        assertThat(StylusMotionExtractor.sanitizeTilt(Float.NaN)).isEqualTo(0f)
        assertThat(StylusMotionExtractor.sanitizeTilt(Float.POSITIVE_INFINITY)).isEqualTo(0f)
        assertThat(StylusMotionExtractor.sanitizeTilt(5.0f)).isWithin(0.01f).of((PI / 2.0).toFloat())
        assertThat(StylusMotionExtractor.sanitizeOrientation(Float.NaN)).isEqualTo(0f)
        assertThat(StylusMotionExtractor.sanitizePressure(Float.NaN)).isEqualTo(0.5f)
    }

    @Test
    fun brushTiltDynamics_expandsFootprintAt0_30_60Degrees_andPreservesNonTiltBrushes() {
        val pencil = DefaultBrushes.byType(BrushType.PENCIL)
        val gpen = DefaultBrushes.byType(BrushType.INK_PEN)

        val deg0 = BrushTiltDynamics.computeFootprint(5f, 0f, 0f, true, pencil)
        val deg30 = BrushTiltDynamics.computeFootprint(5f, Math.toRadians(30.0).toFloat(), 0.5f, true, pencil)
        val deg60 = BrushTiltDynamics.computeFootprint(5f, Math.toRadians(60.0).toFloat(), 1.2f, true, pencil)

        // Upright is circular and narrow
        assertThat(deg0.majorRadiusPx).isEqualTo(5f)
        assertThat(deg0.minorRadiusPx).isEqualTo(5f)

        // 30 deg is wider than 0 deg; 60 deg is significantly wider than 30 deg & elliptical
        assertThat(deg30.majorRadiusPx).isGreaterThan(deg0.majorRadiusPx)
        assertThat(deg60.majorRadiusPx).isGreaterThan(deg30.majorRadiusPx * 1.4f)
        assertThat(deg60.majorRadiusPx).isGreaterThan(deg60.minorRadiusPx * 1.5f)
        assertThat(deg60.opacityMultiplier).isLessThan(deg0.opacityMultiplier)
        assertThat(deg60.rotationDegrees).isWithin(0.5f).of(Math.toDegrees(1.2).toFloat())

        // Non-tilt brush (G-Pen) remains circular and unchanged even at 60 deg
        val gpen60 = BrushTiltDynamics.computeFootprint(5f, Math.toRadians(60.0).toFloat(), 1.2f, true, gpen)
        assertThat(gpen60.majorRadiusPx).isEqualTo(5f)
        assertThat(gpen60.minorRadiusPx).isEqualTo(5f)

        // Unsupported device (tiltAxisSupported = false) keeps baseline circular footprint
        val unsupported = BrushTiltDynamics.computeFootprint(5f, Math.toRadians(60.0).toFloat(), 1.2f, false, pencil)
        assertThat(unsupported.majorRadiusPx).isEqualTo(5f)
    }

    @Test
    fun regression_palmRejection_and_strokeEndPointPreservation_remainIntact() {
        val policy = InputFilterPolicy(inputMode = InputMode.STYLUS_AND_TOUCH, sPenOnly = false)
        // Palm rejection: large touch area or finger during stylus hover/active rejected; stylus accepted
        assertThat(policy.shouldAcceptPointer(StylusToolType.STYLUS, touchMajorPx = 12f, isStylusActiveOrHovering = true)).isTrue()
        assertThat(policy.shouldAcceptPointer(StylusToolType.FINGER, touchMajorPx = 140f, isStylusActiveOrHovering = false)).isFalse()
        assertThat(policy.shouldAcceptPointer(StylusToolType.FINGER, touchMajorPx = 22f, isStylusActiveOrHovering = true)).isFalse()

        // ACTION_UP endpoint preservation through stabilization
        val raw = (0..12).map { i ->
            com.pashkite.artium.core.model.RawStylusPoint(
                x = 20f + i * 15f,
                y = 40f + i * 5f,
                t = 100L + i * 8L,
                pressure = 0.7f,
                tilt = 0.4f,
                orientation = 0.1f,
                toolType = StylusToolType.STYLUS,
            )
        }
        val stabilized = StrokeStabilizer.stabilize(raw, stabilization = 50)
        assertThat(stabilized.last().x).isWithin(8f).of(raw.last().x)
        assertThat(stabilized.last().y).isWithin(8f).of(raw.last().y)
    }
}
