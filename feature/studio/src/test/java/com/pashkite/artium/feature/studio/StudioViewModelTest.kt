package com.pashkite.artium.feature.studio

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.ThemeMode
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
        val fakeSettings = FakeSettingsRepository()
        val fakeProjects = FakeProjectRepository()
        val vm = StudioViewModel(fakeProjects, fakeSettings)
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
