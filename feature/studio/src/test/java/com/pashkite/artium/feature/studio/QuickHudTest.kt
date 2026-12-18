package com.pashkite.artium.feature.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.input.HoverCursorState
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stylus quick HUD: hover cursor shape, radial quick menu, floating pills fading while drawing. */
@RunWith(RobolectricTestRunner::class)
class QuickHudTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tiltBrush = DefaultBrushes.ALL.first { it.tiltSupported }
    private val plainBrush = DefaultBrushes.byId("brush_ink_gpen")

    private fun hover(tilt: Float, orientation: Float, supported: Boolean) = HoverCursorState(
        visible = true,
        documentPosition = Vec2(10f, 10f),
        tiltRadians = tilt,
        screenOrientationRadians = orientation,
        tiltSupported = supported,
    )

    @Test
    fun hoverCursor_isBrushRadiusCircle_whenThePenReportsNoTilt() {
        val shape = hoverCursorShape(hover(0.9f, 0.5f, supported = false), brushSizePx = 20f, viewScale = 2f, preset = tiltBrush)
        assertThat(shape.majorRadius).isWithin(0.01f).of(20f) // 10px radius × zoom 2
        assertThat(shape.minorRadius).isWithin(0.01f).of(shape.majorRadius)
        assertThat(shape.leanLength).isEqualTo(0f)
    }

    @Test
    fun hoverCursor_becomesATiltedEllipse_forATiltBrushWithATiltedPen() {
        val shape = hoverCursorShape(hover(1.0f, 0.6f, supported = true), brushSizePx = 20f, viewScale = 1f, preset = tiltBrush)
        assertThat(shape.majorRadius).isGreaterThan(shape.minorRadius)
        assertThat(shape.rotationDegrees).isWithin(0.1f).of(Math.toDegrees(0.6).toFloat())
        assertThat(shape.leanLength).isGreaterThan(shape.majorRadius)
        // A brush without tilt dynamics keeps its round footprint, but the lean tick still shows the pen's lean.
        val round = hoverCursorShape(hover(1.0f, 0.6f, supported = true), brushSizePx = 20f, viewScale = 1f, preset = plainBrush.copy(tiltSupported = false))
        assertThat(round.minorRadius).isWithin(0.01f).of(round.majorRadius)
        assertThat(round.leanLength).isGreaterThan(0f)
    }

    @Test
    fun floatingPills_fadeWhileDrawing() {
        assertThat(floatingPillAlpha(drawing = true)).isLessThan(0.3f)
        assertThat(floatingPillAlpha(drawing = false)).isEqualTo(1f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun radialQuickMenu_showsFiveActions_runsOneAndCloses() {
        var undone = 0
        var flipped = 0
        var dismissed = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                RadialQuickMenu(
                    center = Offset(20f, 20f), // near a corner: the ring is pulled back on screen
                    items = quickMenuItems(
                        canUndo = true,
                        canRedo = false,
                        onUndo = { undone++ },
                        onRedo = {},
                        onEyedropper = {},
                        onFlipView = { flipped++ },
                        onClearLayer = {},
                    ),
                    onDismiss = { dismissed++ },
                )
            }
        }
        listOf("실행 취소", "다시 실행", "스포이트", "좌우 반전 보기", "레이어 지우기").forEach {
            composeRule.onNodeWithContentDescription(it).assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription("다시 실행").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("실행 취소").performClick()
        assertThat(undone).isEqualTo(1)
        assertThat(dismissed).isEqualTo(1)
        composeRule.onNodeWithContentDescription("좌우 반전 보기").performClick()
        assertThat(flipped).isEqualTo(1)
        composeRule.onNodeWithTag("studio_quick_menu").assertIsDisplayed()
    }
}
