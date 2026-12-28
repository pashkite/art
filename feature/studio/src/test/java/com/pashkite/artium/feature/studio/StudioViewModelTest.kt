package com.pashkite.artium.feature.studio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.Vec2
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
    fun coloringLayerCannotExceedArchiveLayerLimit() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = StudioViewModel(ctx, FakeProjectRepository(), FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("레이어 제한", ProjectType.FREE_DRAWING, 8, 8)
        advanceUntilIdle()
        repeat(62) { vm.addLayer(LayerType.VECTOR) }
        val before = vm.drawingController.state.value
        assertThat(before.layers).hasSize(63)
        vm.addOneTapColoringLayer()
        val full = vm.drawingController.state.value
        assertThat(full.layers).hasSize(64)
        assertThat(full.layers[62].type).isEqualTo(LayerType.RASTER)
        assertThat(full.layers[63].id).isEqualTo(before.activeLayerId)
        assertThat(full.activeLayerId).isEqualTo(full.layers[62].id)
        vm.addOneTapColoringLayer()
        vm.addLayer(LayerType.VECTOR)
        assertThat(vm.drawingController.state.value.layers).isEqualTo(full.layers)
        assertThat(vm.drawingController.state.value.revision).isEqualTo(full.revision)
        assertThat(vm.uiState.value.statusBannerKo).contains("64")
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
        assertThat(vm.uiState.value.webtoonDoc.panels).hasSize(1)
        // Panels are laid out on the open 1080x1080 canvas and never run past its bottom.
        repeat(5) { vm.addWebtoonPanel() }
        val doc = vm.uiState.value.webtoonDoc
        assertThat(doc.widthPx).isEqualTo(1080)
        assertThat(doc.panels.size).isAtLeast(2)
        assertThat(doc.panels.all { it.bounds.bottom <= 1080f }).isTrue()

        vm.animationController.addFrame()
        assertThat(vm.animationController.state.value.frames).hasSize(5)
    }

    @Test
    fun mobileLayout_defaultsToFullTools_andSwitchIsSaved() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSettings = FakeSettingsRepository()
        val vm = StudioViewModel(ctx, FakeProjectRepository(), fakeSettings, testDispatcher)
        advanceUntilIdle()
        assertThat(vm.uiState.value.mobileLayout).isEqualTo(com.pashkite.artium.core.model.MobileStudioLayout.FULL)

        vm.setMobileLayout(com.pashkite.artium.core.model.MobileStudioLayout.SIMPLE)
        advanceUntilIdle()
        assertThat(vm.uiState.value.mobileLayout).isEqualTo(com.pashkite.artium.core.model.MobileStudioLayout.SIMPLE)
        assertThat(fakeSettings.settings.first().mobileStudioLayout).isEqualTo(com.pashkite.artium.core.model.MobileStudioLayout.SIMPLE)
    }

    /**
     * Android can end the process while the app is in the background. The new ViewModel gets the same
     * SavedStateHandle back and must reopen the artwork that was open (not just the newest one) and bring
     * back the tab, brush, colour, size, opacity and stabilization.
     */
    @Test
    fun afterProcessDeath_reopensTheSameArtwork_andRestoresTabAndTools() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSettings = FakeSettingsRepository()
        val fakeProjects = FakeProjectRepository()
        val handle = androidx.lifecycle.SavedStateHandle()
        val vm = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher, handle)
        advanceUntilIdle()

        vm.createNewProjectEntry("먼저 만든 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val first = fakeProjects.allProjects().first { it.name == "먼저 만든 작품" }
        vm.createNewProjectEntry("나중에 만든 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        // Go back to the older artwork: after a restart the app must reopen this one, not the newest.
        vm.openProject(first)
        advanceUntilIdle()
        val charcoal = DefaultBrushes.byType(BrushType.TEXTURE)
        vm.drawingController.selectBrush(charcoal)
        vm.drawingController.setBrushColor(0xFF3366CCL)
        vm.drawingController.setBrushSize(42f)
        vm.drawingController.setBrushOpacity(0.6f)
        vm.drawingController.setStabilization(70)
        advanceUntilIdle()
        val openId = vm.drawingController.state.value.projectId

        // The process ends; a new ViewModel is created with the same saved state.
        val restored = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher, handle)
        advanceUntilIdle()
        val st = restored.drawingController.state.value
        assertThat(st.projectId).isEqualTo(openId)
        assertThat(st.projectName).isEqualTo("먼저 만든 작품")
        assertThat(restored.uiState.value.workspaceTab).isEqualTo(StudioWorkspaceTab.CANVAS)
        assertThat(st.selectedBrush.id).isEqualTo(charcoal.id)
        assertThat(st.selectedColorArgb).isEqualTo(0xFF3366CCL)
        assertThat(st.brushSizePx).isEqualTo(42f)
        assertThat(st.brushOpacity).isWithin(0.001f).of(0.6f)
        assertThat(st.stabilization).isEqualTo(70)
    }

    /** A fresh start (nothing saved) keeps the default tools and opens the most recently saved artwork. */
    @Test
    fun freshStart_withoutSavedState_opensTheNewestArtwork_withDefaultTools() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fakeSettings = FakeSettingsRepository()
        val fakeProjects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("최신 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()

        val fresh = StudioViewModel(ctx, fakeProjects, fakeSettings, testDispatcher, androidx.lifecycle.SavedStateHandle())
        advanceUntilIdle()
        assertThat(fresh.drawingController.state.value.projectName).isEqualTo("최신 작품")
        assertThat(fresh.drawingController.state.value.selectedBrush.id).isEqualTo(DefaultBrushes.ALL.first().id)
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

        // T01: a free drawing project records by default -> PAUSED -> RECORDING -> CANCELLED
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.startTimelapseRecording() // already recording: no change
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.toggleTimelapsePause()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.PAUSED)
        vm.toggleTimelapsePause()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.cancelTimelapseRecording()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.CANCELLED)
    }

    // ---- Regression: unsaved work must never be dropped when the open document changes ----

    private fun StudioViewModel.drawStroke(strokeId: String) {
        val c = drawingController
        val layerId = c.state.value.layers.first().id
        c.execute(
            DocumentCommand.AddStroke(
                sequenceId = c.nextSeq(),
                timestampMs = 1L,
                layerId = layerId,
                stroke = StrokeRecord(
                    strokeId = strokeId,
                    layerId = layerId,
                    rawPoints = emptyList(),
                    renderedPoints = listOf(Vec2(4f, 4f), Vec2(40f, 30f)),
                    style = DefaultBrushes.byType(BrushType.INK_PEN).toStrokeStyle(0xFF000000, sizePx = 6f),
                    createdAtMs = 1L,
                ),
            ),
        )
    }

    private fun strokeIdsIn(file: File): List<String> =
        ArtiumDocumentCodec.load(file).commands
            .filterIsInstance<DocumentCommand.AddStroke>()
            .map { it.stroke.strokeId }

    @Test
    fun createNewProject_afterUnsavedStroke_persistsPreviousWorkBeforeReset() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()

        vm.createNewProjectEntry("첫 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val first = projects.allProjects().single { it.name == "첫 작품" }
        vm.drawStroke("unsaved_stroke")
        assertThat(vm.drawingController.state.value.isDirty).isTrue()

        // No explicit save: switching to a new project must write the stroke first.
        vm.createNewProjectEntry("둘째 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()

        assertThat(strokeIdsIn(File(first.filePath))).contains("unsaved_stroke")
        assertThat(vm.drawingController.state.value.projectName).isEqualTo("둘째 작품")
        val second = projects.allProjects().single { it.name == "둘째 작품" }
        assertThat(strokeIdsIn(File(second.filePath))).doesNotContain("unsaved_stroke")
    }

    @Test
    fun openProject_withUnsavedStroke_savesCurrentWorkBeforeLoading() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()

        vm.createNewProjectEntry("A", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val a = projects.allProjects().single { it.name == "A" }
        vm.createNewProjectEntry("B", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val b = projects.allProjects().single { it.name == "B" }

        vm.drawStroke("b_stroke")
        vm.openProject(a)
        advanceUntilIdle()

        assertThat(vm.drawingController.state.value.projectId).isEqualTo(a.id)
        assertThat(strokeIdsIn(File(b.filePath))).contains("b_stroke")

        // Re-opening the *same* project must not replace unsaved edits with the older file.
        vm.drawStroke("a_stroke")
        vm.openProject(a)
        advanceUntilIdle()
        assertThat(vm.drawingController.getCommandHistory().filterIsInstance<DocumentCommand.AddStroke>().map { it.stroke.strokeId })
            .contains("a_stroke")
    }

    @Test
    fun saveBeforeExit_writesPendingStrokeThenLeaves() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("뒤로가기 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val project = projects.allProjects().single { it.name == "뒤로가기 작품" }

        vm.drawStroke("before_back")
        vm.notifyCanvasEdited() // debounce pending, not yet written
        var exited = false
        vm.saveBeforeExit { exited = true }
        assertThat(exited).isFalse() // must not leave before the save completes
        advanceUntilIdle()

        assertThat(exited).isTrue()
        assertThat(vm.drawingController.state.value.isDirty).isFalse()
        assertThat(strokeIdsIn(File(project.filePath))).contains("before_back")
    }

    @Test
    fun missingAnimationFrameDoesNotReplaceCurrentArtwork() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("손상 파일", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val broken = projects.allProjects().single { it.name == "손상 파일" }
        vm.createNewProjectEntry("유지할 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val current = projects.allProjects().single { it.name == "유지할 작품" }
        val file = File(broken.filePath)
        val stored = ArtiumDocumentCodec.load(file)
        val extras = stored.extras.filterKeys { !it.startsWith("animation/") }
        ArtiumDocumentCodec.saveAtomic(file, stored.manifest, stored.layers, stored.commands, extras = extras)
        vm.drawStroke("do_not_lose")
        vm.openProject(broken)
        advanceUntilIdle()
        assertThat(vm.drawingController.state.value.projectId).isEqualTo(current.id)
        assertThat(strokeIdsIn(File(current.filePath))).contains("do_not_lose")
        assertThat(vm.uiState.value.statusBannerKo).contains("프레임 누락")
    }

    @Test
    fun webtoonAndAnimationEditsAutosaveWithoutDrawingAStroke() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("만화", ProjectType.WEBTOON, 256, 256)
        advanceUntilIdle()
        val project = projects.allProjects().first { it.name == "만화" }
        vm.addWebtoonPanel(heightPx = 100f, gutterPx = 12f)
        vm.addSpeechBubble("저장 테스트")
        vm.animationController.addFrame()
        vm.animationController.setFps(18)
        advanceUntilIdle()
        val loaded = ArtiumDocumentCodec.load(File(project.filePath))
        val comic = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.decodeWebtoon(loaded.extras.getValue("webtoon.json"))!!
        val anim = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.decodeAnimation(loaded.extras.getValue("animation.json"))!!
        assertThat(comic.panels).hasSize(1)
        assertThat(comic.bubbles.single().textKo).isEqualTo("저장 테스트")
        assertThat(anim.frames).hasSize(2)
        assertThat(anim.fps).isEqualTo(18)
        assertThat(vm.drawingController.state.value.isDirty).isFalse()
    }

    @Test
    fun startupRestore_doesNotReplaceCanvasUserAlreadyDrewOn() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        // A previously saved project exists on disk.
        val seed = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        seed.createNewProjectEntry("이전 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val previous = projects.allProjects().single { it.name == "이전 작품" }

        // New studio session: the user draws before the restore coroutine has run.
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        val freshId = vm.drawingController.state.value.projectId
        vm.drawStroke("early_stroke")
        advanceUntilIdle()

        assertThat(vm.drawingController.state.value.projectId).isEqualTo(freshId)
        assertThat(vm.drawingController.state.value.projectId).isNotEqualTo(previous.id)
        assertThat(vm.drawingController.getCommandHistory().filterIsInstance<DocumentCommand.AddStroke>().map { it.stroke.strokeId })
            .contains("early_stroke")
    }

    @Test
    fun startupRestore_doesNotReplaceEditsMadeWhileArchiveIsLoading() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val seed = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        seed.createNewProjectEntry("이전 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val pending = java.util.ArrayDeque<Pair<kotlin.coroutines.CoroutineContext, Runnable>>()
        var paused = true
        val io = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                if (paused) pending.addLast(context to block) else testDispatcher.dispatch(context, block)
            }
        }
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), io)
        val freshId = vm.drawingController.state.value.projectId
        // Execute startup up to the paused disk read, then draw before it returns.
        testScheduler.runCurrent()
        assertThat(pending).isNotEmpty()
        vm.drawStroke("while_loading")
        paused = false
        while (pending.isNotEmpty()) {
            val (context, block) = pending.removeFirst()
            testDispatcher.dispatch(context, block)
        }
        advanceUntilIdle()
        assertThat(vm.drawingController.state.value.projectId).isEqualTo(freshId)
        assertThat(vm.drawingController.getCommandHistory().filterIsInstance<DocumentCommand.AddStroke>().map { it.stroke.strokeId })
            .contains("while_loading")
    }

    @Test
    fun startupRestore_opensLatestProjectWhenCanvasIsPristine() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val seed = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        seed.createNewProjectEntry("복원 대상", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val previous = projects.allProjects().single { it.name == "복원 대상" }

        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        assertThat(vm.drawingController.state.value.projectId).isEqualTo(previous.id)
    }

    // ---- Review fixes (PR #5) ----

    @Test
    fun anyDocumentChange_schedulesAutosave_evenWithoutStrokeCallback() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("자동저장", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val project = projects.allProjects().single { it.name == "자동저장" }

        // Like smart fill or a two-finger undo: the controller changes, nobody calls notifyCanvasEdited().
        vm.drawStroke("direct_edit")
        advanceUntilIdle() // debounce elapses in virtual time

        assertThat(vm.drawingController.state.value.isDirty).isFalse()
        assertThat(strokeIdsIn(File(project.filePath))).contains("direct_edit")
    }

    @Test
    fun savingATrashedOpenProject_keepsItInTheTrash() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("버릴 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val id = projects.allProjects().single { it.name == "버릴 작품" }.id

        vm.moveProjectToTrash(id)
        advanceUntilIdle()
        vm.drawStroke("after_trash")
        vm.saveCurrentProject()
        advanceUntilIdle()

        assertThat(projects.allProjects().single { it.id == id }.isTrashed).isTrue()
    }

    @Test
    fun renamingAnInactiveProject_updatesItsArchive_soOpeningKeepsTheNewName() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("옛 이름", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val a = projects.allProjects().single { it.name == "옛 이름" }
        vm.createNewProjectEntry("다른 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()

        vm.renameProject(a, "새 이름")
        advanceUntilIdle()
        assertThat(ArtiumDocumentCodec.load(File(a.filePath)).manifest.name).isEqualTo("새 이름")

        vm.openProject(projects.allProjects().single { it.id == a.id })
        advanceUntilIdle()
        assertThat(vm.drawingController.state.value.projectName).isEqualTo("새 이름")
    }

    @Test
    fun saveAs_keepsTheLiveDocument_insteadOfReloadingTheFile() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        vm.createNewProjectEntry("원본", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        vm.drawStroke("before_copy")
        val undoDepth = vm.drawingController.state.value.undoDepth

        vm.saveProjectAs("사본")
        advanceUntilIdle()

        val copy = projects.allProjects().single { it.name == "사본" }
        assertThat(vm.drawingController.state.value.projectId).isEqualTo(copy.id)
        assertThat(vm.drawingController.state.value.projectName).isEqualTo("사본")
        // No reload: undo history survives and the document is clean.
        assertThat(vm.drawingController.state.value.undoDepth).isEqualTo(undoDepth)
        assertThat(vm.drawingController.state.value.isDirty).isFalse()
        assertThat(strokeIdsIn(File(copy.filePath))).contains("before_copy")
    }

    @Test
    fun timelapsePause_excludesEditsMadeWhilePaused() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = StudioViewModel(ctx, FakeProjectRepository(), FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()

        vm.startTimelapseRecording()
        vm.drawStroke("recorded_1")
        vm.toggleTimelapsePause()
        vm.drawStroke("while_paused")
        vm.toggleTimelapsePause()
        vm.drawStroke("recorded_2")

        val ids = vm.recordedSequenceIdsSnapshot()!!
        val bySeq = vm.drawingController.getCommandHistory()
            .filterIsInstance<DocumentCommand.AddStroke>()
            .associate { it.stroke.strokeId to it.sequenceId }
        assertThat(ids).containsAtLeast(bySeq["recorded_1"], bySeq["recorded_2"])
        assertThat(ids).doesNotContain(bySeq["while_paused"])
    }

    @Test
    fun newFreeDrawing_recordsTimelapseByDefault_andKeepsEarlierEdits() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = StudioViewModel(ctx, FakeProjectRepository(), FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING) // fresh canvas

        vm.createNewProjectEntry("자동 녹화", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.RECORDING)
        vm.drawStroke("auto_1")
        vm.drawStroke("auto_2")
        val ids = vm.recordedSequenceIdsSnapshot()!!
        val bySeq = vm.drawingController.getCommandHistory()
            .filterIsInstance<DocumentCommand.AddStroke>()
            .associate { it.stroke.strokeId to it.sequenceId }
        assertThat(ids).containsAtLeast(bySeq["auto_1"], bySeq["auto_2"])

        // Animation projects do not record by default.
        vm.createNewProjectEntry("애니", ProjectType.ANIMATION, 64, 64)
        advanceUntilIdle()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.IDLE)
    }

    @Test
    fun timelapsePause_survivesClosingAndReopeningTheProject() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val projects = FakeProjectRepository()
        val vm = StudioViewModel(ctx, projects, FakeSettingsRepository(), testDispatcher)
        advanceUntilIdle()

        vm.createNewProjectEntry("일시정지 기억", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        val first = projects.allProjects().single { it.name == "일시정지 기억" }
        vm.drawStroke("rec_a")
        vm.toggleTimelapsePause()
        vm.drawStroke("paused_b")
        vm.toggleTimelapsePause()
        vm.drawStroke("rec_c")

        // Switching projects saves the first one; reopening must not count the paused stroke as recorded.
        vm.createNewProjectEntry("다른 작품", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        vm.openProject(projects.allProjects().single { it.id == first.id })
        advanceUntilIdle()

        val ids = vm.recordedSequenceIdsSnapshot()!!
        val bySeq = vm.drawingController.getCommandHistory()
            .filterIsInstance<DocumentCommand.AddStroke>()
            .associate { it.stroke.strokeId to it.sequenceId }
        assertThat(bySeq.keys).containsAtLeast("rec_a", "paused_b", "rec_c")
        assertThat(ids).containsAtLeast(bySeq["rec_a"], bySeq["rec_c"])
        assertThat(ids).doesNotContain(bySeq["paused_b"])
    }

    @Test
    fun newFreeDrawing_followsTheTimelapseDefaultSetting() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val settings = FakeSettingsRepository()
        settings.update { it.copy(timelapseFreeDrawingDefaultOn = false) }
        val vm = StudioViewModel(ctx, FakeProjectRepository(), settings, testDispatcher)
        advanceUntilIdle()

        vm.createNewProjectEntry("녹화 안 함", ProjectType.FREE_DRAWING, 64, 64)
        advanceUntilIdle()
        assertThat(vm.uiState.value.timelapseState).isEqualTo(TimelapseRecordingState.IDLE)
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
