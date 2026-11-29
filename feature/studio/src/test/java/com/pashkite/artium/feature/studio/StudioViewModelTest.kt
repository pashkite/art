package com.pashkite.artium.feature.studio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.LayerType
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StudioViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun beginnerToAdvancedToggle_preservesCanvasStateAndLayers() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSettings = FakeSettingsRepository()
        val fakeProjects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher)
        advanceUntilIdle()

        vm.addLayer(LayerType.VECTOR)
        vm.addOneTapColoringLayer()
        val layersBefore = vm.drawingController.state.value.layers.size
        assertThat(layersBefore).isEqualTo(3)

        vm.toggleStudioMode()
        advanceUntilIdle()
        assertThat(vm.uiState.value.studioMode).isEqualTo(StudioMode.ADVANCED)
        assertThat(vm.drawingController.state.value.layers).hasSize(layersBefore)

        vm.toggleFocusMode()
        assertThat(vm.uiState.value.focusMode).isTrue()

        vm.addWebtoonPanel()
        assertThat(vm.uiState.value.webtoonDoc.panels).hasSize(3)

        vm.animationController.addFrame()
        assertThat(vm.animationController.state.value.frames).hasSize(5)
    }

    @Test
    fun saveLoadSaveAsRename_and_timelapseStateMachine_workEndToEnd() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSettings = FakeSettingsRepository()
        val fakeProjects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher)
        advanceUntilIdle()

        // Create new project & add 2 layers (total 3 layers)
        vm.createNewProjectEntry("갤럭시탭 테스트작", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        vm.addLayer(LayerType.VECTOR)
        vm.addLayer(LayerType.RASTER)
        val savedLayerCount = vm.drawingController.state.value.layers.size
        assertThat(savedLayerCount).isEqualTo(3)

        // Save current project to internal artworks/ dir (compatible with SAF ZIP backup)
        vm.saveCurrentProject(isAutoSave = false)
        advanceUntilIdle()
        val savedProj = fakeProjects.allProjects().first { it.name == "갤럭시탭 테스트작" }
        assertThat(File(savedProj.filePath).exists()).isTrue()
        assertThat(savedProj.filePath).contains("artworks")
        assertThat(savedProj.thumbnailPath).isNotNull()
        assertThat(File(savedProj.thumbnailPath!!).exists()).isTrue()

        // Save As creates a separate project copy
        vm.saveProjectAs("갤럭시탭 사본")
        advanceUntilIdle()
        assertThat(fakeProjects.allProjects().any { it.name == "갤럭시탭 사본" }).isTrue()

        // Re-open original project and verify all 3 layers are restored
        vm.openProject(savedProj)
        advanceUntilIdle()
        assertThat(vm.drawingController.state.value.projectName).isEqualTo("갤럭시탭 테스트작")
        assertThat(vm.drawingController.state.value.layers).hasSize(3)

        // Rename project
        vm.renameProject(savedProj, "이름변경 완료")
        advanceUntilIdle()
        assertThat(fakeProjects.allProjects().any { it.name == "이름변경 완료" }).isTrue()

        // Timelapse state transitions: IDLE -> RECORDING -> PAUSED -> RECORDING -> CANCELLED
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.IDLE)
        vm.startTimelapseRecording()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.toggleTimelapsePause()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.PAUSED)
        vm.toggleTimelapsePause()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.cancelTimelapseRecording()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.CANCELLED)
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(UserSettings())
        override val settings: Flow<UserSettings> = flow
        override suspend fun update(transform: (UserSettings) -> UserSettings) {
            flow.value = transform(flow.value)
        }
        override suspend fun resetToDefaults() {
            flow.value = UserSettings()
        }
    }

    private class FakeProjectRepository : ProjectRepository {
        private val projects = MutableStateFlow<List<Project>>(emptyList())
        fun allProjects(): List<Project> = projects.value
        override fun observeActiveProjects(): Flow<List<Project>> = projects.map { list -> list.filter { !it.isTrashed } }
        override fun observeTrashedProjects(): Flow<List<Project>> = projects.map { list -> list.filter { it.isTrashed } }
        override suspend fun getById(projectId: String): Project? = projects.value.firstOrNull { it.id == projectId }
        override suspend fun upsert(project: Project) { projects.value = projects.value.filterNot { it.id == project.id } + project }
        override suspend fun softDelete(projectId: String, deletedAtMs: Long) { projects.value = projects.value.map { if (it.id == projectId) it.copy(deletedAtMs = deletedAtMs) else it } }
        override suspend fun restoreFromTrash(projectId: String) { projects.value = projects.value.map { if (it.id == projectId) it.copy(deletedAtMs = null) else it } }
        override suspend fun permanentlyDelete(projectId: String) { projects.value = projects.value.filterNot { it.id == projectId } }
        override suspend fun purgeExpiredTrash(nowMs: Long, retentionDays: Int): Int = 0
        override suspend fun clearCache(): Long = 0L
    }
}
