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

/** Paper sketch capture and correction (BENCHMARK B03). */
data class PaperSketchUi(
    val source: android.graphics.Bitmap? = null,
    val quad: PaperQuad? = null,
    /** True when the corners came from automatic paper detection, false when placed by default/hand. */
    val autoDetected: Boolean = false,
    val rotation: Int = 0,
    val enhance: Boolean = true,
    val preview: android.graphics.Bitmap? = null,
    val referenceId: String? = null,
    val overlayAlpha: Float = 0f,
    val selfCheck: Map<SketchCheckItem, Int> = emptyMap(),
    val memo: String = "",
    val busy: Boolean = false,
    val saved: List<PaperSketchStore.Entry> = emptyList(),
)

data class PracticeUiState(
    val activeTab: PracticeHubTab = PracticeHubTab.CROQUIS,
    val clothedOnlyFilter: Boolean = true,
    val selectedCroquisCategory: CroquisCategory? = null,
    val croquisSteps: List<CroquisStageStep> = OfflineCroquisPool.build15MinuteStagedClass(),
    val croquisPreset: CroquisPreset = CroquisPreset.STAGED_15,
    /** A few of the bundled croquis images, shown before a session starts (follows the nude setting). */
    val croquisPreview: List<com.pashkite.artium.core.content.ReferenceImage> = emptyList(),
    val referenceCatalogReady: Boolean = false,
    val currentCroquisIndex: Int = 0,
    val croquisRemainingSeconds: Int = 30,
    val croquisPaused: Boolean = true,
    val copyStudy: CopyStudyState = CopyStudyState(),
    val skeleton: List<ArticulatedJoint> = Mannequin3DEngine.createDefaultSkeleton(),
    val selectedJointId: String = "shoulder_R",
    val camera: MannequinCamera = MannequinCamera(),
    val savedPoses: List<SavedMannequinPose> = emptyList(),
    val paper: PaperSketchUi = PaperSketchUi(),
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
    private val paperStore = PaperSketchStore(java.io.File(appContext.filesDir, "paper_sketches"))
    private var paperPreviewJob: Job? = null
    private var tickJob: Job? = null

    // Declared before init: init starts a coroutine on Main.immediate that can run to its end at once
    // and read the state (it crashed with a NullPointerException when this came after init).
    private val _uiState = MutableStateFlow(PracticeUiState())
    val uiState: StateFlow<PracticeUiState> = _uiState.asStateFlow()

    private var timer = MonotonicCroquisTimer(_uiState.value.croquisSteps)

    init {
        refreshSavedPoses()
        refreshPaperSketches()
        viewModelScope.launch {
            val nude = runCatching { settingsRepository.settings.first().showAdultNudeReferences }.getOrDefault(true)
            // The first manifest read cannot block the UI when Practice is opened immediately.
            images.allInBackground()
            val originals = images.forUse("copy", nude)
            _uiState.value = _uiState.value.copy(
                referenceCatalogReady = true,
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

    /** Saves the current pose as a picture the drawing studio can show as a reference window or layer. */
    fun sendMannequinToStudio() {
        val ui = _uiState.value
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val bmp = Mannequin3DEngine.renderToBitmap(ui.skeleton, ui.camera, 1080, 1080)
                    val target = com.pashkite.artium.core.drawing.codec.SharedReferenceFiles.mannequinPng(appContext.filesDir)
                    target.parentFile?.mkdirs()
                    val tmp = java.io.File(target.parentFile, target.name + ".tmp")
                    tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            }
            _uiState.value = _uiState.value.copy(
                statusMessageKo = result.fold(
                    onSuccess = { "자세를 드로잉으로 보냈습니다. 드로잉의 편집 패널에서 '3D 자세'로 쓸 수 있습니다." },
                    onFailure = { "보내기 실패: ${it.message}" },
                ),
            )
        }
    }

    fun toggleFloorShadow() {
        val cam = _uiState.value.camera
        _uiState.value = _uiState.value.copy(camera = cam.copy(showFloorShadow = !cam.showFloorShadow))
    }

    // ------------------------------------------------------------------ paper sketch (B03)
    private fun updatePaper(f: (PaperSketchUi) -> PaperSketchUi) {
        _uiState.value = _uiState.value.copy(paper = f(_uiState.value.paper))
    }

    /** A file the camera app writes into (shared through FileProvider; no camera permission needed). */
    fun paperCameraUri(): android.net.Uri {
        val file = java.io.File(appContext.cacheDir, "camera/paper_capture.jpg")
        file.parentFile?.mkdirs()
        return androidx.core.content.FileProvider.getUriForFile(appContext, appContext.packageName + ".practice.fileprovider", file)
    }

    fun onPaperCameraResult(success: Boolean) {
        if (success) loadPaperPhoto(paperCameraUri()) else _uiState.value = _uiState.value.copy(statusMessageKo = "촬영을 취소했습니다.")
    }

    fun reportPaperError(messageKo: String) {
        _uiState.value = _uiState.value.copy(statusMessageKo = messageKo)
    }

    fun loadPaperPhoto(uri: android.net.Uri) {
        updatePaper { it.copy(busy = true) }
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val src = android.graphics.ImageDecoder.createSource(appContext.contentResolver, uri)
                    // ImageDecoder applies the photo's EXIF orientation; cap the size to keep memory small.
                    val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > 2400) {
                            val k = 2400f / longest
                            decoder.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                        }
                        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    }.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    val px = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    Triple(bmp, PaperCornerDetector.detect(px, bmp.width, bmp.height), Unit)
                }
            }
            result.fold(
                onSuccess = { (bmp, found, _) ->
                    updatePaper {
                        it.copy(
                            source = bmp, quad = found ?: PaperQuad.inset(bmp.width, bmp.height), autoDetected = found != null,
                            rotation = 0, preview = null, busy = false, selfCheck = emptyMap(), memo = "",
                        )
                    }
                    _uiState.value = _uiState.value.copy(
                        statusMessageKo = if (found != null) "종이 모서리를 자동으로 찾았습니다. 맞지 않으면 모서리 점을 끌어 고치세요."
                        else "종이 가장자리를 찾지 못했습니다. 네 모서리 점을 직접 끌어 맞추세요.",
                    )
                    refreshPaperPreview()
                },
                onFailure = {
                    updatePaper { p -> p.copy(busy = false) }
                    _uiState.value = _uiState.value.copy(statusMessageKo = "사진을 열지 못했습니다: ${it.message}")
                },
            )
        }
    }

    fun movePaperCorner(index: Int, x: Float, y: Float) {
        val p = _uiState.value.paper
        val src = p.source ?: return
        val q = p.quad ?: return
        updatePaper { it.copy(quad = q.with(index, com.pashkite.artium.core.model.Vec2(x.coerceIn(0f, src.width.toFloat()), y.coerceIn(0f, src.height.toFloat()))), autoDetected = false) }
    }

    fun autoDetectPaper() {
        val src = _uiState.value.paper.source ?: return
        viewModelScope.launch {
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val px = IntArray(src.width * src.height)
                src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
                PaperCornerDetector.detect(px, src.width, src.height)
            }
            if (found != null) updatePaper { it.copy(quad = found, autoDetected = true) }
            _uiState.value = _uiState.value.copy(statusMessageKo = if (found != null) "종이 모서리를 다시 찾았습니다." else "종이 가장자리를 찾지 못했습니다. 직접 맞추세요.")
            refreshPaperPreview()
        }
    }

    fun resetPaperCorners() {
        val src = _uiState.value.paper.source ?: return
        updatePaper { it.copy(quad = PaperQuad.inset(src.width, src.height, 0f), autoDetected = false) }
        refreshPaperPreview()
    }

    fun rotatePaper(deltaDeg: Int) {
        updatePaper { it.copy(rotation = ((it.rotation + deltaDeg) % 360 + 360) % 360) }
        refreshPaperPreview()
    }

    fun togglePaperEnhance() {
        updatePaper { it.copy(enhance = !it.enhance) }
        refreshPaperPreview()
    }

    fun setPaperReference(id: String?) = updatePaper { it.copy(referenceId = id, overlayAlpha = if (id == null) 0f else it.overlayAlpha) }
    fun setPaperOverlay(alpha: Float) = updatePaper { it.copy(overlayAlpha = alpha.coerceIn(0f, 1f)) }
    fun setPaperCheck(item: SketchCheckItem, rating: Int?) =
        updatePaper { it.copy(selfCheck = if (rating == null) it.selfCheck - item else it.selfCheck + (item to rating.coerceIn(1, 5))) }
    fun setPaperMemo(text: String) = updatePaper { it.copy(memo = text.take(500)) }
    fun clearPaperPhoto() = updatePaper { it.copy(source = null, quad = null, preview = null, selfCheck = emptyMap(), memo = "") }

    private fun correctPaper(p: PaperSketchUi, maxSide: Int): android.graphics.Bitmap? {
        val src = p.source ?: return null
        val q = p.quad ?: return null
        val (w, h) = paperOutputSize(q, maxSide)
        return PaperSketchCorrector.correctFourCornerPerspective(src, q.topLeft, q.topRight, q.bottomRight, q.bottomLeft, w, h, p.rotation, p.enhance)
    }

    /** Recomputes the corrected preview after corners, rotation or contrast change (call when a drag ends). */
    fun refreshPaperPreview() {
        val snapshot = _uiState.value.paper
        paperPreviewJob?.cancel()
        paperPreviewJob = viewModelScope.launch {
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { correctPaper(snapshot, 900) }.getOrNull() }
            updatePaper { it.copy(preview = bmp) }
        }
    }

    fun refreshPaperSketches() {
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paperStore.list() }
            updatePaper { it.copy(saved = list) }
        }
    }

    /** Saves the corrected sketch (up to 2048 px) with the self-check to app storage, optionally also to Pictures/Artium. */
    fun savePaperSketch(alsoToGallery: Boolean) {
        val p = _uiState.value.paper
        if (p.source == null || p.busy) return
        updatePaper { it.copy(busy = true) }
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val bmp = checkNotNull(correctPaper(p, 2048))
                    val bytes = java.io.ByteArrayOutputStream().use { out ->
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out); out.toByteArray()
                    }
                    val now = System.currentTimeMillis()
                    val record = PaperSketchRecord(
                        id = "sketch_$now",
                        createdAtMs = now,
                        title = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.KOREA).format(java.util.Date(now)) + " 종이 스케치",
                        referenceImageId = p.referenceId,
                        selfCheck = p.selfCheck.mapKeys { it.key.name },
                        memo = p.memo,
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paperStore.save(record, bytes) }
                    val gallery = if (alsoToGallery) {
                        com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter.exportPngToGallery(appContext, bmp, "Artium_종이스케치").getOrThrow()
                    } else null
                    gallery to kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paperStore.list() }
                }
            }
            result.fold(
                onSuccess = { (gallery, list) ->
                    updatePaper { it.copy(busy = false, saved = list) }
                    _uiState.value = _uiState.value.copy(
                        statusMessageKo = "보정한 스케치를 앱에 저장했습니다." + (gallery?.let { g -> " 사진 앱 ${g.relativePath}에도 저장했습니다." } ?: ""),
                    )
                },
                onFailure = {
                    updatePaper { p2 -> p2.copy(busy = false) }
                    _uiState.value = _uiState.value.copy(statusMessageKo = "스케치를 저장하지 못했습니다: ${it.message}")
                },
            )
        }
    }

    fun deletePaperSketch(entry: PaperSketchStore.Entry) {
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paperStore.delete(entry); paperStore.list() }
            updatePaper { it.copy(saved = list) }
            _uiState.value = _uiState.value.copy(statusMessageKo = "저장한 스케치를 지웠습니다.")
        }
    }
}
