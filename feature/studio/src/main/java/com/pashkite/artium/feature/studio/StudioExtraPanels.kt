package com.pashkite.artium.feature.studio

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import com.pashkite.artium.core.drawing.media.ScreentonePattern
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.LayerFilterType
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.StudioMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/* Studio panels added on top of the redesigned layout: canvas navigation, layer actions, brush
 * settings, editing tools (selection, transform, gradient, shapes, text, rulers), edit panel
 * (filters, import, guides, PSD) and the reference window. */

/**
 * Zoom / rotate / mirror controls over the canvas. Two-finger pinch and twist do the same; this bar
 * shows the current state and offers exact resets.
 */
@Composable
internal fun CanvasNavigationBar(view: CanvasViewState, modifier: Modifier = Modifier) {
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
                Text("${(vp.scale * 100f).roundToInt()}%", style = MaterialTheme.typography.labelMedium.tnum())
            }
            IconButton(onClick = { view.zoomBy(1.25f) }) { Icon(Icons.Filled.ZoomIn, contentDescription = "확대") }
            IconButton(onClick = view::fitToScreen) { Icon(Icons.Filled.FitScreen, contentDescription = "화면에 맞추기") }
            IconButton(onClick = { view.rotateBy(-15f) }) { Icon(Icons.Filled.RotateLeft, contentDescription = "왼쪽으로 15도 회전") }
            TextButton(onClick = view::resetRotation) {
                Text("${vp.rotationDegrees.roundToInt()}°", style = MaterialTheme.typography.labelMedium.tnum())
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
internal fun LayerRow(
    layer: com.pashkite.artium.core.drawing.layer.DrawingLayer,
    isActive: Boolean,
    isTop: Boolean,
    isBottom: Boolean,
    advanced: Boolean,
    viewModel: StudioViewModel,
) {
    val typeKo = when (layer.type) {
        LayerType.RASTER -> "래스터"
        LayerType.VECTOR -> "벡터"
        LayerType.REFERENCE -> "참고"
        LayerType.TEXT -> "텍스트"
        LayerType.GROUP -> "그룹"
        LayerType.ADJUSTMENT -> "보정"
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
                        style = MaterialTheme.typography.labelSmall.tnum(),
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
                LayerActions(layer, isTop, isBottom, viewModel)
                if (advanced) {
                    BlendModeButton(layer, viewModel)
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
}

/**
 * Opacity (one undo step per drag), move up/down, duplicate, merge down, rename, clear and delete
 * (with confirmation) for the selected layer. Used by both the floating and the docked layer list.
 */
@Composable
internal fun LayerActions(
    layer: com.pashkite.artium.core.drawing.layer.DrawingLayer,
    isTop: Boolean,
    isBottom: Boolean,
    viewModel: StudioViewModel,
) {
    var renaming by remember(layer.id) { mutableStateOf(false) }
    var confirmDelete by remember(layer.id) { mutableStateOf(false) }
    var opacityDraft by remember(layer.id, layer.props.opacity) { mutableStateOf(layer.props.opacity) }
    Column {
        Text("불투명도 ${(opacityDraft * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
        Slider(
            value = opacityDraft,
            onValueChange = { opacityDraft = it },
            onValueChangeFinished = { viewModel.setLayerOpacity(layer.id, opacityDraft) },
            valueRange = 0f..1f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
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
        MaskAndAdjustment(layer, viewModel)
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

/** Selection, transform, gradient, shape, text and ruler tools plus the edit panel, for the phone tool rail. */
@Composable
internal fun EditingToolButtons(ui: StudioUiState, viewModel: StudioViewModel) {
    ToolButton(ui, viewModel, StudioTool.LASSO, Icons.Filled.Gesture, "올가미 선택")
    ToolButton(ui, viewModel, StudioTool.SELECT_RECT, Icons.Filled.CropSquare, "사각형 선택")
    ToolButton(ui, viewModel, StudioTool.SELECT_ELLIPSE, Icons.Filled.RadioButtonUnchecked, "타원 선택")
    ToolButton(ui, viewModel, StudioTool.SELECT_SIMILAR, Icons.Filled.AutoFixNormal, "자동 선택")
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

/** Advanced settings of the selected brush, recorded into each stroke so strokes re-render the same. */
@Composable
internal fun BrushSettingsSection(brush: com.pashkite.artium.core.drawing.brush.BrushPreset, viewModel: StudioViewModel) {
    var expanded by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "브러시 세부 설정 접기" else "브러시 세부 설정 (${brush.nameKo})")
        }
        if (expanded) {
            Text("간격: ${(brush.spacingRatio * 100).roundToInt()}% (작을수록 매끈)", style = MaterialTheme.typography.labelSmall.tnum())
            Slider(
                value = brush.spacingRatio,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(spacingRatio = v) } },
                valueRange = if (brush.tip != null) 0.02f..2f else 0.08f..0.5f,
            )
            Text("필압 → 굵기: ${(brush.pressureSizeInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
            Slider(
                value = brush.pressureSizeInfluence,
                onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(pressureSizeInfluence = v) } },
                valueRange = 0f..1f,
            )
            Text("필압 → 농도: ${(brush.pressureOpacityInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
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
                Text("기울기 → 굵기: ${(brush.tiltWidthInfluence * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
                Slider(
                    value = brush.tiltWidthInfluence,
                    onValueChange = { v -> viewModel.adjustSelectedBrush { it.copy(tiltWidthInfluence = v) } },
                    valueRange = 0f..1f,
                )
            }
            BrushTipSettings(brush, viewModel)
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
            val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(viewModel::exportCustomBrushes) }
            val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importCustomBrushes) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { save.launch("artium-brushes.json") }) { Text("내 브러시 내보내기") }
                TextButton(onClick = { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text("불러오기") }
            }
        }
    }
}

/** Shape, surface and chance of the mark-by-mark engine (ADR-0034). */
@Composable
private fun BrushTipSettings(brush: com.pashkite.artium.core.drawing.brush.BrushPreset, viewModel: StudioViewModel) {
    val tip = brush.tip
    if (tip == null) {
        TextButton(onClick = { viewModel.adjustSelectedBrush { it.copy(tip = com.pashkite.artium.core.model.BrushTip()) } }) { Text("모양·질감·색 섞기 설정 쓰기") }
        return
    }
    fun set(change: (com.pashkite.artium.core.model.BrushTip) -> com.pashkite.artium.core.model.BrushTip) =
        viewModel.adjustSelectedBrush { b -> b.copy(tip = b.tip?.let(change)) }

    @Composable
    fun amount(label: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, show: String = "${(value * 100).roundToInt()}%", onChange: (Float) -> Unit) {
        Text("$label: $show", style = MaterialTheme.typography.labelSmall.tnum())
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
    }

    @Composable
    fun head(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))

    head("모양")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.pashkite.artium.core.model.TipShape.entries.forEach { k -> FilterChip(tip.shape == k, { set { it.copy(shape = k) } }, { Text(k.labelKo) }) }
    }
    if (tip.shape == com.pashkite.artium.core.model.TipShape.ROUND) amount("단단함", tip.hardness) { v -> set { it.copy(hardness = v) } }
    amount("납작함", 1f - tip.roundness, 0f..0.95f) { v -> set { it.copy(roundness = 1f - v) } }
    amount("각도", tip.angleDeg, -90f..90f, "${tip.angleDeg.roundToInt()}°") { v -> set { it.copy(angleDeg = v) } }
    FilterChip(tip.followStroke, { set { it.copy(followStroke = !it.followStroke) } }, { Text("획 방향으로 돌기") })
    if (!tip.smudge) {
        amount("한 번에 칠하는 양", tip.flow, 0.01f..1f) { v -> set { it.copy(flow = v) } }
        amount("시작 가늘게", tip.taperIn, 0f..12f, if (tip.taperIn < 0.1f) "없음" else "브러시 크기 ${tip.taperIn.roundToInt()}배") { v -> set { it.copy(taperIn = v) } }
    }

    head("표면 질감")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.pashkite.artium.core.model.GrainTexture.entries.forEach { k -> FilterChip(tip.grain == k, { set { it.copy(grain = k) } }, { Text(k.labelKo) }) }
    }
    if (tip.grain != com.pashkite.artium.core.model.GrainTexture.NONE) {
        amount("질감 세기", tip.grainStrength) { v -> set { it.copy(grainStrength = v) } }
        amount("질감 크기", tip.grainScale, 0.5f..4f) { v -> set { it.copy(grainScale = v) } }
    }

    head("흩뿌리기와 흔들림")
    amount("흩뿌리기", tip.scatter, 0f..3f) { v -> set { it.copy(scatter = v) } }
    amount("한 번에 찍는 개수", tip.count.toFloat(), 1f..8f, "${tip.count}개") { v -> set { it.copy(count = v.roundToInt()) } }
    amount("크기 흔들림", tip.sizeJitter) { v -> set { it.copy(sizeJitter = v) } }
    amount("각도 흔들림", tip.angleJitter) { v -> set { it.copy(angleJitter = v) } }
    amount("농도 흔들림", tip.opacityJitter) { v -> set { it.copy(opacityJitter = v) } }

    head("색")
    FilterChip(tip.smudge, { set { it.copy(smudge = !it.smudge) } }, { Text("문지르기만 (색 없이)") })
    if (!tip.smudge) {
        amount("색 섞기", tip.mix) { v -> set { it.copy(mix = v) } }
        if (tip.mix <= 0f) amount("가장자리 물 고임", tip.wetEdge) { v -> set { it.copy(wetEdge = v) } }
        amount("색상 흔들림", tip.hueJitter, 0f..0.5f) { v -> set { it.copy(hueJitter = v) } }
        amount("채도 흔들림", tip.saturationJitter) { v -> set { it.copy(saturationJitter = v) } }
        amount("명도 흔들림", tip.valueJitter) { v -> set { it.copy(valueJitter = v) } }
    }
}

@Composable
internal fun ToolButton(ui: StudioUiState, viewModel: StudioViewModel, tool: StudioTool, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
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
internal fun ToolOptionsBar(ui: StudioUiState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), tonalElevation = 4.dp) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ui.activeTool in SELECTION_TOOLS) {
                com.pashkite.artium.core.drawing.tools.SelectionMode.entries.forEach { m -> FilterChip(ui.selectionMode == m, { viewModel.setSelectionMode(m) }, { Text(m.labelKo) }) }
                if (ui.activeTool == StudioTool.SELECT_SIMILAR) {
                    MenuButton("비슷한 정도 ${ui.similarTolerance}", listOf(8, 16, 32, 64, 96).map { t -> "$t" to { viewModel.setSimilar(t, ui.similarExpand) } })
                    MenuButton("넓히기 ${ui.similarExpand}px", listOf(0, 1, 2, 4, 8).map { e -> "${e}px" to { viewModel.setSimilar(ui.similarTolerance, e) } })
                }
                TextButton(onClick = viewModel::invertSelection, enabled = ui.selection.size >= 3) { Text("반전") }
                TextButton(onClick = viewModel::clearSelection, enabled = ui.selection.size >= 3) { Text("해제") }
            } else if (ui.activeTool == StudioTool.GRADIENT) {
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
internal fun TransformBar(t: TransformSession, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.width(420.dp), shape = RoundedCornerShape(14.dp), tonalElevation = 6.dp) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (t.selection.size >= 3) "선택 영역 이동·변형 — 캔버스를 끌어 이동" else "레이어 전체 이동·변형 — 캔버스를 끌어 이동",
                style = MaterialTheme.typography.labelLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(0 to "전체", 1 to "자유·원근", 2 to "메시 2×2", 3 to "메시 3×3", 4 to "메시 4×4").forEach { (n, label) ->
                    FilterChip(t.meshCells == n, { viewModel.setTransformMesh(n) }, { Text(label) })
                }
            }
            if (t.meshCells > 0) {
                Text("점을 끌면 휘고, 점이 없는 곳을 끌면 통째로 움직여요.", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = viewModel::cancelTransform) { Text("취소") }
                    Button(onClick = viewModel::applyTransform) { Text("적용") }
                }
                return@Column
            }
            Text("크기 ${(t.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
            Slider(value = t.scale, onValueChange = { v -> viewModel.updateTransform { it.copy(scale = v) } }, valueRange = 0.1f..4f)
            Text("회전 ${t.rotationDeg.roundToInt()}°", style = MaterialTheme.typography.labelSmall.tnum())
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
internal fun TextEntryDialog(viewModel: StudioViewModel) {
    var text by remember { mutableStateOf("") }
    var size by remember { mutableStateOf(48f) }
    var bold by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = viewModel::cancelText,
        title = { Text("텍스트 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(500) }, label = { Text("내용") }, minLines = 2)
                Text("글자 크기 ${size.roundToInt()} px", style = MaterialTheme.typography.labelSmall.tnum())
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
internal fun EditPanel(ui: StudioUiState, viewModel: StudioViewModel, guides: com.pashkite.artium.core.drawing.assist.GuideSettings, modifier: Modifier = Modifier) {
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
                if (hasSelection) "선택 영역이 있습니다. 필터·그라데이션·이동은 선택 영역에만 적용됩니다." else "올가미·사각형·타원·자동 선택 도구로 고르세요.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = viewModel::selectAll) { Text("전체") }
                OutlinedButton(onClick = viewModel::clearSelection, enabled = hasSelection) { Text("해제") }
                OutlinedButton(onClick = viewModel::invertSelection, enabled = hasSelection) { Text("반전") }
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
                    Text("반경 ${"%.1f".format(amount)} px", style = MaterialTheme.typography.labelSmall.tnum())
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.5f..40f)
                }
                LayerFilterType.SHARPEN -> {
                    Text("강도 ${"%.1f".format(amount)}", style = MaterialTheme.typography.labelSmall)
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.2f..3f)
                }
                LayerFilterType.NOISE -> {
                    Text("양 ${(amount * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 0.02f..1f)
                }
                LayerFilterType.MOSAIC -> {
                    Text("칸 크기 ${amount.roundToInt()} px", style = MaterialTheme.typography.labelSmall.tnum())
                    Slider(value = amount, onValueChange = { amount = it }, valueRange = 2f..128f)
                }
                else -> Unit
            }
            Button(onClick = { viewModel.applyFilter(filter, amount) }) { Text(if (hasSelection) "선택 영역에 적용" else "레이어에 적용") }

            Text("색 보정 (현재 레이어의 그림을 바꿈)", style = MaterialTheme.typography.titleMedium)
            var adjust by remember { mutableStateOf(com.pashkite.artium.core.model.Adjustment(com.pashkite.artium.core.model.AdjustmentKind.HUE)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                com.pashkite.artium.core.model.AdjustmentKind.entries.forEach { k -> FilterChip(adjust.kind == k, { adjust = com.pashkite.artium.core.model.Adjustment(k) }, { Text(k.labelKo) }) }
            }
            AdjustmentEditor(adjust, onChange = {}, onDone = { adjust = it })
            Button(onClick = { viewModel.adjustPixels(adjust) }) { Text(if (hasSelection) "선택 영역의 색 바꾸기" else "레이어의 색 바꾸기") }
            Text("나중에 고치거나 끄고 싶다면 레이어 패널의 '＋ 보정 레이어'를 쓰세요.", style = MaterialTheme.typography.bodySmall)

            Text("이미지 불러오기", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("새 레이어로") }
                OutlinedButton(onClick = { pickReference.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("참고 레이어로") }
            }
            Text("참고 레이어는 내보내기·타임랩스에 들어가지 않습니다.", style = MaterialTheme.typography.labelSmall)
            val pickWindow = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) viewModel.openReferenceWindow(uri)
            }
            Text("3D 구도 (인물·소품·카메라)", style = MaterialTheme.typography.labelLarge)
            Button(onClick = viewModel::openPoseScene) { Text("3D로 구도 잡기") }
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
                Text("간격 ${guides.gridSpacingPx.roundToInt()} px", style = MaterialTheme.typography.labelSmall.tnum())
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
                Text("지평선 높이 ${(horizon * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall.tnum())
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
internal fun ReferenceWindow(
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
