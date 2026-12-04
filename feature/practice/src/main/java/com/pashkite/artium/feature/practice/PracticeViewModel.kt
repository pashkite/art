package com.pashkite.artium.feature.practice

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import com.pashkite.artium.core.model.SessionStatus
import com.pashkite.artium.core.model.SessionType
import com.pashkite.artium.core.model.repository.PracticeRepository
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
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
    val proportions: MannequinProportions = MannequinProportions(),
    val savedPoses: List<MannequinPoseStore.SavedPose> = emptyList(),
    val mannequinExporting: Boolean = false,
    val statusMessageKo: String? = null,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    private val practiceRepository: PracticeRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val poseStore = MannequinPoseStore(File(appContext.filesDir, "mannequin_poses"))

    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private var timer = MonotonicCroquisTimer(_uiState.value.croquisSteps)

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { poseStore.list() }
            _uiState.value = _uiState.value.copy(savedPoses = saved)
        }
    }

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

    fun resetMannequinPose() {
        _uiState.value = _uiState.value.copy(
            skeleton = Mannequin3DEngine.resetPose(_uiState.value.skeleton),
            statusMessageKo = "기본 자세로 되돌렸습니다.",
        )
    }

    fun selectJoint(jointId: String) {
        if (_uiState.value.skeleton.any { it.id == jointId }) {
            _uiState.value = _uiState.value.copy(selectedJointId = jointId)
        }
    }

    /** Selects the joint under a tap on the 3D view; [fx], [fy] are 0..1 fractions of the view. */
    fun pickJointAt(fx: Float, fy: Float) {
        val size = PICK_VIEW_SIZE
        val id = MannequinRenderer.pickJoint(_uiState.value.skeleton, _uiState.value.camera, size, size, fx * size, fy * size)
        if (id != null) selectJoint(id)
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

    fun updateCamera(transform: (MannequinCamera) -> MannequinCamera) {
        val next = transform(_uiState.value.camera)
        _uiState.value = _uiState.value.copy(
            camera = next.copy(
                yawDeg = wrapDegrees(next.yawDeg),
                pitchDeg = next.pitchDeg.coerceIn(-30f, 85f),
                distance = next.distance.coerceIn(1.6f, 7f),
                panX = next.panX.coerceIn(-1.5f, 1.5f),
                panY = next.panY.coerceIn(-1.5f, 1.5f),
                lightAzimuthDeg = wrapDegrees(next.lightAzimuthDeg),
                lightElevationDeg = next.lightElevationDeg.coerceIn(5f, 89f),
            ),
        )
    }

    /** Drag on the 3D view orbits the camera. */
    fun orbitCamera(dxFraction: Float, dyFraction: Float) {
        updateCamera { it.copy(yawDeg = it.yawDeg - dxFraction * 180f, pitchDeg = it.pitchDeg + dyFraction * 120f) }
    }

    fun setProportions(proportions: MannequinProportions) {
        val p = proportions.clamped()
        _uiState.value = _uiState.value.copy(
            proportions = p,
            skeleton = Mannequin3DEngine.applyProportions(_uiState.value.skeleton, p),
        )
    }

    fun saveMannequinPose() {
        val ui = _uiState.value
        val name = "내 자세 ${ui.savedPoses.size + 1}"
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { poseStore.save(ArtiumId.newUuid(), name, ui.skeleton, ui.proportions, System.currentTimeMillis()); poseStore.list() }
            }
            _uiState.value = result.fold(
                onSuccess = { _uiState.value.copy(savedPoses = it, statusMessageKo = "'$name'을(를) 저장했습니다.") },
                onFailure = { _uiState.value.copy(statusMessageKo = "자세 저장 실패: ${it.message}") },
            )
        }
    }

    fun loadMannequinPose(pose: MannequinPoseStore.SavedPose) {
        val proportions = pose.proportions.clamped()
        // Rebuild on the current skeleton definition so poses saved by older builds still load.
        val base = Mannequin3DEngine.createDefaultSkeleton(proportions)
        val saved = pose.joints.associateBy { it.id }
        val skeleton = base.map { j -> saved[j.id]?.let { s -> j.withClampedRotation(s.rotXDeg, s.rotYDeg, s.rotZDeg) } ?: j }
        _uiState.value = _uiState.value.copy(
            skeleton = skeleton,
            proportions = proportions,
            statusMessageKo = "'${pose.nameKo}'을(를) 불러왔습니다.",
        )
    }

    fun deleteMannequinPose(pose: MannequinPoseStore.SavedPose) {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { poseStore.delete(pose.id); poseStore.list() }
            _uiState.value = _uiState.value.copy(savedPoses = list, statusMessageKo = "'${pose.nameKo}'을(를) 삭제했습니다.")
        }
    }

    /** Renders the current pose at 1080x1080 and saves it to the gallery (Pictures/Artium) as a reference PNG. */
    fun exportMannequinPng() {
        val ui = _uiState.value
        if (ui.mannequinExporting) return
        _uiState.value = ui.copy(mannequinExporting = true)
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = MannequinRenderer.render(ui.skeleton, ui.camera.copy(showJointAxes = false), 1080, 1080, selectedJointId = null)
                    try {
                        GalleryMediaStoreExporter.exportPngToGallery(appContext, bmp, "Artium_3D_pose").getOrThrow()
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            _uiState.value = _uiState.value.copy(
                mannequinExporting = false,
                statusMessageKo = result.fold(
                    onSuccess = { "3D 자세를 갤러리(Pictures/Artium)에 PNG로 저장했습니다." },
                    onFailure = { "PNG 저장 실패: ${it.message}" },
                ),
            )
        }
    }

    /** Saves the current pose as a picture the drawing studio can open as a reference layer or window. */
    fun sendMannequinToStudio() {
        val ui = _uiState.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = MannequinRenderer.render(ui.skeleton, ui.camera.copy(showJointAxes = false), 1080, 1080, selectedJointId = null)
                    try {
                        val target = com.pashkite.artium.core.drawing.codec.SharedReferenceFiles.mannequinPng(appContext.filesDir)
                        target.parentFile?.mkdirs()
                        val tmp = File(target.parentFile, target.name + ".tmp")
                        tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        if (!tmp.renameTo(target)) {
                            tmp.copyTo(target, overwrite = true)
                            tmp.delete()
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            _uiState.value = _uiState.value.copy(
                statusMessageKo = result.fold(
                    onSuccess = { "자세를 드로잉으로 보냈습니다. 드로잉 → 편집 패널 → '3D 마네킹 자세'에서 쓸 수 있습니다." },
                    onFailure = { "보내기 실패: ${it.message}" },
                ),
            )
        }
    }

    private fun wrapDegrees(d: Float): Float {
        var v = d % 360f
        if (v > 180f) v -= 360f
        if (v < -180f) v += 360f
        return v
    }

    companion object {
        /** Logical size used to map taps on the (square) 3D view to joints. */
        const val PICK_VIEW_SIZE = 1000
    }
}
