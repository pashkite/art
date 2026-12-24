package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.drawing.tools.SelectionMask
import com.pashkite.artium.core.drawing.tools.SelectionMode
import com.pashkite.artium.core.drawing.tools.SelectionShapes
import com.pashkite.artium.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionShapesTest {
    private val w = 320
    private val h = 240
    private fun on(line: List<Vec2>) = SelectionMask.lasso(w, h, line).selected
    private fun at(line: List<Vec2>, x: Int, y: Int) = on(line)[y * w + x]
    private fun count(line: List<Vec2>) = on(line).count { it }

    /** A ring and a separate square, drawn with soft edges. */
    private val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        c.drawColor(Color.WHITE)
        c.drawCircle(110f, 120f, 80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 8f })
        c.drawRect(230f, 40f, 290f, 100f, Paint().apply { color = Color.RED })
    }

    @Test
    fun rectangleAndEllipse_haveTheRightSize() {
        val r = SelectionShapes.rectangle(Vec2(200f, 150f), Vec2(50f, 50f))
        assertThat(count(r)).isIn(14_600..15_400)
        val e = SelectionShapes.ellipse(Vec2(50f, 50f), Vec2(250f, 150f))
        assertThat(count(e)).isIn(15_300..16_100)
        assertThat(SelectionShapes.rectangle(Vec2(5f, 5f), Vec2(5f, 50f))).isEmpty()
    }

    @Test
    fun similarColours_fillTheRing_andLeaveHolesOut() {
        val inside = SelectionShapes.similar(picture, Vec2(110f, 120f), 40)
        assertThat(at(inside, 110, 120)).isTrue()
        assertThat(at(inside, 300, 200)).isFalse()
        assertThat(count(inside)).isIn(17_300..18_700) // pi * 76²
        val larger = SelectionShapes.similar(picture, Vec2(110f, 120f), 40, expand = 4)
        assertThat(count(larger)).isGreaterThan(count(inside) + 1_500)
        // Outside: everything but the ring with what it encloses, and the square.
        val outside = SelectionShapes.similar(picture, Vec2(5f, 5f), 40)
        assertThat(at(outside, 300, 200)).isTrue()
        for ((x, y) in listOf(110 to 120, 110 to 41, 260 to 70)) assertWithMessage("$x $y").that(at(outside, x, y)).isFalse()
        assertThat(SelectionShapes.loops(outside)).hasSize(3)
        // Painted through a path it encloses the same area as it does in the filters.
        val mask = com.pashkite.artium.core.drawing.layer.LayerMasks.of(w, h, outside)
        val sel = on(outside)
        var differ = 0
        for (y in 0 until h) for (x in 0 until w) if (sel[y * w + x] != (mask.getPixel(x, y) ushr 24 > 127)) differ++
        assertThat(differ).isLessThan(1_500)
        assertThat(LayerCompositor.applyMask(picture, mask).getPixel(110, 120) ushr 24).isEqualTo(0)
    }

    @Test
    fun selections_areAddedSubtractedAndInverted() {
        val a = SelectionShapes.rectangle(Vec2(20f, 20f), Vec2(120f, 120f))
        val b = SelectionShapes.rectangle(Vec2(80f, 80f), Vec2(200f, 200f))
        val far = SelectionShapes.rectangle(Vec2(250f, 20f), Vec2(300f, 60f))
        fun close(line: List<Vec2>, area: Int) = assertThat(abs(count(line) - area)).isLessThan(900)
        close(SelectionShapes.combine(w, h, a, b, SelectionMode.ADD), 10_000 + 14_400 - 1_600)
        close(SelectionShapes.combine(w, h, a, b, SelectionMode.SUBTRACT), 10_000 - 1_600)
        val two = SelectionShapes.combine(w, h, a, far, SelectionMode.ADD)
        close(two, 12_000)
        assertThat(SelectionShapes.loops(two)).hasSize(2)
        // Taking the middle out leaves a hole, and turning it round gives that hole and the outside.
        val hole = SelectionShapes.combine(w, h, b, SelectionShapes.rectangle(Vec2(120f, 120f), Vec2(160f, 160f)), SelectionMode.SUBTRACT)
        assertThat(at(hole, 140, 140)).isFalse()
        assertThat(at(hole, 100, 140)).isTrue()
        val turned = SelectionShapes.inverse(w, h, hole)
        assertThat(at(turned, 140, 140)).isTrue()
        assertThat(at(turned, 100, 140)).isFalse()
        assertThat(at(turned, 5, 5)).isTrue()
        assertThat(SelectionShapes.combine(w, h, a, a, SelectionMode.SUBTRACT).let { if (it.isEmpty()) 0 else count(it) }).isLessThan(300)
    }

    @Test
    fun outlines_areSmooth_andNotOverloaded() {
        val round = BooleanArray(w * h) { hypot(it % w - 160f, it / w - 120f) < 90f }
        val line = SelectionShapes.outline(round, w, h)
        assertThat(line.size).isIn(24..260)
        val noise = java.util.Random(4).let { r -> BooleanArray(w * h) { r.nextInt(3) == 0 } }
        assertThat(SelectionShapes.loops(SelectionShapes.outline(noise, w, h)).size).isAtMost(400)
        assertThat(SelectionShapes.outline(BooleanArray(w * h), w, h)).isEmpty()
        assertThat(count(SelectionShapes.outline(BooleanArray(w * h) { true }, w, h))).isGreaterThan(w * h * 98 / 100)
    }
}
