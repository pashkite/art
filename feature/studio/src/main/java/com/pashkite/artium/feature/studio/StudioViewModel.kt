package com.pashkite.artium.feature.studio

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
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.input.StylusDebugTelemetry
import com.pashkite.artium.core.drawing.media.AnimationTimelineController
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.media.SpeechBubble
import com.pashkite.artium.core.drawing.media.WebtoonDocument
import com.pashkite.artium.core.drawing.media.WebtoonPanel
import com.pashkite.artium.core.drawing.timelapse.Mp4VideoValidator
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseMp4Exporter
import com.pashkite.artium.core.drawing.timelapse.TimelapsePlayer
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.drawing.timelapse.VideoFrameSink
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

data class StudioUiState(
    val workspaceTab: StudioWorkspaceTab = StudioWorkspaceTab.CANVAS,
    val studioMode: StudioMode = StudioMode.BEGINNER,
    val focusMode: Boolean = false,
    val handMode: HandMode = HandMode.RIGHT,
    val inputMode: InputMode = InputMode.STYLUS_AND_TOUCH,
    val sPenOnly: Boolean = false,
    val twoFingerUndoEnabled: Boolean = true,
    val threeFingerRedoEnabled: Boolean = true,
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
    val saveStatus: SaveStatus = SaveStatus.IDLE,
    val lastSavedTimeMs: Long = 0L,
    val exportTransparentBg: Boolean = false,
    val lastExportedPng: GalleryExportResult? = null,
    val timelapseResolution: TimelapseResolution = TimelapseResolution.FHD_1080P,
    val timelapseState: TimelapseRecordingState = TimelapseRecordingState.IDLE,
    val timelapseProgress: Float = 0f,
    val timelapseStartCommandIndex: Int = 0,
    val lastExportedMp4: GalleryExportResult? = null,
    val showStylusDebugHud: Boolean = false,
    val stylusTelemetry: StylusDebugTelemetry = StylusDebugTelemetry(),
    val webtoonDoc: WebtoonDocument = WebtoonDocument(
        panels = listOf(
            WebtoonPanel(bounds = RectFModel(24f, 24f, 776f, 520f)),
            WebtoonPanel(bounds = RectFModel(24f, 560f, 776f, 1120f)),
        ),
    ),
    val statusBannerKo: String? = null,
)

@HiltViewModel
class StudioViewModel(
    private val appContext: Context,
    private val projectRepository: ProjectRepository,
    private val settingsRepository: SettingsRepository,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext appContext: Context,
        projectRepository: ProjectRepository,
        settingsRepository: SettingsRepository,
    ) : this(appContext, projectRepository, settingsRepository, Dispatchers.IO)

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
    private val timelapseCancelFlag = AtomicBoolean(false)

    // T01: only edits made while recording are replayed. Null = no recording session (export whole process).
    private var recordedSequenceIds: MutableSet<Long>? = null
    private var recordingSegmentStart: Int? = null

    init {
        loadCustomBrushes()
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.value = _uiState.value.copy(
                    studioMode = settings.studioMode,
                    handMode = settings.handMode,
                    inputMode = settings.inputMode,
                    sPenOnly = settings.sPenOnly,
                    twoFingerUndoEnabled = settings.twoFingerUndoEnabled,
                    threeFingerRedoEnabled = settings.threeFingerRedoEnabled,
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
        // Automatically restore the most recently saved project on startup if available
        viewModelScope.launch {
            val latest = projectRepository.observeActiveProjects().firstOrNull()
                ?.maxByOrNull { it.updatedAtMs }
            if (latest != null && File(latest.filePath).exists()) {
                // Only restore into a pristine canvas: if the user already started drawing
                // before the repository emitted, their strokes must not be replaced.
                openProjectInternal(latest, onlyIfPristine = true)
            }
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
    fun toggleStudioMode() {
        val next = if (_uiState.value.studioMode == StudioMode.BEGINNER) StudioMode.ADVANCED else StudioMode.BEGINNER
        _uiState.value = _uiState.value.copy(
            studioMode = next,
            statusBannerKo = if (next == StudioMode.ADVANCED) "전문가 모드로 전환되었습니다 (캔버스 유지)" else "초보자 모드로 전환되었습니다",
        )
        viewModelScope.launch { settingsRepository.update { it.copy(studioMode = next) } }
    }

    fun toggleFocusMode() {
        _uiState.value = _uiState.value.copy(
            focusMode = !_uiState.value.focusMode,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
        )
    }

    fun selectTool(tool: StudioTool) {
        _uiState.value = _uiState.value.copy(activeTool = tool)
    }

    fun toggleLayerPanel() {
        val show = !_uiState.value.showLayerPanel
        _uiState.value = _uiState.value.copy(
            showLayerPanel = show,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
            showFilePanel = false,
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
        )
    }

    fun toggleFilePanel() {
        val show = !_uiState.value.showFilePanel
        _uiState.value = _uiState.value.copy(
            showFilePanel = show,
            showLayerPanel = false,
            showBrushPanel = false,
            showColorPanel = false,
            showTimelapsePanel = false,
        )
    }

    fun toggleStylusDebugHud() {
        if (!BuildConfig.DEBUG) return
        _uiState.value = _uiState.value.copy(showStylusDebugHud = !_uiState.value.showStylusDebugHud)
    }

    fun updateStylusTelemetry(telemetry: StylusDebugTelemetry) {
        if (!_uiState.value.showStylusDebugHud) return
        _uiState.value = _uiState.value.copy(stylusTelemetry = telemetry)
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
            if (ok) onDone()
        }
    }

    /** Caller must hold [saveMutex]. Returns true when the document is safely on disk. */
    private suspend fun persistCurrentLocked(isAutoSave: Boolean): Boolean {
        _uiState.value = _uiState.value.copy(saveStatus = SaveStatus.SAVING)
        val result = withContext(NonCancellable + ioDispatcher) {
            runCatching {
                val s = drawingController.state.value
                val now = System.currentTimeMillis()
                val artiumFile = File(artworksDir, "${s.projectId}.artium")
                val thumbFile = File(artworksDir, "${s.projectId}.thumb.png")

                drawingController.saveAtomic(artiumFile, nowMs = now)
                drawingController.exportThumbnail(thumbFile)

                val existing = projectRepository.getById(s.projectId)
                val project = Project(
                    id = s.projectId,
                    name = s.projectName,
                    type = existing?.type ?: ProjectType.FREE_DRAWING,
                    widthPx = s.widthPx,
                    heightPx = s.heightPx,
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

                        val savedRevision = drawingController.saveAtomic(
                            targetFile = artiumFile,
                            nowMs = now,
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
                    ArtiumDocumentCodec.load(file)
                }
            }
            res.onSuccess { doc ->
                drawingController.loadDocument(doc)
                _uiState.value = _uiState.value.copy(
                    workspaceTab = StudioWorkspaceTab.CANVAS,
                    saveStatus = SaveStatus.SAVED,
                    lastSavedTimeMs = doc.manifest.updatedAtMs,
                    statusBannerKo = "'${doc.manifest.name}' 작품을 불러왔습니다 (레이어 ${doc.layers.size}개).",
                )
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
                            drawingController.saveAtomic(file, nowMs = now)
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

    fun createNewProjectEntry(name: String, type: ProjectType, widthPx: Int, heightPx: Int) {
        viewModelScope.launch {
            saveMutex.withLock {
                // Persist the current work *before* the document is reset (inside the same lock,
                // so the save cannot run after the reset and capture the empty new canvas).
                if (!flushDirtyBeforeSwitchLocked()) return@withLock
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

                withContext(ioDispatcher) {
                    drawingController.saveAtomic(artiumFile, nowMs = now)
                    drawingController.exportThumbnail(thumbFile)
                }

                val project = Project(
                    id = id,
                    name = title,
                    type = type,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    filePath = artiumFile.absolutePath,
                    thumbnailPath = thumbFile.absolutePath,
                    timelapseEnabled = type == ProjectType.FREE_DRAWING || type == ProjectType.WEBTOON,
                    createdAtMs = now,
                    updatedAtMs = now,
                )
                projectRepository.upsert(project)
                _uiState.value = _uiState.value.copy(
                    workspaceTab = when (type) {
                        ProjectType.WEBTOON -> StudioWorkspaceTab.WEBTOON
                        ProjectType.ANIMATION -> StudioWorkspaceTab.ANIMATION
                        else -> StudioWorkspaceTab.CANVAS
                    },
                    saveStatus = SaveStatus.SAVED,
                    lastSavedTimeMs = now,
                    statusBannerKo = "'${project.name}' 새 작품이 생성·저장되었습니다.",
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

    // ==================== TIMELAPSE RECORDING & MP4 GALLERY EXPORT ====================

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

        timelapseExportJob = viewModelScope.launch {
            val s = drawingController.state.value
            val config = buildTimelapseConfig()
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
        if (layers.size >= 64) return
        val label = when (type) {
            LayerType.RASTER -> "래스터 ${layers.size + 1}"
            LayerType.VECTOR -> "벡터 선화 ${layers.size + 1}"
            LayerType.REFERENCE -> "참고 레이어 ${layers.size + 1}"
            LayerType.TEXT -> "텍스트 ${layers.size + 1}"
            LayerType.GROUP -> "그룹 ${layers.size + 1}"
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
        drawingController.addRasterLayerForColoring()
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

    fun cycleLayerBlendMode(layerId: String) {
        val layer = drawingController.state.value.layers.firstOrNull { it.id == layerId } ?: return
        val modes = BlendModeType.entries
        val next = modes[(modes.indexOf(layer.props.blendMode) + 1) % modes.size]
        drawingController.execute(
            DocumentCommand.UpdateLayerProps(
                sequenceId = drawingController.nextSeq(),
                timestampMs = System.currentTimeMillis(),
                layerId = layerId,
                props = layer.props.copy(blendMode = next),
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
        _uiState.value = _uiState.value.copy(recentColors = pushRecentColor(_uiState.value.recentColors, argb))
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

    fun deleteCustomBrush(id: String) {
        persistCustomBrushes(_uiState.value.customBrushes.filterNot { it.id == id })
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

    fun addWebtoonPanel(screentone: ScreentonePattern? = null) {
        val doc = _uiState.value.webtoonDoc
        val nextTop = (doc.panels.maxOfOrNull { it.bounds.bottom } ?: 0f) + 32f
        val newPanel = WebtoonPanel(
            bounds = RectFModel(24f, nextTop, doc.widthPx - 24f, nextTop + 480f),
            screentone = screentone,
        )
        _uiState.value = _uiState.value.copy(
            webtoonDoc = doc.copy(panels = doc.panels + newPanel),
            statusBannerKo = "웹툰 컷 프레임이 추가되었습니다 (${doc.panels.size + 1}컷).",
        )
    }

    fun addSpeechBubble(textKo: String) {
        val doc = _uiState.value.webtoonDoc
        val y = 80f + doc.bubbles.size * 180f
        val bubble = SpeechBubble(
            bounds = RectFModel(80f, y, 420f, y + 120f),
            tailTip = Vec2(320f, y + 165f),
            textKo = textKo.ifBlank { "대사를 입력하세요" },
        )
        _uiState.value = _uiState.value.copy(
            webtoonDoc = doc.copy(bubbles = doc.bubbles + bubble),
        )
    }

    fun selectTimelapseResolution(res: TimelapseResolution) {
        _uiState.value = _uiState.value.copy(timelapseResolution = res)
    }

    fun buildTimelapseConfig(): TimelapseExportConfig = TimelapseExportConfig(
        resolution = _uiState.value.timelapseResolution,
        fps = 30,
        targetDurationSeconds = 15,
        finalHoldSeconds = 1.5f,
        includeWatermark = false,
    )
}
