package com.pashkite.artium.feature.studio

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.Vec2
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Sends real MotionEvents to the studio canvas: what the pen does on screen is what gets committed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioCanvasInputTest {
    @get:Rule val rule = createComposeRule()

    private val controller = DrawingEngineController(widthPx = 300, heightPx = 300)
    private val viewState = CanvasViewState()
    private lateinit var view: View
    private var downTime = 0L
    private var selection = emptyList<Vec2>()

    private fun show(tool: StudioTool = StudioTool.BRUSH, stabilization: Int = 0) {
        controller.setStabilization(stabilization)
        rule.setContent {
            view = LocalView.current
            Box(Modifier.requiredSize(with(LocalDensity.current) { 300.toDp() })) {
                StudioCanvasView(
                    controller = controller,
                    activeTool = tool,
                    viewState = viewState,
                    editing = CanvasEditing(onSelection = { selection = it }),
                )
            }
        }
        rule.waitForIdle()
    }

    private class Touch(val x: Float, val y: Float, val pressure: Float = 0.6f, val tool: Int = MotionEvent.TOOL_TYPE_STYLUS)

    /** Positions are on the canvas view; [index] is the pointer that went down or up. */
    private fun send(action: Int, atMs: Long, vararg touches: Touch, index: Int = 0) = rule.runOnIdle {
        if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            downTime, downTime + atMs, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), touches.size,
            Array(touches.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = touches[i].tool } },
            Array(touches.size) { i -> MotionEvent.PointerCoords().apply { x = touches[i].x; y = touches[i].y; pressure = touches[i].pressure; size = 0.1f } },
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
        )
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun doc(x: Float, y: Float) = viewState.viewport.screenToDocument(x, y)

    private fun strokes(): List<StrokeRecord> = rule.runOnIdle { controller.getAllRecordedStrokes() }

    private fun assertEndsAt(points: List<Vec2>, end: Vec2) {
        assertThat(points.last().x).isWithin(0.01f).of(end.x)
        assertThat(points.last().y).isWithin(0.01f).of(end.y)
    }

    @Test
    fun strokeReachesWhereThePenWasLifted_whenTheLastMovesWereDropped() {
        for (stabilization in listOf(0, 15, 80)) {
            if (stabilization == 0) show() else rule.runOnIdle { controller.setStabilization(stabilization) }
            send(MotionEvent.ACTION_DOWN, 0, Touch(60f, 80f))
            send(MotionEvent.ACTION_MOVE, 16, Touch(90f, 90f, pressure = 0.8f))
            send(MotionEvent.ACTION_UP, 300, Touch(230f, 140f, pressure = 0f))
            val stroke = strokes().last()
            assertEndsAt(stroke.renderedPoints, doc(230f, 140f))
            // Lifted pens report no pressure; the line must not thin out to nothing there.
            assertThat(stroke.rawPoints.last().pressure).isWithin(0.01f).of(0.8f)
        }
        assertThat(strokes()).hasSize(3)
    }

    @Test
    fun pressureReportedAtLiftIsKept_andALiftInPlaceAddsNoPoint() {
        show()
        send(MotionEvent.ACTION_DOWN, 0, Touch(60f, 80f))
        send(MotionEvent.ACTION_MOVE, 16, Touch(90f, 90f, pressure = 0.8f))
        send(MotionEvent.ACTION_UP, 30, Touch(110f, 95f, pressure = 0.2f))
        assertThat(strokes().single().rawPoints.map { it.pressure }.last()).isWithin(0.01f).of(0.2f)

        send(MotionEvent.ACTION_DOWN, 0, Touch(60f, 180f))
        send(MotionEvent.ACTION_MOVE, 16, Touch(90f, 190f))
        send(MotionEvent.ACTION_UP, 30, Touch(90f, 190f, pressure = 0f))
        assertThat(strokes().last().rawPoints).hasSize(2)

        send(MotionEvent.ACTION_DOWN, 0, Touch(200f, 200f))
        send(MotionEvent.ACTION_UP, 30, Touch(200f, 200f, pressure = 0f))
        assertThat(strokes().last().rawPoints).hasSize(1)
        assertThat(strokes()).hasSize(3)
    }

    @Test
    fun penLiftedBeforeARestingHand_endsWhereItWasLifted() {
        show()
        val palm = Touch(20f, 280f, tool = MotionEvent.TOOL_TYPE_FINGER)
        send(MotionEvent.ACTION_DOWN, 0, Touch(60f, 80f))
        send(MotionEvent.ACTION_POINTER_DOWN, 10, Touch(60f, 80f), palm, index = 1)
        send(MotionEvent.ACTION_POINTER_UP, 200, Touch(200f, 150f, pressure = 0f), palm, index = 0)
        send(MotionEvent.ACTION_UP, 220, palm)
        assertEndsAt(strokes().single().renderedPoints, doc(200f, 150f))
    }

    @Test
    fun lassoAlsoEndsAtTheLift() {
        show(StudioTool.LASSO)
        send(MotionEvent.ACTION_DOWN, 0, Touch(60f, 80f))
        send(MotionEvent.ACTION_MOVE, 16, Touch(160f, 90f))
        send(MotionEvent.ACTION_UP, 200, Touch(120f, 200f, pressure = 0f))
        rule.waitForIdle()
        assertThat(selection).hasSize(3)
        assertEndsAt(selection, doc(120f, 200f))
    }

    @Test
    fun secondFingerStillDiscardsAFingerStroke() {
        show()
        val a = Touch(60f, 80f, tool = MotionEvent.TOOL_TYPE_FINGER)
        val b = Touch(200f, 80f, tool = MotionEvent.TOOL_TYPE_FINGER)
        send(MotionEvent.ACTION_DOWN, 0, a)
        send(MotionEvent.ACTION_MOVE, 10, Touch(70f, 85f, tool = MotionEvent.TOOL_TYPE_FINGER))
        send(MotionEvent.ACTION_POINTER_DOWN, 20, a, b, index = 1)
        send(MotionEvent.ACTION_POINTER_UP, 400, Touch(120f, 90f, tool = MotionEvent.TOOL_TYPE_FINGER), b, index = 0)
        send(MotionEvent.ACTION_UP, 420, b)
        assertThat(strokes()).isEmpty()
    }
}
