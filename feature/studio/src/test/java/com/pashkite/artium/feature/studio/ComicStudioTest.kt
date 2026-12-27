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
class ComicStudioTest {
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
                editing = CanvasEditing(selection = ui.selection, onSelection = vm::select, onSelectSimilar = vm::selectSimilar, onCannotPaint = vm::cannotPaint, transform = ui.transform, objects = when (ui.activeTool) { StudioTool.LINE_EDIT -> vm.lineEditor; StudioTool.PANELS -> vm.panelEditor; StudioTool.TEXT -> vm.lettering; else -> null }, onTransformDrag = vm::dragTransform, onTransformHold = vm::holdTransform),
                modifier = Modifier.fillMaxSize(),
            )
        }
        rule.waitForIdle()
    }

    private fun tap(at: Vec2) = pen(at, at)

    @Test
    fun aLineIsPickedAndBentWithThePen() {
        vm.addLayer(LayerType.VECTOR)
        canvas()
        c.selectBrush(DefaultBrushes.byId("brush_ink_gpen")); c.setBrushSize(16f)
        pen(Vec2(200f, 500f), Vec2(800f, 500f))
        vm.selectTool(StudioTool.LINE_EDIT)
        tap(Vec2(400f, 500f))
        val steps = state.undoDepth
        rule.runOnIdle { assertThat(vm.lineEditor.line).isNotNull(); assertThat(picture(500, 420)).isEqualTo(-1) }
        // Taken anywhere on the line, not only at a handle.
        pen(Vec2(500f, 500f), Vec2(500f, 400f))
        rule.runOnIdle {
            assertThat(state.undoDepth).isEqualTo(steps + 1)
            val p = vm.lineEditor.line!!.renderedPoints
            assertThat(p.minOf { it.y }).isWithin(6f).of(400f)
            assertThat(p.first().y).isWithin(3f).of(500f)
            assertThat(android.graphics.Color.red(picture(500, 401))).isLessThan(120)
            vm.lineEditor.mode = LineEditor.Mode.CUT
        }
        tap(Vec2(300f, vm.lineEditor.line!!.renderedPoints.minBy { kotlin.math.abs(it.x - 300f) }.y))
        rule.runOnIdle { assertThat(active.vectorStrokes).hasSize(2); vm.lineEditor.delete(); assertThat(active.vectorStrokes).hasSize(1); c.undo(); c.undo(); c.undo(); assertThat(active.vectorStrokes).hasSize(1); assertThat(picture(500, 420)).isEqualTo(-1) }
    }

    @Test
    fun aBalloonIsPlaced_movedByPen_andItsWordsAreChanged() {
        canvas()
        vm.selectTool(StudioTool.TEXT)
        tap(Vec2(300f, 300f))
        rule.runOnIdle {
            assertThat(vm.uiState.value.textDraftAt!!.x).isWithin(3f).of(300f)
            vm.commitText("안녕!", com.pashkite.artium.core.model.BalloonShape.SHOUT, "app:Jua_400Regular")
            assertThat(active.type).isEqualTo(LayerType.TEXT)
        }
        val before = vm.lettering.content!!
        pen(before.position, Vec2(before.position.x + 200f, before.position.y + 150f))
        val moved = vm.lettering.content!!
        rule.runOnIdle {
            assertThat(moved.position.x).isWithin(4f).of(before.position.x + 200f)
            assertThat(moved.look!!.balloon!!.tail!!.y).isWithin(4f).of(before.look!!.balloon!!.tail!!.y + 150f)
        }
        pen(moved.look!!.balloon!!.tail!!, Vec2(900f, 800f))
        rule.runOnIdle { assertThat(vm.lettering.content!!.look!!.balloon!!.tail!!.x).isWithin(4f).of(900f) }
        // A tap on the chosen text changes its words.
        tap(moved.position)
        rule.runOnIdle {
            assertThat(vm.uiState.value.rewritingText).isTrue()
            vm.commitRewrite("훨씬 더 길어진 대사입니다!")
            val b = vm.lettering.content!!
            assertThat(b.text).startsWith("훨씬")
            assertThat(b.look!!.balloon!!.halfWidth).isGreaterThan(moved.look!!.balloon!!.halfWidth)
            repeat(3) { c.undo() }
            assertThat(vm.lettering.content!!.position.x).isWithin(1f).of(before.position.x)
            // Placing it was one step, too.
            c.undo()
            assertThat(state.layers).hasSize(1)
        }
    }

    @Test
    fun aToneAppearsInTheSelection_orUnderTheBrush() {
        canvas()
        vm.setSelection(box(100f, 100f, 400f, 400f))
        vm.addToneLayer(com.pashkite.artium.core.model.ToneKind.DOTS)
        fun inked(x0: Int, y0: Int) = (0 until 60 * 60).count { picture0.getPixel(x0 + it % 60, y0 + it / 60) != -1 }
        rule.runOnIdle { picture0 = c.renderComposite(); assertThat(inked(200, 200)).isGreaterThan(400); assertThat(inked(600, 600)).isEqualTo(0); assertThat(vm.hasSelection).isFalse() }
        vm.addToneLayer(com.pashkite.artium.core.model.ToneKind.LINES)
        c.selectBrush(DefaultBrushes.byId("brush_cel")); c.setBrushSize(120f)
        pen(Vec2(500f, 650f), Vec2(800f, 650f))
        rule.runOnIdle { picture0 = c.renderComposite(); assertThat(inked(620, 620)).isIn(600..2600); assertThat(inked(620, 850)).isEqualTo(0) }
    }
    private lateinit var picture0: Bitmap

    @Test
    fun panelsAreCutWithThePen_andLimitDrawing() {
        canvas()
        vm.selectTool(StudioTool.PANELS)
        pen(Vec2(10f, 500f), Vec2(990f, 500f))
        rule.runOnIdle { assertThat(vm.uiState.value.statusBannerKo).contains("컷 만들기"); vm.makePanels(com.pashkite.artium.core.drawing.tools.Panels.Layout.ONE) }
        pen(Vec2(10f, 500f), Vec2(1060f, 510f))
        rule.runOnIdle { assertThat(vm.panelEditor.spec!!.frames).hasSize(2) }
        tap(Vec2(500f, 300f))
        rule.runOnIdle {
            assertThat(vm.panelEditor.picked).isEqualTo(0)
            vm.selectPanel()
            assertThat(vm.uiState.value.selection).hasSize(4)
            c.selectBrush(DefaultBrushes.byId("brush_cel")); c.setBrushSize(60f); c.setBrushColor(0xFFD04040L)
        }
        pen(Vec2(500f, 200f), Vec2(500f, 900f))
        rule.runOnIdle { assertThat(picture(500, 300)).isEqualTo(0xFFD04040.toInt()); assertThat(picture(500, 800)).isEqualTo(-1) }
        vm.selectTool(StudioTool.PANELS)
        tap(Vec2(500f, 300f))
        rule.runOnIdle { vm.panelEditor.joining = true }
        tap(Vec2(500f, 800f))
        rule.runOnIdle { assertThat(vm.panelEditor.spec!!.frames).hasSize(1) }
    }

    @Test
    fun theWebtoonLayout_entersTheCanvasAsLayersThatCanBeChanged() {
        vm.addWebtoonPanel(com.pashkite.artium.core.drawing.media.ScreentonePattern.DOT_GRID, 300f, 30f)
        vm.addWebtoonPanel(null, 300f, 30f)
        vm.addSpeechBubble("생각 중", com.pashkite.artium.core.drawing.media.SpeechBubbleStyle.THOUGHT_CLOUD)
        val drawOn = state.activeLayerId
        vm.applyWebtoonToCanvas()
        assertThat(state.layers.map { it.type }).containsExactly(LayerType.RASTER, LayerType.TONE, LayerType.PANELS, LayerType.TEXT).inOrder()
        assertThat(state.activeLayerId).isEqualTo(drawOn)
        assertThat(state.layers[2].props.panels!!.frames).hasSize(2)
        assertThat(state.layers[3].textContent!!.look!!.balloon!!.shape).isEqualTo(com.pashkite.artium.core.model.BalloonShape.THOUGHT)
    }

    @Test
    fun applyingWebtoonWithTooFewLayers_isRejectedBeforeChangingTheArtwork() {
        // Vector layers are empty and cheap; leave room for only one layer.
        repeat(62) { vm.addLayer(LayerType.VECTOR) }
        vm.addWebtoonPanel(com.pashkite.artium.core.drawing.media.ScreentonePattern.DOT_GRID, 300f, 30f)
        vm.addSpeechBubble("테스트")
        val beforeIds = state.layers.map { it.id }
        val beforeActive = state.activeLayerId
        val beforeUndo = state.undoDepth
        vm.applyWebtoonToCanvas()
        assertThat(state.layers.map { it.id }).isEqualTo(beforeIds)
        assertThat(state.activeLayerId).isEqualTo(beforeActive)
        assertThat(state.undoDepth).isEqualTo(beforeUndo)
        assertThat(vm.uiState.value.statusBannerKo).contains("레이어가 부족")
    }

    @Test
    fun aFontIdMustBeAContentAddress_notAFilePath() {
        val book = com.pashkite.artium.core.drawing.tools.FontBook
        assertThat(book.isFileId(book.idOf(byteArrayOf(1, 2, 3)))).isTrue()
        listOf("file:../secret", "file:/data/private", "file:123", "file:abcdefghijklmnopqrstuvwx").forEach {
            assertThat(book.isFileId(it)).isFalse()
        }
    }

    @Test
    fun aFontOfTheUser_isKept_andGoesWithTheArtwork() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val file = File(app.cacheDir, "손글씨.ttf").apply { outputStream().use { o -> app.assets.open("fonts/DoHyeon_400Regular.ttf").use { it.copyTo(o) } } }
        var id = ""
        vm.importFont(android.net.Uri.fromFile(file)) { id = it }
        assertThat(id).startsWith("file:")
        assertThat(vm.ownFonts.value.single().name).isEqualTo("손글씨")
        assertThat(com.pashkite.artium.core.drawing.tools.FontBook.has(id)).isTrue()
        val bad = File(app.cacheDir, "그림.png").apply { writeBytes(ByteArray(5000)) }
        id = ""
        vm.importFont(android.net.Uri.fromFile(bad)) { id = it }
        assertThat(id).isEmpty()
        assertThat(vm.uiState.value.statusBannerKo).contains("글꼴을 읽지 못했습니다")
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
    fun aComicPage_isMadeOnTheRealScreen() {
        if (vm.uiState.value.studioMode != StudioMode.ADVANCED) vm.toggleStudioMode()
        rule.setContent {
            view = LocalView.current
            com.pashkite.artium.feature.studio.StudioScreen(
                canvasView = canvasView, viewModel = vm,
                lessonGuideViewModel = LessonGuideViewModel(com.pashkite.artium.core.content.CurriculumLoader(ApplicationProvider.getApplicationContext()), PoseFakeSettings()),
            )
        }
        rule.waitForIdle()
        rule.runOnIdle { vm.selectTool(StudioTool.PANELS) }
        rule.onNodeWithText("컷 만들기").performClick()
        rule.onNodeWithText("페이지 5칸").performClick()
        rule.runOnIdle {
            assertThat(vm.panelEditor.spec!!.frames).hasSize(5)
            vm.setSelection(vm.panelEditor.spec!!.frames[0]); vm.addToneLayer(com.pashkite.artium.core.model.ToneKind.FOCUS)
            vm.setSelection(vm.panelEditor.spec!!.frames[1]); vm.addToneLayer(com.pashkite.artium.core.model.ToneKind.DOTS)
            vm.commitTone(state.activeLayerId, active.props.tone!!.copy(density = 0.6f, from = Vec2(0f, 420f), to = Vec2(0f, 720f)))
        }
        shot("comic-tone")
        rule.runOnIdle {
            vm.selectTool(StudioTool.TEXT)
            for ((at, words, shape, font) in listOf(
                listOf(Vec2(540f, 230f), "이걸로\n끝이다!!", com.pashkite.artium.core.model.BalloonShape.SHOUT, "app:BlackHanSans_400Regular"),
                listOf(Vec2(300f, 520f), "정말 괜찮을까…", com.pashkite.artium.core.model.BalloonShape.THOUGHT, "app:NanumPenScript_400Regular"),
                listOf(Vec2(850f, 520f), "그날 밤,", com.pashkite.artium.core.model.BalloonShape.BOX, "app:NanumMyeongjo_400Regular"),
                listOf(Vec2(280f, 860f), "쉿, 조용히", com.pashkite.artium.core.model.BalloonShape.WHISPER, "app:Jua_400Regular"),
                listOf(Vec2(760f, 860f), "안녕!\n잘 지냈어?", com.pashkite.artium.core.model.BalloonShape.OVAL, "app:DoHyeon_400Regular"),
            )) { vm.beginTextAt(at as Vec2); vm.commitText(words as String, shape as com.pashkite.artium.core.model.BalloonShape, font as String) }
        }
        rule.onNodeWithText("세로쓰기").performScrollTo().performClick()
        rule.runOnIdle { assertThat(vm.lettering.content!!.look!!.vertical).isTrue(); c.undo() }
        rule.onNodeWithText("내용 고치기").performScrollTo()
        shot("comic-text")
        rule.runOnIdle {
            c.selectLayer(state.layers.first().id); vm.addLayer(LayerType.VECTOR); vm.selectTool(StudioTool.LINE_EDIT)
        }
        rule.onNodeWithText("고칠 선을 누르세요").assertExists()
    }
}
