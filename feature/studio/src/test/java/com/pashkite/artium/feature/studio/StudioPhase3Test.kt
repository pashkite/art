package com.pashkite.artium.feature.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import com.pashkite.artium.feature.learning.renderLessonDiagramBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Studio phase 3: phone 간단/전문가 layouts and the lesson ↔ studio loop. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioPhase3Test {

    private val dispatcher = UnconfinedTestDispatcher()
    private val models = mutableListOf<StudioViewModel>()
    private var mainInstalled = false

    // Compose's rule disposes its content and joins its effects AFTER @After.
    // Reset Main only after that rule has finished, then cancel/join every
    // model created in this test so no late autosave can touch the next Main.
    @get:Rule(order = 0)
    val mainCleanup = object : ExternalResource() {
        override fun after() {
            if (!mainInstalled) return
            try {
                val jobs = models.map { checkNotNull(it.viewModelScope.coroutineContext[Job]) }
                jobs.forEach { it.cancel() }
                dispatcher.scheduler.runCurrent()
                runBlocking { withTimeout(5_000L) { jobs.joinAll() } }
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun newModel(
        settings: Phase3FakeSettings,
        io: CoroutineDispatcher = dispatcher,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = StudioViewModel(ctx, Phase3FakeProjects(), settings, io, handle).also { models += it }

    private lateinit var settings: Phase3FakeSettings
    private lateinit var vm: StudioViewModel
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mainInstalled = true
        settings = Phase3FakeSettings()
        vm = newModel(settings)
        vm.selectWorkspaceTab(StudioWorkspaceTab.CANVAS)
    }

    @Test
    fun studioMode_isKeptInTheRestoreState_andComesBackAfterProcessDeath() {
        val handle = androidx.lifecycle.SavedStateHandle()
        val first = newModel(Phase3FakeSettings(), handle = handle)
        first.setStudioMode(StudioMode.ADVANCED)
        assertThat(StudioRestoreState.read(handle)?.studioMode).isEqualTo(StudioMode.ADVANCED)
        // A new process gets the same handle back; settings there start from defaults (BEGINNER).
        val restored = newModel(Phase3FakeSettings(), handle = handle)
        assertThat(restored.uiState.value.studioMode).isEqualTo(StudioMode.ADVANCED)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun phoneBarToggle_switchesBetweenSimpleDockAndProPanel() {
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                val ui by vm.uiState.collectAsState()
                val canvas by vm.drawingController.state.collectAsState()
                androidx.compose.foundation.layout.Column {
                    StudioModeToggle(ui.studioMode, vm::setStudioMode)
                    if (ui.studioMode == StudioMode.BEGINNER) {
                        SimpleThumbDock(ui, canvas, vm)
                        FloatingSizeOpacitySliders(canvas, vm)
                    } else {
                        ProMicroToolRail(ui, vm)
                        ProBottomPanel(ui, canvas, vm)
                    }
                }
            }
        }
        composeRule.onNodeWithTag("simple_thumb_dock").assertIsDisplayed()
        SIMPLE_DOCK_LABELS.forEach { composeRule.onNodeWithContentDescription(it).assertIsDisplayed() }
        // The floating slider sets the brush size through its accessibility action too.
        composeRule.onNodeWithTag("vslider_브러시 크기").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        assertThat(vm.drawingController.state.value.brushSizePx).isWithin(0.01f).of(40f)

        composeRule.onNodeWithContentDescription("전문가 모드").assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.studioMode).isEqualTo(StudioMode.ADVANCED)
        assertThat(settings.current.studioMode).isEqualTo(StudioMode.ADVANCED)
        composeRule.onNodeWithTag("pro_bottom_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("pro_brush_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("pro_layer_strip").assertIsDisplayed()
        PRO_RAIL_LABELS.forEach { composeRule.onNodeWithContentDescription(it).assertExists() }
        composeRule.onNodeWithContentDescription("이동·변형").performSemanticsAction(SemanticsActions.OnClick)
        assertThat(vm.uiState.value.activeTool).isEqualTo(StudioTool.MOVE)
        composeRule.onNodeWithContentDescription("간단 모드").performClick()
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.statusBannerKo).startsWith("간단 모드")
        assertThat(settings.current.studioMode).isEqualTo(StudioMode.BEGINNER)
    }

    @Test
    fun oledTokens_areTheAgreedValues_andElevationAddsNoTint() {
        fun hex(c: androidx.compose.ui.graphics.Color) = Integer.toHexString(c.toArgb()).uppercase()
        assertThat(hex(StudioDarkColors.background)).isEqualTo("FF000000")
        assertThat(hex(StudioDarkColors.surface)).isEqualTo("FF0E0E10")
        assertThat(hex(StudioDarkColors.surfaceVariant)).isEqualTo("FF16161A")
        assertThat(hex(StudioDarkColors.secondaryContainer)).isEqualTo("FF1F1F24")
        assertThat(hex(StudioDarkColors.primaryContainer)).isEqualTo("FF2B3A5C")
        assertThat(Selected).isEqualTo(StudioDarkColors.primaryContainer)
        assertThat(StudioDarkColors.surfaceTint.alpha).isEqualTo(0f)
        assertThat(StudioTouchTarget.value).isAtLeast(48f)
    }

    @Test
    fun lessonGuide_isBuiltFromTheBundledCurriculum() {
        val bundle = CurriculumLoader(ctx).load()
        val guide = buildLessonGuide(bundle, "F01-01", showAdultNude = false)
        assertThat(guide).isNotNull()
        assertThat(guide!!.diagrams).isNotEmpty()
        assertThat(guide.title).startsWith("F01-01")
        assertThat(buildLessonGuide(bundle, "NO-SUCH-LESSON", showAdultNude = false)).isNull()
    }

    @Test
    fun phoneLessonCard_sitsAwayFromTheSlidersAndTheToolRail() {
        val right = com.pashkite.artium.core.model.HandMode.RIGHT
        val left = com.pashkite.artium.core.model.HandMode.LEFT
        // 간단: sliders on the thumb side (right for right hand) → card on the left.
        assertThat(lessonPipAtStart(StudioMode.BEGINNER, right)).isTrue()
        assertThat(lessonPipAtStart(StudioMode.BEGINNER, left)).isFalse()
        // 전문가: tool rail on the other side (left for right hand) → card on the right.
        assertThat(lessonPipAtStart(StudioMode.ADVANCED, right)).isFalse()
        assertThat(lessonPipAtStart(StudioMode.ADVANCED, left)).isTrue()
    }

    @Test
    @Config(qualifiers = "w1200dp-h900dp-land")
    fun tabletSubTools_filterAndSelectCustomBrushes() {
        val presets = vm.uiState.value.brushes
        val pen = presets.first { !it.brushType.name.startsWith("ERASER") }
        val eraser = presets.first { it.brushType.name.startsWith("ERASER") }
        vm.drawingController.selectBrush(pen)
        vm.saveSelectedBrushAsCustom("나의 펜")
        vm.drawingController.selectBrush(eraser)
        vm.saveSelectedBrushAsCustom("나의 지우개")
        composeRule.setContent {
            val ui by vm.uiState.collectAsState()
            val canvas by vm.drawingController.state.collectAsState()
            SubToolPanel(ui, canvas, vm, onCollapse = {})
        }
        composeRule.onNodeWithText("나의 지우개").assertDoesNotExist()
        composeRule.onNodeWithText("나의 펜").assertIsDisplayed().performClick()
        assertThat(vm.drawingController.state.value.selectedBrush.nameKo).isEqualTo("나의 펜")
        composeRule.runOnIdle { vm.selectTool(StudioTool.ERASER) }
        composeRule.onNodeWithText("나의 펜").assertDoesNotExist()
        composeRule.onNodeWithText("나의 지우개").assertIsDisplayed().performClick()
        assertThat(vm.drawingController.state.value.selectedBrush.nameKo).isEqualTo("나의 지우개")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun pipAtEnd_clampsAfterDraggingRestoringAndExpandingInAShorterCanvas() {
        val guide = buildLessonGuide(CurriculumLoader(ctx).load(), "F01-01", false)!!
        val small = mutableStateOf(false)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            val bounds = if (small.value) Modifier.size(220.dp, 190.dp) else Modifier.size(340.dp, 500.dp)
            LessonPipCard(guide, 0, {}, {}, vm, modifier = bounds, atStart = false)
        }
        val card = composeRule.onNodeWithTag("lesson_pip")
        assertThat(card.getUnclippedBoundsInRoot().right.value).isWithin(1f).of(340f)
        composeRule.onNodeWithContentDescription("레슨 가이드 접기").performClick()
        card.performTouchInput { swipe(center, center + Offset(-3000f, 3000f)) }
        assertThat(card.getUnclippedBoundsInRoot().left.value).isWithin(1f).of(0f)
        assertThat(card.getUnclippedBoundsInRoot().bottom.value).isWithin(1f).of(500f)
        small.value = true
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithContentDescription("레슨 가이드 펼치기").assertIsDisplayed().performClick()
        val expanded = card.getUnclippedBoundsInRoot()
        assertThat(expanded.left.value).isWithin(1f).of(0f)
        assertThat(expanded.bottom.value).isAtMost(191f)
        composeRule.onNodeWithTag("send_guide_to_canvas").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("레슨 닫기").assertIsDisplayed()
    }

    @Test
    fun queuedLessonGuides_shareOneRemainingSlot_andKeepTheLatestSelection() {
        val io = StandardTestDispatcher(dispatcher.scheduler)
        val studio = newModel(settings, io)
        val controller = studio.drawingController
        controller.resetNewDocument(newWidthPx = 16, newHeightPx = 16)
        val first = controller.state.value.activeLayerId
        repeat(62) { studio.addLayer(LayerType.VECTOR) }
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        studio.placeLessonGuide(bitmap, "A")
        studio.placeLessonGuide(bitmap, "B")
        assertThat(controller.state.value.layers).hasSize(63)
        controller.selectLayer(first)
        io.scheduler.runCurrent()
        val state = controller.state.value
        assertThat(state.layers).hasSize(64)
        assertThat(state.layers.last().props.isReferenceLayer).isTrue()
        assertThat(state.activeLayerId).isEqualTo(first)
        assertThat(studio.uiState.value.statusBannerKo).contains("64")
    }

    @Test
    fun queuedLessonGuide_cannotEnterAnotherProject() {
        val io = StandardTestDispatcher(dispatcher.scheduler)
        val studio = newModel(settings, io)
        studio.placeLessonGuide(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888), "A")
        studio.drawingController.resetNewDocument(newWidthPx = 16, newHeightPx = 16)
        val before = studio.drawingController.state.value
        io.scheduler.runCurrent()
        val after = studio.drawingController.state.value
        assertThat(after.layers).isEqualTo(before.layers)
        assertThat(after.activeLayerId).isEqualTo(before.activeLayerId)
    }

    @Test
    fun splitPaneWidth_staysBetween320And380() {
        assertThat(clampLessonPaneWidth(200.dp)).isEqualTo(320.dp)
        assertThat(clampLessonPaneWidth(350.dp)).isEqualTo(350.dp)
        assertThat(clampLessonPaneWidth(500.dp)).isEqualTo(380.dp)
        assertThat(PIP_WIDTH.value).isIn(com.google.common.collect.Range.closed(140f, 180f))
    }

    @Test
    fun lessonDiagram_rendersToABitmap_withLines() {
        val bundle = CurriculumLoader(ctx).load()
        val diagram = buildLessonGuide(bundle, "F01-01", false)!!.diagrams.first()
        val bmp = renderLessonDiagramBitmap(diagram, 400, 320)
        val px = IntArray(400 * 320).also { bmp.getPixels(it, 0, 400, 0, 0, 400, 320) }
        assertThat(px.count { AColor.alpha(it) > 0 }).isGreaterThan(200)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun pipCard_sendsTheDiagramToTheCanvasAsAReferenceLayer_keepingTheActiveLayer() {
        val guide = buildLessonGuide(CurriculumLoader(ctx).load(), "F01-01", false)!!
        val activeBefore = vm.drawingController.state.value.activeLayerId
        val layersBefore = vm.drawingController.state.value.layers.size
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                LessonPipCard(guide, step = 0, onStep = {}, onClose = {}, viewModel = vm, modifier = Modifier)
            }
        }
        composeRule.onNodeWithTag("lesson_pip").assertIsDisplayed()
        composeRule.onNodeWithTag("send_guide_to_canvas").performSemanticsAction(SemanticsActions.OnClick)
        // Placing the layer, setting its opacity and re-selecting the drawing layer are three steps on the
        // view model's coroutine; wait until all three have landed, then check each.
        composeRule.waitUntil(10_000) {
            val st = vm.drawingController.state.value
            st.layers.size == layersBefore + 1 &&
                kotlin.math.abs(st.layers.last().props.opacity - 0.45f) < 0.01f &&
                st.activeLayerId == activeBefore
        }
        val state = vm.drawingController.state.value
        val guideLayer = state.layers.last()
        assertThat(guideLayer.props.isReferenceLayer).isTrue()
        assertThat(guideLayer.props.opacity).isWithin(0.01f).of(0.45f)
        assertThat(state.activeLayerId).isEqualTo(activeBefore)
    }
}

private class Phase3FakeSettings : SettingsRepository {
    private val flow = MutableStateFlow(UserSettings())
    val current: UserSettings get() = flow.value
    override val settings: Flow<UserSettings> = flow
    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        flow.value = transform(flow.value)
    }
    override suspend fun resetToDefaults() {
        flow.value = UserSettings()
    }
}

private class Phase3FakeProjects : ProjectRepository {
    private val projects = MutableStateFlow<List<Project>>(emptyList())
    override fun observeActiveProjects(): Flow<List<Project>> = projects.map { list -> list.filter { !it.isTrashed } }
    override fun observeTrashedProjects(): Flow<List<Project>> = projects.map { list -> list.filter { it.isTrashed } }
    override suspend fun getById(projectId: String): Project? = projects.value.firstOrNull { it.id == projectId }
    override suspend fun upsert(project: Project) { projects.value = projects.value.filterNot { it.id == project.id } + project }
    override suspend fun softDelete(projectId: String, deletedAtMs: Long) {}
    override suspend fun restoreFromTrash(projectId: String) {}
    override suspend fun permanentlyDelete(projectId: String) { projects.value = projects.value.filterNot { it.id == projectId } }
    override suspend fun purgeExpiredTrash(nowMs: Long, retentionDays: Int): Int = 0
    override suspend fun clearCache(): Long = 0L
}
