package com.pashkite.artium.feature.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.drawing.assist.GridMode
import com.pashkite.artium.core.drawing.assist.SymmetryMode
import com.pashkite.artium.core.drawing.brush.BrushPreset
import com.pashkite.artium.core.drawing.brush.ColorPalette
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.drawing.engine.DrawingEngineController
import com.pashkite.artium.core.drawing.media.AnimationTimelineController
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.media.SpeechBubble
import com.pashkite.artium.core.drawing.media.WebtoonDocument
import com.pashkite.artium.core.drawing.media.WebtoonPanel
import com.pashkite.artium.core.drawing.timelapse.TimelapseExportConfig
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.DocumentCommand
import com.pashkite.artium.core.model.HandMode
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StudioWorkspaceTab {
    CANVAS,
    GALLERY,
    WEBTOON,
    ANIMATION,
}

data class StudioUiState(
    val workspaceTab: StudioWorkspaceTab = StudioWorkspaceTab.CANVAS,
    val studioMode: StudioMode = StudioMode.BEGINNER,
    val focusMode: Boolean = false,
    val handMode: HandMode = HandMode.RIGHT,
    val activeTool: StudioTool = StudioTool.BRUSH,
    val brushes: List<BrushPreset> = DefaultBrushes.ALL,
    val palettes: List<ColorPalette> = DefaultBrushes.DEFAULT_PALETTES,
    val showLayerPanel: Boolean = false,
    val showBrushPanel: Boolean = false,
    val showColorPanel: Boolean = false,
    val showTimelapsePanel: Boolean = false,
    val timelapseResolution: TimelapseResolution = TimelapseResolution.FHD_1080P,
    val webtoonDoc: WebtoonDocument = WebtoonDocument(
        panels = listOf(
            WebtoonPanel(bounds = RectFModel(24f, 24f, 776f, 520f)),
            WebtoonPanel(bounds = RectFModel(24f, 560f, 776f, 1120f)),
        ),
    ),
    val statusBannerKo: String? = null,
)

@HiltViewModel
class StudioViewModel @Inject constructor(
    private val projectRepository: ProjectRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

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

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.value = _uiState.value.copy(
                    studioMode = settings.studioMode,
                    handMode = settings.handMode,
                )
            }
        }
    }

    fun selectWorkspaceTab(tab: StudioWorkspaceTab) {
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
        )
    }

    fun selectTool(tool: StudioTool) {
        _uiState.value = _uiState.value.copy(activeTool = tool)
    }

    fun toggleLayerPanel() {
        val show = !_uiState.value.showLayerPanel
        _uiState.value = _uiState.value.copy(showLayerPanel = show, showBrushPanel = false, showColorPanel = false, showTimelapsePanel = false)
    }

    fun toggleBrushPanel() {
        val show = !_uiState.value.showBrushPanel
        _uiState.value = _uiState.value.copy(showBrushPanel = show, showLayerPanel = false, showColorPanel = false, showTimelapsePanel = false)
    }

    fun toggleColorPanel() {
        val show = !_uiState.value.showColorPanel
        _uiState.value = _uiState.value.copy(showColorPanel = show, showLayerPanel = false, showBrushPanel = false, showTimelapsePanel = false)
    }

    fun toggleTimelapsePanel() {
        val show = !_uiState.value.showTimelapsePanel
        _uiState.value = _uiState.value.copy(showTimelapsePanel = show, showLayerPanel = false, showBrushPanel = false, showColorPanel = false)
    }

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
    }

    fun addOneTapColoringLayer() {
        drawingController.addRasterLayerForColoring()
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

    fun createNewProjectEntry(name: String, type: ProjectType, widthPx: Int, heightPx: Int) {
        val now = System.currentTimeMillis()
        val id = ArtiumId.newUuid()
        val project = Project(
            id = id,
            name = name.ifBlank { "새 작품" },
            type = type,
            widthPx = widthPx,
            heightPx = heightPx,
            filePath = "projects/$id.artium",
            timelapseEnabled = type == ProjectType.FREE_DRAWING || type == ProjectType.WEBTOON,
            createdAtMs = now,
            updatedAtMs = now,
        )
        viewModelScope.launch {
            projectRepository.upsert(project)
            _uiState.value = _uiState.value.copy(
                workspaceTab = when (type) {
                    ProjectType.WEBTOON -> StudioWorkspaceTab.WEBTOON
                    ProjectType.ANIMATION -> StudioWorkspaceTab.ANIMATION
                    else -> StudioWorkspaceTab.CANVAS
                },
                statusBannerKo = "'${project.name}' 프로젝트가 생성되었습니다.",
            )
        }
    }

    fun moveProjectToTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.softDelete(projectId, System.currentTimeMillis())
        }
    }

    fun restoreProjectFromTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.restoreFromTrash(projectId)
        }
    }

    fun selectTimelapseResolution(res: TimelapseResolution) {
        _uiState.value = _uiState.value.copy(timelapseResolution = res)
    }

    fun buildTimelapseConfig(): TimelapseExportConfig = TimelapseExportConfig(
        resolution = _uiState.value.timelapseResolution,
        fps = 30,
        targetDurationSeconds = 30,
        finalHoldSeconds = 1.5f,
        includeWatermark = false,
    )
}
