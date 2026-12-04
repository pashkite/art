package com.pashkite.artium.feature.studio

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import com.pashkite.artium.core.model.LayerFilterType
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.layout.heightIn
import com.pashkite.artium.core.model.BlendModeType
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import kotlin.math.roundToInt
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.StudioMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StudioScreen(
    modifier: Modifier = Modifier,
    onExit: (() -> Unit)? = null,
    viewModel: StudioViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()
    val canvasState by viewModel.drawingController.state.collectAsState()
    val animState by viewModel.animationController.state.collectAsState()
    val activeProjects by viewModel.activeProjects.collectAsState()
    val trashedProjects by viewModel.trashedProjects.collectAsState()

    // Flush auto-save safely when app transitions to background
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushAutoSaveOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // PRODUCT_SPEC §2: back navigation saves pending edits first, then leaves the studio.
    // The handler stays active until the save has finished; a failed save keeps the studio open.
    if (onExit != null) {
        BackHandler {
            viewModel.saveBeforeExit(onDone = onExit)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (!ui.focusMode) {
            TabRow(selectedTabIndex = ui.workspaceTab.ordinal) {
                Tab(
                    selected = ui.workspaceTab == StudioWorkspaceTab.CANVAS,
                    onClick = { viewModel.selectWorkspaceTab(StudioWorkspaceTab.CANVAS) },
                    text = { Text("드로잉") },
                )
                Tab(
                    selected = ui.workspaceTab == StudioWorkspaceTab.GALLERY,
                    onClick = { viewModel.selectWorkspaceTab(StudioWorkspaceTab.GALLERY) },
                    text = { Text("작품함 (${activeProjects.size})") },
                )
                Tab(
                    selected = ui.workspaceTab == StudioWorkspaceTab.WEBTOON,
                    onClick = { viewModel.selectWorkspaceTab(StudioWorkspaceTab.WEBTOON) },
                    text = { Text("웹툰") },
                )
                Tab(
                    selected = ui.workspaceTab == StudioWorkspaceTab.ANIMATION,
                    onClick = { viewModel.selectWorkspaceTab(StudioWorkspaceTab.ANIMATION) },
                    text = { Text("애니메이션") },
                )
            }
        }

        ui.statusBannerKo?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        when (ui.workspaceTab) {
            StudioWorkspaceTab.CANVAS -> DrawingWorkspaceContent(
                ui = ui,
                viewModel = viewModel,
                canUndo = canvasState.canUndo,
                canRedo = canvasState.canRedo,
            )
            StudioWorkspaceTab.GALLERY -> GalleryWorkspaceContent(
                activeProjects = activeProjects,
                trashedProjects = trashedProjects,
                currentProjectId = canvasState.projectId,
                onCreateProject = { name, type, w, h -> viewModel.createNewProjectEntry(name, type, w, h) },
                onOpenProject = viewModel::openProject,
                onRenameProject = viewModel::renameProject,
                onTrash = viewModel::moveProjectToTrash,
                onRestore = viewModel::restoreProjectFromTrash,
            )
            StudioWorkspaceTab.WEBTOON -> WebtoonWorkspaceContent(
                ui = ui,
                viewModel = viewModel,
                canvasWidth = canvasState.widthPx,
                canvasHeight = canvasState.heightPx,
            )
            StudioWorkspaceTab.ANIMATION -> AnimationWorkspaceContent(
                viewModel = viewModel,
                frameCount = animState.frames.size,
                currentIndex = animState.currentFrameIndex,
                fps = animState.fps,
                onionSkin = animState.onionSkinEnabled,
            )
        }
    }
}

@Composable
private fun DrawingWorkspaceContent(
    ui: StudioUiState,
    viewModel: StudioViewModel,
    canUndo: Boolean,
    canRedo: Boolean,
) {
    val canvasState by viewModel.drawingController.state.collectAsState()
    val context = LocalContext.current
    val canvasView = rememberCanvasViewState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (!ui.focusMode) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.drawingController.undo(); viewModel.notifyCanvasEdited() }, enabled = canUndo) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "실행 취소")
                        }
                        IconButton(onClick = { viewModel.drawingController.redo(); viewModel.notifyCanvasEdited() }, enabled = canRedo) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "다시 실행")
                        }
                        FilterChip(
                            selected = ui.studioMode == StudioMode.ADVANCED,
                            onClick = viewModel::toggleStudioMode,
                            label = {
                                Text(if (ui.studioMode == StudioMode.ADVANCED) "전문가" else "초보자")
                            },
                        )
                        Spacer(Modifier.width(6.dp))
                        val saveBadge = when {
                            ui.saveStatus == SaveStatus.SAVING -> "저장 중..."
                            canvasState.isDirty -> "${canvasState.projectName} *"
                            else -> "${canvasState.projectName} (저장됨)"
                        }
                        Text(saveBadge, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = viewModel::toggleFilePanel) {
                            Icon(Icons.Filled.Save, contentDescription = "저장 및 내보내기")
                        }
                        IconButton(onClick = viewModel::toggleBrushPanel) {
                            Icon(Icons.Filled.Brush, contentDescription = "브러시")
                        }
                        IconButton(onClick = viewModel::toggleColorPanel) {
                            Icon(Icons.Filled.ColorLens, contentDescription = "색상")
                        }
                        IconButton(onClick = viewModel::toggleLayerPanel) {
                            Icon(Icons.Filled.Layers, contentDescription = "레이어")
                        }
                        IconButton(onClick = viewModel::toggleTimelapsePanel) {
                            Icon(
                                Icons.Filled.Movie,
                                contentDescription = "타임랩스 녹화",
                                tint = if (ui.timelapseState == TimelapseRecordingState.RECORDING) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (BuildConfig.DEBUG) {
                            IconButton(onClick = viewModel::toggleStylusDebugHud) {
                                Icon(
                                    Icons.Filled.BugReport,
                                    contentDescription = "S펜 기울기 진단",
                                    tint = if (ui.showStylusDebugHud) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(onClick = viewModel::toggleFocusMode) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = "집중 모드")
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            StudioCanvasView(
                controller = viewModel.drawingController,
                activeTool = ui.activeTool,
                inputMode = ui.inputMode,
                sPenOnly = ui.sPenOnly,
                twoFingerUndoEnabled = ui.twoFingerUndoEnabled,
                threeFingerRedoEnabled = ui.threeFingerRedoEnabled,
                debugTelemetryEnabled = BuildConfig.DEBUG && ui.showStylusDebugHud,
                onStylusTelemetry = viewModel::updateStylusTelemetry,
                onStrokeCommitted = { viewModel.notifyCanvasEdited() },
                onCanvasEdited = viewModel::notifyCanvasEdited,
                onColorPicked = viewModel::commitBrushColor,
                viewState = canvasView,
                editing = CanvasEditing(
                    selection = ui.selection,
                    transform = ui.transform,
                    shapeKind = ui.shapeKind,
                    onSelection = viewModel::setSelection,
                    onGradient = viewModel::drawGradient,
                    onShape = viewModel::drawShape,
                    onTextTap = viewModel::beginTextAt,
                    onTransformDrag = viewModel::dragTransform,
                    onRuler = viewModel::placeRuler,
                ),
                modifier = Modifier.fillMaxSize(),
            )
            CanvasNavigationBar(canvasView, Modifier.align(Alignment.BottomStart).padding(10.dp))

            // Debug-only S-Pen Tilt & Orientation Diagnostic HUD (BuildConfig.DEBUG)
            if (BuildConfig.DEBUG && ui.showStylusDebugHud) {
                val t = ui.stylusTelemetry
                Surface(
                    color = Color(0xDD111827),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                ) {
                    Text(
                        text = buildString {
                            appendLine("[S-Pen 진단 · DEBUG]")
                            appendLine("도구: ${t.toolType.name} (스타일러스=${t.isStylus})")
                            appendLine("필압: ${"%.3f".format(t.pressure)} | 히스토리: ${t.historySize}")
                            appendLine("기울기: ${"%.3f".format(t.tiltRadians)} rad (${"%.1f".format(t.tiltDegrees)}°) [축지원=${t.tiltAxisSupported}]")
                            appendLine("방향: ${"%.3f".format(t.orientationRadians)} rad [축지원=${t.orientationAxisSupported}]")
                            append("브러시 기울기: ${t.brushTiltEnabled} | 자국: ${"%.1f".format(t.effectiveMajorPx)}×${"%.1f".format(t.effectiveMinorPx)}px")
                        },
                        color = Color(0xFFF8FAFC),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (ui.focusMode) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    IconButton(onClick = viewModel::toggleFocusMode) {
                        Icon(Icons.Filled.FullscreenExit, contentDescription = "집중 모드 종료")
                    }
                }
            }

            if (!ui.focusMode) {
                val railAlignment = if (ui.handMode == HandMode.LEFT) Alignment.CenterEnd else Alignment.CenterStart
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(railAlignment)
                        .padding(8.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(4.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(onClick = { viewModel.selectTool(StudioTool.BRUSH) }) {
                            Icon(
                                Icons.Filled.Brush,
                                contentDescription = "브러시 도구",
                                tint = if (ui.activeTool == StudioTool.BRUSH) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { viewModel.selectTool(StudioTool.ERASER) }) {
                            Icon(
                                Icons.Filled.AutoFixHigh,
                                contentDescription = "지우개 도구",
                                tint = if (ui.activeTool == StudioTool.ERASER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { viewModel.selectTool(StudioTool.SMART_FILL) }) {
                            Icon(
                                Icons.Filled.FormatColorFill,
                                contentDescription = "스마트 채색",
                                tint = if (ui.activeTool == StudioTool.SMART_FILL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { viewModel.selectTool(StudioTool.EYEDROPPER) }) {
                            Icon(
                                Icons.Filled.Colorize,
                                contentDescription = "스포이트",
                                tint = if (ui.activeTool == StudioTool.EYEDROPPER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (ui.studioMode == StudioMode.ADVANCED) {
                            IconButton(onClick = { viewModel.selectTool(StudioTool.LIQUIFY) }) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "리퀴파이",
                                    tint = if (ui.activeTool == StudioTool.LIQUIFY) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(onClick = viewModel::cycleGridGuide) {
                                Icon(Icons.Filled.GridOn, contentDescription = "격자 전환")
                            }
                        }
                        ToolButton(ui, viewModel, StudioTool.LASSO, Icons.Filled.Gesture, "올가미 선택")
                        ToolButton(ui, viewModel, StudioTool.MOVE, Icons.Filled.OpenWith, "이동·변형")
                        ToolButton(ui, viewModel, StudioTool.GRADIENT, Icons.Filled.Gradient, "그라데이션")
                        ToolButton(ui, viewModel, StudioTool.SHAPE, Icons.Filled.Category, "도형")
                        ToolButton(ui, viewModel, StudioTool.TEXT, Icons.Filled.TextFields, "텍스트")
                        ToolButton(ui, viewModel, StudioTool.RULER, Icons.Filled.Straighten, "자")
                        IconButton(onClick = viewModel::toggleEditPanel) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = "선택·필터·불러오기·가이드",
                                tint = if (ui.showEditPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            val panelAlignment = if (ui.handMode == HandMode.LEFT) Alignment.CenterStart else Alignment.CenterEnd

            // File / Save / Save As / PNG Export Panel
            if (ui.showFilePanel) {
                var saveAsName by remember(canvasState.projectName) { mutableStateOf("${canvasState.projectName} 사본") }
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(300.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("작품 저장 및 내보내기", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "현재 작품: ${canvasState.projectName} (${canvasState.widthPx}×${canvasState.heightPx} · 레이어 ${canvasState.layers.size}개)\n자동 저장: 편집 후 3.5초 및 백그라운드 전환 시 자동 저장",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = { viewModel.saveCurrentProject(isAutoSave = false) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("지금 저장 (.artium)")
                        }
                        OutlinedTextField(
                            value = saveAsName,
                            onValueChange = { saveAsName = it },
                            label = { Text("다른 이름으로 저장 제목") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = { viewModel.saveProjectAs(saveAsName) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("다른 이름으로 저장 (복제)")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("PNG 투명 배경 내보내기", style = MaterialTheme.typography.bodySmall)
                            Switch(
                                checked = ui.exportTransparentBg,
                                onCheckedChange = viewModel::setExportTransparentBg,
                            )
                        }
                        Button(
                            onClick = viewModel::exportPngToGallery,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("갤러리로 PNG 내보내기")
                        }
                        ui.lastExportedPng?.let { png ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                GalleryMediaStoreExporter.createViewIntent(png.uri, "image/png"),
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("갤러리 보기")
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                GalleryMediaStoreExporter.createShareIntent(png.uri, "image/png", "PNG 작품 공유"),
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("공유")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.toggleFilePanel()
                                viewModel.selectWorkspaceTab(StudioWorkspaceTab.GALLERY)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("작품함 열기 (불러오기 · 관리)")
                        }
                    }
                }
            }

            if (ui.showBrushPanel) {
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(260.dp)
                        .fillMaxHeight(0.85f),
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { Text("브러시 및 보정", style = MaterialTheme.typography.titleMedium) }
                        item {
                            Text("크기: ${canvasState.brushSizePx.toInt()} px")
                            Slider(
                                value = canvasState.brushSizePx,
                                onValueChange = viewModel.drawingController::setBrushSize,
                                valueRange = 1f..160f,
                            )
                            Text("불투명도: ${(canvasState.brushOpacity * 100).toInt()}%")
                            Slider(
                                value = canvasState.brushOpacity,
                                onValueChange = viewModel.drawingController::setBrushOpacity,
                                valueRange = 0.05f..1f,
                            )
                            Text("손떨림 보정: ${canvasState.stabilization}%")
                            Slider(
                                value = canvasState.stabilization.toFloat(),
                                onValueChange = { viewModel.drawingController.setStabilization(it.toInt()) },
                                valueRange = 0f..100f,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("도형 자동 보정")
                                Switch(
                                    checked = canvasState.shapeAutoCorrectionEnabled,
                                    onCheckedChange = viewModel.drawingController::setShapeAutoCorrection,
                                )
                            }
                        }
                        item { BrushSettingsSection(canvasState.selectedBrush, viewModel) }
                        if (ui.customBrushes.isNotEmpty()) {
                            item { Text("내 브러시", style = MaterialTheme.typography.titleSmall) }
                            items(ui.customBrushes, key = { it.id }) { preset ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(
                                        selected = canvasState.selectedBrush.id == preset.id,
                                        onClick = { viewModel.drawingController.selectBrush(preset) },
                                        label = { Text(preset.nameKo) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { viewModel.deleteCustomBrush(preset.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "내 브러시 삭제")
                                    }
                                }
                            }
                        }
                        item { Text("기본 브러시 (${ui.brushes.size}종)", style = MaterialTheme.typography.titleSmall) }
                        items(ui.brushes, key = { it.id }) { preset ->
                            FilterChip(
                                selected = canvasState.selectedBrush.id == preset.id,
                                onClick = { viewModel.drawingController.selectBrush(preset) },
                                label = {
                                    Text(if (preset.tiltSupported) "${preset.nameKo} · 기울기" else preset.nameKo)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (ui.showColorPanel) {
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(300.dp)
                        .fillMaxHeight(0.9f),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("색 선택", style = MaterialTheme.typography.titleMedium)
                        ColorPicker(
                            colorArgb = canvasState.selectedColorArgb,
                            recentColors = ui.recentColors,
                            onColorChanging = viewModel::previewBrushColor,
                            onColorCommitted = viewModel::commitBrushColor,
                        )
                        Text("팔레트", style = MaterialTheme.typography.titleSmall)
                        ui.palettes.forEach { palette ->
                            Text(palette.nameKo, style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(palette.colorsArgb) { argb ->
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (canvasState.selectedColorArgb == argb) 3.dp else 1.dp,
                                                color = if (canvasState.selectedColorArgb == argb) MaterialTheme.colorScheme.primary else Color.Gray,
                                                shape = CircleShape,
                                            )
                                            .clickable { viewModel.commitBrushColor(argb) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (ui.showEditPanel) {
                EditPanel(
                    ui = ui,
                    viewModel = viewModel,
                    guides = canvasState.guides,
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(310.dp)
                        .fillMaxHeight(0.9f),
                )
            }

            ui.transform?.let { t ->
                TransformBar(t, viewModel, Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
            if (ui.activeTool == StudioTool.GRADIENT || ui.activeTool == StudioTool.SHAPE || ui.activeTool == StudioTool.RULER) {
                ToolOptionsBar(ui, viewModel, Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
            ui.textDraftAt?.let { TextEntryDialog(viewModel) }
            ui.referenceImage?.let { img ->
                ReferenceWindow(
                    image = img,
                    geometry = ui.referenceWindowGeometry,
                    onGeometryChanged = viewModel::updateReferenceWindowGeometry,
                    onClose = viewModel::closeReferenceWindow,
                )
            }

            if (ui.showLayerPanel) {
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(280.dp)
                        .fillMaxHeight(0.85f),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("레이어 (${canvasState.layers.size}/64)", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick = { viewModel.addLayer(LayerType.RASTER) }, label = { Text("+래스터") })
                            AssistChip(onClick = { viewModel.addLayer(LayerType.VECTOR) }, label = { Text("+벡터") })
                            AssistChip(onClick = viewModel::addOneTapColoringLayer, label = { Text("채색 레이어") })
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 520.dp)) {
                            items(canvasState.layers.reversed(), key = { it.id }) { layer ->
                                LayerRow(
                                    layer = layer,
                                    isActive = canvasState.activeLayerId == layer.id,
                                    isTop = canvasState.layers.lastOrNull()?.id == layer.id,
                                    isBottom = canvasState.layers.firstOrNull()?.id == layer.id,
                                    advanced = ui.studioMode == StudioMode.ADVANCED,
                                    viewModel = viewModel,
                                )
                            }
                        }
                    }
                }
            }

            if (ui.showTimelapsePanel) {
                Surface(
                    tonalElevation = 6.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(panelAlignment)
                        .padding(12.dp)
                        .width(300.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("타임랩스 녹화 · MP4 내보내기", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "상태: ${ui.timelapseState.labelKo} · 편집 명령 ${canvasState.commandCount}건\n참고/비공개 레이어·UI는 자동 제외 (무워터마크)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (ui.timelapseState == TimelapseRecordingState.ENCODING) {
                            LinearProgressIndicator(
                                progress = { ui.timelapseProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("인코딩 진행률: ${(ui.timelapseProgress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        }
                        TimelapseResolution.entries.forEach { res ->
                            FilterChip(
                                selected = ui.timelapseResolution == res,
                                onClick = { viewModel.selectTimelapseResolution(res) },
                                label = { Text(res.labelKo) },
                                enabled = ui.timelapseState != TimelapseRecordingState.ENCODING,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (ui.timelapseState != TimelapseRecordingState.RECORDING && ui.timelapseState != TimelapseRecordingState.PAUSED) {
                                Button(
                                    onClick = viewModel::startTimelapseRecording,
                                    enabled = ui.timelapseState != TimelapseRecordingState.ENCODING,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.FiberManualRecord, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("녹화 시작")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = viewModel::toggleTimelapsePause,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (ui.timelapseState == TimelapseRecordingState.PAUSED) "재개" else "일시정지")
                                }
                            }
                            if (ui.timelapseState == TimelapseRecordingState.RECORDING ||
                                ui.timelapseState == TimelapseRecordingState.PAUSED ||
                                ui.timelapseState == TimelapseRecordingState.ENCODING
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::cancelTimelapseRecording,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("취소")
                                }
                            }
                        }
                        Button(
                            onClick = { viewModel.stopAndExportTimelapseMp4() },
                            enabled = ui.timelapseState != TimelapseRecordingState.ENCODING,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("녹화 종료 및 MP4 갤러리 저장")
                        }
                        ui.lastExportedMp4?.let { mp4 ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                GalleryMediaStoreExporter.createViewIntent(mp4.uri, "video/mp4"),
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("영상 재생")
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                GalleryMediaStoreExporter.createShareIntent(mp4.uri, "video/mp4", "타임랩스 MP4 공유"),
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("공유")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryWorkspaceContent(
    activeProjects: List<Project>,
    trashedProjects: List<Project>,
    currentProjectId: String,
    onCreateProject: (String, ProjectType, Int, Int) -> Unit,
    onOpenProject: (Project) -> Unit,
    onRenameProject: (Project, String) -> Unit,
    onTrash: (String) -> Unit,
    onRestore: (String) -> Unit,
) {
    var newTitle by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteConfirmTarget by remember { mutableStateOf<Project?>(null) }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA) }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("작품 이름 변경") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("새 이름") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameProject(target, renameInput)
                    renameTarget = null
                }) { Text("변경") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("취소") }
            },
        )
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("작품 삭제 확인") },
            text = { Text("'${target.name}' 작품을 휴지통으로 이동하시겠습니까? (30일간 복원 가능)") },
            confirmButton = {
                TextButton(onClick = {
                    onTrash(target.id)
                    deleteConfirmTarget = null
                }) { Text("휴지통으로 이동") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) { Text("취소") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            NewCanvasSection(
                title = newTitle,
                onTitleChange = { newTitle = it },
                onCreate = { type, w, h ->
                    onCreateProject(newTitle, type, w, h)
                    newTitle = ""
                },
            )
        }
        item { Text("저장된 내 작품 (${activeProjects.size}) · 탭하여 열기", style = MaterialTheme.typography.titleMedium) }
        items(activeProjects, key = { it.id }) { proj ->
            val thumbBitmap = remember(proj.thumbnailPath, proj.updatedAtMs) {
                proj.thumbnailPath?.let { path ->
                    val f = File(path)
                    if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
                }
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenProject(proj) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (thumbBitmap != null) {
                            Image(
                                bitmap = thumbBitmap.asImageBitmap(),
                                contentDescription = "${proj.name} 썸네일",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column {
                            Text(
                                text = if (proj.id == currentProjectId) "${proj.name} (편집 중)" else proj.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (proj.id == currentProjectId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text("${proj.type.name} · ${proj.widthPx}×${proj.heightPx}", style = MaterialTheme.typography.bodySmall)
                            Text("수정: ${dateFmt.format(Date(proj.updatedAtMs))}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row {
                        IconButton(onClick = {
                            renameInput = proj.name
                            renameTarget = proj
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = "이름 변경")
                        }
                        IconButton(onClick = { deleteConfirmTarget = proj }) {
                            Icon(Icons.Filled.Delete, contentDescription = "휴지통으로 이동")
                        }
                    }
                }
            }
        }
        if (trashedProjects.isNotEmpty()) {
            item { Text("휴지통 (30일 보관 · ${trashedProjects.size})", style = MaterialTheme.typography.titleMedium) }
            items(trashedProjects, key = { it.id }) { proj ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(proj.name, style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { onRestore(proj.id) }) {
                            Icon(Icons.Filled.Restore, contentDescription = "복원")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebtoonWorkspaceContent(
    ui: StudioUiState,
    viewModel: StudioViewModel,
    canvasWidth: Int,
    canvasHeight: Int,
) {
    var bubbleText by remember { mutableStateOf("") }
    var bubbleStyle by remember { mutableStateOf(com.pashkite.artium.core.drawing.media.SpeechBubbleStyle.ELLIPSE) }
    var bubblePanel by remember { mutableStateOf(0) }
    var panelHeight by remember { mutableStateOf(480f) }
    var gutter by remember { mutableStateOf(32f) }
    var sliceHeight by remember { mutableStateOf(1280f) }
    val doc = ui.webtoonDoc
    val tall = canvasHeight >= canvasWidth * 2

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("웹툰 세로 스크롤 (UI20)", style = MaterialTheme.typography.titleMedium)
            Text(
                "현재 캔버스 ${canvasWidth}×${canvasHeight}px. 컷과 말풍선을 배치한 뒤 '캔버스에 넣기'를 누르면 맨 위 레이어로 들어가고, 그 아래 레이어에 그리면 됩니다.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (!tall) {
                Text(
                    "세로로 긴 캔버스가 아닙니다. 작품함 → 새 작품 → '웹툰 세로컷 (800×6400)'으로 만들면 편합니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            Text("컷 나누기", style = MaterialTheme.typography.titleSmall)
            Text("새 컷 높이 ${panelHeight.roundToInt()} px · 컷 사이 간격 ${gutter.roundToInt()} px", style = MaterialTheme.typography.labelSmall)
            Slider(value = panelHeight, onValueChange = { panelHeight = it }, valueRange = 160f..1600f)
            Slider(value = gutter, onValueChange = { gutter = it }, valueRange = 0f..400f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.addWebtoonPanel(null, panelHeight, gutter) }) { Text("+ 컷") }
                OutlinedButton(onClick = { viewModel.addWebtoonPanel(ScreentonePattern.DOT_GRID, panelHeight, gutter) }) { Text("+ 망점 톤 컷") }
            }
        }
        itemsIndexed(doc.panels, key = { _, p -> p.id }) { idx, panel ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "컷 ${idx + 1}: y ${panel.bounds.top.toInt()}~${panel.bounds.bottom.toInt()}" + (panel.screentone?.let { " · 톤" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.deleteWebtoonPanel(panel.id) }) { Text("삭제") }
            }
        }
        item {
            Text("말풍선", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = bubbleText,
                onValueChange = { bubbleText = it },
                label = { Text("대사") },
                modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val styles = listOf(
                    com.pashkite.artium.core.drawing.media.SpeechBubbleStyle.ELLIPSE to "말",
                    com.pashkite.artium.core.drawing.media.SpeechBubbleStyle.SHOUT_SPIKY to "외침",
                    com.pashkite.artium.core.drawing.media.SpeechBubbleStyle.THOUGHT_CLOUD to "생각",
                )
                items(styles, key = { it.first.name }) { (st, label) ->
                    FilterChip(selected = bubbleStyle == st, onClick = { bubbleStyle = st }, label = { Text(label) })
                }
            }
            if (doc.panels.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(doc.panels.size) { i ->
                        FilterChip(selected = bubblePanel == i, onClick = { bubblePanel = i }, label = { Text("컷 ${i + 1}") })
                    }
                }
            }
            Button(onClick = {
                viewModel.addSpeechBubble(bubbleText, bubbleStyle, bubblePanel.coerceIn(0, (doc.panels.size - 1).coerceAtLeast(0)))
                bubbleText = ""
            }) { Text("말풍선 추가") }
        }
        itemsIndexed(doc.bubbles, key = { _, b -> b.id }) { _, b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("\"${b.textKo.take(20)}\" · y ${b.bounds.top.toInt()}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { viewModel.deleteSpeechBubble(b.id) }) { Text("삭제") }
            }
        }
        item {
            Button(onClick = viewModel::applyWebtoonToCanvas, modifier = Modifier.fillMaxWidth()) { Text("컷·말풍선을 캔버스에 넣기") }
        }
        item {
            Text("내보내기", style = MaterialTheme.typography.titleSmall)
            Text("${sliceHeight.roundToInt()} px 단위로 잘라 갤러리에 저장 (약 ${(canvasHeight / sliceHeight).let { kotlin.math.ceil(it).toInt() }}장)", style = MaterialTheme.typography.labelSmall)
            Slider(value = sliceHeight, onValueChange = { sliceHeight = it }, valueRange = 400f..4000f)
            OutlinedButton(onClick = { viewModel.exportWebtoonSlices(sliceHeight.roundToInt()) }) { Text("잘라서 갤러리에 저장") }
        }
    }
}

@Composable
private fun AnimationWorkspaceContent(
    viewModel: StudioViewModel,
    frameCount: Int,
    currentIndex: Int,
    fps: Int,
    onionSkin: Boolean,
) {
    val animState by viewModel.animationController.state.collectAsState()
    var playing by remember { mutableStateOf(false) }
    var playIndex by remember { mutableStateOf(0) }
    LaunchedEffect(playing, fps, frameCount) {
        while (playing && frameCount > 0) {
            kotlinx.coroutines.delay(1000L / fps.coerceAtLeast(1))
            playIndex = (playIndex + 1) % frameCount
        }
    }
    val shownIndex = if (playing) playIndex.coerceIn(0, frameCount - 1) else currentIndex
    val preview = remember(animState, shownIndex, playing) {
        if (playing) animState.frames.getOrNull(shownIndex)?.bitmap else viewModel.animationController.renderCurrentWithOnionSkin()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("프레임 애니메이션 (타임랩스와 별개)", style = MaterialTheme.typography.titleMedium)
            Text(
                "드로잉 탭에서 그린 뒤 '캔버스 → 이 프레임'으로 담고, 다음 프레임을 만든 뒤 '이 프레임 → 캔버스 참고'로 이전 그림을 깔고 따라 그리세요.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            preview?.let { bmp ->
                Box(Modifier.fillMaxWidth().background(Color.White)) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "프레임 미리보기",
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                    )
                }
            }
            Text(
                if (playing) "재생 중: ${shownIndex + 1} / $frameCount · ${fps}fps" else "프레임 ${currentIndex + 1} / $frameCount · ${fps}fps",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { playIndex = currentIndex; playing = !playing }) { Text(if (playing) "정지" else "재생") }
                OutlinedButton(onClick = { viewModel.exportAnimation(asGif = true) }) { Text("GIF 저장") }
                OutlinedButton(onClick = { viewModel.exportAnimation(asGif = false) }) { Text("MP4 저장") }
            }
        }
        item {
            Text("캔버스와 주고받기", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::captureCanvasToFrame) { Text("캔버스 → 이 프레임") }
                OutlinedButton(onClick = { viewModel.frameToCanvas(asReference = true) }) { Text("이 프레임 → 캔버스 참고") }
            }
            OutlinedButton(onClick = { viewModel.frameToCanvas(asReference = false) }) { Text("이 프레임 → 캔버스 레이어(편집용)") }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.animationController.addFrame() }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("프레임 추가")
                }
                OutlinedButton(onClick = { viewModel.animationController.duplicateCurrentFrame() }) { Text("복제") }
                OutlinedButton(onClick = { viewModel.animationController.deleteFrame(currentIndex) }) { Text("삭제") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("어니언 스킨 (앞뒤 프레임 비침)")
                Switch(checked = onionSkin, onCheckedChange = viewModel.animationController::setOnionSkin)
            }
            Text("재생 속도: ${fps}fps")
            Slider(
                value = fps.toFloat(),
                onValueChange = { viewModel.animationController.setFps(it.toInt()) },
                valueRange = 1f..24f,
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(frameCount) { idx ->
                    FilterChip(
                        selected = idx == currentIndex,
                        onClick = { playing = false; viewModel.animationController.selectFrame(idx) },
                        label = { Text("F${idx + 1}") },
                    )
                }
            }
        }
    }
}

@Composable
private fun NewCanvasSection(
    title: String,
    onTitleChange: (String) -> Unit,
    onCreate: (ProjectType, Int, Int) -> Unit,
) {
    var selectedPresetId by remember { mutableStateOf<String?>(CanvasSizePresets.DEFAULT.id) }
    var widthText by remember { mutableStateOf(CanvasSizePresets.DEFAULT.widthPx.toString()) }
    var heightText by remember { mutableStateOf(CanvasSizePresets.DEFAULT.heightPx.toString()) }
    val preset = CanvasSizePresets.ALL.firstOrNull { it.id == selectedPresetId }
    val validation = CanvasSizeValidator.validate(widthText, heightText)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("새 작품 만들기", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text("작품 제목") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Text("캔버스 크기", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CanvasSizePresets.ALL, key = { it.id }) { p ->
                FilterChip(
                    selected = selectedPresetId == p.id,
                    onClick = {
                        selectedPresetId = p.id
                        widthText = p.widthPx.toString()
                        heightText = p.heightPx.toString()
                    },
                    label = { Text("${p.labelKo} ${p.widthPx}×${p.heightPx}") },
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = widthText,
                onValueChange = { v ->
                    widthText = v.filter(Char::isDigit).take(5)
                    selectedPresetId = null
                },
                label = { Text("가로 px") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("canvas_width_input"),
            )
            Text("×")
            OutlinedTextField(
                value = heightText,
                onValueChange = { v ->
                    heightText = v.filter(Char::isDigit).take(5)
                    selectedPresetId = null
                },
                label = { Text("세로 px") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("canvas_height_input"),
            )
            TextButton(onClick = {
                val w = widthText
                widthText = heightText
                heightText = w
                selectedPresetId = null
            }) { Text("가로↔세로") }
        }
        when (validation) {
            is CanvasSizeValidator.Result.Invalid ->
                Text(validation.reasonKo, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            is CanvasSizeValidator.Result.Valid -> {
                Text(
                    "${validation.widthPx}×${validation.heightPx}px · 레이어 1개당 약 ${validation.layerMemoryMb}MB" +
                        if (preset == null) " · 사용자 지정" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                validation.warningKo?.let {
                    Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(
            enabled = validation is CanvasSizeValidator.Result.Valid,
            onClick = {
                (validation as? CanvasSizeValidator.Result.Valid)?.let { v ->
                    onCreate(preset?.type ?: ProjectType.FREE_DRAWING, v.widthPx, v.heightPx)
                }
            },
            modifier = Modifier.testTag("create_canvas_button"),
        ) { Text("이 크기로 새 작품 만들기") }
    }
}

/**
 * Zoom / rotate / mirror controls over the canvas. Two-finger pinch and twist do the same; this bar
 * shows the current state and offers exact resets.
 */
@Composable
private fun CanvasNavigationBar(view: CanvasViewState, modifier: Modifier = Modifier) {
    val vp = view.viewport
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = { view.zoomBy(1f / 1.25f) }) { Icon(Icons.Filled.ZoomOut, contentDescription = "축소") }
            TextButton(onClick = view::zoomToActualPixels) {
                Text("${(vp.scale * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = { view.zoomBy(1.25f) }) { Icon(Icons.Filled.ZoomIn, contentDescription = "확대") }
            IconButton(onClick = view::fitToScreen) { Icon(Icons.Filled.FitScreen, contentDescription = "화면에 맞추기") }
            IconButton(onClick = { view.rotateBy(-15f) }) { Icon(Icons.Filled.RotateLeft, contentDescription = "왼쪽으로 15도 회전") }
            TextButton(onClick = view::resetRotation) {
                Text("${vp.rotationDegrees.roundToInt()}°", style = MaterialTheme.typography.labelMedium)
            }
            IconButton(onClick = { view.rotateBy(15f) }) { Icon(Icons.Filled.RotateRight, contentDescription = "오른쪽으로 15도 회전") }
            IconButton(onClick = view::toggleMirror) {
                Icon(
                    Icons.Filled.Flip,
                    contentDescription = if (vp.mirrored) "좌우 반전 보기 끄기" else "좌우 반전 보기",
                    tint = if (vp.mirrored) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** One row of the layer panel; the selected layer shows its opacity and actions. */
@Composable
private fun LayerRow(
    layer: com.pashkite.artium.core.drawing.layer.DrawingLayer,
    isActive: Boolean,
    isTop: Boolean,
    isBottom: Boolean,
    advanced: Boolean,
    viewModel: StudioViewModel,
) {
    var renaming by remember(layer.id) { mutableStateOf(false) }
    var confirmDelete by remember(layer.id) { mutableStateOf(false) }
    // Opacity follows the finger locally and is committed once on release (one undo step).
    var opacityDraft by remember(layer.id, layer.props.opacity) { mutableStateOf(layer.props.opacity) }
    val typeKo = when (layer.type) {
        LayerType.RASTER -> "래스터"
        LayerType.VECTOR -> "벡터"
        LayerType.REFERENCE -> "참고"
        LayerType.TEXT -> "텍스트"
        LayerType.GROUP -> "그룹"
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { viewModel.drawingController.selectLayer(layer.id) },
        colors = if (isActive) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(layer.props.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(
                        "$typeKo · ${(layer.props.opacity * 100).roundToInt()}% · ${blendLabelKo(layer.props.blendMode)}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                IconButton(onClick = { viewModel.toggleLayerVisibility(layer.id) }) {
                    Icon(
                        if (layer.props.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (layer.props.visible) "레이어 숨기기" else "레이어 보이기",
                    )
                }
            }
            if (isActive) {
                Text("불투명도 ${(opacityDraft * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = opacityDraft,
                    onValueChange = { opacityDraft = it },
                    onValueChangeFinished = { viewModel.setLayerOpacity(layer.id, opacityDraft) },
                    valueRange = 0f..1f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.moveLayer(layer.id, +1) }, enabled = !isTop) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "레이어 위로")
                    }
                    IconButton(onClick = { viewModel.moveLayer(layer.id, -1) }, enabled = !isBottom) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "레이어 아래로")
                    }
                    IconButton(onClick = { viewModel.duplicateLayer(layer.id) }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "레이어 복제")
                    }
                    IconButton(onClick = { viewModel.mergeLayerDown(layer.id) }, enabled = !isBottom) {
                        Icon(Icons.Filled.MergeType, contentDescription = "아래 레이어와 병합")
                    }
                    IconButton(onClick = { renaming = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "레이어 이름 변경")
                    }
                    IconButton(onClick = { viewModel.clearLayer(layer.id) }) {
                        Icon(Icons.Filled.LayersClear, contentDescription = "레이어 비우기")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "레이어 삭제")
                    }
                }
                if (advanced) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(BlendModeType.entries, key = { it.name }) { mode ->
                            FilterChip(
                                selected = layer.props.blendMode == mode,
                                onClick = { viewModel.setLayerBlendMode(layer.id, mode) },
                                label = { Text(blendLabelKo(mode)) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = layer.props.alphaLock,
                            onClick = { viewModel.toggleLayerAlphaLock(layer.id) },
                            label = { Text("알파잠금") },
                        )
                        FilterChip(
                            selected = layer.props.clippingMask,
                            onClick = { viewModel.toggleLayerClipping(layer.id) },
                            label = { Text("클리핑") },
                        )
                    }
                }
            }
        }
    }

    if (renaming) {
        var name by remember(layer.id) { mutableStateOf(layer.props.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("레이어 이름 변경") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameLayer(layer.id, name)
                    renaming = false
                }) { Text("변경") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("취소") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("레이어 삭제") },
            text = { Text("'${layer.props.name}' 레이어를 삭제할까요? 실행 취소로 되돌릴 수 있습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteLayer(layer.id)
                    confirmDelete = false
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

private fun blendLabelKo(mode: BlendModeType): String = when (mode) {
    BlendModeType.NORMAL -> "표준"
    BlendModeType.MULTIPLY -> "곱하기"
    BlendModeType.SCREEN -> "스크린"
    BlendModeType.OVERLAY -> "오버레이"
    BlendModeType.ADD -> "더하기"
}

/** Advanced settings of the selected brush, recorded into each stroke so strokes re-render the same. */
@Composable
private fun BrushSettingsSection(brush: com.pashkite.artium.core.drawing.brush.BrushPreset, viewModel: StudioViewModel) {
    var expanded by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "브러시 세부 설정 접기" else "브러시 세부 설정 (${brush.nameKo})")
        }
        if (expanded) {
            Text("간격: ${(brush.spacingRatio * 100).roundToInt()}% (작을수록 매끈)", style = MaterialTheme.typography.labelSmall)
            Slider(
                value = brush.spacingRatio,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(spacingRatio = v) } },
                valueRange = 0.08f..0.5f,
            )
            Text("필압 → 굵기: ${(brush.pressureSizeInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(
                value = brush.pressureSizeInfluence,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(pressureSizeInfluence = v) } },
                valueRange = 0f..1f,
            )
            Text("필압 → 농도: ${(brush.pressureOpacityInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(
                value = brush.pressureOpacityInfluence,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(pressureOpacityInfluence = v) } },
                valueRange = 0f..1f,
            )
            val curveKo = when {
                brush.pressureGamma < 0.85f -> "부드럽게 (약한 힘에도 진하게)"
                brush.pressureGamma > 1.15f -> "단단하게 (세게 눌러야 진하게)"
                else -> "보통"
            }
            Text("필압 곡선: $curveKo", style = MaterialTheme.typography.labelSmall)
            Slider(
                value = brush.pressureGamma,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(pressureGamma = v) } },
                valueRange = 0.4f..2.5f,
            )
            if (brush.tiltSupported) {
                Text("기울기 → 굵기: ${(brush.tiltWidthInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = brush.tiltWidthInfluence,
                    onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(tiltWidthInfluence = v) } },
                    valueRange = 0f..1f,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = saveName,
                    onValueChange = { saveName = it.take(30) },
                    singleLine = true,
                    label = { Text("새 브러시 이름") },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    viewModel.saveSelectedBrushAsCustom(saveName)
                    saveName = ""
                }) { Text("내 브러시로 저장") }
                TextButton(onClick = viewModel::resetSelectedBrush) { Text("원래대로") }
            }
        }
    }
}

@Composable
private fun ToolButton(ui: StudioUiState, viewModel: StudioViewModel, tool: StudioTool, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    IconButton(onClick = { viewModel.selectTool(tool) }) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (ui.activeTool == tool) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Gradient / shape options shown while those tools are active. */
@Composable
private fun ToolOptionsBar(ui: StudioUiState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), tonalElevation = 4.dp) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ui.activeTool == StudioTool.GRADIENT) {
                FilterChip(selected = !ui.gradientRadial, onClick = { viewModel.setGradientOptions(false, ui.gradientToTransparent) }, label = { Text("선형") })
                FilterChip(selected = ui.gradientRadial, onClick = { viewModel.setGradientOptions(true, ui.gradientToTransparent) }, label = { Text("원형") })
                FilterChip(selected = ui.gradientToTransparent, onClick = { viewModel.setGradientOptions(ui.gradientRadial, true) }, label = { Text("→ 투명") })
                FilterChip(selected = !ui.gradientToTransparent, onClick = { viewModel.setGradientOptions(ui.gradientRadial, false) }, label = { Text("→ 최근 색") })
                Text("끌어서 방향 지정", style = MaterialTheme.typography.labelSmall)
            } else if (ui.activeTool == StudioTool.RULER) {
                val kinds = listOf(
                    com.pashkite.artium.core.drawing.assist.RulerKind.STRAIGHT to "직선 자",
                    com.pashkite.artium.core.drawing.assist.RulerKind.PARALLEL to "평행선 자",
                    com.pashkite.artium.core.drawing.assist.RulerKind.ELLIPSE to "타원 자",
                )
                kinds.forEach { (k, label) ->
                    FilterChip(selected = ui.rulerKind == k, onClick = { viewModel.setRulerKind(k) }, label = { Text(label) })
                }
                TextButton(onClick = viewModel::clearRuler) { Text("자 끄기") }
                Text("끌어서 자 놓기", style = MaterialTheme.typography.labelSmall)
            } else {
                ShapeKind.entries.forEach { k ->
                    FilterChip(selected = ui.shapeKind == k, onClick = { viewModel.setShapeOptions(k, ui.shapeFilled) }, label = { Text(k.labelKo) })
                }
                FilterChip(selected = ui.shapeFilled, onClick = { viewModel.setShapeOptions(ui.shapeKind, !ui.shapeFilled) }, label = { Text("채우기") })
            }
        }
    }
}

/** Scale / rotate / flip controls while moving; one-finger drag on the canvas moves. */
@Composable
private fun TransformBar(t: TransformSession, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.width(420.dp), shape = RoundedCornerShape(14.dp), tonalElevation = 6.dp) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (t.selection.size >= 3) "선택 영역 이동·변형 — 캔버스를 끌어 이동" else "레이어 전체 이동·변형 — 캔버스를 끌어 이동",
                style = MaterialTheme.typography.labelLarge,
            )
            Text("크기 ${(t.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = t.scale, onValueChange = { v -> viewModel.updateTransform { it.copy(scale = v) } }, valueRange = 0.1f..4f)
            Text("회전 ${t.rotationDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall)
            Slider(value = t.rotationDeg, onValueChange = { v -> viewModel.updateTransform { it.copy(rotationDeg = v) } }, valueRange = -180f..180f)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = t.flipH, onClick = { viewModel.updateTransform { it.copy(flipH = !it.flipH) } }, label = { Text("좌우 뒤집기") })
                FilterChip(selected = t.flipV, onClick = { viewModel.updateTransform { it.copy(flipV = !it.flipV) } }, label = { Text("상하 뒤집기") })
                Spacer(Modifier.weight(1f))
                TextButton(onClick = viewModel::cancelTransform) { Text("취소") }
                Button(onClick = viewModel::applyTransform) { Text("적용") }
            }
        }
    }
}

@Composable
private fun TextEntryDialog(viewModel: StudioViewModel) {
    var text by remember { mutableStateOf("") }
    var size by remember { mutableStateOf(48f) }
    var bold by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = viewModel::cancelText,
        title = { Text("텍스트 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, label = { Text("내용") }, minLines = 2)
                Text("글자 크기 ${size.roundToInt()} px", style = MaterialTheme.typography.labelSmall)
                Slider(value = size, onValueChange = { size = it }, valueRange = 12f..240f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("굵게")
                    Switch(checked = bold, onCheckedChange = { bold = it })
                }
                Text("새 텍스트 레이어로 추가되며, 현재 브러시 색을 씁니다.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = { viewModel.commitText(text, size, bold) }) { Text("추가") } },
        dismissButton = { TextButton(onClick = viewModel::cancelText) { Text("취소") } },
    )
}

/** Selection actions, filters, picture import, guides and layered PSD export. */
@Composable
private fun EditPanel(ui: StudioUiState, viewModel: StudioViewModel, guides: com.pashkite.artium.core.drawing.assist.GuideSettings, modifier: Modifier = Modifier) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importImage(uri, asReference = false)
    }
    val pickReference = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importImage(uri, asReference = true)
    }
    val exportPsd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/vnd.adobe.photoshop")) { uri ->
        if (uri != null) viewModel.exportLayeredPsd(uri)
    }
    var filter by remember { mutableStateOf(LayerFilterType.GAUSSIAN_BLUR) }
    var amount by remember { mutableStateOf(4f) }
    val hasSelection = ui.selection.size >= 3

    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
        Column(
            Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("선택 영역", style = MaterialTheme.typography.titleMedium)
            Text(
                if (hasSelection) "선택 영역이 있습니다. 필터·그라데이션·이동은 선택 영역에만 적용됩니다." else "올가미 도구로 캔버스를 둘러 그리면 선택됩니다.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = viewModel::selectAll) { Text("전체") }
                OutlinedButton(onClick = viewModel::clearSelection, enabled = hasSelection) { Text("해제") }
                OutlinedButton(onClick = viewModel::fillSelection, enabled = hasSelection) { Text("채우기") }
            }
            OutlinedButton(onClick = { viewModel.applyFilter(LayerFilterType.CLEAR, 0f) }, enabled = hasSelection) { Text("선택 영역 지우기") }

            Text("필터 (현재 레이어)", style = MaterialTheme.typography.titleMedium)
            val filters = listOf(
                LayerFilterType.GAUSSIAN_BLUR to "흐림",
                LayerFilterType.SHARPEN to "선명하게",
                LayerFilterType.NOISE to "노이즈",
                LayerFilterType.MOSAIC to "모자이크",
                LayerFilterType.GRAYSCALE to "흑백",
                LayerFilterType.INVERT to "색 반전",
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(filters, key = { it.first.name }) { (f, label) ->
                    FilterChip(selected = filter == f, onClick = {
                        filter = f
                        amount = when (f) {
                            LayerFilterType.GAUSSIAN_BLUR -> 4f
                            LayerFilterType.SHARPEN -> 1f
                            LayerFilterType.NOISE -> 0.3f
                            LayerFilterType.MOSAIC -> 16f
                            else -> 0f
                        }
                    }, label = { Text(label) })
                }
            }
            when (filter) {
                LayerFilterType.GAUSSIAN_BLUR -> {
                    Text("반경 ${"%.1f".format(amount)} px", style = MaterialTheme.typography.labelSmall)
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.5f..40f)
                }
                LayerFilterType.SHARPEN -> {
                    Text("강도 ${"%.1f".format(amount)}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.2f..3f)
                }
                LayerFilterType.NOISE -> {
                    Text("양 ${(amount * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.02f..1f)
                }
                LayerFilterType.MOSAIC -> {
                    Text("칸 크기 ${amount.roundToInt()} px", style = MaterialTheme.typography.labelSmall)
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 2f..128f)
                }
                else -> Unit
            }
            Button(onClick = { viewModel.applyFilter(filter, amount) }) { Text(if (hasSelection) "선택 영역에 적용" else "레이어에 적용") }

            Text("이미지 불러오기", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("새 레이어로") }
                OutlinedButton(onClick = { pickReference.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("참고 레이어로") }
            }
            Text("참고 레이어는 내보내기·타임랩스에 들어가지 않습니다.", style = MaterialTheme.typography.labelSmall)
            val pickWindow = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) viewModel.openReferenceWindow(uri)
            }
            Text("참고 창 (캔버스 위에 띄우는 그림)", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { pickWindow.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("사진 띄우기") }
                OutlinedButton(onClick = { viewModel.useMannequinPose(asLayer = false) }) { Text("3D 자세 띄우기") }
            }
            OutlinedButton(onClick = { viewModel.useMannequinPose(asLayer = true) }) { Text("3D 자세를 참고 레이어로 깔기") }

            Text("가이드", style = MaterialTheme.typography.titleMedium)
            Text("격자", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(com.pashkite.artium.core.drawing.assist.GridMode.entries, key = { it.name }) { g ->
                    FilterChip(selected = guides.gridMode == g, onClick = { viewModel.updateGuides { it.copy(gridMode = g) } }, label = { Text(gridLabelKo(g)) })
                }
            }
            if (guides.gridMode == com.pashkite.artium.core.drawing.assist.GridMode.SQUARE || guides.gridMode == com.pashkite.artium.core.drawing.assist.GridMode.ISOMETRIC) {
                Text("간격 ${guides.gridSpacingPx.roundToInt()} px", style = MaterialTheme.typography.labelSmall)
                Slider(value = guides.gridSpacingPx, onValueChange = { v -> viewModel.updateGuides { it.copy(gridSpacingPx = v) } }, valueRange = 16f..256f)
            }
            Text("대칭", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(com.pashkite.artium.core.drawing.assist.SymmetryMode.entries, key = { it.name }) { m ->
                    FilterChip(selected = guides.symmetryMode == m, onClick = { viewModel.setSymmetry(m) }, label = { Text(symmetryLabelKo(m)) })
                }
            }
            Text("원근 (선이 소실점 방향으로 맞춰짐)", style = MaterialTheme.typography.labelLarge)
            val vpCount = if (guides.perspective.enabled) guides.perspective.vanishingPoints.size else 0
            var horizon by remember { mutableStateOf(0.45f) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = vpCount == 0, onClick = { viewModel.setPerspective(0, horizon) }, label = { Text("끔") })
                FilterChip(selected = vpCount == 1, onClick = { viewModel.setPerspective(1, horizon) }, label = { Text("1점") })
                FilterChip(selected = vpCount == 2, onClick = { viewModel.setPerspective(2, horizon) }, label = { Text("2점") })
            }
            if (vpCount > 0) {
                Text("지평선 높이 ${(horizon * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(value = horizon, onValueChange = { horizon = it }, onValueChangeFinished = { viewModel.setPerspective(vpCount, horizon) }, valueRange = 0.05f..0.95f)
            }

            Text("레이어 유지 내보내기", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { exportPsd.launch("artium_layers.psd") }) { Text("PSD로 내보내기 (레이어 유지)") }
            val importPsd = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) viewModel.importLayeredPsd(uri)
            }
            OutlinedButton(onClick = { importPsd.launch(arrayOf("image/vnd.adobe.photoshop", "application/x-photoshop", "application/octet-stream")) }) {
                Text("PSD 불러오기 (레이어 유지)")
            }
            Text("레이어 이름·불투명도·블렌드·표시·클리핑을 유지합니다. 벡터·텍스트는 픽셀로 저장됩니다.", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun gridLabelKo(g: com.pashkite.artium.core.drawing.assist.GridMode) = when (g) {
    com.pashkite.artium.core.drawing.assist.GridMode.NONE -> "끔"
    com.pashkite.artium.core.drawing.assist.GridMode.SQUARE -> "사각"
    com.pashkite.artium.core.drawing.assist.GridMode.ISOMETRIC -> "등각"
    com.pashkite.artium.core.drawing.assist.GridMode.RULE_OF_THIRDS -> "3분할"
}

private fun symmetryLabelKo(m: com.pashkite.artium.core.drawing.assist.SymmetryMode) = when (m) {
    com.pashkite.artium.core.drawing.assist.SymmetryMode.NONE -> "끔"
    com.pashkite.artium.core.drawing.assist.SymmetryMode.VERTICAL -> "좌우"
    com.pashkite.artium.core.drawing.assist.SymmetryMode.HORIZONTAL -> "상하"
    com.pashkite.artium.core.drawing.assist.SymmetryMode.QUADRANT -> "4분할"
    com.pashkite.artium.core.drawing.assist.SymmetryMode.RADIAL_6 -> "방사 6"
    com.pashkite.artium.core.drawing.assist.SymmetryMode.RADIAL_8 -> "방사 8"
}

/**
 * Floating reference picture over the canvas: drag the title bar to move, buttons to resize or
 * flip it. It is only a view; nothing is added to the artwork.
 */
@Composable
private fun ReferenceWindow(
    image: android.graphics.Bitmap,
    geometry: Triple<Float, Float, Float>,
    onGeometryChanged: (Float, Float, Float) -> Unit,
    onClose: () -> Unit,
) {
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset(geometry.first, geometry.second)) }
    var widthDp by remember { mutableStateOf(geometry.third) }
    var flipped by remember { mutableStateOf(false) }
    val aspect = image.height.toFloat() / image.width.coerceAtLeast(1)
    Surface(
        modifier = Modifier
            .offset { androidx.compose.ui.unit.IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .width(widthDp.dp),
        shape = RoundedCornerShape(10.dp),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures(onDragEnd = { onGeometryChanged(offset.x, offset.y, widthDp) }) { change, drag ->
                            change.consume()
                            offset += drag
                        }
                    }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("참고", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f).padding(start = 6.dp))
                TextButton(onClick = {
                    widthDp = (widthDp - 60f).coerceAtLeast(140f)
                    onGeometryChanged(offset.x, offset.y, widthDp)
                }) { Text("−") }
                TextButton(onClick = {
                    widthDp = (widthDp + 60f).coerceAtMost(720f)
                    onGeometryChanged(offset.x, offset.y, widthDp)
                }) { Text("+") }
                TextButton(onClick = { flipped = !flipped }) { Text("반전") }
                TextButton(onClick = onClose) { Text("닫기") }
            }
            androidx.compose.foundation.Image(
                bitmap = image.asImageBitmap(),
                contentDescription = "참고 그림",
                modifier = Modifier
                    .fillMaxWidth()
                    .height((widthDp * aspect).dp)
                    .graphicsLayer { scaleX = if (flipped) -1f else 1f },
            )
        }
    }
}
