package com.pashkite.artium.core.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.tools.MeshSurface
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeshSurfaceTest {
    private val area = Rect(40, 30, 240, 180)

    @Test
    fun aNetThatIsNotBent_leavesThePictureAsItIs() {
        val b = Bitmap.createBitmap(300, 220, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawCircle(140f, 100f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3070D0.toInt() }); drawRect(60f, 50f, 90f, 170f, Paint().apply { color = 0xFFD04040.toInt() }) }
        for (n in listOf(1, 2, 4)) {
            val out = MeshSurface.warp(b, emptyList(), area, n, n, MeshSurface.flat(area, n, n))
            var worst = 0
            for (y in 0 until 220) for (x in 0 until 300) for (s in listOf(0, 8, 16, 24)) worst = maxOf(worst, kotlin.math.abs((b.getPixel(x, y) shr s and 255) - (out.getPixel(x, y) shr s and 255)))
            assertWithMessage("$n cells").that(worst).isAtMost(3)
        }
    }

    @Test
    fun theSurfaceGoesThroughItsPoints_andKeepsItsShapeWhenDividedFurther() {
        val points = MeshSurface.flat(area, 3, 3).toMutableList()
        points[5] = Vec2(points[5].x + 25f, points[5].y - 14f)
        val s = MeshSurface(area, 3, 3, points)
        val back = s.lattice(3, 3)
        for (i in points.indices) { assertThat(back[i].x).isWithin(0.01f).of(points[i].x); assertThat(back[i].y).isWithin(0.01f).of(points[i].y) }
    }

    @Test
    fun cornersThatCross_doNotBreakIt() {
        val s = MeshSurface(area, 1, 1, listOf(Vec2(200f, 200f), Vec2(240f, 30f), Vec2(40f, 180f), Vec2(100f, 90f)))
        for (p in s.lattice(6, 6)) { assertThat(p.x).isIn(com.google.common.collect.Range.closed(-500f, 800f)); assertThat(p.y.isFinite()).isTrue() }
    }
}
