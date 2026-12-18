package com.pashkite.artium.feature.studio

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Studio phase 2: gallery grid rules and actions, timelapse sheet, the same preferences on every screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StudioPhase2Test {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun gallery_twoColumnsOnPhones_fourOnTablets() {
        assertThat(galleryColumns(411.dp)).isEqualTo(2)
        assertThat(galleryColumns(599.dp)).isEqualTo(2)
        assertThat(galleryColumns(800.dp)).isEqualTo(4)
        assertThat(galleryColumns(1280.dp)).isEqualTo(4)
    }

    @Test
    fun gallery_badgeShowsResolutionAndLayers() {
        assertThat(resolutionBadge(4096, 4096, 4)).isEqualTo("4096² · 4L")
        assertThat(resolutionBadge(800, 6400, 2)).isEqualTo("800×6400 · 2L")
        assertThat(resolutionBadge(1080, 1080, null)).isEqualTo("1080²")
    }

    @Test
    fun duplicate_makesANewArtworkWithTheSameLayers_andKeepsTheOriginal() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val projects = Phase2FakeProjects()
        val vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), projects, Phase2FakeSettings(), dispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("원본", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        vm.addLayer(com.pashkite.artium.core.model.LayerType.RASTER)
        val original = projects.all().single { it.name == "원본" }

        vm.duplicateProject(original)
        advanceUntilIdle()

        val copy = projects.all().single { it.name == "원본 사본" }
        assertThat(copy.id).isNotEqualTo(original.id)
        assertThat(File(copy.filePath).exists()).isTrue()
        assertThat(File(original.filePath).exists()).isTrue()
        // The open artwork was saved first, so the copy has the layer added just before.
        assertThat(vm.layerCountOf(copy)).isEqualTo(2)
        assertThat(vm.layerCountOf(original)).isEqualTo(2)
        assertThat(vm.drawingController.state.value.projectId).isEqualTo(original.id)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun preferences_sameControlsInCompactAndSheetForm_andTheyAreSaved() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val settings = Phase2FakeSettings()
        val vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), Phase2FakeProjects(), settings, dispatcher)
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                val ui by vm.uiState.collectAsState()
                androidx.compose.foundation.layout.Column {
                    StudioPreferenceControls(ui, vm, compact = true)
                    StudioPreferenceControls(ui, vm, compact = false)
                }
            }
        }
        listOf("나중에 보정", "스튜디오 모드", "손잡이").forEach { label ->
            assertThat(composeRule.onAllNodesWithText(label).fetchSemanticsNodes()).hasSize(2)
        }
        composeRule.onAllNodesWithText("전문가")[0].assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.studioMode).isEqualTo(StudioMode.ADVANCED)
        assertThat(settings.current.studioMode).isEqualTo(StudioMode.ADVANCED)
        composeRule.onAllNodesWithText("왼손 (미러)")[1].assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(settings.current.handMode).isEqualTo(HandMode.LEFT)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun timelapseSheet_offersSpeedAndResolutionPresets_andRecordButton() {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), Phase2FakeProjects(), Phase2FakeSettings(), dispatcher)
        composeRule.setContent {
            MaterialTheme(colorScheme = StudioDarkColors) {
                val ui by vm.uiState.collectAsState()
                TimelapseSheet(ui, commandCount = 0, viewModel = vm, onDismiss = {})
            }
        }
        composeRule.waitForIdle()
        listOf("720p HD", "1080p Full HD", "해상도", "MP4 저장 (갤러리 Movies/Artium)").forEach { label ->
            assertThat(composeRule.onAllNodesWithText(label).fetchSemanticsNodes()).isNotEmpty()
        }
        composeRule.onNodeWithText("720p HD").assert(hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertThat(vm.uiState.value.timelapseResolution.name).isEqualTo("HD_720P")
    }
}

private class Phase2FakeSettings : SettingsRepository {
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

private class Phase2FakeProjects : ProjectRepository {
    private val projects = MutableStateFlow<List<Project>>(emptyList())
    fun all(): List<Project> = projects.value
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
