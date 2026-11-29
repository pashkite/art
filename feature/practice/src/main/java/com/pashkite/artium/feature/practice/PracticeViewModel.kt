package com.pashkite.artium.feature.practice

import androidx.lifecycle.ViewModel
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
    val currentCroquisIndex: Int = 0,
    val croquisRemainingSeconds: Int = 30,
    val croquisPaused: Boolean = true,
    val copyStudy: CopyStudyState = CopyStudyState(),
    val skeleton: List<ArticulatedJoint> = Mannequin3DEngine.createDefaultSkeleton(),
    val selectedJointId: String = "shoulder_R",
    val camera: MannequinCamera = MannequinCamera(),
    val statusMessageKo: String? = null,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val practiceRepository: PracticeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private var timer = MonotonicCroquisTimer(_uiState.value.croquisSteps)

    fun selectTab(tab: PracticeHubTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun start15MinCroquisClass() {
        val steps = OfflineCroquisPool.build15MinuteStagedClass(clothedOnly = _uiState.value.clothedOnlyFilter)
        timer = MonotonicCroquisTimer(steps)
        timer.startOrResume()
        _uiState.value = _uiState.value.copy(
            croquisSteps = steps,
            currentCroquisIndex = 0,
            croquisRemainingSeconds = timer.remainingSeconds(),
            croquisPaused = false,
            statusMessageKo = "15분 단계 크로키 수업(30초×6 + 60초×4 + 120초×4)을 시작했습니다.",
        )
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sid = ArtiumId.newUuid()
            practiceRepository.upsertSession(
                PracticeSession(
                    id = sid,
                    type = SessionType.CROQUIS_CLASS,
                    status = SessionStatus.IN_PROGRESS,
                    title = "15분 단계 크로키 수업",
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
        _uiState.value = _uiState.value.copy(
            currentCroquisIndex = timer.currentIndex,
            croquisRemainingSeconds = timer.remainingSeconds(),
            croquisPaused = timer.isPaused,
        )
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

    fun toggleCopyFlip() {
        val c = _uiState.value.copyStudy
        _uiState.value = _uiState.value.copy(copyStudy = c.copy(flipHorizontal = !c.flipHorizontal))
    }

    fun logCopyStudyAttempt() {
        val cs = _uiState.value.copyStudy
        viewModelScope.launch {
            val now = System.currentTimeMillis()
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
                    targetDurationSeconds = 300,
                    actualDurationSeconds = 300,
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
}
