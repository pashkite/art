package com.pashkite.artium.core.drawing

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.assist.DrawingGuides
import com.pashkite.artium.core.drawing.assist.RulerGuide
import com.pashkite.artium.core.drawing.assist.RulerKind
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class RulerTest {
    private val wobbly = listOf(Vec2(10f, 52f), Vec2(30f, 47f), Vec2(55f, 55f), Vec2(80f, 49f))

    @Test
    fun straightRuler_laysTheStrokeOnTheRulerLine() {
        val r = RulerGuide(Vec2(0f, 50f), Vec2(100f, 50f), RulerKind.STRAIGHT)
        val out = DrawingGuides.snapToRuler(wobbly, r)
        assertThat(out.all { abs(it.y - 50f) < 1e-4f }).isTrue()
        assertThat(out.map { it.x }).isEqualTo(wobbly.map { it.x })
    }

    @Test
    fun parallelRuler_makesAStraightLineThroughTheStartWithTheRulerDirection() {
        val r = RulerGuide(Vec2(0f, 0f), Vec2(100f, 100f), RulerKind.PARALLEL)
        val stroke = listOf(Vec2(200f, 10f), Vec2(230f, 45f), Vec2(260f, 66f))
        val out = DrawingGuides.snapToRuler(stroke, r)
        assertThat(out.first()).isEqualTo(stroke.first())
        for (p in out) assertThat(abs((p.x - 200f) - (p.y - 10f))).isLessThan(1e-3f) // 45-degree line
    }

    @Test
    fun ellipseRuler_putsEveryPointOnTheEllipse() {
        val r = RulerGuide(Vec2(0f, 0f), Vec2(200f, 100f), RulerKind.ELLIPSE)
        val out = DrawingGuides.snapToRuler(listOf(Vec2(100f, 10f), Vec2(190f, 60f), Vec2(20f, 90f)), r)
        for (p in out) {
            val e = ((p.x - 100f) / 100f).let { it * it } + ((p.y - 50f) / 50f).let { it * it }
            assertThat(abs(e - 1f)).isLessThan(1e-3f)
        }
        assertThat(DrawingGuides.snapToRuler(wobbly, null)).isEqualTo(wobbly)
        assertThat(hypot(1f, 1f)).isGreaterThan(1f)
    }
}
