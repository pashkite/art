package com.pashkite.artium.feature.studio

import android.content.Context
import android.graphics.Color as AColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import com.pashkite.artium.feature.learning.renderLessonDiagramBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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

/** Studio phase 3: phone 간단/전문가 layouts and the lesson ↔ studio loop. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioPhase3Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var settings: Phase3FakeSettings
    private lateinit var vm: StudioViewModel
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings = Phase3FakeSettings()
        vm = StudioViewModel(ctx, Phase3FakeProjects(), settings, dispatcher)
        vm.selectWorkspaceTab(StudioWorkspaceTab.CANVAS)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun studioMode_isKeptInTheRestoreState_andComesBackAfterProcessDeath() {
        val handle = androidx.lifecycle.SavedStateHandle()
        val first = StudioViewModel(ctx, Phase3FakeProjects(), Phase3FakeSettings(), dispatcher, handle)
        first.setStudioMode(StudioMode.ADVANCED)
        assertThat(StudioRestoreState.read(handle)?.studioMode).isEqualTo(StudioMode.ADVANCED)
        // A new process gets the same handle back; settings there start from defaults (BEGINNER).
        val restored = StudioViewModel(ctx, Phase3FakeProjects(), Phase3FakeSettings(), dispatcher, handle)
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
    }

    @Test
    fun oledTokens_areTheAgreedValues_andElevationAddsNoTint() {
        fun hex(c: androidx.compose.ui.graphics.Color) = Integer.toHexString(c.toArgb()).uppercase()
        assertThat(hex(StudioDarkColors.background)).isEqualTo("FF000000")
        assertThat(hex(StudioDarkColors.surface)).isEqualTo("FF0E0E10")
        assertThat(hex(StudioDarkColors.surfaceVariant)).isEqualTo("FF16161A")
        assertThat(hex(StudioDarkColors.secondaryContainer)).isEqualTo("FF1F1F24")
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
