package com.pashkite.artium.feature.studio

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.tools.TransformAndDeformEngine
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditingToolsTest {

    private val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    private fun session(vararg change: (TransformSession) -> TransformSession): TransformSession {
        var t = TransformSession("l", emptyList(), Vec2(50f, 50f), dummy, dummy)
        for (c in change) t = c(t)
        return t
    }

    private fun near(a: Vec2, b: Vec2) = abs(a.x - b.x) < 1e-3f && abs(a.y - b.y) < 1e-3f

    @Test
    fun transform_isAboutThePivot_andComposesMoveScaleRotateFlip() {
        assertThat(session().isIdentity).isTrue()
        // Scaling keeps the pivot fixed.
        val scaled = session({ it.copy(scale = 2f) })
        assertThat(near(scaled.mapPoint(Vec2(50f, 50f)), Vec2(50f, 50f))).isTrue()
        assertThat(near(scaled.mapPoint(Vec2(60f, 50f)), Vec2(70f, 50f))).isTrue()
        // 90 degrees clockwise on screen (y down): +x goes to +y.
        val turned = session({ it.copy(rotationDeg = 90f) })
        assertThat(near(turned.mapPoint(Vec2(60f, 50f)), Vec2(50f, 60f))).isTrue()
        // Flip and move.
        val flipped = session({ it.copy(flipH = true, translateX = 5f, translateY = -3f) })
        assertThat(near(flipped.mapPoint(Vec2(60f, 50f)), Vec2(45f, 47f))).isTrue()
        assertThat(flipped.isIdentity).isFalse()
    }

    @Test
    fun transformMatrix_movesPixelsTheSameWayAsThePreview() {
        val src = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        src.setPixel(60, 50, android.graphics.Color.RED)
        val t = session({ it.copy(translateX = 10f, translateY = 5f) })
        val out = TransformAndDeformEngine.transformBitmap(src, t.matrix())
        assertThat(out.getPixel(70, 55)).isEqualTo(android.graphics.Color.RED)
        assertThat(out.getPixel(60, 50)).isEqualTo(0)
    }

    @Test
    fun shapes_produceClosedOutlinesOrNothingForATap() {
        val rect = ShapeGeometry.outline(ShapeKind.RECTANGLE, Vec2(10f, 10f), Vec2(40f, 30f))
        assertThat(rect).hasSize(5)
        assertThat(rect.first()).isEqualTo(rect.last())
        val ellipse = ShapeGeometry.outline(ShapeKind.ELLIPSE, Vec2(0f, 0f), Vec2(100f, 50f))
        assertThat(ellipse.all { p -> abs(((p.x - 50f) / 50f).let { it * it } + ((p.y - 25f) / 25f).let { it * it } - 1f) < 1e-3f }).isTrue()
        assertThat(ShapeGeometry.outline(ShapeKind.LINE, Vec2(5f, 5f), Vec2(5.2f, 5.1f))).isEmpty()
        assertThat(ShapeGeometry.outline(ShapeKind.LINE, Vec2(5f, 5f), Vec2(50f, 5f))).hasSize(2)
    }
}
