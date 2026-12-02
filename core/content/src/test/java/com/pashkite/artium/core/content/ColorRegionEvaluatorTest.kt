package com.pashkite.artium.core.content

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test

class ColorRegionEvaluatorTest {

    private fun paint(id: String, x1: Float, y1: Float, x2: Float, y2: Float, argb: Long, brush: Float = 40f): StrokeRecord {
        // Zig-zag fill: horizontal passes one brush width apart.
        val pts = mutableListOf<Vec2>()
        var y = y1 + brush / 2
        var leftToRight = true
        while (y <= y2 - brush / 2 + 1) {
            if (leftToRight) { pts += Vec2(x1 + brush / 2, y); pts += Vec2(x2 - brush / 2, y) }
            else { pts += Vec2(x2 - brush / 2, y); pts += Vec2(x1 + brush / 2, y) }
            leftToRight = !leftToRight
            y += brush * 0.8f
        }
        return StrokeRecord(
            strokeId = id,
            layerId = "practice",
            rawPoints = pts.mapIndexed { i, p -> RawStylusPoint(p.x, p.y, i * 8L, 0.7f, 0f, 0f, StylusToolType.STYLUS) },
            renderedPoints = pts,
            style = StrokeStyle("practice_marker", BrushType.MARKER, colorArgb = argb, sizePx = brush),
            createdAtMs = 1L,
        )
    }

    private val twoBoxes = """{"targetType":"COLOR_REGIONS","minCoverage":0.6,
        "regions":[
          {"id":"warm","labelKo":"왼쪽","polygon":[100,100,500,100,500,500,100,500],"hue":{"from":0,"to":60},"saturation":{"min":0.5,"max":1.0}},
          {"id":"cool","labelKo":"오른쪽","polygon":[580,100,980,100,980,500,580,500],"hue":{"from":180,"to":260}}],
        "relations":[{"type":"WARMER","a":"warm","b":"cool","min":0.4},{"type":"HUE_DIFF","a":"warm","b":"cool","min":150}]}"""

    private fun eval(spec: String, strokes: List<StrokeRecord>) = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, strokes)

    @Test
    fun colorScience_knownColors() {
        val red = ColorScience.measure(0xFFFF0000)
        assertThat(red.hueDeg).isWithin(0.5).of(0.0)
        assertThat(red.saturation).isWithin(1e-6).of(1.0)
        val blue = ColorScience.measure(0xFF0000FF)
        assertThat(blue.hueDeg).isWithin(0.5).of(240.0)
        // Perceptual lightness: yellow is far lighter than blue although both have HSV value 1.
        assertThat(ColorScience.measure(0xFFFFFF00).lightness).isGreaterThan(blue.lightness + 0.4)
        assertThat(ColorScience.measure(0xFFFFFFFF).lightness).isWithin(0.01).of(1.0)
        assertThat(ColorScience.measure(0xFF808080).isNeutral).isTrue()
        assertThat(ColorScience.measure(0xFFFF8000).warmth).isGreaterThan(0.8)
        assertThat(ColorScience.measure(0xFF0080FF).warmth).isLessThan(-0.8)
        assertThat(ColorScience.hueDistanceToRange(350.0, 330.0, 20.0)).isEqualTo(0.0) // range wraps through 0°
        assertThat(ColorScience.hueDistanceToRange(40.0, 330.0, 20.0)).isWithin(1e-9).of(20.0)
    }

    @Test
    fun correctColorsFullyPainted_scoreHigh() {
        val res = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE8731C), paint("b", 580f, 100f, 980f, 500f, 0xFF2F6FD6)))
        assertThat(res.score).isAtLeast(95)
        assertThat(res.detailsKo.joinToString()).contains("✓")
    }

    @Test
    fun swappedColors_scoreLow_andGreyHasNoHue() {
        val swapped = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFF2F6FD6), paint("b", 580f, 100f, 980f, 500f, 0xFFE8731C)))
        // Only the (symmetric) hue difference survives a swap; both regions' own colour rules fail.
        assertThat(swapped.score).isLessThan(55)
        val grey = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFF808080), paint("b", 580f, 100f, 980f, 500f, 0xFF2F6FD6)))
        assertThat(grey.score).isLessThan(70)
        assertThat(grey.detailsKo.joinToString()).contains("무채색")
    }

    @Test
    fun unpaintedOrPartlyPaintedRegion_losesCredit() {
        val oneOnly = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE8731C)))
        assertThat(oneOnly.score).isLessThan(50)
        assertThat(oneOnly.detailsKo.joinToString()).contains("칠하지 않음")
        val partial = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 220f, 0xFFE8731C), paint("b", 580f, 100f, 980f, 500f, 0xFF2F6FD6)))
        val full = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE8731C), paint("b", 580f, 100f, 980f, 500f, 0xFF2F6FD6)))
        assertThat(partial.score!!).isLessThan(full.score!!)
    }

    @Test
    fun laterStrokeCoversEarlierOne() {
        val res = eval(twoBoxes, listOf(
            paint("a0", 100f, 100f, 500f, 500f, 0xFF2F6FD6),
            paint("a1", 100f, 100f, 500f, 500f, 0xFFE8731C), // repainted warm on top
            paint("b", 580f, 100f, 980f, 500f, 0xFF2F6FD6),
        ))
        assertThat(res.score).isAtLeast(95)
    }

    @Test
    fun lightnessRelation_andMatchColor() {
        val spec = """{"targetType":"COLOR_REGIONS","regions":[
            {"id":"lit","labelKo":"밝은 면","polygon":[100,100,500,100,500,500,100,500],"matchColor":"#E0A060","maxDeltaE":8},
            {"id":"shade","labelKo":"그림자 면","polygon":[580,100,980,100,980,500,580,500]}],
            "relations":[{"type":"LIGHTER","a":"lit","b":"shade","min":0.2}]}"""
        val good = eval(spec, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE0A060), paint("b", 580f, 100f, 980f, 500f, 0xFF6A4A3A)))
        assertThat(good.score).isAtLeast(95)
        val flat = eval(spec, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE0A060), paint("b", 580f, 100f, 980f, 500f, 0xFFD89858)))
        assertThat(flat.score!!).isLessThan(good.score!! - 25)
        val offColor = eval(spec, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFF60A0E0), paint("b", 580f, 100f, 980f, 500f, 0xFF20304A)))
        assertThat(offColor.score!!).isLessThan(good.score!! - 20)
    }

    @Test
    fun eraserStrokesDoNotCountAsPaint() {
        val eraser = paint("e", 580f, 100f, 980f, 500f, 0xFF2F6FD6).let { it.copy(style = it.style.copy(isEraser = true)) }
        val res = eval(twoBoxes, listOf(paint("a", 100f, 100f, 500f, 500f, 0xFFE8731C), eraser))
        assertThat(res.detailsKo.joinToString()).contains("오른쪽: 칠하지 않음")
    }

    @Test
    fun holesAreNotPartOfTheRegion() {
        // A blue sky with a kite cut out of it: red paint on the kite must not spoil the sky's colour,
        // and the unpainted kite area must not lower the sky's coverage.
        val spec = """{"targetType":"COLOR_REGIONS","minCoverage":0.9,"regions":[
            {"id":"sky","labelKo":"하늘","polygon":[100,100,900,100,900,500,100,500],"holes":[[400,200,600,200,600,400,400,400]],
             "hue":{"from":190,"to":240}},
            {"id":"kite","labelKo":"연","polygon":[400,200,600,200,600,400,400,400],"hue":{"from":0,"to":30}}]}"""
        val res = eval(spec, listOf(paint("sky", 100f, 100f, 900f, 500f, 0xFF2F6FD6), paint("kite", 400f, 200f, 600f, 400f, 0xFFE8401C)))
        assertThat(res.score).isAtLeast(95)
        // Without the kite painted, the sky alone still counts as fully covered and correctly coloured.
        val skyOnly = eval(spec, listOf(paint("sky", 100f, 100f, 900f, 500f, 0xFF2F6FD6)))
        assertThat(skyOnly.detailsKo.first()).contains("✓")
    }
}
