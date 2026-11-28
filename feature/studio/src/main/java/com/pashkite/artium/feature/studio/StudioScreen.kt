package com.pashkite.artium.feature.studio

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.StudioMode

/**
 * Full Artium Studio Screen combining:
 * - UI06: Professional Drawing Canvas (Beginner/Advanced toggle, Focus mode, Left-hand mirror,
 *   Brushes, Palettes, Typed Layers, Smart Fill, Guides, Timelapse)
 * - UI17: Artwork Gallery & 30-day Trash
 * - UI20: Webtoon (Panels/Screentones/Speech Bubbles) & Frame-by-Frame Animation (Onion Skin)
 */
@Composable
fun StudioScreen(
    modifier: Modifier = Modifier,
    viewModel: StudioViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()
    val canvasState by viewModel.drawingController.state.collectAsState()
    val animState by viewModel.animationController.state.collectAsState()
    val activeProjects by viewModel.activeProjects.collectAsState()
    val trashedProjects by viewModel.trashedProjects.collectAsState()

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
                    text = { Text("작품함") },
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
                onCreateProject = { name, type, w, h -> viewModel.createNewProjectEntry(name, type, w, h) },
                onTrash = viewModel::moveProjectToTrash,
                onRestore = viewModel::restoreProjectFromTrash,
            )
            StudioWorkspaceTab.WEBTOON -> WebtoonWorkspaceContent(
                ui = ui,
                onAddPanel = viewModel::addWebtoonPanel,
                onAddBubble = viewModel::addSpeechBubble,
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Top studio toolbar (hidden in Focus mode)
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
                        IconButton(onClick = { viewModel.drawingController.undo() }, enabled = canUndo) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "실행 취소")
                        }
                        IconButton(onClick = { viewModel.drawingController.redo() }, enabled = canRedo) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "다시 실행")
                        }
                        FilterChip(
                            selected = ui.studioMode == StudioMode.ADVANCED,
                            onClick = viewModel::toggleStudioMode,
                            label = {
                                Text(if (ui.studioMode == StudioMode.ADVANCED) "전문가 모드" else "초보자 모드")
                            },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                            Icon(Icons.Filled.Movie, contentDescription = "타임랩스")
                        }
                        IconButton(onClick = viewModel::toggleFocusMode) {
                            Icon(Icons.Filled.Fullscreen, contentDescription = "집중 모드")
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Main drawing canvas
            StudioCanvasView(
                controller = viewModel.drawingController,
                activeTool = ui.activeTool,
                modifier = Modifier.fillMaxSize(),
            )

            // Focus mode exit pill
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

            // Left-hand or right-hand floating tool rail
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
                    }
                }
            }

            // Contextual side panel (depth <= 1 per STUDIO_SPEC S04)
            val panelAlignment = if (ui.handMode == HandMode.LEFT) Alignment.CenterStart else Alignment.CenterEnd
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
                        items(ui.brushes) { preset ->
                            FilterChip(
                                selected = canvasState.selectedBrush.id == preset.id,
                                onClick = { viewModel.drawingController.selectBrush(preset) },
                                label = { Text(preset.nameKo) },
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
                        .width(260.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("색상 팔레트", style = MaterialTheme.typography.titleMedium)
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
                                            .clickable { viewModel.drawingController.setBrushColor(argb) },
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
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(canvasState.layers.reversed(), key = { it.id }) { layer ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.drawingController.selectLayer(layer.id) },
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "${layer.props.name} (${layer.type.name})",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (canvasState.activeLayerId == layer.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            )
                                            IconButton(onClick = { viewModel.toggleLayerVisibility(layer.id) }) {
                                                Icon(
                                                    if (layer.props.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                                    contentDescription = "레이어 표시 토글",
                                                )
                                            }
                                        }
                                        if (ui.studioMode == StudioMode.ADVANCED) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                AssistChip(
                                                    onClick = { viewModel.cycleLayerBlendMode(layer.id) },
                                                    label = { Text(layer.props.blendMode.name) },
                                                )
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
                        .width(280.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("타임랩스 (워터마크 없음)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "기록된 편집 명령: ${canvasState.commandCount}개\n참고/비공개 레이어는 자동 제외됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TimelapseResolution.entries.forEach { res ->
                            FilterChip(
                                selected = ui.timelapseResolution == res,
                                onClick = { viewModel.selectTimelapseResolution(res) },
                                label = { Text(res.labelKo) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            text = "최종 완성작 정지 유지: 1.5초 · H.264 MP4 스트리밍 출력",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryWorkspaceContent(
    activeProjects: List<com.pashkite.artium.core.model.Project>,
    trashedProjects: List<com.pashkite.artium.core.model.Project>,
    onCreateProject: (String, ProjectType, Int, Int) -> Unit,
    onTrash: (String) -> Unit,
    onRestore: (String) -> Unit,
) {
    var newTitle by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("새 작품 만들기", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                label = { Text("작품 제목") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onCreateProject(newTitle, ProjectType.FREE_DRAWING, 2048, 2048); newTitle = "" }) {
                    Text("일러스트 2K")
                }
                OutlinedButton(onClick = { onCreateProject(newTitle, ProjectType.WEBTOON, 800, 6400); newTitle = "" }) {
                    Text("웹툰 세로컷")
                }
                OutlinedButton(onClick = { onCreateProject(newTitle, ProjectType.ANIMATION, 512, 512); newTitle = "" }) {
                    Text("애니메이션")
                }
            }
        }
        item { Text("내 작품 (${activeProjects.size})", style = MaterialTheme.typography.titleMedium) }
        items(activeProjects, key = { it.id }) { proj ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(proj.name, style = MaterialTheme.typography.titleSmall)
                        Text("${proj.type.name} · ${proj.widthPx}×${proj.heightPx}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onTrash(proj.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "휴지통으로 이동")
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
    onAddPanel: (ScreentonePattern?) -> Unit,
    onAddBubble: (String) -> Unit,
) {
    var bubbleText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("웹툰 세로 스크롤 스튜디오 (UI20)", style = MaterialTheme.typography.titleMedium)
            Text(
                "캔버스: ${ui.webtoonDoc.widthPx}×${ui.webtoonDoc.heightPx}px · 분할 높이: ${ui.webtoonDoc.sliceHeightPx}px",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAddPanel(null) }) { Text("+ 컷 추가") }
                OutlinedButton(onClick = { onAddPanel(ScreentonePattern.DOT_GRID) }) { Text("+ 망점 톤 컷") }
            }
        }
        item {
            OutlinedTextField(
                value = bubbleText,
                onValueChange = { bubbleText = it },
                label = { Text("한국어 말풍선 대사") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Button(onClick = { onAddBubble(bubbleText); bubbleText = "" }) {
                Text("말풍선 추가")
            }
        }
        item { Text("배치된 컷 (${ui.webtoonDoc.panels.size}) · 말풍선 (${ui.webtoonDoc.bubbles.size})", style = MaterialTheme.typography.titleSmall) }
        itemsIndexed(ui.webtoonDoc.panels) { idx, panel ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("컷 #${idx + 1}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "영역: (${panel.bounds.left.toInt()}, ${panel.bounds.top.toInt()}) ~ (${panel.bounds.right.toInt()}, ${panel.bounds.bottom.toInt()}) · 스크린톤: ${panel.screentone?.name ?: "없음"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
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
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("프레임 애니메이션 타임라인 (타임랩스와 완전 분리)", style = MaterialTheme.typography.titleMedium)
        Text("현재 프레임: ${currentIndex + 1} / $frameCount · 속도: ${fps}fps", style = MaterialTheme.typography.bodyMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { viewModel.animationController.addFrame() }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("프레임 추가")
            }
            OutlinedButton(onClick = { viewModel.animationController.duplicateCurrentFrame() }) {
                Text("복제")
            }
            OutlinedButton(onClick = { viewModel.animationController.deleteFrame(currentIndex) }) {
                Text("삭제")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("어니언 스킨 (이전/다음 프레임 투영)")
            Switch(checked = onionSkin, onCheckedChange = viewModel.animationController::setOnionSkin)
        }

        Text("재생 FPS (1~24): $fps")
        Slider(
            value = fps.toFloat(),
            onValueChange = { viewModel.animationController.setFps(it.toInt()) },
            valueRange = 1f..24f,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(frameCount) { idx ->
                FilterChip(
                    selected = idx == currentIndex,
                    onClick = { viewModel.animationController.selectFrame(idx) },
                    label = { Text("F${idx + 1}") },
                )
            }
        }
    }
}
