package com.pashkite.artium.feature.studio

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.PerspectiveGuideConfig
import com.pashkite.artium.core.drawing.assist.RulerGuide
import com.pashkite.artium.core.drawing.assist.RulerKind
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * The stroke-in-progress line built a few points at a time must be exactly the line built from the
 * whole stroke every frame (the way the canvas drew it before), whatever the guides and view do.
 */
class GuidedStrokeLineTest {
    private class Recorder : GuidedStrokeLine.Sink {
        val ops = mutableListOf<Triple<Boolean, Float, Float>>()
        var appended = 0
        override fun reset() = ops.clear()
        override fun moveTo(x: Float, y: Float) { ops += Triple(true, x, y); appended++ }
        override fun lineTo(x: Float, y: Float) { ops += Triple(false, x, y); appended++ }
    }

    /** The full rebuild the canvas did every frame before. */
    private fun reference(
        points: List<RawStylusPoint>,
        snap: Boolean,
        ruler: RulerGuide?,
        perspective: PerspectiveGuideConfig,
        vp: ViewportTransform,
    ): List<Triple<Boolean, Float, Float>> {
        var shown = points.map { Vec2(it.x, it.y) }
        if (snap) {
            shown = DrawingGuides.snapToRuler(shown, ruler)
            shown = DrawingGuides.snapToPerspective(shown, perspective)
        }
        return shown.mapIndexed { i, p -> vp.documentToScreen(p.x, p.y).let { s -> Triple(i == 0, s.x, s.y) } }
    }

    private fun point(i: Int, x: Float, y: Float) =
        RawStylusPoint(x, y, i.toLong(), 0.5f, 0f, 0f, StylusToolType.STYLUS)

    /** A wobbly stroke that heads right, then turns down (so a perspective snap changes direction). */
    private fun stroke(n: Int, startX: Float = 100f, startY: Float = 120f) = List(n) { i ->
        val turn = n / 2
        if (i < turn) {
            point(i, startX + i * 3f, startY + 2f * sin(i * 0.7f))
        } else {
            point(i, startX + turn * 3f + 2f * cos(i * 0.5f), startY + (i - turn) * 4f)
        }
    }

    private val perspective = PerspectiveGuideConfig(enabled = true, vanishingPoints = listOf(Vec2(900f, 130f), Vec2(-400f, 140f)))
    private val rulers = listOf(
        null,
        RulerGuide(Vec2(0f, 100f), Vec2(500f, 180f), RulerKind.STRAIGHT),
        RulerGuide(Vec2(0f, 0f), Vec2(100f, 100f), RulerKind.PARALLEL),
        RulerGuide(Vec2(50f, 50f), Vec2(450f, 350f), RulerKind.ELLIPSE),
        RulerGuide(Vec2(10f, 10f), Vec2(10.5f, 10f), RulerKind.STRAIGHT), // too short: leaves points as they are
    )
    private val views = listOf(
        ViewportTransform(),
        ViewportTransform(offsetX = -37f, offsetY = 12.5f, scale = 2.75f, rotationRadians = 0.4f, mirrored = true),
    )

    private fun checkGrowing(
        line: GuidedStrokeLine,
        rec: Recorder,
        all: List<RawStylusPoint>,
        snap: Boolean,
        ruler: RulerGuide?,
        persp: PerspectiveGuideConfig,
        vp: ViewportTransform,
    ) {
        val live = mutableListOf<RawStylusPoint>()
        var i = 0
        var step = 1
        while (i < all.size) {
            val end = minOf(all.size, i + step)
            live.addAll(all.subList(i, end))
            i = end
            step = step % 4 + 1
            if (live.size < 2) continue
            line.update(live, snap, ruler, persp, vp)
            assertThat(rec.ops).isEqualTo(reference(live, snap, ruler, persp, vp))
        }
    }

    @Test
    fun growingStroke_matchesFullRebuild_forEveryGuideAndView() {
        for (ruler in rulers) for (persp in listOf(PerspectiveGuideConfig(), perspective)) for (vp in views) for (snap in listOf(true, false)) {
            val rec = Recorder()
            val line = GuidedStrokeLine(rec)
            checkGrowing(line, rec, stroke(80), snap, ruler, persp, vp)
            // A second stroke on the same line object starts over.
            checkGrowing(line, rec, stroke(40, startX = 300f, startY = 40f), snap, ruler, persp, vp)
            // The turning stroke really changes the perspective direction, so the rebuild path is covered.
            if (snap && persp.enabled && ruler == null) assertThat(line.rebuilds).isGreaterThan(2)
        }
    }

    @Test
    fun withoutGuides_eachPointIsAddedOnce() {
        val rec = Recorder()
        val line = GuidedStrokeLine(rec)
        val all = stroke(500)
        val live = mutableListOf<RawStylusPoint>()
        for (p in all) {
            live += p
            if (live.size >= 2) line.update(live, true, null, PerspectiveGuideConfig(), ViewportTransform())
        }
        assertThat(line.rebuilds).isEqualTo(1)
        assertThat(rec.appended).isEqualTo(all.size)
        assertThat(rec.ops).isEqualTo(reference(all, true, null, PerspectiveGuideConfig(), ViewportTransform()))
    }

    @Test
    fun panZoomOrGuideChangeMidStroke_redrawsTheWholeLine() {
        val rec = Recorder()
        val line = GuidedStrokeLine(rec)
        val all = stroke(60)
        val ruler = rulers[1]
        line.update(all.subList(0, 20), true, ruler, PerspectiveGuideConfig(), views[0])
        line.update(all.subList(0, 30), true, ruler, PerspectiveGuideConfig(), views[1])
        assertThat(rec.ops).isEqualTo(reference(all.subList(0, 30), true, ruler, PerspectiveGuideConfig(), views[1]))
        line.update(all.subList(0, 40), true, rulers[3], PerspectiveGuideConfig(), views[1])
        assertThat(rec.ops).isEqualTo(reference(all.subList(0, 40), true, rulers[3], PerspectiveGuideConfig(), views[1]))
        line.update(all.subList(0, 50), true, rulers[3], perspective, views[1])
        assertThat(rec.ops).isEqualTo(reference(all.subList(0, 50), true, rulers[3], perspective, views[1]))
        assertThat(line.rebuilds).isEqualTo(4)
    }

    @Test
    fun replacedPointsWithTheSameStart_redrawTheWholeLine() {
        val rec = Recorder()
        val line = GuidedStrokeLine(rec)
        val a = stroke(30)
        val live = a.subList(0, 20).toMutableList()
        line.update(live, true, null, PerspectiveGuideConfig(), views[1])
        // Same first point, but the last one drawn was replaced (as a lift with a corrected pressure would be).
        live[19] = live[19].copy(x = live[19].x + 5f)
        live += a.subList(20, 30)
        line.update(live, true, null, PerspectiveGuideConfig(), views[1])
        assertThat(rec.ops).isEqualTo(reference(live, true, null, PerspectiveGuideConfig(), views[1]))
    }
}
