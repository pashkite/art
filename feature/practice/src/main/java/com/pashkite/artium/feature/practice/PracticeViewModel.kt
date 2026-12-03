package com.pashkite.artium.feature.practice

import android.content.Context
import androidx.lifecycle.ViewModel
import com.pashkite.artium.core.content.ReferenceImage
import com.pashkite.artium.core.content.ReferenceImageLibrary
import com.pashkite.artium.core.model.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import com.pashkite.artium.core.model.SessionStatus
import com.pashkite.artium.core.model.SessionType
import com.pashkite.artium.core.model.repository.PracticeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PracticeHubTab(val labelKo: String) {
    CROQUIS("크로키"),
    COPY_STUDY("모작"),
    MANNEQUIN_3D("3D 인체"),
    PAPER_SKETCH("종이 스케치"),
}

data class PracticeUiState(
    val activeTab: PracticeHubTab = PracticeHubTab.CROQUIS,
    val clothedOnlyFilter: Boolean = true,
    val selectedCroquisCategory: CroquisCategory? = null,
    val croquisSteps: List<CroquisStageStep> = OfflineCroquisPool.build15MinuteStagedClass(),
    val croquisPreset: CroquisPreset = CroquisPreset.STAGED_15,
    /** A few of the bundled croquis images, shown before a session starts (follows the nude setting). */
    val croquisPreview: List<com.pashkite.artium.core.content.ReferenceImage> = emptyList(),
    val currentCroquisIndex: Int = 0,
    val croquisRemainingSeconds: Int = 30,
    val croquisPaused: Boolean = true,
    val copyStudy: CopyStudyState = CopyStudyState(),
    val skeleton: List<ArticulatedJoint> = Mannequin3DEngine.createDefaultSkeleton(),
    val selectedJointId: String = "shoulder_R",
    val camera: MannequinCamera = MannequinCamera(),
    val savedPoses: List<SavedMannequinPose> = emptyList(),
    val mannequinExporting: Boolean = false,
    val statusMessageKo: String? = null,
    /** Bundled pose image shown for each croquis step (same order as [croquisSteps]). */
    val croquisImages: List<ReferenceImage> = emptyList(),
    val croquisRunning: Boolean = false,
    val croquisFinished: Boolean = false,
    /** Originals available for copy study, and the one chosen. */
    val copyOriginals: List<ReferenceImage> = emptyList(),
    val copyOriginalId: String? = null,
    val copyStartedAtMs: Long = 0L,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val practiceRepository: PracticeRepository,
    @ApplicationContext private val appContext: Context,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val images: ReferenceImageLibrary = ReferenceImageLibrary.of(appContext)
    private val poseStore = MannequinPoseStore(java.io.File(appContext.filesDir, "mannequin_poses"))
    private var tickJob: Job? = null

    init {
        refreshSavedPoses()
        viewModelScope.launch {
            val nude = runCatching { settingsRepository.settings.first().showAdultNudeReferences }.getOrDefault(true)
            val originals = images.forUse("copy", nude)
            _uiState.value = _uiState.value.copy(
                croquisPreview = images.forUse("croquis", nude).take(12),
                copyOriginals = originals,
                copyOriginalId = originals.firstOrNull()?.id,
                copyStartedAtMs = System.currentTimeMillis(),
            )
        }
    }

    /** Re-evaluates the remaining time and moves to the next pose when a step runs out. */
    fun tickCroquis() {
        val advanced = timer.tickAndAdvanceIfNeeded()
        _uiState.value = _uiState.value.copy(
            currentCroquisIndex = timer.currentIndex,
            croquisRemainingSeconds = timer.remainingSeconds(),
            croquisPaused = timer.isPaused,
            croquisFinished = timer.isCompleted,
            croquisRunning = !timer.isCompleted,
            statusMessageKo = if (timer.isCompleted) "크로키 수업을 마쳤습니다. 수고했어요!" else if (advanced) null else _uiState.value.statusMessageKo,
        )
        if (timer.isCompleted) tickJob?.cancel()
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (true) {
                delay(250L)
                tickCroquis()
            }
        }
    }

    fun onAppBackgrounded() {
        timer.onAppBackgrounded()
        tickCroquis()
    }

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private var timer = MonotonicCroquisTimer(_uiState.value.croquisSteps)

    fun selectTab(tab: PracticeHubTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun start15MinCroquisClass() = startCroquis(CroquisPreset.STAGED_15)

    fun selectCroquisPreset(preset: CroquisPreset) {
        if (!_uiState.value.croquisRunning) _uiState.value = _uiState.value.copy(croquisPreset = preset)
    }

    fun startCroquis(preset: CroquisPreset = _uiState.value.croquisPreset) {
        val steps = OfflineCroquisPool.buildSession(preset, clothedOnly = _uiState.value.clothedOnlyFilter)
        timer = MonotonicCroquisTimer(steps)
        viewModelScope.launch {
            val nude = runCatching { settingsRepository.settings.first().showAdultNudeReferences }.getOrDefault(true)
            // Different poses each session, no repeats within a session while the pool lasts (PRODUCT_SPEC §65).
            val pool = images.forUse("croquis", nude).shuffled()
            val chosen = if (pool.isEmpty()) emptyList() else List(steps.size) { pool[it % pool.size] }
            timer.startOrResume()
            _uiState.value = _uiState.value.copy(
                croquisSteps = steps,
                croquisPreset = preset,
                croquisImages = chosen,
                currentCroquisIndex = 0,
                croquisRemainingSeconds = timer.remainingSeconds(),
                croquisPaused = false,
                croquisRunning = true,
                croquisFinished = false,
                statusMessageKo = if (pool.isEmpty()) {
                    "앱에 크로키 자료 이미지가 없습니다. 자료가 들어간 버전으로 업데이트해 주세요."
                } else if (pool.size < steps.size) {
                    "자료 ${pool.size}장으로 ${steps.size}포즈를 진행합니다(일부 반복)."
                } else {
                    null
                },
            )
            startTicking()
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sid = ArtiumId.newUuid()
            practiceRepository.upsertSession(
                PracticeSession(
                    id = sid,
                    type = SessionType.CROQUIS_CLASS,
                    status = SessionStatus.IN_PROGRESS,
                    title = "크로키 · ${preset.labelKo}",
                    startedAtMs = now,
                    updatedAtMs = now,
                ),
            )
        }
    }

    fun toggleCroquisPause() {
        if (timer.isPaused) timer.startOrResume() else timer.pause()
        _uiState.value = _uiState.value.copy(
            croquisPaused = timer.isPaused,
            croquisRemainingSeconds = timer.remainingSeconds(),
        )
    }

    fun nextCroquisPose() {
        timer.advanceToNext()
        tickCroquis()
    }

    fun stopCroquis() {
        tickJob?.cancel()
        timer.pause()
        _uiState.value = _uiState.value.copy(croquisRunning = false, croquisPaused = true)
    }

    fun selectCopyOriginal(id: String) {
        _uiState.value = _uiState.value.copy(copyOriginalId = id, copyStartedAtMs = System.currentTimeMillis())
    }

    fun setCopyDisplayMode(mode: CopyStudyDisplayMode) {
        _uiState.value = _uiState.value.copy(
            copyStudy = _uiState.value.copyStudy.copy(displayMode = mode),
        )
    }

    fun setCopyOpacity(opacity: Float) {
        _uiState.value = _uiState.value.copy(
            copyStudy = _uiState.value.copyStudy.copy(overlayOpacity = opacity.coerceIn(0.05f, 1f)),
        )
    }

    fun toggleCopyGrayscale() {
        val c = _uiState.value.copyStudy
        _uiState.value = _uiState.value.copy(copyStudy = c.copy(grayscaleReference = !c.grayscaleReference))
    }

    fun toggleCopyGrid() {
        val cs = _uiState.value.copyStudy
        _uiState.value = _uiState.value.copy(copyStudy = cs.copy(showGrid = !cs.showGrid))
    }

    fun toggleCopyFlip() {
        val c = _uiState.value.copyStudy
        _uiState.value = _uiState.value.copy(copyStudy = c.copy(flipHorizontal = !c.flipHorizontal))
    }

    fun logCopyStudyAttempt() {
        val cs = _uiState.value.copyStudy
        val startedAt = _uiState.value.copyStartedAtMs
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val elapsedSec = if (startedAt > 0L) ((now - startedAt) / 1000L).toInt().coerceAtLeast(0) else 0
            val sid = ArtiumId.newUuid()
            practiceRepository.upsertSession(
                PracticeSession(
                    id = sid,
                    type = if (cs.isTracingSession) SessionType.COPY_STUDY_TRACING else SessionType.COPY_STUDY_SPLIT,
                    status = SessionStatus.COMPLETED,
                    title = cs.displayMode.labelKo,
                    startedAtMs = now,
                    updatedAtMs = now,
                    completedAtMs = now,
                ),
            )
            practiceRepository.upsertSessionItem(
                PracticeSessionItem(
                    id = ArtiumId.newUuid(),
                    sessionId = sid,
                    orderIndex = 0,
                    // Real elapsed time since the original was opened (no fixed placeholder value).
                    targetDurationSeconds = elapsedSec,
                    actualDurationSeconds = elapsedSec,
                    isTracing = cs.isTracingSession,
                    completed = true,
                    completedAtMs = now,
                ),
            )
            _uiState.value = _uiState.value.copy(
                statusMessageKo = if (cs.isTracingSession) "트레이싱 연습으로 분리 기록되었습니다." else "독립 모작으로 기록되었습니다.",
            )
        }
    }

    fun applyMannequinPreset(preset: MannequinPosePreset) {
        _uiState.value = _uiState.value.copy(
            skeleton = Mannequin3DEngine.applyPreset(_uiState.value.skeleton, preset),
            statusMessageKo = "3D 포즈 '${preset.nameKo}'를 적용했습니다.",
        )
    }

    fun selectJoint(jointId: String) {
        _uiState.value = _uiState.value.copy(selectedJointId = jointId)
    }

    fun rotateSelectedJoint(rx: Float, ry: Float, rz: Float) {
        val targetId = _uiState.value.selectedJointId
        val updated = _uiState.value.skeleton.map { j ->
            if (j.id == targetId) j.withClampedRotation(rx, ry, rz) else j
        }
        _uiState.value = _uiState.value.copy(skeleton = updated)
    }

    fun setCameraPreset(preset: CameraViewPreset) {
        _uiState.value = _uiState.value.copy(
            camera = _uiState.value.camera.copy(yawDeg = preset.yawDeg, pitchDeg = preset.pitchDeg),
        )
    }

    fun toggleOrthographic() {
        val cam = _uiState.value.camera
        _uiState.value = _uiState.value.copy(camera = cam.copy(orthographic = !cam.orthographic))
    }

    fun setCameraYaw(yawDeg: Float) {
        _uiState.value = _uiState.value.copy(camera = _uiState.value.camera.copy(yawDeg = yawDeg))
    }

    fun setCameraPitch(pitchDeg: Float) {
        _uiState.value = _uiState.value.copy(camera = _uiState.value.camera.copy(pitchDeg = pitchDeg.coerceIn(-30f, 80f)))
    }

    /** Drag on the viewport: horizontal turns the figure around, vertical tilts the view (degrees). */
    fun orbitCamera(dYawDeg: Float, dPitchDeg: Float) {
        val cam = _uiState.value.camera
        var yaw = cam.yawDeg + dYawDeg
        while (yaw > 180f) yaw -= 360f
        while (yaw < -180f) yaw += 360f
        _uiState.value = _uiState.value.copy(camera = cam.copy(yawDeg = yaw, pitchDeg = (cam.pitchDeg + dPitchDeg).coerceIn(-30f, 80f)))
    }

    fun setLightAzimuth(deg: Float) {
        _uiState.value = _uiState.value.copy(camera = _uiState.value.camera.copy(lightAzimuthDeg = deg))
    }

    fun setLightElevation(deg: Float) {
        _uiState.value = _uiState.value.copy(camera = _uiState.value.camera.copy(lightElevationDeg = deg.coerceIn(10f, 85f)))
    }

    fun setCameraDistance(distance: Float) {
        _uiState.value = _uiState.value.copy(camera = _uiState.value.camera.copy(distance = distance.coerceIn(1.6f, 6f)))
    }

    /** Two-finger drag moves the figure on screen; pinch changes the camera distance. */
    fun panZoomCamera(dx: Float, dy: Float, zoom: Float) {
        val cam = _uiState.value.camera
        _uiState.value = _uiState.value.copy(
            camera = cam.copy(
                panX = (cam.panX + dx).coerceIn(-1.2f, 1.2f),
                panY = (cam.panY + dy).coerceIn(-1.2f, 1.2f),
                distance = (cam.distance / zoom.coerceIn(0.5f, 2f)).coerceIn(1.6f, 6f),
            ),
        )
    }

    fun resetMannequinView() {
        _uiState.value = _uiState.value.copy(camera = MannequinCamera())
    }

    fun refreshSavedPoses() {
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { poseStore.list() }
            _uiState.value = _uiState.value.copy(savedPoses = list)
        }
    }

    fun saveMannequinPose(name: String) {
        val skeleton = _uiState.value.skeleton
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { poseStore.save(name, skeleton) to poseStore.list() }
            }
            _uiState.value = result.fold(
                onSuccess = { (saved, list) -> _uiState.value.copy(savedPoses = list, statusMessageKo = "포즈 '${saved.name}'를 저장했습니다.") },
                onFailure = { _uiState.value.copy(statusMessageKo = "포즈를 저장하지 못했습니다: ${it.message}") },
            )
        }
    }

    fun loadMannequinPose(pose: SavedMannequinPose) {
        val base = Mannequin3DEngine.createDefaultSkeleton()
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { poseStore.load(pose, base) } }
            _uiState.value = result.fold(
                onSuccess = { _uiState.value.copy(skeleton = it, statusMessageKo = "포즈 '${pose.name}'를 불러왔습니다.") },
                onFailure = { _uiState.value.copy(statusMessageKo = "포즈 파일을 읽지 못했습니다: ${it.message}") },
            )
        }
    }

    fun deleteMannequinPose(pose: SavedMannequinPose) {
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { poseStore.delete(pose); poseStore.list() }
            _uiState.value = _uiState.value.copy(savedPoses = list, statusMessageKo = "포즈 '${pose.name}'를 지웠습니다.")
        }
    }

    /** Renders the current view at 1600×1600 and saves it to Pictures/Artium as a drawing reference. */
    fun exportMannequinPng() {
        if (_uiState.value.mannequinExporting) return
        val ui = _uiState.value
        _uiState.value = ui.copy(mannequinExporting = true)
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val bmp = Mannequin3DEngine.renderToBitmap(ui.skeleton, ui.camera, 1600, 1600)
                    com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter.exportPngToGallery(appContext, bmp, "Artium_마네킹").getOrThrow()
                }
            }
            _uiState.value = _uiState.value.copy(
                mannequinExporting = false,
                statusMessageKo = result.fold(
                    onSuccess = { "사진 앱의 ${it.relativePath}/${it.displayName}에 저장했습니다." },
                    onFailure = { "PNG로 저장하지 못했습니다: ${it.message}" },
                ),
            )
        }
    }

    fun toggleFloorShadow() {
        val cam = _uiState.value.camera
        _uiState.value = _uiState.value.copy(camera = cam.copy(showFloorShadow = !cam.showFloorShadow))
    }
}
