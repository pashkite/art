package com.pashkite.artium.feature.studio

import android.graphics.Bitmap
import com.pashkite.artium.core.drawing.media.WebtoonEngine
import com.pashkite.artium.core.drawing.media.SpeechBubbleStyle
import com.pashkite.artium.core.model.FillReferenceMode
import com.pashkite.artium.core.model.LayerFilterType
import com.pashkite.artium.core.drawing.tools.LayerFilters
import com.pashkite.artium.core.drawing.assist.GuideSettings
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.drawing.assist.GridMode
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.BrushPreset
import com.pashkite.artium.core.drawing.brush.ColorPalette
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import com.pashkite.artium.core.drawing.codec.GalleryExportResult
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import com.pashkite.artium.core.drawing.codec.LayeredPsdCodec
import com.pashkite.artium.core.drawing.codec.PsdExportPlan
import com.pashkite.artium.core.drawing.codec.PsdLayerBridge
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.input.StylusDebugTelemetry
import com.pashkite.artium.core.drawing.media.AnimationTimelineController
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.media.SpeechBubble
import com.pashkite.artium.core.drawing.media.WebtoonDocument
import com.pashkite.artium.core.drawing.media.WebtoonPanel
import com.pashkite.artium.core.drawing.timelapse.Mp4VideoValidator
import com.pashkite.artium.core.drawing.timelapse.TimelapseGapLog
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.drawing.timelapse.VideoFrameSink
import com.pashkite.artium.core.model.Adjustment
import com.pashkite.artium.core.model.AdjustmentKind
import com.pashkite.artium.core.model.MaskAction
import com.pashkite.artium.core.drawing.tools.SelectionMode
import com.pashkite.artium.core.drawing.tools.SelectionShapes
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.RectFModel
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.Vec2
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import com.pashkite.artium.feature.practice.PoseScene
import com.pashkite.artium.feature.practice.PoseSceneEngine
import com.pashkite.artium.feature.practice.PoseSceneRenderer
import com.pashkite.artium.feature.practice.StoredPoseScene
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

enum class StudioWorkspaceTab {
    CANVAS,
    GALLERY,
    WEBTOON,
    ANIMATION,
}

enum class SaveStatus {
    IDLE,
    SAVING,
    SAVED,
    FAILED,
}

enum class TimelapseRecordingState(val labelKo: String) {
    IDLE("녹화 대기"),
    RECORDING("녹화 중"),
    PAUSED("일시정지"),
    ENCODING("MP4 영상 생성 중..."),
    SAVED("갤러리 저장 완료"),
    FAILED("저장 실패"),
    CANCELLED("녹화 취소됨"),
}

/** Where an artwork keeps the 3D models of its scene. */
private const val FONT_FOLDER = "fonts/"
        private const val MAX_FONT_BYTES = 40 * 1024 * 1024
        private const val MODEL_FOLDER = "models3d/"
private const val MAX_BRUSH_FILE_BYTES = 2 * 1024 * 1024

data class StudioUiState(
    // The studio opens on the works list + new canvas (no blank default canvas pushed on the user).
    val workspaceTab: StudioWorkspaceTab = StudioWorkspaceTab.GALLERY,
    val studioMode: StudioMode = StudioMode.BEGINNER,
    val focusMode: Boolean = false,
    val handMode: HandMode = HandMode.RIGHT,
    /** Tablet docked panels open or closed (UserSettings, kept across restarts). */
    val subToolPanelExpanded: Boolean = true,
    val colorLayerPanelExpanded: Boolean = true,
    val mobileLayout: com.pashkite.artium.core.model.MobileStudioLayout = com.pashkite.artium.core.model.MobileStudioLayout.FULL,
    val inputMode: InputMode = InputMode.STYLUS_AND_TOUCH,
    val sPenOnly: Boolean = false,
    val twoFingerUndoEnabled: Boolean = true,
    val threeFingerRedoEnabled: Boolean = true,
    /** "나중에 보정": smooth the line on pen-up instead of while drawing (UserSettings.strokePostCorrection). */
    val strokePostCorrection: Boolean = false,
    val penPrediction: Boolean = false,
    val activeTool: StudioTool = StudioTool.BRUSH,
    val brushes: List<BrushPreset> = DefaultBrushes.ALL,
    /** Brushes the user saved from adjusted settings (stored in app files). */
    val customBrushes: List<BrushPreset> = emptyList(),
    val palettes: List<ColorPalette> = DefaultBrushes.DEFAULT_PALETTES,
    /** Colours picked recently, newest first (this session). */
    val recentColors: List<Long> = emptyList(),
    val showLayerPanel: Boolean = false,
    val showBrushPanel: Boolean = false,
    val showColorPanel: Boolean = false,
    val showTimelapsePanel: Boolean = false,
    val showFilePanel: Boolean = false,
    /** Selection, filters, picture import, guides and layer export. */
    val showEditPanel: Boolean = false,
    /** Lasso selection in document coordinates; empty = no selection (operations apply to the whole layer). */
    val selection: List<Vec2> = emptyList(),
    val selectionMode: SelectionMode = SelectionMode.NEW,
    /** Automatic selection: how different colours may be, and by how many pixels the area grows. */
    val similarTolerance: Int = 32,
    val similarExpand: Int = 1,
    /** Move/scale/rotate session on the active layer (or its selection); null when not transforming. */
    val transform: TransformSession? = null,
    val gradientRadial: Boolean = false,
    /** Gradient ends in transparent (true) or in the second most recent colour (false). */
    val gradientToTransparent: Boolean = true,
    val shapeKind: ShapeKind = ShapeKind.LINE,
    val shapeFilled: Boolean = false,
    val rulerKind: com.pashkite.artium.core.drawing.assist.RulerKind = com.pashkite.artium.core.drawing.assist.RulerKind.STRAIGHT,
    /** Picture shown in the floating reference window (not part of the artwork); null = window closed. */
    val referenceImage: android.graphics.Bitmap? = null,
    /** Reference window position (x, y in px) and width (dp); remembered across restarts. */
    val referenceWindowGeometry: Triple<Float, Float, Float> = Triple(40f, 120f, 260f),
    /** Where a new text was tapped, while its text dialog is open. */
    val textDraftAt: Vec2? = null,
    /** The words of the selected text layer are being changed. */
    val rewritingText: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.IDLE,
    val lastSavedTimeMs: Long = 0L,
    val exportTransparentBg: Boolean = false,
    val lastExportedPng: GalleryExportResult? = null,
    val timelapseResolution: TimelapseResolution = TimelapseResolution.FHD_1080P,
    /** Playback speed chosen for the saved timelapse; null = automatic 15 s. */
    val timelapseSpeed: Int? = null,
    val timelapseState: TimelapseRecordingState = TimelapseRecordingState.IDLE,
    val timelapseProgress: Float = 0f,
    val timelapseStartCommandIndex: Int = 0,
    val lastExportedMp4: GalleryExportResult? = null,
    val lastExportedPsd: GalleryExportResult? = null,
    val psdBusy: Boolean = false,
    val showStylusDebugHud: Boolean = false,
    /** The pen diagnostics button is shown in debug builds, or when the user turns it on in settings. */
    val penDiagnosticsAvailable: Boolean = BuildConfig.DEBUG,
    val stylusTelemetry: StylusDebugTelemetry = StylusDebugTelemetry(),
    /** Largest pen pressure and tilt seen since the diagnostics panel was opened: one reading is too brief to read. */
    val diagMaxPressure: Float = 0f,
    val diagMaxTiltDegrees: Float = 0f,
    /** Panel layout; starts empty and is sized to the open canvas when panels are added. */
    val webtoonDoc: WebtoonDocument = WebtoonDocument(),
    /** 3D composition being edited over the canvas; null = closed. */
    val poseScene: PoseSceneSession? = null,
    val statusBannerKo: String? = null,
)

@HiltViewModel
class StudioViewModel(
    private val appContext: Context,
    private val projectRepository: ProjectRepository,
    private val settingsRepository: SettingsRepository,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    /** Survives the system ending the process while the app is in the background (see [StudioRestoreState]). */
    private val savedState: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle(),
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext appContext: Context,
        projectRepository: ProjectRepository,
        settingsRepository: SettingsRepository,
        savedState: androidx.lifecycle.SavedStateHandle,
    ) : this(appContext, projectRepository, settingsRepository, Dispatchers.IO, savedState)

    val drawingController = DrawingEngineController(
        projectId = ArtiumId.newUuid(),
        projectName = "새 드로잉",
        widthPx = 1080,
        heightPx = 1080,
    )

    val animationController = AnimationTimelineController(
        widthPx = 512,
        heightPx = 512,
        initialFrameCount = 4,
        onEdited = drawingController::markDocumentExtrasDirty,
        onRejected = ::banner,
    )

    val activeProjects: StateFlow<List<Project>> = projectRepository.observeActiveProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedProjects: StateFlow<List<Project>> = projectRepository.observeTrashedProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    // Canonical artworks directory matching ArtiumStoragePaths.artworksDir for 100% SAF ZIP compatibility
    private val artworksDir: File get() = File(appContext.filesDir, "artworks").apply { mkdirs() }
    private val timelapseTempDir: File get() = File(appContext.cacheDir, "artium_timelapse_tmp").apply { mkdirs() }

    private val saveMutex = Mutex()
    private var autoSaveDebounceJob: Job? = null
    private var timelapseExportJob: Job? = null
    /** Encoded animation frames by id (declared before init, which can save documents). */
    private val framePngCache = HashMap<String, Pair<java.lang.ref.WeakReference<Bitmap>, ByteArray>>()
    private val timelapseCancelFlag = AtomicBoolean(false)

    // T01: only edits made while recording are replayed. Null = no recording session (export whole process).
    private var recordedSequenceIds: MutableSet<Long>? = null
    private var recordingSegmentStart: Int? = null


    private fun applyRestoredTools(r: StudioRestoreState) {
        val brush = (com.pashkite.artium.core.drawing.brush.DefaultBrushes.ALL + _uiState.value.customBrushes)
            .firstOrNull { it.id == r.brushId }
        if (brush != null) drawingController.selectBrush(brush)
        r.colorArgb?.let { drawingController.setBrushColor(it) }
        r.brushSizePx?.let { drawingController.setBrushSize(it) }
        r.brushOpacity?.let { drawingController.setBrushOpacity(it) }
        r.stabilization?.let { drawingController.setStabilization(it) }
        r.workspaceTab?.let { _uiState.value = _uiState.value.copy(workspaceTab = it) }
        r.studioMode?.let { _uiState.value = _uiState.value.copy(studioMode = it) }
    }

    /** Mirrors the open artwork, tab and tool settings into [savedState] so a restart can bring them back. */
    private fun keepRestoreStateCurrent() {
        viewModelScope.launch {
            drawingController.state
                .map { StudioRestoreState.Tools(it.projectId, it.selectedBrush.id, it.selectedColorArgb, it.brushSizePx, it.brushOpacity, it.stabilization) }
                .distinctUntilChanged()
                .collect { StudioRestoreState.writeTools(savedState, it) }
        }
        viewModelScope.launch {
            uiState.map { it.workspaceTab }.distinctUntilChanged().collect { StudioRestoreState.writeTab(savedState, it) }
        }
        viewModelScope.launch {
            uiState.map { it.studioMode }.distinctUntilChanged().collect { StudioRestoreState.writeMode(savedState, it) }
        }
    }

    fun selectWorkspaceTab(tab: StudioWorkspaceTab) {
        if (tab == StudioWorkspaceTab.GALLERY && drawingController.state.value.isDirty) {
            saveCurrentProject(isAutoSave = true)
        }
        _uiState.value = _uiState.value.copy(workspaceTab = tab)
    }

    /**
     * Instant Beginner <-> Advanced toggle without resetting or losing canvas state (S01, S02; B06).
     */
    fun setMobileLayout(layout: com.pashkite.artium.core.model.MobileStudioLayout) {
        _uiState.value = _uiState.value.copy(mobileLayout = layout)
        viewModelScope.launch { settingsRepository.update { it.copy(mobileStudioLayout = layout) } }
    }

    /** Opens or closes the tablet sub tool panel; saved, so it stays as chosen. */
    fun setSubToolPanelExpanded(expanded: Boolean) {
        _uiState.value = _uiState.value.copy(subToolPanelExpanded = expanded)
        viewModelScope.launch { settingsRepository.update { it.copy(studioSubToolPanelExpanded = expanded) } }
    }

    /** Opens or closes the tablet colour and layer panel; saved, so it stays as chosen. */
    fun setColorLayerPanelExpanded(expanded: Boolean) {
        _uiState.value = _uiState.value.copy(colorLayerPanelExpanded = expanded)
        viewModelScope.launch { settingsRepository.update { it.copy(studioColorLayerPanelExpanded = expanded) } }
    }

    /** Right-hand or left-hand (mirrored) studio layout; saved, the same setting as in 설정. */
    fun setHandMode(mode: HandMode) {
        _uiState.value = _uiState.value.copy(handMode = mode)
        viewModelScope.launch { settingsRepository.update { it.copy(handMode = mode) } }
    }

    /** "나중에 보정" on or off; saved, so it stays as chosen. */
    fun setPenPrediction(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(penPrediction = enabled)
        viewModelScope.launch { settingsRepository.update { it.copy(penPrediction = enabled) } }
    }

    fun setStrokePostCorrection(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(strokePostCorrection = enabled)
        viewModelScope.launch { settingsRepository.update { it.copy(strokePostCorrection = enabled) } }
    }

    fun toggleStudioMode() {
        val next = if (_uiState.value.studioMode == StudioMode.BEGINNER) StudioMode.ADVANCED else StudioMode.BEGINNER
        _uiState.value = _uiState.value.copy(
            studioMode = next,
            statusBannerKo = if (next == StudioMode.ADVANCED) "전문가 모드로 전환되었습니다 (캔버스 유지)" else "간단 모드로 전환되었습니다",
        )
        viewModelScope.launch { settingsRepository.update { it.copy(studioMode = next) } }
    }

    /** Sets 간단 (BEGINNER) or 전문가 (ADVANCED) directly; saved like [toggleStudioMode]. */
    fun setStudioMode(mode: StudioMode) {
        if (_uiState.value.studioMode != mode) toggleStudioMode()
    }

    /**
     * Puts a lesson diagram on the canvas as a tracing guide: a reference layer on top of the stack at 45%
     * opacity, left out of exports and timelapses. The layer being drawn on stays active.
     */
    fun placeLessonGuide(bitmap: android.graphics.Bitmap, name: String) {
        val st = drawingController.state.value
        if (st.layers.size >= 64) {
            banner("레이어는 최대 64개까지 만들 수 있습니다.")
            return
        }
        viewModelScope.launch {
            val png = withContext(ioDispatcher) { runCatching { LayerFilters.encodePngBase64(bitmap) } }
            // Back on Main. Keep the check and insertion together, without a suspension point.
            val current = drawingController.state.value
            if (current.projectId != st.projectId) return@launch
            if (current.layers.size >= 64) {
                banner("레이어는 최대 64개까지 만들 수 있습니다.")
                return@launch
            }
            val keepActive = current.layers.firstOrNull { it.id == current.activeLayerId }
                ?: current.layers.firstOrNull { !it.props.isReferenceLayer }
                ?: current.layers.firstOrNull()
                ?: return@launch
            png.onSuccess { encoded ->
                val id = ArtiumId.newUuid()
                drawingController.execute(
                    DocumentCommand.PlaceImage(
                        sequenceId = drawingController.nextSeq(),
                        timestampMs = System.currentTimeMillis(),
                        layerId = id,
                        isPrivateOrReference = true,
                        name = name,
                        pngBase64 = encoded,
                        matrix = LayerFilters.fitMatrix(bitmap.width, bitmap.height, current.widthPx, current.heightPx),
                        insertIndex = current.layers.size,
                        asReferenceLayer = true,
                    ),
                )
                setLayerOpacity(id, 0.45f)
                drawingController.selectLayer(keepActive.id)
                notifyCanvasEdited()
                banner("'$name'을(를) 캔버스 가이드로 올렸습니다 (참고 레이어 · 내보내기·타임랩스 제외).")
            }.onFailure { banner("가이드를 올리지 못했습니다: ${it.message}") }
        }
    }

    fun toggleFocusMode() {
        _uiState.value = _uiState.value.copy(
            focusMode = !_uiState.value.focusMode,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
    }

    fun selectTool(tool: StudioTool) {
        _uiState.value = _uiState.value.copy(activeTool = tool)
        // These work on the picture; with the mask still chosen that would be a surprise.
        if (tool !in SELECTION_TOOLS && tool !in setOf(StudioTool.BRUSH, StudioTool.ERASER, StudioTool.EYEDROPPER, StudioTool.RULER)) drawingController.setEditingMask(false)
        if (tool != StudioTool.LINE_EDIT) lineEditor.release()
        if (tool == StudioTool.LINE_EDIT && activeLayer()?.type != LayerType.VECTOR) banner("선 편집은 벡터 레이어의 선에 쓸 수 있습니다. 벡터 레이어를 고르세요.")
        if (tool == StudioTool.MOVE && _uiState.value.transform == null) startTransform()
        if (tool != StudioTool.MOVE && _uiState.value.transform != null) cancelTransform()
    }

    fun toggleEditPanel() {
        val show = !_uiState.value.showEditPanel
        _uiState.value = _uiState.value.copy(
            showEditPanel = show,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
        )
    }

    fun toggleLayerPanel() {
        val show = !_uiState.value.showLayerPanel
        _uiState.value = _uiState.value.copy(
            showLayerPanel = show,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
    }

    fun toggleBrushPanel() {
        val show = !_uiState.value.showBrushPanel
        _uiState.value = _uiState.value.copy(
            showBrushPanel = show,
            showLayerPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
    }

    fun toggleColorPanel() {
        val show = !_uiState.value.showColorPanel
        _uiState.value = _uiState.value.copy(
            showColorPanel = show,
            showLayerPanel = false,
            showBrushPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
    }

    fun toggleTimelapsePanel() {
        val show = !_uiState.value.showTimelapsePanel
        _uiState.value = _uiState.value.copy(
            showTimelapsePanel = show,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
    }

    fun toggleFilePanel() {
        val show = !_uiState.value.showFilePanel
        _uiState.value = _uiState.value.copy(
            showFilePanel = show,
            showEditPanel = false,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
        )
    }

    fun toggleStylusDebugHud() {
        val s = _uiState.value
        if (!s.penDiagnosticsAvailable) return
        val show = !s.showStylusDebugHud
        _uiState.value = s.copy(
            showStylusDebugHud = show,
            stylusTelemetry = if (show) StylusDebugTelemetry() else s.stylusTelemetry,
            diagMaxPressure = 0f,
            diagMaxTiltDegrees = 0f,
        )
    }

    fun updateStylusTelemetry(telemetry: StylusDebugTelemetry) {
        val s = _uiState.value
        if (!s.showStylusDebugHud) return
        val isPen = telemetry.isStylus
        _uiState.value = s.copy(
            stylusTelemetry = telemetry,
            // Peaks can fall on a batched (historical) sample rather than the event's last one.
            diagMaxPressure = if (isPen) maxOf(s.diagMaxPressure, telemetry.pressure, telemetry.batchMaxPressure) else s.diagMaxPressure,
            diagMaxTiltDegrees = if (isPen) maxOf(s.diagMaxTiltDegrees, telemetry.tiltDegrees, telemetry.batchMaxTiltDegrees) else s.diagMaxTiltDegrees,
        )
    }

    // ==================== SAVE / AUTO-SAVE / LOAD / RENAME / SAVE AS ====================

    /**
     * Schedules a debounced (3.5s) background auto-save after any canvas edit.
     * Never blocks the main thread or stylus input.
     */
    fun notifyCanvasEdited() {
        autoSaveDebounceJob?.cancel()
        autoSaveDebounceJob = viewModelScope.launch {
            delay(3_500L)
            if (drawingController.state.value.isDirty) {
                saveCurrentProject(isAutoSave = true)
            }
        }
    }

    fun flushAutoSaveOnBackground() {
        autoSaveDebounceJob?.cancel()
        if (drawingController.state.value.isDirty) {
            saveCurrentProject(isAutoSave = true)
        }
    }

    fun saveCurrentProject(isAutoSave: Boolean = false) {
        viewModelScope.launch { saveNow(isAutoSave) }
    }

    /**
     * Saves the current document and suspends until the write has finished.
     * The write itself runs in [NonCancellable] so leaving the screen (which cancels
     * [viewModelScope]) cannot abort a half-finished save.
     */
    suspend fun saveNow(isAutoSave: Boolean = false): Boolean = saveMutex.withLock {
        persistCurrentLocked(isAutoSave)
    }

    /**
     * Back navigation contract (PRODUCT_SPEC §2 "뒤로가기 시 자동 저장 후 복귀"):
     * pending edits are written first, then [onDone] leaves the studio. If the save fails the
     * studio stays open and shows the error so the user's work is never silently dropped.
     */
    fun saveBeforeExit(onDone: () -> Unit) {
        autoSaveDebounceJob?.cancel()
        viewModelScope.launch {
            val ok = if (drawingController.state.value.isDirty) saveNow(isAutoSave = true) else true
            if (ok && !drawingController.state.value.isDirty) {
                onDone()
            } else if (ok) {
                banner("저장하는 동안 그림이 바뀌었습니다. 저장이 완료되면 다시 나가 주세요.")
            }
        }
    }

    /** Caller must hold [saveMutex]. Returns true when the document is safely on disk. */
    private suspend fun persistCurrentLocked(isAutoSave: Boolean): Boolean {
        _uiState.value = _uiState.value.copy(saveStatus = SaveStatus.SAVING)
        val unrecorded = unrecordedSequenceIds()
        val result = withContext(NonCancellable + ioDispatcher) {
            runCatching {
                val s = drawingController.state.value
                val now = System.currentTimeMillis()
                val artiumFile = File(artworksDir, "${s.projectId}.artium")
                val thumbFile = File(artworksDir, "${s.projectId}.thumb.png")

                val extrasRevision = refreshDocumentExtras()
                drawingController.saveAtomic(artiumFile, nowMs = now, extrasRevision = extrasRevision)
                drawingController.exportThumbnail(thumbFile)
                // A failure here only loses the pause marks, never the artwork (T03).
                TimelapseGapLog.write(artiumFile, unrecorded)

                val existing = projectRepository.getById(s.projectId)
                val project = Project(
                    id = s.projectId,
                    name = s.projectName,
                    type = existing?.type ?: ProjectType.FREE_DRAWING,
                    widthPx = s.widthPx,
                    heightPx = s.heightPx,
                    dpi = existing?.dpi ?: 300,
                    filePath = artiumFile.absolutePath,
                    thumbnailPath = thumbFile.absolutePath,
                    timelapseEnabled = existing?.timelapseEnabled ?: true,
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now,
                    // Saving an open project that was moved to the trash must not silently restore it.
                    deletedAtMs = existing?.deletedAtMs,
                )
                projectRepository.upsert(project)
                now
            }
        }
        result.onSuccess { savedAt ->
            _uiState.value = _uiState.value.copy(
                saveStatus = SaveStatus.SAVED,
                lastSavedTimeMs = savedAt,
                statusBannerKo = if (isAutoSave) null else "'${drawingController.state.value.projectName}' 저장 완료",
            )
        }.onFailure { err ->
            _uiState.value = _uiState.value.copy(
                saveStatus = SaveStatus.FAILED,
                statusBannerKo = "작품 저장 실패: ${err.message}",
            )
        }
        if (result.isSuccess && drawingController.state.value.isDirty) notifyCanvasEdited()
        return result.isSuccess
    }

    /**
     * Caller must hold [saveMutex]. Writes unsaved edits before the open document is replaced.
     * Returns false (and leaves the current document untouched) if that save failed.
     */
    private suspend fun flushDirtyBeforeSwitchLocked(): Boolean {
        autoSaveDebounceJob?.cancel()
        if (!drawingController.state.value.isDirty) return true
        val ok = persistCurrentLocked(isAutoSave = true)
        if (!ok) {
            _uiState.value = _uiState.value.copy(
                statusBannerKo = "현재 작품을 저장하지 못해 전환을 취소했습니다. 작업 내용은 그대로 유지됩니다.",
            )
        }
        if (ok && drawingController.state.value.isDirty) {
            banner("저장하는 동안 그림이 바뀌었습니다. 저장이 완료되면 다시 전환해 주세요.")
            return false
        }
        return ok
    }

    fun saveProjectAs(newName: String) {
        val cleaned = newName.trim().ifBlank { "${drawingController.state.value.projectName} 사본" }
        viewModelScope.launch {
            saveMutex.withLock {
                _uiState.value = _uiState.value.copy(saveStatus = SaveStatus.SAVING)
                val result = withContext(ioDispatcher) {
                    runCatching {
                        val s = drawingController.state.value
                        val now = System.currentTimeMillis()
                        val newId = ArtiumId.newUuid()
                        val artiumFile = File(artworksDir, "$newId.artium")
                        val thumbFile = File(artworksDir, "$newId.thumb.png")

                        val extrasRevision = refreshDocumentExtras()
                        val savedRevision = drawingController.saveAtomic(
                            targetFile = artiumFile,
                            nowMs = now,
                            extrasRevision = extrasRevision,
                            overrideProjectId = newId,
                            overrideProjectName = cleaned,
                        )
                        drawingController.exportThumbnail(thumbFile)

                        val project = Project(
                            id = newId,
                            name = cleaned,
                            type = ProjectType.FREE_DRAWING,
                            widthPx = s.widthPx,
                            heightPx = s.heightPx,
                            filePath = artiumFile.absolutePath,
                            thumbnailPath = thumbFile.absolutePath,
                            timelapseEnabled = true,
                            createdAtMs = now,
                            updatedAtMs = now,
                        )
                        projectRepository.upsert(project)
                        // Switch identity in place instead of reloading the file, so strokes drawn
                        // while the copy was being written are kept (they leave the copy dirty).
                        drawingController.adoptSavedCopy(newId, cleaned, savedRevision, now)
                        now
                    }
                }
                result.onSuccess { savedAt ->
                    _uiState.value = _uiState.value.copy(
                        saveStatus = SaveStatus.SAVED,
                        lastSavedTimeMs = savedAt,
                        statusBannerKo = "'$cleaned'(으)로 다른 이름으로 저장 완료",
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        saveStatus = SaveStatus.FAILED,
                        statusBannerKo = "다른 이름으로 저장 실패: ${err.message}",
                    )
                }
            }
        }
    }

    fun openProject(project: Project) {
        viewModelScope.launch { openProjectInternal(project, onlyIfPristine = false) }
    }

    private suspend fun openProjectInternal(project: Project, onlyIfPristine: Boolean) {
        saveMutex.withLock {
            if (onlyIfPristine) {
                val st = drawingController.state.value
                if (st.isDirty || st.revision != 0L) return@withLock
            } else if (!flushDirtyBeforeSwitchLocked()) {
                // Also covers re-opening the same project: unsaved edits are written first
                // instead of being replaced by the older copy on disk.
                return@withLock
            }
            val res = withContext(ioDispatcher) {
                runCatching {
                    val file = File(project.filePath)
                    require(file.exists()) { "저장된 .artium 파일을 찾을 수 없습니다: ${file.name}" }
                    val doc = ArtiumDocumentCodec.load(file)
                    try {
                        require(doc.manifest.projectId == project.id) { "작품 파일의 식별자가 목록과 일치하지 않습니다" }
                        val gaps = TimelapseGapLog.read(file)
                        val animation = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.prepareAnimation(
                            doc.extras, doc.manifest.widthPx, doc.manifest.heightPx,
                        )
                        Triple(doc, gaps, animation)
                    } catch (t: Throwable) {
                        doc.layers.forEach { it.rasterBitmap?.recycle(); it.maskBitmap?.recycle() }
                        throw t
                    }
                }
            }
            res.onSuccess { (doc, gaps, animation) ->
                var installed = false
                try {
                    // The user may have drawn while decoding the archive on IO. Do not discard those edits.
                    val current = drawingController.state.value
                    if (onlyIfPristine) {
                        if (current.isDirty || current.revision != 0L) return@withLock
                    } else if (current.isDirty && !flushDirtyBeforeSwitchLocked()) {
                        return@withLock
                    }
                    // A save racing further edits also cannot make it safe to switch documents.
                    if (drawingController.state.value.isDirty) {
                        banner("작업 중인 그림을 먼저 저장한 뒤 다시 열어 주세요.")
                        return@withLock
                    }
                    drawingController.loadDocument(doc)
                    installed = true
                    restoreDocumentExtras(doc.extras, animation)
                    beginAutoRecording(enabled = project.timelapseEnabled, previouslyUnrecorded = gaps)
                    _uiState.value = _uiState.value.copy(
                        workspaceTab = StudioWorkspaceTab.CANVAS,
                        saveStatus = SaveStatus.SAVED,
                        lastSavedTimeMs = doc.manifest.updatedAtMs,
                        statusBannerKo = "'${doc.manifest.name}' 작품을 불러왔습니다 (레이어 ${doc.layers.size}개).",
                    )
                } finally {
                    if (!installed) {
                        doc.layers.forEach { it.rasterBitmap?.recycle(); it.maskBitmap?.recycle() }
                        animation.frames.forEach { it.bitmap.recycle() }
                    }
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    statusBannerKo = "작품 불러오기 실패: ${err.message}",
                )
            }
        }
    }

    fun renameProject(project: Project, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            saveMutex.withLock {
                val now = System.currentTimeMillis()
                val isOpen = drawingController.state.value.projectId == project.id
                // The name lives in the archive manifest too: write it there first, so opening the
                // project (or restoring a backup) never brings the old name back.
                val written = withContext(NonCancellable + ioDispatcher) {
                    runCatching {
                        val file = File(project.filePath)
                        if (isOpen) {
                            drawingController.renameProject(cleaned)
                            val extrasRevision = refreshDocumentExtras()
                            drawingController.saveAtomic(file, nowMs = now, extrasRevision = extrasRevision)
                        } else if (file.exists()) {
                            val copy = DrawingEngineController(projectId = project.id, projectName = project.name)
                            copy.loadDocument(ArtiumDocumentCodec.load(file))
                            copy.renameProject(cleaned)
                            copy.saveAtomic(file, nowMs = now)
                        }
                    }
                }
                written.onSuccess {
                    projectRepository.upsert(project.copy(name = cleaned, updatedAtMs = now))
                    _uiState.value = _uiState.value.copy(statusBannerKo = "작품 이름을 '$cleaned'(으)로 변경했습니다.")
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(statusBannerKo = "이름 변경 실패(작품 파일을 쓰지 못함): ${err.message}")
                }
            }
        }
    }

    /** Layer count of a saved artwork for the gallery badge (zip directory only; off the main thread). */
    suspend fun layerCountOf(project: Project): Int? = withContext(ioDispatcher) {
        if (project.id == drawingController.state.value.projectId) {
            drawingController.state.value.layers.size
        } else {
            ArtiumDocumentCodec.layerCount(File(project.filePath))
        }
    }

    /**
     * Copies an artwork into a new one ("이름 사본"), with its layers, strokes and thumbnail. The open
     * artwork is saved first so the copy has its latest edits; the open artwork stays open.
     */
    fun duplicateProject(project: Project) {
        viewModelScope.launch {
            saveMutex.withLock {
                val isOpen = drawingController.state.value.projectId == project.id
                if (isOpen && !flushDirtyBeforeSwitchLocked()) return@withLock
                val now = System.currentTimeMillis()
                val newId = ArtiumId.newUuid()
                val copyName = "${project.name} 사본"
                val result = withContext(ioDispatcher) {
                    runCatching {
                        val src = File(project.filePath)
                        require(src.exists()) { "저장된 .artium 파일을 찾을 수 없습니다: ${src.name}" }
                        val artiumFile = File(artworksDir, "$newId.artium")
                        val thumbFile = File(artworksDir, "$newId.thumb.png")
                        val copy = DrawingEngineController(projectId = project.id, projectName = project.name)
                        copy.loadDocument(ArtiumDocumentCodec.load(src))
                        copy.saveAtomic(artiumFile, nowMs = now, overrideProjectId = newId, overrideProjectName = copyName)
                        copy.exportThumbnail(thumbFile)
                        project.copy(
                            id = newId,
                            name = copyName,
                            filePath = artiumFile.absolutePath,
                            thumbnailPath = thumbFile.absolutePath,
                            createdAtMs = now,
                            updatedAtMs = now,
                            deletedAtMs = null,
                        )
                    }
                }
                result.onSuccess { dup ->
                    projectRepository.upsert(dup)
                    banner("'${project.name}'을(를) '${dup.name}'(으)로 복제했습니다.")
                }.onFailure { err -> banner("복제 실패(원본은 그대로): ${err.message}") }
            }
        }
    }

    /**
     * PNG of a saved artwork into the gallery, from the gallery card. The open artwork exports what is on
     * the canvas; another artwork is read from its file without opening it.
     */
    fun exportProjectPng(project: Project) {
        if (project.id == drawingController.state.value.projectId) {
            exportPngToGallery()
            return
        }
        viewModelScope.launch {
            val transparent = _uiState.value.exportTransparentBg
            val res = withContext(ioDispatcher) {
                runCatching {
                    val copy = DrawingEngineController(projectId = project.id, projectName = project.name)
                    copy.loadDocument(ArtiumDocumentCodec.load(File(project.filePath)))
                    val bmp = copy.renderComposite(excludePrivateAndRef = true, transparentBackground = transparent)
                    try {
                        GalleryMediaStoreExporter.exportPngToGallery(context = appContext, bitmap = bmp, projectName = project.name).getOrThrow()
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            res.onSuccess { exported ->
                _uiState.value = _uiState.value.copy(
                    lastExportedPng = exported,
                    statusBannerKo = "갤러리에 PNG 저장 완료: ${exported.relativePath}/${exported.displayName}",
                )
            }.onFailure { err -> banner("PNG 내보내기 실패: ${err.message}") }
        }
    }

    /** Layered PSD of a saved artwork into Download/Artium, from the gallery card. */
    fun exportProjectPsd(project: Project) {
        if (project.id == drawingController.state.value.projectId) {
            exportPsdToDownloads()
            return
        }
        if (_uiState.value.psdBusy) return
        _uiState.value = _uiState.value.copy(psdBusy = true, statusBannerKo = "PSD 파일을 만들고 있습니다...")
        viewModelScope.launch {
            val res = withContext(ioDispatcher) {
                runCatching {
                    val copy = DrawingEngineController(projectId = project.id, projectName = project.name)
                    copy.loadDocument(ArtiumDocumentCodec.load(File(project.filePath)))
                    val s = copy.state.value
                    val composite = copy.renderComposite(excludePrivateAndRef = true, transparentBackground = false)
                    try {
                        val psd = PsdLayerBridge.toPsd(s.widthPx, s.heightPx, s.layers, composite)
                        GalleryMediaStoreExporter.exportToDownloads(
                            context = appContext,
                            projectName = project.name,
                            extension = "psd",
                            mimeType = "image/vnd.adobe.photoshop",
                        ) { out -> LayeredPsdCodec.write(psd, out) }.getOrThrow()
                    } finally {
                        composite.recycle()
                    }
                }
            }
            res.onSuccess { exported ->
                _uiState.value = _uiState.value.copy(
                    psdBusy = false,
                    lastExportedPsd = exported,
                    statusBannerKo = "PSD 저장 완료: ${exported.relativePath}/${exported.displayName}",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(psdBusy = false, statusBannerKo = "PSD 내보내기 실패: ${err.message}")
            }
        }
    }

    fun createNewProjectEntry(name: String, type: ProjectType, widthPx: Int, heightPx: Int, dpi: Int = 350) {
        viewModelScope.launch {
            saveMutex.withLock {
                // Persist the current work *before* the document is reset (inside the same lock,
                // so the save cannot run after the reset and capture the empty new canvas).
                if (!flushDirtyBeforeSwitchLocked()) return@withLock
                val recordNewByDefault = runCatching { settingsRepository.settings.first().timelapseFreeDrawingDefaultOn }.getOrDefault(true)
                val now = System.currentTimeMillis()
                val id = ArtiumId.newUuid()
                val title = name.trim().ifBlank { "새 작품" }
                val artiumFile = File(artworksDir, "$id.artium")
                val thumbFile = File(artworksDir, "$id.thumb.png")

                drawingController.resetNewDocument(
                    projectId = id,
                    projectName = title,
                    newWidthPx = widthPx,
                    newHeightPx = heightPx,
                )
                // A new artwork starts with its own empty animation and webtoon layout.
                restoreDocumentExtras(emptyMap())

                withContext(ioDispatcher) {
                    val extrasRevision = refreshDocumentExtras()
                    drawingController.saveAtomic(artiumFile, nowMs = now, extrasRevision = extrasRevision)
                    drawingController.exportThumbnail(thumbFile)
                }

                val project = Project(
                    id = id,
                    name = title,
                    type = type,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    dpi = dpi,
                    filePath = artiumFile.absolutePath,
                    thumbnailPath = thumbFile.absolutePath,
                    timelapseEnabled = (type == ProjectType.FREE_DRAWING || type == ProjectType.WEBTOON) && recordNewByDefault,
                    createdAtMs = now,
                    updatedAtMs = now,
                )
                projectRepository.upsert(project)
                beginAutoRecording(enabled = project.timelapseEnabled)
                _uiState.value = _uiState.value.copy(
                    workspaceTab = when (type) {
                        ProjectType.WEBTOON -> StudioWorkspaceTab.WEBTOON
                        ProjectType.ANIMATION -> StudioWorkspaceTab.ANIMATION
                        else -> StudioWorkspaceTab.CANVAS
                    },
                    saveStatus = SaveStatus.SAVED,
                    lastSavedTimeMs = now,
                    statusBannerKo = "'${project.name}' 새 작품이 생성·저장되었습니다." +
                        if (project.timelapseEnabled) " 타임랩스 녹화가 자동으로 켜졌습니다(●). 영상은 타임랩스 패널의 'MP4 저장'으로 만듭니다." else "",
                )
            }
        }
    }

    fun moveProjectToTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.softDelete(projectId, System.currentTimeMillis())
            _uiState.value = _uiState.value.copy(statusBannerKo = "작품을 휴지통(30일 보관)으로 이동했습니다.")
        }
    }

    fun restoreProjectFromTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.restoreFromTrash(projectId)
            _uiState.value = _uiState.value.copy(statusBannerKo = "휴지통에서 작품을 복원했습니다.")
        }
    }

    // ==================== PNG GALLERY EXPORT (MediaStore) ====================

    fun setExportTransparentBg(transparent: Boolean) {
        _uiState.value = _uiState.value.copy(exportTransparentBg = transparent)
    }

    fun exportPngToGallery() {
        viewModelScope.launch {
            val transparent = _uiState.value.exportTransparentBg
            val projectName = drawingController.state.value.projectName
            val res = withContext(ioDispatcher) {
                val bmp = drawingController.renderComposite(
                    excludePrivateAndRef = true,
                    transparentBackground = transparent,
                )
                try {
                    GalleryMediaStoreExporter.exportPngToGallery(
                        context = appContext,
                        bitmap = bmp,
                        projectName = projectName,
                    )
                } finally {
                    bmp.recycle()
                }
            }
            res.onSuccess { exported ->
                _uiState.value = _uiState.value.copy(
                    lastExportedPng = exported,
                    statusBannerKo = "갤러리에 PNG 저장 완료: ${exported.relativePath}/${exported.displayName} (${exported.bytesWritten / 1024}KB)",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    statusBannerKo = "PNG 내보내기 실패: ${err.message}",
                )
            }
        }
    }

    // ==================== PSD (CLIP STUDIO / Photoshop / ibisPaint / Infinite Painter) ====================

    /** What PSD export changes, shown next to the button before the user exports. */
    fun psdExportNotes(): PsdExportPlan = PsdLayerBridge.plan(drawingController.state.value.layers)

    /** Layered PSD into Download/Artium (STUDIO_SPEC 교환 형식: 레이어 이름·순서·투명도). */
    fun exportPsdToDownloads() {
        if (_uiState.value.psdBusy) return
        _uiState.value = _uiState.value.copy(psdBusy = true, statusBannerKo = "PSD 파일을 만들고 있습니다...")
        viewModelScope.launch {
            val s = drawingController.state.value
            val plan = PsdLayerBridge.plan(s.layers)
            val res = withContext(ioDispatcher) {
                runCatching {
                    val composite = drawingController.renderComposite(excludePrivateAndRef = true, transparentBackground = false)
                    try {
                        val psd = PsdLayerBridge.toPsd(s.widthPx, s.heightPx, s.layers, composite)
                        GalleryMediaStoreExporter.exportToDownloads(
                            context = appContext,
                            projectName = s.projectName,
                            extension = "psd",
                            mimeType = "image/vnd.adobe.photoshop",
                        ) { out -> LayeredPsdCodec.write(psd, out) }.getOrThrow()
                    } finally {
                        composite.recycle()
                    }
                }
            }
            res.onSuccess { exported ->
                _uiState.value = _uiState.value.copy(
                    psdBusy = false,
                    lastExportedPsd = exported,
                    statusBannerKo = "PSD 저장 완료(레이어 ${plan.layerCount}개): ${exported.relativePath}/${exported.displayName} (${exported.bytesWritten / 1024}KB)",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(psdBusy = false, statusBannerKo = "PSD 내보내기 실패(기존 파일은 그대로): ${err.message}")
            }
        }
    }

    /** Opens a PSD from another app as a new Artium artwork (raster layers). */
    fun importPsd(uri: Uri, displayName: String?) {
        if (_uiState.value.psdBusy) return
        _uiState.value = _uiState.value.copy(psdBusy = true, statusBannerKo = "PSD 파일을 불러오고 있습니다...")
        viewModelScope.launch {
            saveMutex.withLock {
                if (!flushDirtyBeforeSwitchLocked()) {
                    _uiState.value = _uiState.value.copy(psdBusy = false)
                    return@withLock
                }
                val res = withContext(ioDispatcher) {
                    runCatching {
                        val psd = appContext.contentResolver.openInputStream(uri)?.buffered()?.use { LayeredPsdCodec.read(it) }
                            ?: error("파일을 열 수 없습니다.")
                        val size = CanvasSizeValidator.validate(psd.widthPx, psd.heightPx)
                        require(size is CanvasSizeValidator.Result.Valid) {
                            (size as CanvasSizeValidator.Result.Invalid).reasonKo
                        }
                        val name = displayName?.substringBeforeLast('.')?.trim().orEmpty().ifBlank { "불러온 PSD" }
                        psd to PsdLayerBridge.toDocument(psd, name, System.currentTimeMillis())
                    }
                }
                res.onSuccess { (psd, doc) ->
                    // The user can still draw while a PSD is decoded. Save those edits before switching.
                    if (drawingController.state.value.isDirty && !flushDirtyBeforeSwitchLocked()) {
                        _uiState.value = _uiState.value.copy(psdBusy = false)
                        return@withLock
                    }
                    drawingController.loadDocument(doc)
                    restoreDocumentExtras(doc.extras)
                    val saved = persistCurrentLocked(isAutoSave = true)
                    beginAutoRecording(enabled = true)
                    val warn = if (psd.warnings.isEmpty()) "" else " 참고: " + psd.warnings.joinToString(" ")
                    _uiState.value = _uiState.value.copy(
                        psdBusy = false,
                        workspaceTab = StudioWorkspaceTab.CANVAS,
                        statusBannerKo = "PSD를 새 작품 '${doc.manifest.name}'(으)로 불러왔습니다 (레이어 ${doc.layers.size}개" +
                            (if (saved) ", 저장됨" else ", 저장 실패: 다시 저장하세요") + ").$warn",
                    )
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(psdBusy = false, statusBannerKo = "PSD 불러오기 실패: ${err.message}")
                }
            }
        }
    }

    // ==================== TIMELAPSE RECORDING & MP4 GALLERY EXPORT ====================

    /**
     * T01: free drawing (and webtoon) projects record the timelapse by default (setting). Edits already
     * in the open document count as recorded except those saved as made while paused or off
     * ([TimelapseGapLog]); edits from now on are recorded until the user pauses or cancels.
     */
    private fun beginAutoRecording(enabled: Boolean, previouslyUnrecorded: Set<Long> = emptySet()) {
        if (_uiState.value.timelapseState == TimelapseRecordingState.ENCODING) return
        if (!enabled) {
            recordedSequenceIds = null
            recordingSegmentStart = null
            _uiState.value = _uiState.value.copy(timelapseState = TimelapseRecordingState.IDLE, timelapseProgress = 0f)
            return
        }
        val history = drawingController.getCommandHistory()
        recordedSequenceIds = history.map { it.sequenceId }.filterNot { it in previouslyUnrecorded }.toMutableSet()
        recordingSegmentStart = history.size
        _uiState.value = _uiState.value.copy(
            timelapseState = TimelapseRecordingState.RECORDING,
            timelapseStartCommandIndex = 0,
            timelapseProgress = 0f,
        )
    }

    fun startTimelapseRecording() {
        val cur = _uiState.value.timelapseState
        if (cur == TimelapseRecordingState.RECORDING || cur == TimelapseRecordingState.ENCODING) return
        val startIdx = (drawingController.getCommandHistory().size - 1).coerceAtLeast(0)
        recordedSequenceIds = mutableSetOf()
        recordingSegmentStart = drawingController.getCommandHistory().size
        _uiState.value = _uiState.value.copy(
            timelapseState = TimelapseRecordingState.RECORDING,
            timelapseStartCommandIndex = startIdx,
            timelapseProgress = 0f,
            statusBannerKo = "타임랩스 녹화를 시작했습니다. 그림을 그린 뒤 '녹화 종료 및 MP4 저장'을 누르세요.",
        )
    }

    fun toggleTimelapsePause() {
        val cur = _uiState.value.timelapseState
        when (cur) {
            TimelapseRecordingState.RECORDING -> {
                closeRecordingSegment()
                _uiState.value = _uiState.value.copy(
                    timelapseState = TimelapseRecordingState.PAUSED,
                    statusBannerKo = "타임랩스 녹화 일시정지: 지금부터의 편집은 영상에 기록되지 않습니다(작품에는 그대로 남고, 영상에서는 재개 시점에 결과만 나타납니다).",
                )
            }
            TimelapseRecordingState.PAUSED -> {
                recordingSegmentStart = drawingController.getCommandHistory().size
                _uiState.value = _uiState.value.copy(
                    timelapseState = TimelapseRecordingState.RECORDING,
                    statusBannerKo = "타임랩스 녹화를 재개했습니다. 일시정지 동안의 편집 과정은 기록되지 않았습니다.",
                )
            }
            else -> Unit
        }
    }

    /**
     * Commands in the document that are not in the timelapse: everything not recorded in this session
     * (paused, cancelled, or recording off) plus gaps loaded from earlier sessions.
     */
    internal fun unrecordedSequenceIds(): Set<Long> {
        val ids = drawingController.getCommandHistory().map { it.sequenceId }
        val recorded = recordedSequenceIdsSnapshot()
        return if (recorded == null) ids.toSet() else ids.filterNot { it in recorded }.toSet()
    }

    private fun closeRecordingSegment() {
        val start = recordingSegmentStart ?: return
        val history = drawingController.getCommandHistory()
        recordedSequenceIds?.addAll(history.subList(start.coerceAtMost(history.size), history.size).map { it.sequenceId })
        recordingSegmentStart = null
    }

    /** Sequence ids recorded so far in this session; null when no recording session is active. */
    internal fun recordedSequenceIdsSnapshot(): Set<Long>? {
        closeRecordingSegment()
        if (_uiState.value.timelapseState == TimelapseRecordingState.RECORDING) {
            recordingSegmentStart = drawingController.getCommandHistory().size
        }
        return recordedSequenceIds?.toSet()
    }

    fun cancelTimelapseRecording() {
        recordedSequenceIds = null
        recordingSegmentStart = null
        timelapseCancelFlag.set(true)
        timelapseExportJob?.cancel()
        _uiState.value = _uiState.value.copy(
            timelapseState = TimelapseRecordingState.CANCELLED,
            timelapseProgress = 0f,
            statusBannerKo = "타임랩스 녹화/생성이 취소되었습니다.",
        )
    }

    fun stopAndExportTimelapseMp4(
        sinkFactory: ((File, Int, Int, Int) -> VideoFrameSink)? = null,
    ) {
        if (_uiState.value.timelapseState == TimelapseRecordingState.ENCODING) return
        val history = drawingController.getCommandHistory()
        // Undone edits are not part of the artwork and are not replayed, so they do not count here.
        val replayable = TimelapsePlayer.filterReplayableCommands(history)
        if (replayable.size <= 1) {
            _uiState.value = _uiState.value.copy(
                timelapseState = TimelapseRecordingState.FAILED,
                statusBannerKo = "녹화된 그리기 과정이 부족합니다. 먼저 캔버스에 획을 그린 뒤 MP4를 생성하세요.",
            )
            return
        }

        // In a recording session only the recorded intervals are replayed (T01); otherwise the whole process.
        val inSession = _uiState.value.timelapseState == TimelapseRecordingState.RECORDING ||
            _uiState.value.timelapseState == TimelapseRecordingState.PAUSED
        val recordedIds = if (inSession) recordedSequenceIdsSnapshot() else null
        val wasRecording = _uiState.value.timelapseState == TimelapseRecordingState.RECORDING
        val resumeFrom = history.size
        recordedSequenceIds = null
        recordingSegmentStart = null
        if (recordedIds != null && replayable.none { it.sequenceId in recordedIds }) {
            _uiState.value = _uiState.value.copy(
                timelapseState = TimelapseRecordingState.FAILED,
                statusBannerKo = "녹화 중에 그린 편집이 없습니다. 녹화를 켠 상태에서 그린 뒤 MP4를 생성하세요.",
            )
            return
        }

        timelapseCancelFlag.set(false)
        _uiState.value = _uiState.value.copy(
            timelapseState = TimelapseRecordingState.ENCODING,
            timelapseProgress = 0f,
            statusBannerKo = "H.264 MP4 타임랩스 영상을 생성하고 있습니다...",
        )

        val drawingMs = com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.activeDrawingMs(
            replayable.filter { recordedIds == null || it.sequenceId in recordedIds }.map { it.timestampMs },
        )
        timelapseExportJob = viewModelScope.launch {
            val s = drawingController.state.value
            val config = buildTimelapseConfig(drawingMs)
            val tempMp4 = File(timelapseTempDir, "artium_tl_${System.currentTimeMillis()}.mp4")

            // T07: the temporary MP4 is removed on success, failure and cancellation alike.
            val result = try {
                withContext(ioDispatcher) {
                    runCatching {
                        val exportRes = if (sinkFactory != null) {
                            TimelapseMp4Exporter.export(
                                canvasWidthPx = s.widthPx,
                                canvasHeightPx = s.heightPx,
                                commands = history,
                                config = config,
                                outputFile = tempMp4,
                                onProgress = { p -> _uiState.value = _uiState.value.copy(timelapseProgress = p) },
                                isCancelled = { timelapseCancelFlag.get() },
                                sinkFactory = sinkFactory,
                                recordedSequenceIds = recordedIds,
                            )
                        } else {
                            TimelapseMp4Exporter.export(
                                canvasWidthPx = s.widthPx,
                                canvasHeightPx = s.heightPx,
                                commands = history,
                                config = config,
                                outputFile = tempMp4,
                                onProgress = { p -> _uiState.value = _uiState.value.copy(timelapseProgress = p) },
                                isCancelled = { timelapseCancelFlag.get() },
                                recordedSequenceIds = recordedIds,
                            )
                        }
                        require(!timelapseCancelFlag.get()) { "사용자가 영상 생성을 취소했습니다." }
                        require(exportRes.renderedFrames > 0) { "인코딩된 프레임이 없습니다." }

                        // Validate real MP4 container/track/duration before publishing to Gallery (skip on mock sink tests)
                        if (sinkFactory == null) {
                            val report = Mp4VideoValidator.validate(tempMp4)
                            require(report.isValid) {
                                report.errorMessage ?: "생성된 MP4 파일이 유효하지 않습니다."
                            }
                            val res = exportRes.resolution
                            require(report.widthPx >= res.widthPx && report.heightPx >= res.heightPx) {
                                "영상 해상도가 요청(${res.widthPx}×${res.heightPx})보다 작습니다: ${report.widthPx}×${report.heightPx}"
                            }
                        }

                        GalleryMediaStoreExporter.exportMp4ToGallery(
                            context = appContext,
                            sourceMp4File = tempMp4,
                            projectName = s.projectName,
                        ).getOrThrow()
                    }
                }
            } finally {
                withContext(NonCancellable + ioDispatcher) { runCatching { if (tempMp4.exists()) tempMp4.delete() } }
            }

            if (timelapseCancelFlag.get()) {
                _uiState.value = _uiState.value.copy(
                    timelapseState = TimelapseRecordingState.CANCELLED,
                    timelapseProgress = 0f,
                )
                return@launch
            }

            result.onSuccess { exported ->
                _uiState.value = _uiState.value.copy(
                    timelapseState = TimelapseRecordingState.SAVED,
                    timelapseProgress = 1f,
                    lastExportedMp4 = exported,
                    statusBannerKo = "MP4 타임랩스 갤러리 저장 완료: ${exported.relativePath}/${exported.displayName} (${exported.bytesWritten / 1024}KB)",
                )
                // Keep recording the same session after saving a video (edits made while encoding included).
                if (inSession) {
                    recordedSequenceIds = (recordedIds ?: emptySet()).toMutableSet()
                    if (wasRecording) {
                        recordingSegmentStart = resumeFrom
                        _uiState.value = _uiState.value.copy(timelapseState = TimelapseRecordingState.RECORDING)
                    } else {
                        _uiState.value = _uiState.value.copy(timelapseState = TimelapseRecordingState.PAUSED)
                    }
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    timelapseState = TimelapseRecordingState.FAILED,
                    timelapseProgress = 0f,
                    statusBannerKo = "타임랩스 MP4 생성 실패: ${err.message}",
                )
            }
        }
    }

    // ==================== LAYERS / GUIDES / WEBTOON ====================

    fun addLayer(type: LayerType) {
        val layers = drawingController.state.value.layers
        if (layers.size >= 64) { banner("레이어는 최대 64개까지 만들 수 있습니다."); return }
        val label = when (type) {
            LayerType.RASTER -> "래스터 ${layers.size + 1}"
            LayerType.VECTOR -> "벡터 선화 ${layers.size + 1}"
            LayerType.REFERENCE -> "참고 레이어 ${layers.size + 1}"
            LayerType.TEXT -> "텍스트 ${layers.size + 1}"
            LayerType.GROUP -> "그룹 ${layers.size + 1}"
            LayerType.ADJUSTMENT, LayerType.TONE, LayerType.PANELS -> return
        }
        val newId = ArtiumId.newUuid()
        drawingController.execute(
            DocumentCommand.AddLayer(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = newId,
                isPrivateOrReference = type == LayerType.REFERENCE,
                layerType = type,
                props = LayerProps(name = label, isReferenceLayer = type == LayerType.REFERENCE),
                insertIndex = layers.size,
            ),
        )
        drawingController.selectLayer(newId)
        notifyCanvasEdited()
    }

    fun addOneTapColoringLayer() {
        if (drawingController.addRasterLayerForColoring() == null) {
            banner("레이어는 최대 64개까지 만들 수 있습니다.")
            return
        }
        notifyCanvasEdited()
        _uiState.value = _uiState.value.copy(statusBannerKo = "선화 아래에 채색용 래스터 레이어를 추가했습니다.")
    }

    fun toggleLayerVisibility(layerId: String) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                props = layer.props.copy(visible = !layer.props.visible),
            ),
        )
        notifyCanvasEdited()
    }

    fun toggleLayerAlphaLock(layerId: String) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                props = layer.props.copy(alphaLock = !layer.props.alphaLock),
            ),
        )
        notifyCanvasEdited()
    }

    fun toggleLayerClipping(layerId: String) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                props = layer.props.copy(clippingMask = !layer.props.clippingMask),
            ),
        )
        notifyCanvasEdited()
    }

    /** Sets the brush colour while a colour is being picked (no history entry). */
    fun previewBrushColor(argb: Long) {
        drawingController.setBrushColor(argb)
    }

    /** Sets the brush colour and remembers it in the recent colours. */
    fun commitBrushColor(argb: Long) {
        drawingController.setBrushColor(argb)
        val recent = pushRecentColor(_uiState.value.recentColors, argb)
        _uiState.value = _uiState.value.copy(recentColors = recent)
        viewModelScope.launch(ioDispatcher) {
            runCatching { recentColorsFile.writeText(recent.joinToString(",") { it.toString(16) }) }
        }
    }

    private val recentColorsFile: File get() = File(appContext.filesDir, "recent_colors.txt")

    /** Recent colours survive restarts (a comma-separated hex list in app files). */
    private fun loadRecentColors() {
        viewModelScope.launch {
            val list = withContext(ioDispatcher) {
                runCatching {
                    if (!recentColorsFile.exists()) emptyList()
                    else recentColorsFile.readText().split(',').mapNotNull { it.trim().toLongOrNull(16) }.take(16)
                }.getOrDefault(emptyList())
            }
            if (_uiState.value.recentColors.isEmpty()) _uiState.value = _uiState.value.copy(recentColors = list)
        }
    }

    private val customBrushFile: File get() = File(appContext.filesDir, "custom_brushes.json")

    private fun loadCustomBrushes() {
        viewModelScope.launch {
            val list = withContext(ioDispatcher) {
                runCatching { if (customBrushFile.exists()) DefaultBrushes.decodePresets(customBrushFile.readText()) else emptyList() }
                    .getOrDefault(emptyList())
            }
            _uiState.value = _uiState.value.copy(customBrushes = list)
        }
    }

    private fun persistCustomBrushes(list: List<BrushPreset>) {
        _uiState.value = _uiState.value.copy(customBrushes = list)
        viewModelScope.launch(ioDispatcher) {
            runCatching {
                val tmp = File(customBrushFile.parentFile, "custom_brushes.json.tmp")
                tmp.writeText(DefaultBrushes.encodePresets(list))
                if (!tmp.renameTo(customBrushFile)) {
                    tmp.copyTo(customBrushFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    /** Adjusts the selected brush (spacing, pressure response, tilt); size/opacity stay as they are. */
    fun adjustSelectedBrush(transform: (BrushPreset) -> BrushPreset) {
        val current = drawingController.state.value.selectedBrush
        drawingController.updateSelectedBrush(transform(current))
    }

    /** Puts the selected brush back to its built-in (or saved custom) settings. */
    fun resetSelectedBrush() {
        val current = drawingController.state.value.selectedBrush
        val original = (_uiState.value.customBrushes + DefaultBrushes.ALL).firstOrNull { it.id == current.id } ?: return
        drawingController.updateSelectedBrush(original)
    }

    fun saveSelectedBrushAsCustom(nameKo: String) {
        val s = drawingController.state.value
        val name = nameKo.trim().ifBlank { "내 브러시 ${_uiState.value.customBrushes.size + 1}" }.take(30)
        val preset = s.selectedBrush.copy(
            id = "custom_" + ArtiumId.newUuid(),
            nameKo = name,
            defaultSizePx = s.brushSizePx,
            defaultOpacity = s.brushOpacity,
            defaultStabilization = s.stabilization,
            isCustom = true,
            baseBrushId = s.selectedBrush.baseBrushId ?: s.selectedBrush.id,
        )
        persistCustomBrushes(_uiState.value.customBrushes + preset)
        drawingController.selectBrush(preset)
        banner("'$name' 브러시를 저장했습니다.")
    }

    /** Writes the user's own brushes to a file they chose. */
    fun exportCustomBrushes(uri: Uri) {
        val list = _uiState.value.customBrushes
        if (list.isEmpty()) return banner("내보낼 내 브러시가 없습니다.")
        viewModelScope.launch {
            val ok = withContext(ioDispatcher) {
                runCatching { checkNotNull(appContext.contentResolver.openOutputStream(uri, "wt")).use { it.write(DefaultBrushes.encodePresets(list).toByteArray()) } }.isSuccess
            }
            banner(if (ok) "내 브러시 ${list.size}개를 내보냈습니다." else "브러시 파일을 저장하지 못했습니다.")
        }
    }

    /** Adds the brushes of a file made by [exportCustomBrushes]; the ones already there stay. */
    fun importCustomBrushes(uri: Uri) {
        viewModelScope.launch {
            val added = withContext(ioDispatcher) {
                runCatching {
                    val bytes = checkNotNull(appContext.contentResolver.openInputStream(uri)).use { it.readNBytesUpTo(MAX_BRUSH_FILE_BYTES + 1) }
                    require(bytes.size <= MAX_BRUSH_FILE_BYTES)
                    DefaultBrushes.decodePresets(bytes.toString(Charsets.UTF_8)).take(200).map(BrushPreset::withinLimits).map { it.copy(id = "custom_" + ArtiumId.newUuid(), isCustom = true, baseBrushId = it.baseBrushId ?: "brush_round") }
                }.getOrNull()
            }
            if (added.isNullOrEmpty()) return@launch banner("Artium 브러시 파일이 아니거나 비어 있습니다. 다른 앱의 브러시 파일은 읽을 수 없습니다.")
            persistCustomBrushes(_uiState.value.customBrushes + added)
            banner("브러시 ${added.size}개를 불러왔습니다.")
        }
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun deleteCustomBrush(id: String) {
        persistCustomBrushes(_uiState.value.customBrushes.filterNot { it.id == id })
    }

    // ==================== SELECTION / TRANSFORM / GRADIENT / SHAPES / TEXT / FILTERS ====================

    private fun activeLayer() = drawingController.state.value.let { st -> st.layers.firstOrNull { it.id == st.activeLayerId } }

    fun setSelection(points: List<Vec2>) {
        _uiState.value = _uiState.value.copy(selection = if (points.size >= 3) points else emptyList())
    }

    fun clearSelection() = setSelection(emptyList())

    val hasSelection: Boolean get() = _uiState.value.selection.size >= 3

    fun setSelectionMode(mode: SelectionMode) { _uiState.value = _uiState.value.copy(selectionMode = mode) }

    fun setSimilar(tolerance: Int, expand: Int) { _uiState.value = _uiState.value.copy(similarTolerance = tolerance, similarExpand = expand) }

    private var selecting: kotlinx.coroutines.Job? = null

    /** Works out a selection away from the screen; a newer one replaces one still being worked out. */
    private fun selectLater(work: (Int, Int, List<Vec2>) -> List<Vec2>) {
        val s = drawingController.state.value
        val now = _uiState.value.selection
        selecting?.cancel()
        selecting = viewModelScope.launch { setSelection(withContext(ioDispatcher) { work(s.widthPx, s.heightPx, now) }) }
    }

    /** What a selection tool has drawn, joined to the selection as the mode says. */
    fun select(points: List<Vec2>) {
        val mode = _uiState.value.selectionMode
        if (mode == SelectionMode.NEW) setSelection(points) else if (points.size >= 3) selectLater { w, h, now -> SelectionShapes.combine(w, h, now, points, mode) }
    }

    fun selectSimilar(at: Vec2) {
        val ui = _uiState.value
        val picture = drawingController.renderComposite()
        selectLater { w, h, now -> SelectionShapes.combine(w, h, now, SelectionShapes.similar(picture, at, ui.similarTolerance, ui.similarExpand), ui.selectionMode) }
    }

    fun invertSelection() = selectLater { w, h, now -> SelectionShapes.inverse(w, h, now) }

    // ---- masks and adjustments (ADR-0036) ----

    fun cannotPaint() = banner(
        when (activeLayer()?.type) {
            LayerType.ADJUSTMENT -> "보정 레이어에는 그림이 없습니다. 마스크를 추가하고 '마스크 칠하기'를 켜거나 다른 레이어를 고르세요."
            else -> "이 레이어에는 그릴 수 없습니다. 래스터나 벡터 레이어를 고르세요."
        },
    )

    fun changeMask(layerId: String, action: MaskAction) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.execute(
            DocumentCommand.LayerMask(
                sequenceId = drawingController.nextSeq(), timestampMs = System.currentTimeMillis(), layerId = layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(), action = action,
                selectionPolygon = if (action == MaskAction.SHOW_SELECTION || action == MaskAction.HIDE_SELECTION) _uiState.value.selection else emptyList(),
            ),
        )
        // Someone who adds a mask wants to paint on it next.
        if (action != MaskAction.REMOVE && action != MaskAction.APPLY && drawingController.state.value.activeLayerId == layerId) editMask(true)
        notifyCanvasEdited()
    }

    fun editMask(on: Boolean) {
        drawingController.setEditingMask(on)
        if (on && _uiState.value.activeTool !in setOf(StudioTool.BRUSH, StudioTool.ERASER)) selectTool(StudioTool.BRUSH)
    }

    /** Switches the mask off or on without losing it. */
    fun toggleMask(layerId: String) {
        updateProps(layerId) { it.copy(hasLayerMask = !it.hasLayerMask) }
    }

    /** A new layer over the selected one that changes the colours below it; limited to the selection if there is one. */
    fun addAdjustmentLayer(kind: AdjustmentKind) {
        val state = drawingController.state.value
        addMadeLayer(
            LayerType.ADJUSTMENT, LayerProps(name = kind.labelKo, adjustment = Adjustment(kind)), state.layers.indexOfFirst { it.id == state.activeLayerId } + 1,
            mask = if (hasSelection) MaskAction.SHOW_SELECTION else null, area = _uiState.value.selection,
        ) ?: return
        notifyCanvasEdited()
    }

    fun previewAdjustment(layerId: String, value: Adjustment) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.previewLayerProps(layerId, layer.props.copy(adjustment = value))
    }

    fun commitAdjustment(layerId: String, value: Adjustment) {
        drawingController.endPreview()
        updateProps(layerId) { it.copy(adjustment = value) }
    }

    /** Changes the colours of the active layer's own pixels, within the selection if there is one. */
    fun adjustPixels(value: Adjustment) {
        val layer = activeLayer() ?: return
        if (layer.rasterBitmap == null) return banner("그림의 색을 바꾸는 것은 래스터 레이어에서만 됩니다. 보정 레이어를 쓰면 다른 레이어도 바꿀 수 있습니다.")
        drawingController.execute(
            DocumentCommand.ApplyAdjustment(
                sequenceId = drawingController.nextSeq(), timestampMs = System.currentTimeMillis(), layerId = layer.id,
                isPrivateOrReference = layer.isExcludedFromTimelapse(), adjustment = value, selectionPolygon = _uiState.value.selection,
            ),
        )
        notifyCanvasEdited()
    }

    fun selectAll() {
        val s = drawingController.state.value
        setSelection(listOf(Vec2(0f, 0f), Vec2(s.widthPx.toFloat(), 0f), Vec2(s.widthPx.toFloat(), s.heightPx.toFloat()), Vec2(0f, s.heightPx.toFloat())))
    }

    /** Fills the selection on the active layer with the brush colour. */
    fun fillSelection() {
        val sel = _uiState.value.selection
        val layer = activeLayer() ?: return
        if (sel.size < 3) {
            banner("먼저 올가미 도구로 영역을 선택하세요.")
            return
        }
        if (layer.type != LayerType.RASTER) {
            banner("채우기는 래스터 레이어에서만 할 수 있습니다.")
            return
        }
        drawingController.execute(
            DocumentCommand.FloodFill(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layer.id,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
                seedPoint = sel.first(),
                colorArgb = drawingController.state.value.selectedColorArgb,
                tolerance = 0,
                gapClosePx = 0,
                expandPx = 0,
                referenceMode = FillReferenceMode.ACTIVE_LAYER,
                lassoPolygon = sel,
            ),
        )
        notifyCanvasEdited()
    }

    /** Applies a filter to the active layer, limited to the selection if there is one. */
    fun applyFilter(filter: LayerFilterType, amount: Float) {
        val layer = activeLayer() ?: return
        if (layer.rasterBitmap == null) {
            banner("필터는 래스터 레이어에만 적용됩니다. 벡터·텍스트 레이어는 먼저 병합하세요.")
            return
        }
        drawingController.execute(
            DocumentCommand.ApplyFilter(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                prngSeed = System.nanoTime(),
                layerId = layer.id,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
                filter = filter,
                amount = amount,
                selectionPolygon = _uiState.value.selection,
            ),
        )
        notifyCanvasEdited()
    }

    fun setGradientOptions(radial: Boolean, toTransparent: Boolean) {
        _uiState.value = _uiState.value.copy(gradientRadial = radial, gradientToTransparent = toTransparent)
    }

    /** Gradient tool: drag from [start] to [end] on the canvas. */
    fun drawGradient(start: Vec2, end: Vec2) {
        val layer = activeLayer() ?: return
        if (layer.type != LayerType.RASTER) {
            banner("그라데이션은 래스터 레이어에서만 그릴 수 있습니다.")
            return
        }
        val ui = _uiState.value
        val c0 = drawingController.state.value.selectedColorArgb
        val c1 = if (ui.gradientToTransparent) c0 and 0x00FFFFFFL else (ui.recentColors.firstOrNull { it != c0 } ?: 0xFFFFFFFFL)
        drawingController.execute(
            DocumentCommand.FillGradient(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layer.id,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
                start = start,
                end = end,
                startColorArgb = c0,
                endColorArgb = c1,
                radial = ui.gradientRadial,
                selectionPolygon = ui.selection,
            ),
        )
        notifyCanvasEdited()
    }

    fun setShapeOptions(kind: ShapeKind, filled: Boolean) {
        _uiState.value = _uiState.value.copy(shapeKind = kind, shapeFilled = filled)
    }

    /** Shape tool: line, rectangle or ellipse from [start] to [end], outlined with the brush or filled. */
    fun drawShape(start: Vec2, end: Vec2) {
        val st = drawingController.state.value
        val layer = activeLayer() ?: return
        val ui = _uiState.value
        val outline = ShapeGeometry.outline(ui.shapeKind, start, end)
        if (outline.size < 2) return
        if (ui.shapeFilled && ui.shapeKind != ShapeKind.LINE) {
            if (layer.type != LayerType.RASTER) {
                banner("채운 도형은 래스터 레이어에서만 그릴 수 있습니다.")
                return
            }
            drawingController.execute(
                DocumentCommand.FloodFill(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = System.currentTimeMillis(),
                    layerId = layer.id,
                    isPrivateOrReference = layer.isExcludedFromTimelapse(),
                    seedPoint = outline.first(),
                    colorArgb = st.selectedColorArgb,
                    tolerance = 0,
                    gapClosePx = 0,
                    expandPx = 0,
                    referenceMode = FillReferenceMode.ACTIVE_LAYER,
                    lassoPolygon = outline,
                ),
            )
        } else {
            val now = System.currentTimeMillis()
            val style = st.selectedBrush.toStrokeStyle(
                colorArgb = st.selectedColorArgb,
                sizePx = st.brushSizePx,
                opacity = st.brushOpacity,
                stabilization = 0,
            )
            // Even pressure along the shape so its width is constant.
            val raw = outline.mapIndexed { i, p ->
                com.pashkite.artium.core.model.RawStylusPoint(p.x, p.y, now + i, 1f, 0f, 0f, com.pashkite.artium.core.model.StylusToolType.STYLUS)
            }
            drawingController.execute(
                DocumentCommand.AddStroke(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = now,
                    layerId = layer.id,
                    isPrivateOrReference = layer.isExcludedFromTimelapse(),
                    stroke = com.pashkite.artium.core.model.StrokeRecord(
                        strokeId = ArtiumId.newUuid(),
                        layerId = layer.id,
                        rawPoints = raw,
                        renderedPoints = outline,
                        style = style,
                        isAutoCorrected = true,
                        isVector = layer.type == LayerType.VECTOR,
                        createdAtMs = now,
                    ),
                ),
            )
        }
        notifyCanvasEdited()
    }

    fun beginTextAt(point: Vec2) {
        _uiState.value = _uiState.value.copy(textDraftAt = point)
    }

    fun cancelText() {
        _uiState.value = _uiState.value.copy(textDraftAt = null, rewritingText = false)
    }

    // ---- lines, lettering, tones and panels (ADR-0037) ----

    val lineEditor = LineEditor(drawingController, ::notifyCanvasEdited, ::banner)
    val lettering = LetteringEditor(drawingController, ::notifyCanvasEdited, ::beginTextAt, ::rewriteText)
    val panelEditor = PanelEditor(drawingController, ::notifyCanvasEdited, ::banner)
    val currentColor: Long get() = drawingController.state.value.selectedColorArgb

    /** What the last text was made with; the next one starts from it. */
    var newBalloon = com.pashkite.artium.core.model.BalloonShape.NONE
        private set
    var newFont = ""
        private set

    fun rewriteText() { if (lettering.content != null) _uiState.value = _uiState.value.copy(rewritingText = true) }

    fun commitRewrite(text: String) {
        cancelText()
        if (text.isBlank()) return banner("내용이 비어 있습니다. 글자를 없애려면 레이어를 삭제하세요.")
        lettering.change { t ->
            val next = t.copy(text = text)
            // The balloon grows with its words but never shrinks by itself.
            next.look?.balloon?.let { withBalloon(next, it.shape) } ?: next
        }
    }

    /** Adds a new text layer with [text] where the text tool was tapped. */
    fun commitText(text: String, shape: com.pashkite.artium.core.model.BalloonShape = com.pashkite.artium.core.model.BalloonShape.NONE, font: String = "") {
        val at = _uiState.value.textDraftAt ?: return
        cancelText()
        if (text.isBlank()) return
        newBalloon = shape; newFont = font
        val s = drawingController.state.value
        val size = lettering.content?.fontSizePx ?: (minOf(s.widthPx, s.heightPx) * 0.045f).coerceIn(16f, 160f)
        // In a balloon the words are black whatever the brush is.
        val color = if (shape == com.pashkite.artium.core.model.BalloonShape.NONE) s.selectedColorArgb else 0xFF111111
        val t = com.pashkite.artium.core.drawing.layer.TextLayerContent(text, at, size, color, look = com.pashkite.artium.core.model.TextLook(font = font))
        if (addTextLayer(withBalloon(t, shape))) notifyCanvasEdited()
    }

    private fun addTextLayer(t: com.pashkite.artium.core.drawing.layer.TextLayerContent): Boolean {
        val spec = com.pashkite.artium.core.model.TextSpec(t.text, t.position, t.fontSizePx, t.colorArgb, t.bold, t.look)
        return addMadeLayer(LayerType.TEXT, LayerProps(name = "텍스트: ${t.text.lines().first().take(12)}"), drawingController.state.value.layers.size, text = spec) != null
    }

    /** Adds and selects a layer that is made from settings; null if there are too many layers. */
    private fun addMadeLayer(
        type: LayerType, props: LayerProps, at: Int, text: com.pashkite.artium.core.model.TextSpec? = null, mask: MaskAction? = null, area: List<Vec2> = emptyList(),
    ): String? {
        if (drawingController.state.value.layers.size >= 64) { banner("레이어는 최대 64개까지 만들 수 있습니다."); return null }
        val id = ArtiumId.newUuid()
        drawingController.execute(DocumentCommand.AddLayer(sequenceId = drawingController.nextSeq(), timestampMs = System.currentTimeMillis(), layerId = id, layerType = type, props = props, insertIndex = at, text = text, mask = mask, maskPolygon = area))
        drawingController.selectLayer(id)
        return id
    }

    /** A tone in the selection, or one that appears where the brush paints. */
    fun addToneLayer(kind: com.pashkite.artium.core.model.ToneKind) {
        val s = drawingController.state.value
        val sel = _uiState.value.selection
        val rays = kind == com.pashkite.artium.core.model.ToneKind.FOCUS || kind == com.pashkite.artium.core.model.ToneKind.SPEED
        val unit = minOf(s.widthPx, s.heightPx) / 1000f
        val spec = com.pashkite.artium.core.model.ToneSpec(
            kind = kind, spacingPx = ((if (rays) 22f else 10f) * unit).coerceIn(5f, 60f), angleDeg = if (kind == com.pashkite.artium.core.model.ToneKind.SPEED) 0f else 45f,
            center = if (rays && sel.size >= 3) Vec2((sel.minOf { it.x } + sel.maxOf { it.x }) / 2, (sel.minOf { it.y } + sel.maxOf { it.y }) / 2) else null,
        )
        val mask = if (sel.size >= 3) MaskAction.SHOW_SELECTION else if (rays) null else MaskAction.HIDE_ALL
        addMadeLayer(LayerType.TONE, LayerProps(name = kind.labelKo, tone = spec), s.layers.indexOfFirst { it.id == s.activeLayerId } + 1, mask = mask, area = sel) ?: return
        if (sel.size >= 3) clearSelection()
        if (mask == MaskAction.HIDE_ALL) { editMask(true); banner("브러시로 칠하면 그 자리에 톤이 나타납니다.") }
        notifyCanvasEdited()
    }

    fun previewTone(layerId: String, value: com.pashkite.artium.core.model.ToneSpec) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.previewLayerProps(layerId, layer.props.copy(tone = value))
    }

    fun commitTone(layerId: String, value: com.pashkite.artium.core.model.ToneSpec) {
        drawingController.endPreview()
        updateProps(layerId) { it.copy(tone = value) }
    }

    fun makePanels(layout: com.pashkite.artium.core.drawing.tools.Panels.Layout) {
        val s = drawingController.state.value
        val spec = com.pashkite.artium.core.drawing.tools.Panels.layout(layout, s.widthPx, s.heightPx)
        if (panelEditor.layer != null) panelEditor.set(spec)
        else addMadeLayer(LayerType.PANELS, LayerProps(name = "컷", panels = spec), s.layers.size)?.let {
            // Drawing goes on where it was, below the panels.
            drawingController.selectLayer(s.activeLayerId)
            notifyCanvasEdited()
        }
    }

    /** Limits drawing to the chosen panel. */
    fun selectPanel() {
        val f = panelEditor.spec?.frames?.getOrNull(panelEditor.picked) ?: return
        setSelection(f)
        selectTool(StudioTool.BRUSH)
        banner("이 컷 안에만 그려집니다. 선택을 풀면 다시 전체에 그릴 수 있습니다.")
    }

    // ---- the user's own fonts ----

    private val fontFolder = File(appContext.filesDir, "fonts")
    private val _ownFonts = MutableStateFlow<List<com.pashkite.artium.core.drawing.tools.FontBook.Font>>(emptyList())
    val ownFonts: StateFlow<List<com.pashkite.artium.core.drawing.tools.FontBook.Font>> = _ownFonts

    private fun fontFile(id: String): File? = if (com.pashkite.artium.core.drawing.tools.FontBook.isFileId(id)) {
        File(fontFolder, id.removePrefix("file:") + ".font")
    } else null

    private fun loadFonts() {
        _ownFonts.value = fontFolder.listFiles { f -> f.name.endsWith(".font") }.orEmpty().sortedBy { it.lastModified() }.mapNotNull { f ->
            val id = "file:" + f.name.removeSuffix(".font")
            if (!com.pashkite.artium.core.drawing.tools.FontBook.isFileId(id) || f.length() !in 1L..MAX_FONT_BYTES.toLong()) return@mapNotNull null
            if (!com.pashkite.artium.core.drawing.tools.FontBook.add(id, f)) return@mapNotNull null
            com.pashkite.artium.core.drawing.tools.FontBook.Font(id, runCatching { File(f.path + ".name").readText() }.getOrDefault("내 글꼴"), own = true)
        }
    }

    /** Keeps a font in the app; null if the file is none. */
    @Synchronized
    private fun keepFont(bytes: ByteArray, name: String): String? {
        if (bytes.size > MAX_FONT_BYTES || !com.pashkite.artium.core.drawing.tools.FontBook.looksLikeFont(bytes)) return null
        val id = com.pashkite.artium.core.drawing.tools.FontBook.idOf(bytes)
        val file = fontFile(id) ?: return null
        fontFolder.mkdirs()
        if (!file.exists()) {
            val part = File(file.path + ".part")
            part.writeBytes(bytes)
            if (!com.pashkite.artium.core.drawing.tools.FontBook.add(id, part)) { part.delete(); return null }
            File(file.path + ".name").writeText(name)
            check(part.renameTo(file))
        }
        return id
    }

    fun importFont(uri: Uri, use: (String) -> Unit) {
        viewModelScope.launch {
            val id = withContext(ioDispatcher) {
                runCatching {
                    val name = runCatching {
                        appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment.orEmpty()
                    val bytes = checkNotNull(appContext.contentResolver.openInputStream(uri)).use { it.readNBytesUpTo(MAX_FONT_BYTES + 1) }
                    if (bytes.size > MAX_FONT_BYTES) null else keepFont(bytes, name.substringBeforeLast('.').ifBlank { "내 글꼴" }.take(40))
                }.getOrNull()
            }
            if (id == null) return@launch banner("글꼴을 읽지 못했습니다. 40MB 이하의 TTF나 OTF 파일을 고르세요.")
            loadFonts()
            use(id)
            banner("글꼴을 추가했습니다. 이 글꼴을 쓴 작품 파일에도 함께 저장되니, 파일을 남에게 줄 때는 글꼴의 사용 조건을 확인하세요.")
        }
    }

    // ---- transform (move / scale / rotate / flip) ----

    fun startTransform() {
        val layer = activeLayer()
        if (layer?.rasterBitmap == null) {
            banner("이동·변형은 래스터 레이어에서 할 수 있습니다.")
            _uiState.value = _uiState.value.copy(activeTool = StudioTool.BRUSH)
            return
        }
        val st = drawingController.state.value
        val sel = _uiState.value.selection
        val pivot = if (sel.size >= 3) {
            Vec2((sel.minOf { it.x } + sel.maxOf { it.x }) / 2f, (sel.minOf { it.y } + sel.maxOf { it.y }) / 2f)
        } else {
            Vec2(st.widthPx / 2f, st.heightPx / 2f)
        }
        val (base, floating) = TransformPreviewBuilder.build(st.widthPx, st.heightPx, st.layers, layer.id, sel)
        _uiState.value = _uiState.value.copy(
            transform = TransformSession(layerId = layer.id, selection = sel, pivot = pivot, baseComposite = base, floating = floating, floatingAlpha = layer.props.opacity, area = TransformPreviewBuilder.bounds(floating)),
        )
    }

    fun updateTransform(transform: (TransformSession) -> TransformSession) {
        val t = _uiState.value.transform ?: return
        _uiState.value = _uiState.value.copy(transform = transform(t))
    }

    fun dragTransform(dx: Float, dy: Float) = updateTransform { it.dragged(dx, dy) }

    /** 0 = move as a whole, 1 = by the four corners, more = a net of that many cells across and down. */
    fun setTransformMesh(cells: Int) = updateTransform { it.withMesh(cells) }

    fun holdTransform(at: Vec2, reach: Float) = updateTransform { it.hold(at, reach) }

    fun applyTransform() {
        val t = _uiState.value.transform ?: return
        val layer = drawingController.state.value.layers.firstOrNull { it.id == t.layerId }
        _uiState.value = _uiState.value.copy(transform = null, activeTool = StudioTool.BRUSH)
        if (layer == null || t.isIdentity) return
        drawingController.execute(
            if (t.meshCells > 0) DocumentCommand.MeshWarp(
                sequenceId = drawingController.nextSeq(), timestampMs = System.currentTimeMillis(), layerId = t.layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(), gridCols = t.meshCells, gridRows = t.meshCells, controlPoints = t.mesh,
                area = t.area.let { listOf(it.left, it.top, it.right, it.bottom) }, selectionPolygon = t.selection,
            ) else DocumentCommand.TransformSelection(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = t.layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
                selectionPolygon = t.selection,
                matrix = t.matrix(),
            ),
        )
        // The selection moves with its pixels.
        if (t.selection.size >= 3) setSelection(t.selection.map { t.mapPoint(it) })
        notifyCanvasEdited()
    }

    fun cancelTransform() {
        _uiState.value = _uiState.value.copy(
            transform = null,
            activeTool = if (_uiState.value.activeTool == StudioTool.MOVE) StudioTool.BRUSH else _uiState.value.activeTool,
        )
    }

    // ---- picture import ----

    /** Adds a picture from the gallery as a new layer, scaled down to fit the canvas. */
    fun importImage(uri: android.net.Uri, asReference: Boolean) {
        val st = drawingController.state.value
        if (st.layers.size >= 64) {
            banner("레이어는 최대 64개까지 만들 수 있습니다.")
            return
        }
        viewModelScope.launch {
            val prepared = withContext(ioDispatcher) {
                runCatching {
                    val bmp = ImageImport.decodeScaled(appContext, uri, maxSide = maxOf(st.widthPx, st.heightPx) * 2)
                    try {
                        Triple(LayerFilters.encodePngBase64(bmp), bmp.width, bmp.height)
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            prepared.onSuccess { (png, w, h) ->
                val id = ArtiumId.newUuid()
                drawingController.execute(
                    DocumentCommand.PlaceImage(
                        sequenceId = drawingController.nextSeq(),
                        timestampMs = System.currentTimeMillis(),
                        layerId = id,
                        isPrivateOrReference = asReference,
                        name = if (asReference) "참고 이미지" else "불러온 이미지",
                        pngBase64 = png,
                        matrix = LayerFilters.fitMatrix(w, h, st.widthPx, st.heightPx),
                        insertIndex = drawingController.state.value.layers.size,
                        asReferenceLayer = asReference,
                    ),
                )
                drawingController.selectLayer(id)
                notifyCanvasEdited()
                banner(if (asReference) "참고 레이어로 불러왔습니다 (내보내기·타임랩스에서 제외)." else "이미지를 새 레이어로 불러왔습니다. 이동 도구로 위치를 조정하세요.")
            }.onFailure { banner("이미지를 불러오지 못했습니다: ${it.message}") }
        }
    }

    // ---- reference window / 3D mannequin pose ----

    fun openReferenceWindow(uri: android.net.Uri) {
        viewModelScope.launch {
            val bmp = withContext(ioDispatcher) { runCatching { ImageImport.decodeScaled(appContext, uri, maxSide = 1600) } }
            bmp.onSuccess { _uiState.value = _uiState.value.copy(referenceImage = it) }
                .onFailure { banner("참고 이미지를 열지 못했습니다: ${it.message}") }
        }
    }

    private val referenceGeometryFile: File get() = File(appContext.filesDir, "reference_window.txt")

    fun updateReferenceWindowGeometry(x: Float, y: Float, widthDp: Float) {
        val g = Triple(x, y, widthDp)
        _uiState.value = _uiState.value.copy(referenceWindowGeometry = g)
        viewModelScope.launch(ioDispatcher) { runCatching { referenceGeometryFile.writeText("$x,$y,$widthDp") } }
    }

    private fun loadReferenceWindowGeometry() {
        viewModelScope.launch {
            val g = withContext(ioDispatcher) {
                runCatching {
                    referenceGeometryFile.takeIf { it.exists() }?.readText()?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
                }.getOrNull()
            }
            if (g != null && g.size == 3) _uiState.value = _uiState.value.copy(referenceWindowGeometry = Triple(g[0], g[1], g[2]))
        }
    }

    fun closeReferenceWindow() {
        _uiState.value = _uiState.value.copy(referenceImage = null)
    }

    /**
     * Uses the pose last sent from the 3D mannequin screen: as a floating reference window, or as a
     * reference layer on the canvas (excluded from export and timelapse) to draw over.
     */
    fun useMannequinPose(asLayer: Boolean) {
        val file = com.pashkite.artium.core.drawing.codec.SharedReferenceFiles.mannequinPng(appContext.filesDir)
        viewModelScope.launch {
            val bmp = withContext(ioDispatcher) {
                if (file.exists()) runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() else null
            }
            if (bmp == null) {
                banner("보낸 3D 자세가 없습니다. 연습 → 3D 인체에서 '드로잉으로 보내기'를 먼저 누르세요.")
                return@launch
            }
            if (!asLayer) {
                _uiState.value = _uiState.value.copy(referenceImage = bmp)
                return@launch
            }
            val st = drawingController.state.value
            val png = withContext(ioDispatcher) { LayerFilters.encodePngBase64(bmp) }
            val id = ArtiumId.newUuid()
            drawingController.execute(
                DocumentCommand.PlaceImage(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = System.currentTimeMillis(),
                    layerId = id,
                    isPrivateOrReference = true,
                    name = "3D 자세 참고",
                    pngBase64 = png,
                    matrix = LayerFilters.fitMatrix(bmp.width, bmp.height, st.widthPx, st.heightPx),
                    insertIndex = drawingController.state.value.layers.size,
                    asReferenceLayer = true,
                ),
            )
            bmp.recycle()
            // Draw on a fresh layer above the pose, with the pose faded underneath.
            drawingController.execute(
                DocumentCommand.UpdateLayerProps(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = System.currentTimeMillis(),
                    layerId = id,
                    isPrivateOrReference = true,
                    props = LayerProps(name = "3D 자세 참고", opacity = 0.45f, isReferenceLayer = true),
                ),
            )
            addLayer(LayerType.RASTER)
            banner("3D 자세를 참고 레이어(45%)로 깔고, 위에 새 레이어를 만들었습니다.")
        }
    }

    // ---- 3D composition (ADR-0029) ----

    /** The scene last put on the canvas; saved with the artwork so it can be edited again. */
    private var storedPoseScene: StoredPoseScene? = null

    private val poseStore = com.pashkite.artium.feature.practice.MannequinPoseStore(File(appContext.filesDir, "mannequin_poses"))

    /** Opens the 3D composition over the canvas: the one already in this artwork, or a new one. */
    fun openPoseScene() {
        if (_uiState.value.poseScene != null) return
        if (_uiState.value.transform != null) cancelTransform()
        val st = drawingController.state.value
        val stored = storedPoseScene
        val session = PoseSceneSession(
            initial = stored?.scene ?: PoseScene().framed(),
            docWidth = st.widthPx.toFloat(),
            docHeight = st.heightPx.toFloat(),
            replacesLayer = stored?.layerId?.takeIf { id -> st.layers.any { it.id == id } },
        )
        _uiState.value = _uiState.value.copy(
            poseScene = session,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
            showEditPanel = false,
        )
        viewModelScope.launch { session.savedPoses = withContext(ioDispatcher) { poseStore.list() } }
        viewModelScope.launch {
            // Models that came with the artwork join the user's own.
            withContext(ioDispatcher) {
                for (id in session.scene.props.mapNotNull { it.model }) {
                    if (modelStore.load(id) == null) documentModels[id]?.let { runCatching { modelStore.save(it) } }
                }
            }
            session.modelsRead++
            session.models = withContext(ioDispatcher) { modelStore.list() }
        }
    }

    private val modelStore = com.pashkite.artium.feature.practice.SceneModelStore(File(appContext.filesDir, "models3d"))

    /** Encoded models of the scene in this artwork, by id; saved inside the artwork. */
    private val documentModels = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    /** Reads a 3D file the user picked and puts it into the scene (ADR-0035). */
    fun importModel(uri: Uri) {
        val session = _uiState.value.poseScene ?: return
        if (session.importing) return
        session.importing = true
        session.importProblem = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    val name = runCatching {
                        appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment.orEmpty()
                    val limit = com.pashkite.artium.feature.practice.ModelImport.MAX_FILE_BYTES
                    val bytes = checkNotNull(appContext.contentResolver.openInputStream(uri)).use { it.readNBytesUpTo(limit + 1) }
                    modelStore.save(com.pashkite.artium.feature.practice.ModelImport.read(name, bytes).encode()) to modelStore.list()
                }
            }
            session.importing = false
            result.onSuccess { (entry, all) ->
                session.models = all
                placeModel(entry.id)
            }.onFailure {
                session.importProblem = (it as? com.pashkite.artium.feature.practice.ModelImport.Refused)?.message ?: "파일을 읽지 못했습니다."
            }
        }
    }

    /** Puts a model brought in earlier into the scene. */
    fun placeModel(id: String) {
        val session = _uiState.value.poseScene ?: return
        viewModelScope.launch {
            val model = withContext(ioDispatcher) { modelStore.load(id) }
            if (model == null) session.importProblem = "모델 파일을 찾지 못했습니다. 다시 불러와 주세요." else session.addModel(id, model)
        }
    }

    /** Removes a model from the list. Artworks that use it carry their own copy. */
    fun forgetModel(id: String) {
        val session = _uiState.value.poseScene ?: return
        viewModelScope.launch { session.models = withContext(ioDispatcher) { modelStore.delete(id); modelStore.list() } }
    }

    fun closePoseScene() {
        _uiState.value = _uiState.value.copy(poseScene = null)
    }

    fun savePose(name: String) {
        val session = _uiState.value.poseScene ?: return
        val figure = session.figure ?: return
        viewModelScope.launch {
            withContext(ioDispatcher) { runCatching { poseStore.save(name, PoseSceneEngine.skeletonOf(figure)).name to poseStore.list() } }
                .onSuccess { (saved, all) ->
                    session.savedPoses = all
                    banner("자세 '$saved'을(를) 저장했습니다. 연습 화면의 3D 인체에서도 쓸 수 있습니다.")
                }
                .onFailure { banner("자세를 저장하지 못했습니다: ${it.message}") }
        }
    }

    fun loadPose(pose: com.pashkite.artium.feature.practice.SavedMannequinPose) {
        val session = _uiState.value.poseScene ?: return
        viewModelScope.launch {
            withContext(ioDispatcher) { runCatching { poseStore.load(pose, com.pashkite.artium.feature.practice.Mannequin3DEngine.createDefaultSkeleton()) } }
                .onSuccess { session.setPose(PoseSceneEngine.rotationsOf(it)) }
                .onFailure { banner("자세를 불러오지 못했습니다: ${it.message}") }
        }
    }

    /**
     * Puts the scene on its own layer. Edited again, it takes the place of the layer it was on, with
     * that layer's opacity and visibility; the layer being drawn on stays selected.
     */
    fun applyPoseScene() {
        val session = _uiState.value.poseScene ?: return
        if (session.applying) return
        session.applying = true
        val scene = session.scene
        val st = drawingController.state.value
        viewModelScope.launch {
            val made = withContext(ioDispatcher) {
                runCatching {
                    val bmp = PoseSceneRenderer.renderSmooth(scene, st.widthPx, st.heightPx)
                    val size = bmp.width to bmp.height
                    val png = LayerFilters.encodePngBase64(bmp)
                    bmp.recycle()
                    png to size
                }
            }
            session.applying = false
            val (png, size) = made.getOrElse {
                banner("3D 구도를 그리지 못했습니다: ${it.message}")
                return@launch
            }
            // The user may have closed the editor or opened another artwork while it was drawn.
            if (_uiState.value.poseScene !== session) return@launch
            val now = drawingController.state.value
            val old = now.layers.firstOrNull { it.id == session.replacesLayer }
            val reference = session.asReference
            val id = ArtiumId.newUuid()
            fun time() = System.currentTimeMillis()
            drawingController.execute(
                DocumentCommand.PlaceImage(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = time(),
                    layerId = id,
                    isPrivateOrReference = reference,
                    name = "3D 구도",
                    pngBase64 = png,
                    matrix = com.pashkite.artium.core.model.Matrix2D(
                        listOf(st.widthPx.toFloat() / size.first, 0f, 0f, 0f, st.heightPx.toFloat() / size.second, 0f, 0f, 0f, 1f),
                    ),
                    insertIndex = old?.let { now.layers.indexOf(it) } ?: now.layers.size,
                    asReferenceLayer = reference,
                ),
            )
            val placed = drawingController.state.value.layers.first { it.id == id }.props
            val opacity = old?.props?.opacity ?: if (reference) 0.5f else 1f
            val visible = old?.props?.visible ?: true
            if (opacity != placed.opacity || visible != placed.visible) {
                drawingController.execute(
                    DocumentCommand.UpdateLayerProps(
                        sequenceId = drawingController.nextSeq(),
                        timestampMs = time(),
                        layerId = id,
                        isPrivateOrReference = reference,
                        props = placed.copy(opacity = opacity, visible = visible),
                    ),
                )
            }
            if (old != null) {
                drawingController.execute(
                    DocumentCommand.DeleteLayer(
                        sequenceId = drawingController.nextSeq(),
                        timestampMs = time(),
                        layerId = old.id,
                        isPrivateOrReference = old.isExcludedFromTimelapse(),
                    ),
                )
                drawingController.selectLayer(if (now.activeLayerId == old.id) id else now.activeLayerId)
            } else {
                addLayer(LayerType.RASTER)
            }
            storedPoseScene = StoredPoseScene(scene, id)
            for (m in scene.props.mapNotNull { it.model }) if (!documentModels.containsKey(m)) modelStore.bytes(m)?.let { documentModels[m] = it }
            closePoseScene()
            notifyCanvasEdited()
            banner(
                if (old != null) "3D 구도 레이어를 바꿨습니다."
                else if (reference) "3D 구도를 참고 레이어로 깔고 위에 새 레이어를 만들었습니다. 내보내기에는 들어가지 않습니다."
                else "3D 구도를 레이어로 넣고 위에 새 레이어를 만들었습니다.",
            )
        }
    }

    // ---- guides ----

    fun updateGuides(transform: (GuideSettings) -> GuideSettings) {
        drawingController.updateGuides(transform(drawingController.state.value.guides))
    }

    /** Ruler tool: places a ruler from [a] to [b] of the chosen kind. */
    fun placeRuler(a: Vec2, b: Vec2) {
        val kind = _uiState.value.rulerKind
        updateGuides { it.copy(ruler = com.pashkite.artium.core.drawing.assist.RulerGuide(a, b, kind)) }
        banner("자를 놓았습니다. 브러시로 그리면 선이 자에 맞춰집니다. 끄려면 자 도구에서 '자 끄기'.")
    }

    fun setRulerKind(kind: com.pashkite.artium.core.drawing.assist.RulerKind) {
        _uiState.value = _uiState.value.copy(rulerKind = kind)
        updateGuides { g -> g.copy(ruler = g.ruler?.copy(kind = kind)) }
    }

    fun clearRuler() = updateGuides { it.copy(ruler = null) }

    fun setSymmetry(mode: SymmetryMode) {
        val st = drawingController.state.value
        updateGuides { it.copy(symmetryMode = mode, symmetryCenter = Vec2(st.widthPx / 2f, st.heightPx / 2f)) }
    }

    /** Perspective guide with 1 or 2 vanishing points on a horizon at [horizonFraction] of the height (0 = off). */
    fun setPerspective(points: Int, horizonFraction: Float) {
        val st = drawingController.state.value
        val hy = st.heightPx * horizonFraction.coerceIn(0.05f, 0.95f)
        val vps = when (points) {
            1 -> listOf(Vec2(st.widthPx / 2f, hy))
            2 -> listOf(Vec2(-st.widthPx * 0.35f, hy), Vec2(st.widthPx * 1.35f, hy))
            else -> emptyList()
        }
        updateGuides { it.copy(perspective = it.perspective.copy(enabled = vps.isNotEmpty(), vanishingPoints = vps, horizonY = hy)) }
    }

    // ---- layered PSD import ----

    /** Adds the pixel layers of a PSD to the open canvas (scaled down to fit if larger), keeping their settings. */
    fun importLayeredPsd(uri: android.net.Uri) {
        val st = drawingController.state.value
        viewModelScope.launch {
            val parsed = withContext(ioDispatcher) {
                runCatching {
                    val doc = appContext.contentResolver.openInputStream(uri)?.use { com.pashkite.artium.core.drawing.codec.LayeredPsdReader.read(it) }
                        ?: error("파일을 열 수 없습니다.")
                    val s = minOf(1f, st.widthPx.toFloat() / doc.widthPx, st.heightPx.toFloat() / doc.heightPx)
                    val ox = (st.widthPx - doc.widthPx * s) / 2f
                    val oy = (st.heightPx - doc.heightPx * s) / 2f
                    doc to doc.layers.map { l ->
                        val bmp = Bitmap.createBitmap(l.argb, l.width, l.height, Bitmap.Config.ARGB_8888)
                        val png = LayerFilters.encodePngBase64(bmp)
                        bmp.recycle()
                        val m = com.pashkite.artium.core.model.Matrix2D(listOf(s, 0f, ox + l.left * s, 0f, s, oy + l.top * s, 0f, 0f, 1f))
                        Triple(l, png, m)
                    }
                }
            }
            parsed.onSuccess { (doc, prepared) ->
                val current = drawingController.state.value
                if (current.projectId != st.projectId || current.widthPx != st.widthPx || current.heightPx != st.heightPx) {
                    banner("PSD를 읽는 동안 작품이 바뀌었습니다. 대상 작품에서 다시 불러와 주세요.")
                    return@launch
                }
                val room = 64 - current.layers.size
                val taken = prepared.take(room.coerceAtLeast(0))
                for ((l, png, m) in taken) {
                    val id = ArtiumId.newUuid()
                    drawingController.execute(
                        DocumentCommand.PlaceImage(
                            sequenceId = drawingController.nextSeq(),
                            timestampMs = System.currentTimeMillis(),
                            layerId = id,
                            name = l.name.take(40),
                            pngBase64 = png,
                            matrix = m,
                            insertIndex = drawingController.state.value.layers.size,
                        ),
                    )
                    drawingController.execute(
                        DocumentCommand.UpdateLayerProps(
                            sequenceId = drawingController.nextSeq(),
                            timestampMs = System.currentTimeMillis(),
                            layerId = id,
                            props = LayerProps(
                                name = l.name.take(40),
                                visible = l.visible,
                                opacity = l.opacity.coerceIn(0f, 1f),
                                blendMode = l.blendMode,
                                clippingMask = l.clipping,
                            ),
                        ),
                    )
                }
                notifyCanvasEdited()
                val notes = buildList {
                    if (taken.size < prepared.size) add("레이어 한도(64개) 때문에 ${prepared.size - taken.size}개는 불러오지 못했습니다.")
                    if (doc.widthPx > st.widthPx || doc.heightPx > st.heightPx) add("PSD(${doc.widthPx}×${doc.heightPx})가 캔버스보다 커서 줄여 넣었습니다.")
                    addAll(doc.warnings.take(3))
                }
                banner("PSD 레이어 ${taken.size}개를 불러왔습니다." + if (notes.isEmpty()) "" else " " + notes.joinToString(" "))
            }.onFailure { banner("PSD 불러오기 실패: ${it.message}") }
        }
    }

    // ---- layered PSD export ----

    fun exportLayeredPsd(uri: android.net.Uri) {
        val st = drawingController.state.value
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    appContext.contentResolver.openOutputStream(uri, "w")?.use { out ->
                        com.pashkite.artium.core.drawing.codec.LayeredPsdWriter.write(st.widthPx, st.heightPx, st.layers, out)
                    } ?: error("저장 위치를 열 수 없습니다.")
                }
            }
            banner(result.fold({ "레이어를 유지한 PSD로 내보냈습니다 (${st.layers.size}개 레이어)." }, { "PSD 내보내기 실패: ${it.message}" }))
        }
    }

    private fun layerIndex(layerId: String) = drawingController.state.value.layers.indexOfFirst { it.id == layerId }

    private fun banner(msg: String) {
        _uiState.value = _uiState.value.copy(statusBannerKo = msg)
    }

    fun deleteLayer(layerId: String) {
        val layers = drawingController.state.value.layers
        val layer = layers.firstOrNull { it.id == layerId } ?: return
        if (layers.size <= 1) {
            banner("마지막 레이어는 삭제할 수 없습니다. 내용을 지우려면 '레이어 비우기'를 쓰세요.")
            return
        }
        drawingController.execute(
            DocumentCommand.DeleteLayer(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
            ),
        )
        notifyCanvasEdited()
        banner("'${layer.props.name}' 레이어를 삭제했습니다. 실행 취소로 되돌릴 수 있습니다.")
    }

    /** Moves a layer up (+1, toward the front) or down (-1) in the stack. */
    fun moveLayer(layerId: String, delta: Int) {
        val layers = drawingController.state.value.layers
        val from = layerIndex(layerId)
        val to = from + delta
        if (from < 0 || to !in layers.indices) return
        drawingController.execute(
            DocumentCommand.ReorderLayer(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                isPrivateOrReference = layers[from].isExcludedFromTimelapse(),
                fromIndex = from,
                toIndex = to,
                newParentGroupId = layers[from].props.parentGroupId,
            ),
        )
        notifyCanvasEdited()
    }

    private fun updateProps(layerId: String, transform: (LayerProps) -> LayerProps) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        val next = transform(layer.props)
        if (next == layer.props) return
        drawingController.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
                props = next,
            ),
        )
        notifyCanvasEdited()
    }

    /** Commits an opacity (0..1); call once when the slider is released so undo gets one step. */
    fun setLayerOpacity(layerId: String, opacity: Float) = updateProps(layerId) { it.copy(opacity = opacity.coerceIn(0f, 1f)) }

    fun renameLayer(layerId: String, name: String) {
        val cleaned = name.trim().take(40)
        if (cleaned.isEmpty()) return
        updateProps(layerId) { it.copy(name = cleaned) }
    }

    fun setLayerBlendMode(layerId: String, mode: BlendModeType) = updateProps(layerId) { it.copy(blendMode = mode) }

    fun duplicateLayer(layerId: String) {
        val layers = drawingController.state.value.layers
        if (layers.size >= 64) {
            banner("레이어는 최대 64개까지 만들 수 있습니다.")
            return
        }
        val idx = layerIndex(layerId)
        if (idx < 0) return
        val src = layers[idx]
        val newId = ArtiumId.newUuid()
        drawingController.execute(
            DocumentCommand.DuplicateLayer(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                isPrivateOrReference = src.isExcludedFromTimelapse(),
                newLayerId = newId,
                newName = "${src.props.name} 복사본".take(40),
                insertIndex = idx + 1,
            ),
        )
        drawingController.selectLayer(newId)
        notifyCanvasEdited()
    }

    /** Merges a layer into the one directly below it (the result keeps the lower layer's name). */
    fun mergeLayerDown(layerId: String) {
        val layers = drawingController.state.value.layers
        val idx = layerIndex(layerId)
        if (idx <= 0) {
            banner("아래에 병합할 레이어가 없습니다.")
            return
        }
        val upper = layers[idx]
        val lower = layers[idx - 1]
        if (!upper.props.visible || !lower.props.visible) {
            banner("숨긴 레이어는 병합할 수 없습니다. 두 레이어를 모두 표시한 뒤 병합하세요.")
            return
        }
        if (upper.type == LayerType.GROUP || lower.type == LayerType.GROUP) return
        drawingController.execute(
            DocumentCommand.MergeLayers(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = lower.id,
                isPrivateOrReference = upper.isExcludedFromTimelapse() || lower.isExcludedFromTimelapse(),
                sourceLayerIds = listOf(lower.id, upper.id),
                targetLayerId = lower.id,
            ),
        )
        drawingController.selectLayer(lower.id)
        notifyCanvasEdited()
        banner("'${upper.props.name}'을(를) '${lower.props.name}'에 병합했습니다.")
    }

    fun clearLayer(layerId: String) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        drawingController.execute(
            DocumentCommand.ClearLayer(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                isPrivateOrReference = layer.isExcludedFromTimelapse(),
            ),
        )
        notifyCanvasEdited()
    }

    fun cycleSymmetryGuide() {
        val current = drawingController.state.value.guides
        val modes = SymmetryMode.entries
        val next = modes[(modes.indexOf(current.symmetryMode) + 1) % modes.size]
        drawingController.updateGuides(current.copy(symmetryMode = next))
    }

    fun cycleGridGuide() {
        val current = drawingController.state.value.guides
        val modes = GridMode.entries
        val next = modes[(modes.indexOf(current.gridMode) + 1) % modes.size]
        drawingController.updateGuides(current.copy(gridMode = next))
    }

    /** Keeps the webtoon layout the same size as the open canvas. */
    private fun webtoonDocForCanvas(): WebtoonDocument {
        val st = drawingController.state.value
        val doc = _uiState.value.webtoonDoc
        return if (doc.widthPx == st.widthPx && doc.heightPx == st.heightPx) doc else doc.copy(widthPx = st.widthPx, heightPx = st.heightPx)
    }

    fun addWebtoonPanel(screentone: ScreentonePattern? = null, heightPx: Float = 480f, gutterPx: Float = 32f) {
        val doc = webtoonDocForCanvas()
        val nextTop = (doc.panels.maxOfOrNull { it.bounds.bottom } ?: 0f) + gutterPx
        if (nextTop + 40f > doc.heightPx) {
            banner("캔버스 아래 끝에 닿아 컷을 더 넣을 수 없습니다. 더 긴 캔버스(예: 800×6400)를 만드세요.")
            return
        }
        val newPanel = WebtoonPanel(
            bounds = RectFModel(24f, nextTop, doc.widthPx - 24f, minOf(doc.heightPx - 8f, nextTop + heightPx)),
            screentone = screentone,
        )
        _uiState.value = _uiState.value.copy(
            webtoonDoc = doc.copy(panels = doc.panels + newPanel),
            statusBannerKo = "웹툰 컷 프레임이 추가되었습니다 (${doc.panels.size + 1}컷).",
        )
        drawingController.markDocumentExtrasDirty()
    }

    fun deleteWebtoonPanel(id: String) {
        val doc = _uiState.value.webtoonDoc
        _uiState.value = _uiState.value.copy(webtoonDoc = doc.copy(panels = doc.panels.filterNot { it.id == id }))
        drawingController.markDocumentExtrasDirty()
    }

    /** Adds a bubble in the top-left of panel [panelIndex] (or near the top of the page with no panels). */
    fun addSpeechBubble(textKo: String, style: SpeechBubbleStyle = SpeechBubbleStyle.ELLIPSE, panelIndex: Int = 0) {
        val doc = webtoonDocForCanvas()
        val panel = doc.panels.getOrNull(panelIndex)
        val left = (panel?.bounds?.left ?: 24f) + 30f
        val sameRow = doc.bubbles.count { b -> panel != null && b.bounds.top >= panel.bounds.top && b.bounds.top < panel.bounds.bottom }
        val top = (panel?.bounds?.top ?: 24f) + 30f + sameRow * 150f
        val w = minOf(340f, doc.widthPx * 0.45f)
        val bubble = SpeechBubble(
            bounds = RectFModel(left, top, left + w, top + 110f),
            tailTip = Vec2(left + w * 0.7f, top + 150f),
            style = style,
            textKo = textKo.ifBlank { "대사를 입력하세요" },
        )
        _uiState.value = _uiState.value.copy(webtoonDoc = doc.copy(bubbles = doc.bubbles + bubble))
        drawingController.markDocumentExtrasDirty()
    }

    fun deleteSpeechBubble(id: String) {
        val doc = _uiState.value.webtoonDoc
        _uiState.value = _uiState.value.copy(webtoonDoc = doc.copy(bubbles = doc.bubbles.filterNot { it.id == id }))
        drawingController.markDocumentExtrasDirty()
    }

    /** Puts the panel layout and the speech bubbles on the canvas as two layers on top. */
    fun applyWebtoonToCanvas() {
        val doc = webtoonDocForCanvas()
        if (doc.panels.isEmpty() && doc.bubbles.isEmpty()) {
            banner("먼저 컷이나 말풍선을 추가하세요.")
            return
        }
        val state = drawingController.state.value
        val drawOn = state.activeLayerId
        // Preserve distinct tone spacing and reject the whole layout before any partial edit.
        val groups = doc.panels.filter { it.screentone != null }.groupBy { it.screentone to it.screentoneDensityPx }
        val required = groups.size + (if (doc.panels.isNotEmpty()) 1 else 0) + doc.bubbles.size
        if (required > 64 - state.layers.size) {
            banner("레이어가 부족합니다. 컷과 말풍선을 모두 넣으려면 ${required}개의 빈 레이어가 필요합니다.")
            return
        }
        // As layers that the panel and text tools can still change.
        for ((tone, panels) in groups) {
            val (pattern, spacing) = tone
            val kind = when (pattern) {
                ScreentonePattern.HORIZONTAL_LINES, ScreentonePattern.DIAGONAL_HATCH -> com.pashkite.artium.core.model.ToneKind.LINES
                ScreentonePattern.CROSSHATCH -> com.pashkite.artium.core.model.ToneKind.GRID
                else -> com.pashkite.artium.core.model.ToneKind.DOTS
            }
            val spec = com.pashkite.artium.core.model.ToneSpec(
                kind = kind, spacingPx = spacing.toFloat(), density = 0.2f,
                angleDeg = when (pattern) { ScreentonePattern.HORIZONTAL_LINES -> 0f; ScreentonePattern.DIAGONAL_HATCH -> -45f; else -> 45f },
            )
            val areas = panels.map { p -> com.pashkite.artium.core.drawing.tools.Panels.box(p.bounds.left, p.bounds.top, p.bounds.right, p.bounds.bottom) }
            addMadeLayer(LayerType.TONE, LayerProps(name = "톤", tone = spec), drawingController.state.value.layers.size, mask = MaskAction.SHOW_SELECTION, area = SelectionShapes.joined(areas)) ?: return
        }
        if (doc.panels.isNotEmpty()) addMadeLayer(LayerType.PANELS, LayerProps(name = "컷", panels = WebtoonEngine.panels(doc)), drawingController.state.value.layers.size) ?: return
        for (b in doc.bubbles) if (!addTextLayer(WebtoonEngine.lettering(b))) return
        drawingController.selectLayer(drawOn)
        notifyCanvasEdited()
        banner("컷과 말풍선을 캔버스 맨 위에 넣었습니다. 그 아래 레이어에 그리세요. 넣은 것은 컷 나누기와 텍스트 도구로 고칠 수 있습니다.")
    }

    /** Saves the canvas to the gallery cut into slices of [sliceHeightPx] (upload-ready webtoon images). */
    fun exportWebtoonSlices(sliceHeightPx: Int) {
        val st = drawingController.state.value
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    val full = drawingController.renderComposite(excludePrivateAndRef = true)
                    val slices = WebtoonEngine.sliceBitmaps(full, sliceHeightPx)
                    full.recycle()
                    try {
                        slices.forEachIndexed { i, b ->
                            GalleryMediaStoreExporter.exportPngToGallery(appContext, b, "${st.projectName}_${"%02d".format(i + 1)}").getOrThrow()
                        }
                        slices.size
                    } finally {
                        slices.forEach { it.recycle() }
                    }
                }
            }
            banner(result.fold({ "웹툰 이미지 ${it}장을 갤러리(Pictures/Artium)에 저장했습니다." }, { "웹툰 내보내기 실패: ${it.message}" }))
        }
    }

    // ---- animation frames and webtoon layout saved inside the .artium file ----


    /**
     * Puts the animation frames and webtoon layout into the document's extra parts so they are saved
     * with the artwork. Frame PNGs are re-encoded only when a frame's picture changed.
     */
    private fun refreshDocumentExtras(): Long {
        val revision = drawingController.state.value.revision
        val extras = LinkedHashMap<String, ByteArray>()
        val webtoon = _uiState.value.webtoonDoc
        if (webtoon.panels.isNotEmpty() || webtoon.bubbles.isNotEmpty()) {
            extras["webtoon.json"] = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.encodeWebtoon(webtoon)
        }
        // Fonts of the user travel with the artwork; those of the app are everywhere.
        for (id in drawingController.state.value.layers.mapNotNullTo(LinkedHashSet()) { it.textContent?.look?.font?.takeIf { f -> f.startsWith("file:") } }) {
            // Imported documents are untrusted: only a content-addressed font in our own folder is allowed.
            val file = fontFile(id)?.takeIf { it.isFile && it.length() in 1L..MAX_FONT_BYTES.toLong() } ?: continue
            val bytes = file.inputStream().use { it.readNBytesUpTo(MAX_FONT_BYTES + 1) }
            if (bytes.size > MAX_FONT_BYTES || com.pashkite.artium.core.drawing.tools.FontBook.idOf(bytes) != id) continue
            extras[FONT_FOLDER + id.removePrefix("file:")] = bytes
            extras[FONT_FOLDER + id.removePrefix("file:") + ".name"] = (_ownFonts.value.firstOrNull { f -> f.id == id }?.name ?: "내 글꼴").toByteArray()
        }
        storedPoseScene?.let { stored ->
            extras[StoredPoseScene.ENTRY] = stored.encode().toByteArray()
            for (id in stored.scene.props.mapNotNull { it.model }) documentModels[id]?.let { extras["$MODEL_FOLDER$id"] = it }
        }
        val anim = animationController.state.value
        framePngCache.keys.retainAll(anim.frames.mapTo(HashSet()) { it.id })
        if (anim.frames.isNotEmpty()) {
            val meta = com.pashkite.artium.core.drawing.media.SavedAnimationMeta(
                anim.widthPx, anim.heightPx, anim.fps, anim.onionSkinEnabled,
                anim.frames.map { com.pashkite.artium.core.drawing.media.SavedAnimationFrame(it.id, it.label) },
            )
            extras["animation.json"] = com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.encodeAnimation(meta)
            for (f in anim.frames) {
                val cached = framePngCache[f.id]
                val png = if (cached != null && cached.first.get() === f.bitmap) {
                    cached.second
                } else {
                    java.io.ByteArrayOutputStream().also {
                        check(f.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "애니메이션 프레임 PNG 저장 실패" }
                    }.toByteArray()
                        .also { framePngCache[f.id] = java.lang.ref.WeakReference(f.bitmap) to it }
                }
                extras["animation/${f.id}.png"] = png
            }
        }
        drawingController.documentExtras = extras
        return revision
    }

    /** Restores the animation and webtoon layout saved with an artwork (or resets them if it has none). */
    private fun restoreDocumentExtras(
        extras: Map<String, ByteArray>,
        preparedAnimation: com.pashkite.artium.core.drawing.media.AnimationTimelineState? = null,
    ) {
        val st = drawingController.state.value
        val animation = preparedAnimation ?: com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.prepareAnimation(extras, st.widthPx, st.heightPx)
        framePngCache.clear()
        var newFonts = false
        for ((name, bytes) in extras) if (name.startsWith(FONT_FOLDER) && !name.endsWith(".name")) {
            val id = "file:" + name.removePrefix(FONT_FOLDER)
            val file = fontFile(id) ?: continue
            if (bytes.size <= MAX_FONT_BYTES && !file.exists() && com.pashkite.artium.core.drawing.tools.FontBook.idOf(bytes) == id) {
                val restored = runCatching { keepFont(bytes, extras["$name.name"]?.let { String(it).take(40) } ?: "내 글꼴") }.getOrNull()
                if (restored != null) newFonts = true
            }
        }
        if (newFonts) loadFonts()
        val webtoon = extras["webtoon.json"]?.let { com.pashkite.artium.core.drawing.media.DocumentExtrasCodec.decodeWebtoon(it) } ?: WebtoonDocument()
        _uiState.value = _uiState.value.copy(webtoonDoc = webtoon, poseScene = null)
        documentModels.clear()
        for ((name, bytes) in extras) if (name.startsWith(MODEL_FOLDER)) name.removePrefix(MODEL_FOLDER).let { id ->
            // The id is a fingerprint of the bytes, so a damaged copy is not taken for the real one.
            if (com.pashkite.artium.feature.practice.SceneModels.idOf(bytes) == id) documentModels[id] = bytes
        }
        storedPoseScene = extras[StoredPoseScene.ENTRY]?.let { runCatching { StoredPoseScene.decode(String(it)) }.getOrNull() }

        animationController.restore(animation.widthPx, animation.heightPx, animation.frames, animation.fps, animation.onionSkinEnabled)
    }

    // ---- animation frames <-> canvas ----

    /** Puts what the canvas shows (without reference layers) into the current animation frame. */
    fun captureCanvasToFrame() {
        val st = drawingController.state.value
        val bmp = drawingController.renderComposite(excludePrivateAndRef = true, transparentBackground = true)
        try {
            if (!animationController.resize(st.widthPx, st.heightPx)) return
            animationController.setFrameBitmap(animationController.state.value.currentFrameIndex, bmp)
        } finally { bmp.recycle() }
        banner("캔버스 그림을 프레임 ${animationController.state.value.currentFrameIndex + 1}에 담았습니다.")
    }

    /** Places the current frame on the canvas: as a faded reference (onion skin for tracing) or as an editable layer. */
    fun frameToCanvas(asReference: Boolean) {
        val anim = animationController.state.value
        val frame = anim.frames.getOrNull(anim.currentFrameIndex) ?: return
        val st = drawingController.state.value
        val png = LayerFilters.encodePngBase64(frame.bitmap)
        val id = ArtiumId.newUuid()
        drawingController.execute(
            DocumentCommand.PlaceImage(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = id,
                isPrivateOrReference = asReference,
                name = "프레임 ${anim.currentFrameIndex + 1}" + if (asReference) " (참고)" else "",
                pngBase64 = png,
                matrix = LayerFilters.fitMatrix(frame.bitmap.width, frame.bitmap.height, st.widthPx, st.heightPx),
                insertIndex = drawingController.state.value.layers.size,
                asReferenceLayer = asReference,
            ),
        )
        if (asReference) {
            drawingController.execute(
                DocumentCommand.UpdateLayerProps(
                    sequenceId = drawingController.nextSeq(),
                    timestampMs = System.currentTimeMillis(),
                    layerId = id,
                    isPrivateOrReference = true,
                    props = LayerProps(name = "프레임 ${anim.currentFrameIndex + 1} (참고)", opacity = 0.3f, isReferenceLayer = true),
                ),
            )
        }
        notifyCanvasEdited()
    }

    fun exportAnimation(asGif: Boolean) {
        val name = drawingController.state.value.projectName
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    val dir = File(appContext.cacheDir, "artium_anim").apply { mkdirs() }
                    val file = File(dir, "anim_${System.currentTimeMillis()}" + if (asGif) ".gif" else ".mp4")
                    try {
                        if (asGif) {
                            animationController.exportAnimatedGif(file)
                            GalleryMediaStoreExporter.exportGifToGallery(appContext, file, name).getOrThrow()
                        } else {
                            animationController.exportMp4(file)
                            GalleryMediaStoreExporter.exportMp4ToGallery(appContext, file, name).getOrThrow()
                        }
                    } finally {
                        file.delete()
                    }
                }
            }
            banner(
                result.fold(
                    { if (asGif) "애니메이션 GIF를 갤러리(Pictures/Artium)에 저장했습니다." else "애니메이션 MP4를 갤러리(Movies/Artium)에 저장했습니다." },
                    { "애니메이션 내보내기 실패: ${it.message}" },
                ),
            )
        }
    }

    fun selectTimelapseResolution(res: TimelapseResolution) {
        _uiState.value = _uiState.value.copy(timelapseResolution = res)
    }

    fun selectTimelapseSpeed(speed: Int?) {
        _uiState.value = _uiState.value.copy(timelapseSpeed = speed)
    }

    /** Drawing time of the edits a timelapse saved now would replay (breaks capped), for the speed choice. */
    fun timelapseDrawingMs(): Long {
        val replayable = TimelapsePlayer.filterReplayableCommands(drawingController.getCommandHistory())
        val inSession = _uiState.value.timelapseState == TimelapseRecordingState.RECORDING ||
            _uiState.value.timelapseState == TimelapseRecordingState.PAUSED
        val recordedIds = if (inSession) recordedSequenceIdsSnapshot() else null
        return com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.activeDrawingMs(
            replayable.filter { recordedIds == null || it.sequenceId in recordedIds }.map { it.timestampMs },
        )
    }

    fun buildTimelapseConfig(drawingMs: Long = timelapseDrawingMs()): TimelapseExportConfig = TimelapseExportConfig(
        resolution = _uiState.value.timelapseResolution,
        fps = 30,
        targetDurationSeconds = com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.durationSeconds(drawingMs, _uiState.value.timelapseSpeed),
        finalHoldSeconds = 1.5f,
        includeWatermark = false,
    )

    // Start restoration only after every field and editor is initialized. Main.immediate can run
    // the coroutine synchronously with a populated repository and an immediate IO dispatcher.
    init {
        com.pashkite.artium.core.drawing.tools.FontBook.open(appContext)
        loadFonts()
        loadCustomBrushes()
        loadRecentColors()
        loadReferenceWindowGeometry()
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.value = _uiState.value.copy(
                    studioMode = settings.studioMode,
                    handMode = settings.handMode,
                    subToolPanelExpanded = settings.studioSubToolPanelExpanded,
                    colorLayerPanelExpanded = settings.studioColorLayerPanelExpanded,
                    mobileLayout = settings.mobileStudioLayout,
                    inputMode = settings.inputMode,
                    sPenOnly = settings.sPenOnly,
                    twoFingerUndoEnabled = settings.twoFingerUndoEnabled,
                    threeFingerRedoEnabled = settings.threeFingerRedoEnabled,
                    strokePostCorrection = settings.strokePostCorrection,
                    penPrediction = settings.penPrediction,
                    penDiagnosticsAvailable = BuildConfig.DEBUG || settings.penDiagnosticsEnabled,
                    showStylusDebugHud = _uiState.value.showStylusDebugHud && (BuildConfig.DEBUG || settings.penDiagnosticsEnabled),
                )
            }
        }
        // Any document change schedules the debounced autosave, whichever input path made it
        // (brush, smart fill, two/three-finger undo/redo, toolbar). Loading or saving clears isDirty.
        viewModelScope.launch {
            drawingController.state
                .map { it.revision to it.isDirty }
                .distinctUntilChanged()
                .collect { (_, dirty) -> if (dirty) notifyCanvasEdited() }
        }
        beginAutoRecording(enabled = true) // fresh canvas = free drawing (T01)
        // Read what was saved before the system ended the process, before anything below overwrites it.
        val restore = StudioRestoreState.read(savedState)
        // On startup reopen the artwork that was open when the system ended the process, or else the most
        // recently saved one, then bring back the tab and the brush, colour, size, opacity and stabilization.
        viewModelScope.launch {
            val wanted = restore?.projectId
                ?.let { projectRepository.getById(it) }
                ?.takeIf { it.deletedAtMs == null && File(it.filePath).exists() }
            val target = wanted ?: projectRepository.observeActiveProjects().firstOrNull()
                ?.maxByOrNull { it.updatedAtMs }
            if (target != null && File(target.filePath).exists()) {
                // Only restore into a pristine canvas: if the user already started drawing
                // before the repository emitted, their strokes must not be replaced.
                openProjectInternal(target, onlyIfPristine = true)
            }
            if (restore != null) applyRestoredTools(restore)
            keepRestoreStateCurrent()
        }
    }

}


/**
 * What the studio puts back after Android ends the app's process in the background (low memory, a long
 * time away): the open artwork, the workspace tab, and the brush, colour, size, opacity and stabilization.
 * Kept in the ViewModel's SavedStateHandle, which the system saves with the task; the artwork itself is
 * already on disk (saved on every stop and by autosave).
 */
internal data class StudioRestoreState(
    val projectId: String?,
    val workspaceTab: StudioWorkspaceTab?,
    val brushId: String?,
    val colorArgb: Long?,
    val brushSizePx: Float?,
    val brushOpacity: Float?,
    val stabilization: Int?,
    /** Phone 간단/전문가 (StudioMode) chosen in the studio bar. */
    val studioMode: StudioMode? = null,
) {
    data class Tools(
        val projectId: String,
        val brushId: String,
        val colorArgb: Long,
        val brushSizePx: Float,
        val brushOpacity: Float,
        val stabilization: Int,
    )

    companion object {
        private const val PROJECT = "studio_project_id"
        private const val TAB = "studio_tab"
        private const val BRUSH = "studio_brush_id"
        private const val COLOR = "studio_color"
        private const val SIZE = "studio_size"
        private const val OPACITY = "studio_opacity"
        private const val STAB = "studio_stabilization"
        private const val MODE = "studio_mode"

        /** Null on a fresh start (nothing was saved). */
        fun read(h: androidx.lifecycle.SavedStateHandle): StudioRestoreState? {
            if (!h.contains(PROJECT) && !h.contains(TAB)) return null
            return StudioRestoreState(
                projectId = h.get<String>(PROJECT),
                workspaceTab = h.get<String>(TAB)?.let { runCatching { StudioWorkspaceTab.valueOf(it) }.getOrNull() },
                brushId = h.get<String>(BRUSH),
                colorArgb = h.get<Long>(COLOR),
                brushSizePx = h.get<Float>(SIZE),
                brushOpacity = h.get<Float>(OPACITY),
                stabilization = h.get<Int>(STAB),
                studioMode = h.get<String>(MODE)?.let { runCatching { StudioMode.valueOf(it) }.getOrNull() },
            )
        }

        fun writeTools(h: androidx.lifecycle.SavedStateHandle, t: Tools) {
            h[PROJECT] = t.projectId
            h[BRUSH] = t.brushId
            h[COLOR] = t.colorArgb
            h[SIZE] = t.brushSizePx
            h[OPACITY] = t.brushOpacity
            h[STAB] = t.stabilization
        }

        fun writeTab(h: androidx.lifecycle.SavedStateHandle, tab: StudioWorkspaceTab) {
            h[TAB] = tab.name
        }

        fun writeMode(h: androidx.lifecycle.SavedStateHandle, mode: StudioMode) {
            h[MODE] = mode.name
        }
    }
}
