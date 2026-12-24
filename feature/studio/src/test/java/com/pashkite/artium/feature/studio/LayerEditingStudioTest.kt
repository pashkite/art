package com.pashkite.artium.feature.studio

import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.tools.SelectionMode
import com.pashkite.artium.core.model.Adjustment
import com.pashkite.artium.core.model.AdjustmentKind
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.MaskAction
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.Vec2
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerEditingStudioTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: StudioViewModel
    private lateinit var view: android.view.View
    private val canvasView = CanvasViewState()

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), PoseFakeProjects(), PoseFakeSettings(), UnconfinedTestDispatcher())
        vm.selectWorkspaceTab(StudioWorkspaceTab.CANVAS)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private val c get() = vm.drawingController
    private val state get() = c.state.value
    private val active get() = state.layers.first { it.id == state.activeLayerId }
    private fun picture(x: Int, y: Int) = c.renderComposite().getPixel(x, y)

    private fun fill(color: Long, area: List<Vec2>) {
        c.setBrushColor(color)
        vm.setSelection(area)
        vm.fillSelection()
        vm.clearSelection()
    }

    private fun box(x0: Float, y0: Float, x1: Float, y1: Float) = listOf(Vec2(x0, y0), Vec2(x1, y0), Vec2(x1, y1), Vec2(x0, y1))

    /** Draws with the pen on the real canvas, from and to in document pixels. */
    private fun pen(from: Vec2, to: Vec2) = rule.runOnIdle {
        val a = canvasView.viewport.documentToScreen(from.x, from.y); val b = canvasView.viewport.documentToScreen(to.x, to.y)
        fun send(action: Int, t: Float, at: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val q = MotionEvent.PointerCoords().apply { x = a.x + (b.x - a.x) * t; y = a.y + (b.y - a.y) * t; pressure = 1f; size = 0.01f }
            val e = MotionEvent.obtain(1000L, 1000L + at, action, 1, arrayOf(p), arrayOf(q), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0f, 0)
        for (i in 1..20) send(MotionEvent.ACTION_MOVE, i / 20f, i * 8L)
        send(MotionEvent.ACTION_UP, 1f, 170)
    }

    private fun canvas() {
        rule.setContent {
            view = LocalView.current
            val ui = androidx.compose.runtime.produceState(vm.uiState.value) { vm.uiState.collect { value = it } }.value
            StudioCanvasView(
                controller = c, activeTool = ui.activeTool, viewState = canvasView,
                editing = CanvasEditing(selection = ui.selection, onSelection = vm::select, onSelectSimilar = vm::selectSimilar, onCannotPaint = vm::cannotPaint, transform = ui.transform, onTransformDrag = vm::dragTransform, onTransformHold = vm::holdTransform),
                modifier = Modifier.fillMaxSize(),
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun aMaskIsPaintedWithThePen_andTheLayerItselfStays() {
        fill(0xFF3070D0L, box(0f, 0f, 1000f, 1000f))
        val pixels = active.rasterBitmap
        vm.changeMask(active.id, MaskAction.REVEAL_ALL)
        assertThat(state.editingMask).isTrue()
        canvas()
        c.selectBrush(DefaultBrushes.byId("eraser_partial")); c.setBrushSize(60f); vm.selectTool(StudioTool.ERASER)
        pen(Vec2(200f, 500f), Vec2(800f, 500f))
        rule.runOnIdle {
            assertThat(picture(500, 500)).isEqualTo(0xFFFFFFFF.toInt())
            assertThat(picture(500, 700)).isEqualTo(0xFF3070D0.toInt())
            assertThat(active.rasterBitmap).isSameInstanceAs(pixels)
            c.selectBrush(DefaultBrushes.byId("brush_cel")); c.setBrushSize(100f); vm.selectTool(StudioTool.BRUSH)
        }
        pen(Vec2(400f, 500f), Vec2(600f, 500f))
        rule.runOnIdle {
            assertThat(picture(500, 500)).isEqualTo(0xFF3070D0.toInt())
            vm.toggleMask(active.id)
            assertThat(picture(250, 500)).isEqualTo(0xFF3070D0.toInt())
            assertThat(state.editingMask).isFalse()
            vm.toggleMask(active.id)
            vm.changeMask(active.id, MaskAction.REMOVE)
            assertThat(active.maskBitmap).isNull()
        }
    }

    @Test
    fun drawingOnAnAdjustmentLayer_isRefusedWithAReason() {
        vm.addAdjustmentLayer(AdjustmentKind.HUE)
        assertThat(active.type).isEqualTo(LayerType.ADJUSTMENT)
        canvas()
        val steps = state.undoDepth
        pen(Vec2(200f, 500f), Vec2(800f, 500f))
        rule.runOnIdle {
            assertThat(state.undoDepth).isEqualTo(steps)
            assertThat(vm.uiState.value.statusBannerKo).contains("마스크 칠하기")
        }
    }

    @Test
    fun selections_areDrawnAddedAndTurnedRound_andLimitAnAdjustment() {
        fill(0xFFD04040L, box(100f, 100f, 400f, 400f))
        canvas()
        vm.selectTool(StudioTool.SELECT_RECT)
        pen(Vec2(500f, 500f), Vec2(700f, 700f))
        rule.runOnIdle { assertThat(vm.uiState.value.selection).hasSize(4); vm.setSelectionMode(SelectionMode.ADD); vm.selectTool(StudioTool.SELECT_SIMILAR) }
        pen(Vec2(250f, 250f), Vec2(250f, 250f))
        rule.waitUntil(5_000) { vm.uiState.value.selection.size > 4 }
        rule.runOnIdle {
            vm.setSelectionMode(SelectionMode.NEW)
            vm.addAdjustmentLayer(AdjustmentKind.INVERT)
            assertThat(state.editingMask).isFalse()
            assertThat(picture(250, 250)).isEqualTo(0xFF2FBFBF.toInt())
            assertThat(picture(600, 600)).isEqualTo(0xFF000000.toInt())
            assertThat(picture(800, 800)).isEqualTo(0xFFFFFFFF.toInt())
        }
        val before = vm.uiState.value.selection
        vm.invertSelection()
        rule.waitUntil(5_000) { vm.uiState.value.selection != before }
    }

    @Test
    fun aNetBendsThePicture_asItWasShown() {
        fill(0xFF3070D0L, box(300f, 300f, 700f, 700f))
        canvas()
        vm.selectTool(StudioTool.MOVE)
        vm.setTransformMesh(2)
        rule.runOnIdle { assertThat(vm.uiState.value.transform!!.mesh).hasSize(9) }
        // The middle of the top edge is pulled up, the corners stay.
        pen(Vec2(500f, 300f), Vec2(500f, 180f))
        shot("mesh")
        lateinit var shown: Bitmap
        rule.runOnIdle {
            val t = vm.uiState.value.transform!!
            assertThat(t.mesh[1].y).isWithin(3f).of(180f)
            assertThat(t.mesh[0].y).isWithin(3f).of(300f)
            shown = t.baseComposite.copy(Bitmap.Config.ARGB_8888, true)
            t.surface!!.draw(android.graphics.Canvas(shown), t.piece!!, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
            vm.applyTransform()
            assertThat(picture(500, 200)).isEqualTo(0xFF3070D0.toInt())
            assertThat(picture(310, 250)).isEqualTo(0xFFFFFFFF.toInt())
            assertThat(picture(500, 650)).isEqualTo(0xFF3070D0.toInt())
            assertThat(c.renderComposite().sameAs(shown)).isTrue()
            c.undo()
            assertThat(picture(500, 200)).isEqualTo(0xFFFFFFFF.toInt())
        }
    }

    @Test
    fun theFourCorners_givePerspective_onlyInTheSelection() {
        fill(0xFF3070D0L, box(100f, 100f, 900f, 900f))
        vm.setSelection(box(300f, 300f, 700f, 700f))
        canvas()
        vm.selectTool(StudioTool.MOVE)
        vm.updateTransform { it.copy(translateX = 10f) }
        vm.setTransformMesh(1)
        rule.runOnIdle { assertThat(vm.uiState.value.transform!!.mesh[0].x).isWithin(1.5f).of(310f) }
        pen(Vec2(310f, 300f), Vec2(410f, 300f))
        pen(Vec2(710f, 300f), Vec2(610f, 300f))
        rule.runOnIdle {
            // A square seen in perspective: its middle is nearer to the short side.
            val middle = vm.uiState.value.transform!!.surface!!.at(0.5f, 0.5f)
            assertThat(middle.y).isLessThan(450f)
            vm.applyTransform()
            assertThat(picture(330, 320)).isEqualTo(0xFFFFFFFF.toInt())
            assertThat(picture(500, 500)).isEqualTo(0xFF3070D0.toInt())
            assertThat(picture(200, 200)).isEqualTo(0xFF3070D0.toInt())
            assertThat(vm.uiState.value.selection[0].x).isWithin(4f).of(410f)
        }
    }

    private fun shot(name: String) = System.getenv("ARTIUM_SHOTS")?.let { dir ->
        rule.waitForIdle()
        rule.runOnIdle {
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(b))
            File(dir).mkdirs()
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h900dp-mdpi")
    fun theLayerPanel_makesAndEditsACurve_andPicksABlendMode() {
        if (vm.uiState.value.studioMode != StudioMode.ADVANCED) vm.toggleStudioMode()
        fill(0xFFD08060L, box(100f, 100f, 900f, 900f))
        rule.setContent {
            view = LocalView.current
            StudioScreen(
                canvasView = canvasView, viewModel = vm,
                lessonGuideViewModel = LessonGuideViewModel(com.pashkite.artium.core.content.CurriculumLoader(ApplicationProvider.getApplicationContext()), PoseFakeSettings()),
            )
        }
        rule.waitForIdle()
        rule.onAllNodesWithText("＋ 보정 레이어").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("커브").performClick()
        rule.runOnIdle { assertThat(active.props.adjustment!!.kind).isEqualTo(AdjustmentKind.CURVES) }
        val steps = state.undoDepth
        val before = picture(500, 500)
        rule.onNodeWithTag("curve_box", useUnmergedTree = true).performScrollTo().performTouchInput {
            down(Offset(width * 0.5f, height * 0.5f)); for (i in 1..6) moveTo(Offset(width * 0.5f, height * (0.5f - 0.05f * i))); up()
        }
        rule.runOnIdle {
            val curve = active.props.adjustment!!.curve
            assertWithMessage("$curve").that(curve).hasSize(3)
            assertThat(curve[1].y).isGreaterThan(0.7f)
            // One drag is one step back.
            assertThat(state.undoDepth).isEqualTo(steps + 1)
            assertThat(android.graphics.Color.green(picture(500, 500))).isGreaterThan(android.graphics.Color.green(before) + 20)
        }
        shot("layers-curve")
        rule.runOnIdle { c.undo(); assertThat(active.props.adjustment).isEqualTo(Adjustment(AdjustmentKind.CURVES)); c.selectLayer(state.layers.first().id) }
        rule.onAllNodesWithText("혼합: 표준").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("소프트 라이트").performScrollTo().performClick()
        rule.runOnIdle { assertThat(active.props.blendMode).isEqualTo(BlendModeType.SOFT_LIGHT) }
        rule.onAllNodesWithText("＋ 마스크").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("모두 보이게 시작").performClick()
        rule.runOnIdle { assertThat(state.editingMask).isTrue() }
        shot("layers-mask")
        rule.runOnIdle { vm.selectTool(StudioTool.SELECT_SIMILAR); vm.selectSimilar(Vec2(500f, 500f)) }
        rule.waitUntil(5_000) { vm.hasSelection }
        shot("select-similar")
    }

    @Test
    fun coloursOfTheLayer_canBeChangedForGood() {
        fill(0xFFFF0000L, box(0f, 0f, 500f, 500f))
        vm.adjustPixels(Adjustment(AdjustmentKind.HUE, hue = 120f))
        assertThat(active.rasterBitmap!!.getPixel(250, 250)).isEqualTo(0xFF00FF00.toInt())
        assertThat(c.getCommandHistory().last()).isInstanceOf(DocumentCommand.ApplyAdjustment::class.java)
        c.undo()
        assertThat(active.rasterBitmap!!.getPixel(250, 250)).isEqualTo(0xFFFF0000.toInt())
    }
}
