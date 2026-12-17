package com.pashkite.artium.feature.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerFilterType
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.AutoAwesome
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.HorizontalDivider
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
import com.pashkite.artium.core.model.StylusToolType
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
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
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

    MaterialTheme(colorScheme = StudioDarkColors) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                onCreateProject = { name, type, w, h, dpi -> viewModel.createNewProjectEntry(name, type, w, h, dpi) },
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
    val psdPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            viewModel.importPsd(uri, name)
        }
    }

    val projects by viewModel.activeProjects.collectAsState()
    val projectDpi = projects.firstOrNull { it.id == canvasState.projectId }?.dpi
    MaterialTheme(colorScheme = StudioDarkColors) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    // Tablet landscape: CLIP STUDIO-style fixed palettes. Narrow screens keep the floating panels.
    val wide = maxWidth >= 900.dp
    Column(modifier = Modifier.fillMaxSize()) {
        if (!ui.focusMode && wide) {
            StudioTopBar(ui, canvasState, projectDpi, viewModel)
        }
        if (!ui.focusMode && !wide) {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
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
                        IconButton(onClick = viewModel::toggleEditPanel) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "선택·필터·불러오기·가이드")
                        }
                        IconButton(onClick = viewModel::toggleTimelapsePanel) {
                            Icon(
                                Icons.Filled.Movie,
                                contentDescription = "타임랩스 녹화",
                                tint = if (ui.timelapseState == TimelapseRecordingState.RECORDING) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (ui.penDiagnosticsAvailable) {
                            IconButton(onClick = viewModel::toggleStylusDebugHud) {
                                Icon(
                                    Icons.Filled.BugReport,
                                    contentDescription = "펜 진단",
                                    tint = if (ui.showStylusDebugHud) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(onClick = viewModel::toggleFocusMode) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = "집중 모드")
                        }
                        val full = ui.mobileLayout == com.pashkite.artium.core.model.MobileStudioLayout.FULL
                        TextButton(onClick = {
                            viewModel.setMobileLayout(
                                if (full) com.pashkite.artium.core.model.MobileStudioLayout.SIMPLE else com.pashkite.artium.core.model.MobileStudioLayout.FULL,
                            )
                        }) { Text(if (full) "간단히" else "전체 도구") }
                    }
                }
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (wide && !ui.focusMode) {
            StudioToolStrip(ui, viewModel)
            SubToolPanel(ui, canvasState, viewModel)
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            StudioCanvasView(
                controller = viewModel.drawingController,
                activeTool = ui.activeTool,
                inputMode = ui.inputMode,
                sPenOnly = ui.sPenOnly,
                twoFingerUndoEnabled = ui.twoFingerUndoEnabled,
                threeFingerRedoEnabled = ui.threeFingerRedoEnabled,
                postCorrection = ui.strokePostCorrection,
                debugTelemetryEnabled = ui.penDiagnosticsAvailable && ui.showStylusDebugHud,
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
            ui.transform?.let { t ->
                TransformBar(t, viewModel, Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
            if (ui.activeTool == StudioTool.GRADIENT || ui.activeTool == StudioTool.SHAPE || ui.activeTool == StudioTool.RULER) {
                ToolOptionsBar(ui, viewModel, Modifier.align(Alignment.TopCenter).padding(10.dp))
            }
            ui.textDraftAt?.let { TextEntryDialog(viewModel) }

            // Pen diagnostics panel: debug builds, or release builds when the user turns it on in settings.
            if (ui.penDiagnosticsAvailable && ui.showStylusDebugHud) {
                PenDiagnosticsPanel(ui, canvasState.selectedBrush, Modifier.align(Alignment.TopStart).padding(12.dp))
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

            if (!ui.focusMode && !wide && ui.mobileLayout == com.pashkite.artium.core.model.MobileStudioLayout.SIMPLE) {
                val railAlignment = if (ui.handMode == HandMode.LEFT) Alignment.CenterEnd else Alignment.CenterStart
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(railAlignment)
                        .padding(8.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        EditingToolButtons(ui, viewModel)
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
                        modifier = Modifier
                            .heightIn(max = 640.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("작품 저장 및 내보내기", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "현재 작품: ${canvasState.projectName} (${canvasState.widthPx}×${canvasState.heightPx} · 레이어 ${canvasState.layers.size}개)\n자동 저장: 편집 후 3.5초 및 백그라운드 전환 시 자동 저장",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = {
                                viewModel.toggleFilePanel()
                                viewModel.selectWorkspaceTab(StudioWorkspaceTab.GALLERY)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("새 작품 만들기 (캔버스 크기 선택·직접 입력)")
                        }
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
                        HorizontalDivider()
                        Text("다른 앱과 주고받기 (PSD)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "레이어가 나뉜 PSD로 저장합니다. 클립 스튜디오, 포토샵, 이비스페인트, 인피니트 페인터에서 레이어 그대로 열 수 있습니다. " +
                                "저장 위치: 내 파일 > 다운로드 > Artium",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        val psdNotes = remember(canvasState.layers) { viewModel.psdExportNotes().notesKo }
                        psdNotes.forEach { note ->
                            Text("· $note", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = viewModel::exportPsdToDownloads,
                            enabled = !ui.psdBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ui.psdBusy) "PSD 처리 중..." else "PSD로 내보내기 (레이어 유지)")
                        }
                        ui.lastExportedPsd?.let { psd ->
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            GalleryMediaStoreExporter.createShareIntent(psd.uri, "image/vnd.adobe.photoshop", "PSD 보내기"),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("다른 앱으로 PSD 보내기")
                            }
                        }
                        OutlinedButton(
                            onClick = { psdPicker.launch(arrayOf("image/vnd.adobe.photoshop", "image/x-photoshop", "application/octet-stream", "*/*")) },
                            enabled = !ui.psdBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("PSD 불러오기 (새 작품으로)")
                        }
                        HorizontalDivider()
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
                BrushPickerWindow(
                    ui = ui,
                    canvas = canvasState,
                    viewModel = viewModel,
                    onClose = viewModel::toggleBrushPanel,
                    modifier = Modifier
                        .align(if (wide) Alignment.CenterStart else Alignment.BottomCenter)
                        .padding(12.dp)
                        .then(if (wide) Modifier.width(360.dp) else Modifier.fillMaxWidth())
                        .heightIn(max = 620.dp),
                )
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
                        modifier = Modifier.padding(12.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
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
                            text = "상태: ${ui.timelapseState.labelKo} · 편집 명령 ${canvasState.commandCount}건\n" +
                                "새 그림은 녹화가 자동으로 켜집니다. 영상 파일은 아래 'MP4 저장'을 눌러야 만들어지며, 갤러리의 Movies/Artium 폴더에 저장됩니다.\n" +
                                "참고/비공개 레이어·UI는 자동 제외 (무워터마크)",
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
                        // Playback speed for the saved video (owner request 2026-12-06).
                        val drawingMs = remember(canvasState.commandCount, ui.timelapseState) { viewModel.timelapseDrawingMs() }
                        Text(
                            "재생 속도 · 그린 시간 약 ${formatMinutesKo(drawingMs)} → 영상 약 " +
                                "${com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.durationSeconds(drawingMs, ui.timelapseSpeed)}초 (+끝 화면 1.5초)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                            com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.OPTIONS.forEach { speed ->
                                FilterChip(
                                    selected = ui.timelapseSpeed == speed,
                                    onClick = { viewModel.selectTimelapseSpeed(speed) },
                                    label = { Text(com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed.label(speed)) },
                                    enabled = ui.timelapseState != TimelapseRecordingState.ENCODING,
                                )
                            }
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
                            Text("MP4 저장 (갤러리 Movies/Artium)")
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
            ui.referenceImage?.let { img ->
                ReferenceWindow(
                    image = img,
                    geometry = ui.referenceWindowGeometry,
                    onGeometryChanged = viewModel::updateReferenceWindowGeometry,
                    onClose = viewModel::closeReferenceWindow,
                )
            }
        }
        if (wide && !ui.focusMode) {
            ColorAndLayerPanel(ui, canvasState, viewModel)
        }
        }
        if (!wide && !ui.focusMode && ui.mobileLayout == com.pashkite.artium.core.model.MobileStudioLayout.FULL) {
            MobileToolBars(ui, canvasState, viewModel, onOpenBrushPicker = viewModel::toggleBrushPanel)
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
    onCreateProject: (String, ProjectType, Int, Int, Int) -> Unit,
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
                onCreate = { type, w, h, dpi ->
                    onCreateProject(newTitle, type, w, h, dpi)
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
                            Text("${projectTypeKo(proj.type)} · ${proj.widthPx}×${proj.heightPx}", style = MaterialTheme.typography.bodySmall)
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
        item { Text("미리보기 · 컷 ${ui.webtoonDoc.panels.size}개 · 말풍선 ${ui.webtoonDoc.bubbles.size}개 · 점선은 ${ui.webtoonDoc.sliceHeightPx}px 분할 위치", style = MaterialTheme.typography.titleSmall) }
        item {
            val doc = ui.webtoonDoc
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                androidx.compose.foundation.Canvas(
                    Modifier
                        .width(240.dp)
                        .aspectRatio(doc.widthPx / doc.heightPx.toFloat().coerceAtLeast(1f))
                        .background(Color.White),
                ) {
                    val k = size.width / doc.widthPx
                    doc.panels.forEach { p ->
                        val tl = androidx.compose.ui.geometry.Offset(p.bounds.left * k, p.bounds.top * k)
                        val sz = androidx.compose.ui.geometry.Size((p.bounds.right - p.bounds.left) * k, (p.bounds.bottom - p.bounds.top) * k)
                        drawRect(Color(p.backgroundColorArgb.toInt()), tl, sz)
                        if (p.screentone != null) {
                            val step = (p.screentoneDensityPx * k).coerceAtLeast(3f)
                            var y = tl.y + step / 2
                            while (y < tl.y + sz.height) {
                                var x = tl.x + step / 2
                                while (x < tl.x + sz.width) {
                                    drawCircle(Color(0x55000000), radius = step * 0.18f, center = androidx.compose.ui.geometry.Offset(x, y))
                                    x += step
                                }
                                y += step
                            }
                        }
                        drawRect(Color(p.borderColorArgb.toInt()), tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(width = (p.borderWidthPx * k).coerceAtLeast(1f)))
                    }
                    doc.bubbles.forEach { b ->
                        val tl = androidx.compose.ui.geometry.Offset(b.bounds.left * k, b.bounds.top * k)
                        val sz = androidx.compose.ui.geometry.Size((b.bounds.right - b.bounds.left) * k, (b.bounds.bottom - b.bounds.top) * k)
                        drawOval(Color.White, tl, sz)
                        drawOval(Color(0xFF111111), tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f))
                        if (b.textKo.isNotBlank()) {
                            drawText(
                                measurer,
                                b.textKo,
                                topLeft = androidx.compose.ui.geometry.Offset(tl.x + sz.width * 0.15f, tl.y + sz.height * 0.3f),
                                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp), color = Color(0xFF111111)),
                                size = androidx.compose.ui.geometry.Size((sz.width * 0.7f).coerceAtLeast(1f), (sz.height * 0.5f).coerceAtLeast(1f)),
                            )
                        }
                    }
                    var cut = doc.sliceHeightPx.toFloat()
                    while (cut < doc.heightPx) {
                        drawLine(Color(0xFF5B8DEF), androidx.compose.ui.geometry.Offset(0f, cut * k), androidx.compose.ui.geometry.Offset(size.width, cut * k), strokeWidth = 1.5f,
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                        cut += doc.sliceHeightPx
                    }
                }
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

/**
 * New artwork: preset (screen sizes in px, print sizes in mm) or typed width × height in px, mm, cm or
 * inch with a typed resolution (dpi). Pixel size = length × dpi; [CanvasSizeValidator] checks the result.
 */
@Composable
private fun NewCanvasSection(
    title: String,
    onTitleChange: (String) -> Unit,
    onCreate: (ProjectType, Int, Int, Int) -> Unit,
) {
    var unit by remember { mutableStateOf(CanvasUnit.PX) }
    var dpiText by remember { mutableStateOf("350") }
    var widthText by remember { mutableStateOf(CanvasSizePresets.DEFAULT.widthPx.toString()) }
    var heightText by remember { mutableStateOf(CanvasSizePresets.DEFAULT.heightPx.toString()) }
    var selectedPresetId by remember { mutableStateOf<String?>(CanvasSizePresets.DEFAULT.id) }
    val dpi = CanvasResolution.parseDpi(dpiText)
    val wLen = CanvasResolution.parseLength(widthText)
    val hLen = CanvasResolution.parseLength(heightText)
    val pxW = if (dpi != null && wLen != null) unit.toPx(wLen, dpi) else null
    val pxH = if (dpi != null && hLen != null) unit.toPx(hLen, dpi) else null
    val validation = if (pxW != null && pxH != null) CanvasSizeValidator.validate(pxW, pxH) else null
    val type = CanvasSizePresets.ALL.firstOrNull { it.id == selectedPresetId }?.type ?: ProjectType.FREE_DRAWING

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("새 캔버스", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(value = title, onValueChange = onTitleChange, label = { Text("작품 이름") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

        Text("화면용 크기 (px)", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CanvasSizePresets.ALL, key = { it.id }) { p ->
                FilterChip(
                    selected = selectedPresetId == p.id,
                    onClick = {
                        selectedPresetId = p.id
                        unit = CanvasUnit.PX
                        widthText = p.widthPx.toString()
                        heightText = p.heightPx.toString()
                    },
                    label = { Text("${p.labelKo} ${p.widthPx}×${p.heightPx}") },
                )
            }
        }
        Text("인쇄용 크기 (mm, 해상도에 따라 픽셀이 바뀜)", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CanvasResolution.PRINT_PRESETS, key = { it.id }) { p ->
                FilterChip(
                    selected = selectedPresetId == p.id,
                    onClick = {
                        selectedPresetId = p.id
                        unit = CanvasUnit.MM
                        widthText = "%.0f".format(java.util.Locale.US, p.widthMm)
                        heightText = "%.0f".format(java.util.Locale.US, p.heightMm)
                    },
                    label = { Text("${p.labelKo} ${p.widthMm.toInt()}×${p.heightMm.toInt()}mm") },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = widthText,
                onValueChange = { v -> widthText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(8); selectedPresetId = null },
                label = { Text("폭") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("canvas_width_input"),
            )
            Text("×")
            OutlinedTextField(
                value = heightText,
                onValueChange = { v -> heightText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(8); selectedPresetId = null },
                label = { Text("높이") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("canvas_height_input"),
            )
            TextButton(onClick = {
                val w = widthText
                widthText = heightText
                heightText = w
            }) { Text("가로↔세로") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("단위")
            CanvasUnit.entries.forEach { u ->
                FilterChip(
                    selected = unit == u,
                    onClick = {
                        // Keep the same canvas when switching units: convert the typed values.
                        if (u != unit && dpi != null && pxW != null && pxH != null) {
                            widthText = "%.2f".format(java.util.Locale.US, u.fromPx(pxW, dpi)).trimEnd('0').trimEnd('.')
                            heightText = "%.2f".format(java.util.Locale.US, u.fromPx(pxH, dpi)).trimEnd('0').trimEnd('.')
                        }
                        unit = u
                    },
                    label = { Text(u.labelKo) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = dpiText,
                onValueChange = { v -> dpiText = v.filter(Char::isDigit).take(4) },
                label = { Text("해상도 (dpi)") },
                singleLine = true,
                isError = dpi == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(140.dp).testTag("canvas_dpi_input"),
            )
            CanvasResolution.QUICK_DPI.forEach { q ->
                AssistChip(onClick = { dpiText = q.toString() }, label = { Text("$q") })
            }
        }
        when {
            dpi == null -> Text("해상도는 ${CanvasResolution.MIN_DPI}~${CanvasResolution.MAX_DPI} 사이 숫자로 입력하세요.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            pxW == null || pxH == null -> Text("폭과 높이를 숫자로 입력하세요.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            validation is CanvasSizeValidator.Result.Invalid -> Text("${pxW}×${pxH}px: ${validation.reasonKo}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            validation is CanvasSizeValidator.Result.Valid -> {
                Text("실제 픽셀 ${validation.widthPx}×${validation.heightPx}px · ${dpi}dpi · 레이어 1장당 약 ${validation.layerMemoryMb}MB", style = MaterialTheme.typography.bodyMedium)
                validation.warningKo?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Button(
            enabled = validation is CanvasSizeValidator.Result.Valid && dpi != null,
            onClick = {
                (validation as? CanvasSizeValidator.Result.Valid)?.let { v -> onCreate(type, v.widthPx, v.heightPx, dpi ?: 350) }
            },
            modifier = Modifier.testTag("create_canvas_button"),
        ) { Text("만들기") }
    }
}

/** "12분 30초" style text for a drawing time. */
internal fun formatMinutesKo(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60
    val sec = totalSec % 60
    return if (m == 0L) "${sec}초" else if (sec == 0L) "${m}분" else "${m}분 ${sec}초"
}

/** Korean name of a project type for the artwork list (enum names are not shown to users). */
internal fun projectTypeKo(type: com.pashkite.artium.core.model.ProjectType): String = when (type) {
    com.pashkite.artium.core.model.ProjectType.FREE_DRAWING -> "자유 그리기"
    com.pashkite.artium.core.model.ProjectType.LEARNING_EXERCISE -> "학습 실습"
    com.pashkite.artium.core.model.ProjectType.CROQUIS -> "크로키"
    com.pashkite.artium.core.model.ProjectType.COPY_STUDY -> "모작"
    com.pashkite.artium.core.model.ProjectType.SKETCHBOARD -> "스케치보드"
    com.pashkite.artium.core.model.ProjectType.WEBTOON -> "웹툰"
    com.pashkite.artium.core.model.ProjectType.ANIMATION -> "애니메이션"
}


/**
 * Live pen readings as the device reports them, with the largest pressure and tilt seen since the panel
 * opened and a plain-language verdict, so a user can tell whether their pen sends tilt at all and whether
 * the current brush uses it.
 */
@Composable
private fun PenDiagnosticsPanel(
    ui: StudioUiState,
    brush: com.pashkite.artium.core.drawing.brush.BrushPreset,
    modifier: Modifier = Modifier,
) {
    val t = ui.stylusTelemetry
    val toolKo = when (t.toolType) {
        StylusToolType.STYLUS -> "펜"
        StylusToolType.ERASER -> "펜 지우개 끝"
        StylusToolType.FINGER -> "손가락"
        StylusToolType.MOUSE -> "마우스"
        else -> "아직 입력 없음"
    }
    val verdict = when {
        t.toolType == StylusToolType.UNKNOWN -> "펜으로 화면에 그어 보세요. 펜을 눕혀서도 그어 보세요."
        !t.isStylus -> "손가락 입력에는 필압과 기울기 값이 없습니다. 펜으로 그어 보세요."
        !t.tiltAxisSupported -> "이 기기는 펜 기울기 값을 보내지 않습니다. 기울기 표현은 이 기기에서 쓸 수 없습니다."
        ui.diagMaxTiltDegrees < 1f -> "기울기 값이 계속 0입니다. 펜을 눕혀서 그어 보세요. 그래도 0이면 이 기기는 기울기를 보내지 않는 것입니다."
        !brush.tiltSupported -> "기울기 값은 들어옵니다. 지금 브러시(${brush.nameKo})는 기울기를 쓰지 않으니 연필·붓·목탄 등으로 바꿔 보세요."
        else -> "기울기 값이 들어오고, 지금 브러시도 기울기를 씁니다."
    }
    Surface(color = Color(0xDD111827), shape = RoundedCornerShape(10.dp), modifier = modifier.widthIn(max = 360.dp)) {
        Text(
            text = buildString {
                appendLine("[펜 진단]")
                appendLine("입력: $toolKo")
                appendLine("필압: ${"%.2f".format(t.pressure)} (최대 ${"%.2f".format(ui.diagMaxPressure)})")
                appendLine("기울기: ${"%.0f".format(t.tiltDegrees)}° (최대 ${"%.0f".format(ui.diagMaxTiltDegrees)}°) · 기기 지원: ${if (t.tiltAxisSupported) "예" else "아니오"}")
                appendLine("방향: ${"%.0f".format(Math.toDegrees(t.orientationRadians.toDouble()))}° · 기기 지원: ${if (t.orientationAxisSupported) "예" else "아니오"}")
                appendLine("브러시: ${brush.nameKo} · 기울기 사용: ${if (brush.tiltSupported) "예" else "아니오"}")
                append(verdict)
            },
            color = Color(0xFFF8FAFC),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(10.dp),
        )
    }
}
