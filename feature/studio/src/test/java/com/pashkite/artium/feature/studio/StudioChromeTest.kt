package com.pashkite.artium.feature.studio

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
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

/**
 * The studio's single top bar, its "더보기" sheet and the tablet panel rules: what each screen width shows,
 * 48dp touch targets, and that the choices are saved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StudioChromeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var settings: ChromeFakeSettings
    private lateinit var vm: StudioViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings = ChromeFakeSettings()
        vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), ChromeFakeProjects(), settings, dispatcher)
        vm.selectWorkspaceTab(StudioWorkspaceTab.CANVAS)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun setBar(wide: Boolean, roomy: Boolean) {
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                val ui by vm.uiState.collectAsState()
                val canvas by vm.drawingController.state.collectAsState()
                var more by remember { mutableStateOf(false) }
                StudioUnifiedTopBar(
                    ui = ui,
                    canvas = canvas,
                    projectCount = 3,
                    projectDpi = null,
                    wide = wide,
                    roomy = roomy,
                    viewModel = vm,
                    onMore = { more = true },
                )
                if (more) StudioMoreSheet(ui, canvas, null, wide, vm, onDismiss = { more = false })
            }
        }
    }

    private fun SemanticsNodeInteraction.assertTouchTargetAtLeast48(): SemanticsNodeInteraction {
        val b = getUnclippedBoundsInRoot()
        assertThat(b.width.value).isAtLeast(48f - 0.5f)
        assertThat(b.height.value).isAtLeast(48f - 0.5f)
        return this
    }

    // Robolectric's default screen is 320 × 470dp; give each test the screen it describes.
    @Test
    @Config(qualifiers = PHONE)
    fun phoneBar_isOne48dpRow_withModeToggleUndoRedoAndMore() {
        setBar(wide = false, roomy = false)

        val bar = composeRule.onNodeWithTag("studio_top_bar").assertIsDisplayed()
        assertThat(bar.getUnclippedBoundsInRoot().height.value).isWithin(0.5f).of(48f)

        listOf("뒤로 (저장 후 나가기)", "간단 모드", "전문가 모드", "실행 취소", "다시 실행", "더보기").forEach { cd ->
            composeRule.onNodeWithContentDescription(cd).assertIsDisplayed()
        }
        // Moved into the sheet on phones.
        listOf("펜 진단", "집중 모드", "타임랩스 · 녹화 대기").forEach { cd ->
            composeRule.onNode(hasContentDescription(cd)).assertDoesNotExist()
        }
        // Every button in the bar has a 48 × 48dp touch target.
        composeRule.onAllNodes(hasClickAction() and hasAnyAncestorTag("studio_top_bar")).fetchSemanticsNodes().also {
            assertThat(it).isNotEmpty()
        }.forEach { node ->
            assertThat(node.boundsInRoot.width).isAtLeast(composeRule.density.run { 47.5.dp.toPx() })
            assertThat(node.boundsInRoot.height).isAtLeast(composeRule.density.run { 47.5.dp.toPx() })
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneMoreSheet_holdsSaveTimelapseGridFocusModeAndHand_andHandIsSaved() {
        setBar(wide = false, roomy = false)
        composeRule.onNodeWithTag("studio_more_button").performClick()
        composeRule.waitForIdle()

        listOf("저장·내보내기", "타임랩스", "격자", "집중 모드", "나중에 보정", "스튜디오 모드", "손잡이").forEach { label ->
            assertThat(composeRule.onAllNodesWithText(label).fetchSemanticsNodes()).isNotEmpty()
        }
        // The sheet is its own window; under Robolectric an injected touch there does not reach the chip
        // reliably, so the test runs the chip's click action (the touch path is covered on the emulator
        // by the UI screenshot run).
        composeRule.onNodeWithText("왼손 (미러)").assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.handMode).isEqualTo(HandMode.LEFT)
        assertThat(settings.current.handMode).isEqualTo(HandMode.LEFT)

        // An action closes the sheet and does its job.
        composeRule.onNodeWithText("집중 모드").assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.focusMode).isTrue()
    }

    @Test
    @Config(qualifiers = TABLET)
    fun tabletBar_showsWorkspaceTabsAndTools_andTabsSwitchWorkspace() {
        setBar(wide = true, roomy = true)

        composeRule.onNodeWithText("저장·내보내기").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("집중 모드").assertIsDisplayed().assertTouchTargetAtLeast48()
        composeRule.onNodeWithContentDescription("실행 취소").assertTouchTargetAtLeast48()
        composeRule.onNodeWithTag("studio_timelapse_pill").assertIsDisplayed()

        composeRule.onNodeWithTag("studio_tab_GALLERY").assertTouchTargetAtLeast48().performClick()
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.workspaceTab).isEqualTo(StudioWorkspaceTab.GALLERY)
        // Off the canvas the drawing controls leave the bar.
        composeRule.onNode(hasContentDescription("실행 취소")).assertDoesNotExist()
    }

    @Test
    fun subToolPanel_autoCollapsesBelow1100dp_andFollowsSavedChoiceAbove() {
        assertThat(subToolPanelOpen(1000.dp, saved = true, openedOnNarrow = false)).isFalse()
        assertThat(subToolPanelOpen(1000.dp, saved = true, openedOnNarrow = true)).isTrue()
        assertThat(subToolPanelOpen(1100.dp, saved = true, openedOnNarrow = false)).isTrue()
        assertThat(subToolPanelOpen(1280.dp, saved = false, openedOnNarrow = true)).isFalse()
    }

    @Test
    fun panelChoices_areSaved() {
        vm.setSubToolPanelExpanded(false)
        vm.setColorLayerPanelExpanded(false)
        assertThat(settings.current.studioSubToolPanelExpanded).isFalse()
        assertThat(settings.current.studioColorLayerPanelExpanded).isFalse()
        assertThat(vm.uiState.value.subToolPanelExpanded).isFalse()
        assertThat(vm.uiState.value.colorLayerPanelExpanded).isFalse()

        vm.setColorLayerPanelExpanded(true)
        assertThat(settings.current.studioColorLayerPanelExpanded).isTrue()
    }

    private fun hasAnyAncestorTag(tag: String) = androidx.compose.ui.test.hasAnyAncestor(hasTestTag(tag))
}

/** Pixel 7-class phone and Pixel Tablet in landscape. */
private const val PHONE = "w411dp-h891dp-port"
private const val TABLET = "w1280dp-h800dp-land"

private class ChromeFakeSettings : SettingsRepository {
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

private class ChromeFakeProjects : ProjectRepository {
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
