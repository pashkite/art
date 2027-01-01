package com.pashkite.artium.feature.studio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.engine.CanvasState
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.StudioMode

/*
 * Phone studio (< 900dp) in two modes, switched from the top bar's 간단 | 전문가 toggle:
 *  - 간단 (StudioMode.BEGINNER): the canvas takes the screen; a five-button thumb dock (brush, eraser,
 *    eyedropper, layers, colour) at the bottom and a floating size/opacity slider pair on the right.
 *  - 전문가 (StudioMode.ADVANCED): a collapsible micro tool rail on the left (lasso, transform, liquify,
 *    ruler, gradient, text) and a compact pro panel at the bottom (real brush previews, layer thumbnails
 *    with opacity and blend chips, and an extended tool bar).
 */

/** Compact 간단 | 전문가 segmented toggle for the phone top bar (each segment a 48dp target). */
@Composable
internal fun StudioModeToggle(mode: StudioMode, onSelect: (StudioMode) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioRaised)
            .testTag("studio_mode_toggle"),
    ) {
        listOf(StudioMode.BEGINNER to "간단", StudioMode.ADVANCED to "전문가").forEach { (m, label) ->
            val selected = mode == m
            Box(
                Modifier
                    .heightIn(min = StudioTouchTarget)
                    .widthIn(min = StudioTouchTarget)
                    .clickable { onSelect(m) }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                        contentDescription = "$label 모드"
                    }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 간단 (Simple)

/** The five thumb-dock actions of 간단 mode. */
internal val SIMPLE_DOCK_LABELS = listOf("브러시", "지우개", "스포이트", "레이어", "색상")

/** Bottom thumb dock: brush, eraser, eyedropper, layers, colour — 56dp targets within thumb reach. */
@Composable
internal fun SimpleThumbDock(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(StripBg)
            .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal))
            .height(64.dp)
            .testTag("simple_thumb_dock"),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockButton(Icons.Filled.Brush, SIMPLE_DOCK_LABELS[0], ui.activeTool == StudioTool.BRUSH) {
            // A second tap on the active brush opens the brush picker.
            if (ui.activeTool == StudioTool.BRUSH) viewModel.toggleBrushPanel() else viewModel.selectTool(StudioTool.BRUSH)
        }
        DockButton(Icons.Filled.AutoFixHigh, SIMPLE_DOCK_LABELS[1], ui.activeTool == StudioTool.ERASER) { viewModel.selectTool(StudioTool.ERASER) }
        DockButton(Icons.Filled.Colorize, SIMPLE_DOCK_LABELS[2], ui.activeTool == StudioTool.EYEDROPPER) { viewModel.selectTool(StudioTool.EYEDROPPER) }
        DockButton(Icons.Filled.Layers, SIMPLE_DOCK_LABELS[3], ui.showLayerPanel) { viewModel.toggleLayerPanel() }
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { viewModel.toggleColorPanel() }
                .semantics { contentDescription = SIMPLE_DOCK_LABELS[4]; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(canvas.selectedColorArgb.toInt()))
                    .border(2.dp, if (ui.showColorPanel) MaterialTheme.colorScheme.primary else Color.White, CircleShape),
            )
        }
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Selected else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else Color(0xFFE6E6E8))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFA9A9B0), maxLines = 1)
    }
}

/** Right-edge floating pair of vertical sliders: brush size and opacity, with their values. */
@Composable
internal fun FloatingSizeOpacitySliders(canvas: CanvasState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(StudioBar.copy(alpha = 0.92f))
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("floating_size_opacity"),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        VerticalValueSlider(
            label = "브러시 크기",
            valueText = "${canvas.brushSizePx.toInt()}",
            value = canvas.brushSizePx,
            range = 1f..400f,
            // Size feels linear on a square-root scale (fine control at small sizes).
            toFraction = { kotlin.math.sqrt((it - 1f) / 399f) },
            fromFraction = { 1f + 399f * it * it },
            onChange = viewModel.drawingController::setBrushSize,
        )
        VerticalValueSlider(
            label = "불투명도",
            valueText = "${(canvas.brushOpacity * 100).toInt()}%",
            value = canvas.brushOpacity,
            range = 0.05f..1f,
            toFraction = { (it - 0.05f) / 0.95f },
            fromFraction = { 0.05f + 0.95f * it },
            onChange = viewModel.drawingController::setBrushOpacity,
        )
    }
}

/** A 48dp-wide vertical slider (drag or tap), exposed to accessibility as a range with set-progress. */
@Composable
internal fun VerticalValueSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    toFraction: (Float) -> Float,
    fromFraction: (Float) -> Float,
    onChange: (Float) -> Unit,
) {
    val fraction = toFraction(value.coerceIn(range.start, range.endInclusive)).coerceIn(0f, 1f)
    var trackHeight by remember { mutableFloatStateOf(1f) }
    fun set(y: Float) = onChange(fromFraction((1f - y / trackHeight).coerceIn(0f, 1f)).coerceIn(range.start, range.endInclusive))
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(StudioTouchTarget)) {
        Text(valueText, style = MaterialTheme.typography.labelSmall.tnum(), color = Color(0xFFE6E6E8), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(StudioTouchTarget)
                .height(168.dp)
                .onSizeChanged { trackHeight = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) { detectTapGestures { set(it.y) } }
                .pointerInput(Unit) { detectVerticalDragGestures { change, _ -> set(change.position.y) } }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    setProgress { target ->
                        onChange(target.coerceIn(range.start, range.endInclusive))
                        true
                    }
                }
                .testTag("vslider_$label"),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.width(6.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(StudioRaised))
            Box(Modifier.width(6.dp).fillMaxHeight(fraction).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
        }
        Spacer(Modifier.height(2.dp))
        Text(label.take(2), style = MaterialTheme.typography.labelSmall, color = Color(0xFFA9A9B0), maxLines = 1)
    }
}

// ---------------------------------------------------------------- 전문가 (Pro)

private data class RailTool(val tool: StudioTool, val label: String, val icon: ImageVector)

/** Tools of the Pro micro rail, top to bottom. */
internal val PRO_RAIL_LABELS = listOf("올가미 선택", "이동·변형", "리퀴파이", "자", "그라데이션", "텍스트", "사각형 선택", "자동 선택", "선 편집", "컷 나누기")

private val PRO_RAIL = listOf(
    RailTool(StudioTool.LASSO, PRO_RAIL_LABELS[0], Icons.Filled.Gesture),
    RailTool(StudioTool.MOVE, PRO_RAIL_LABELS[1], Icons.Filled.OpenWith),
    RailTool(StudioTool.LIQUIFY, PRO_RAIL_LABELS[2], Icons.Filled.Tune),
    RailTool(StudioTool.RULER, PRO_RAIL_LABELS[3], Icons.Filled.Straighten),
    RailTool(StudioTool.GRADIENT, PRO_RAIL_LABELS[4], Icons.Filled.Gradient),
    RailTool(StudioTool.TEXT, PRO_RAIL_LABELS[5], Icons.Filled.TextFields),
    RailTool(StudioTool.SELECT_RECT, PRO_RAIL_LABELS[6], Icons.Filled.CropSquare),
    RailTool(StudioTool.SELECT_SIMILAR, PRO_RAIL_LABELS[7], Icons.Filled.AutoFixNormal),
    RailTool(StudioTool.LINE_EDIT, PRO_RAIL_LABELS[8], Icons.Filled.Timeline),
    RailTool(StudioTool.PANELS, PRO_RAIL_LABELS[9], Icons.Filled.Dashboard),
)

/** Left micro tool rail of Pro mode; collapses to a single 48dp handle (state survives rotation). */
@Composable
internal fun ProMicroToolRail(ui: StudioUiState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    Column(
        modifier
            .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
            .background(StudioBar.copy(alpha = 0.94f))
            .padding(vertical = 4.dp)
            .testTag("pro_tool_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(StudioTouchTarget)
                .clickable { expanded = !expanded }
                .semantics { contentDescription = if (expanded) "도구 레일 접기" else "도구 레일 펼치기" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (expanded) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFFA9A9B0),
            )
        }
        if (expanded) {
            PRO_RAIL.forEach { t ->
                val selected = ui.activeTool == t.tool
                Box(
                    Modifier
                        .size(StudioTouchTarget)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { viewModel.selectTool(t.tool) }
                        .semantics {
                            contentDescription = t.label
                            role = Role.Button
                            this.selected = selected
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(t.icon, contentDescription = null, tint = Color(0xFFE6E6E8)) }
            }
        }
    }
}

/**
 * Pro mode's compact bottom panel: a strip of real brush previews, a strip of layer thumbnails with the
 * active layer's opacity and blend chips, and an extended tool bar.
 */
@Composable
internal fun ProBottomPanel(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(StripBg)
            .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal))
            .testTag("pro_bottom_panel"),
    ) {
        // Brush previews (rendered by the brush engine, paper grain included).
        val brushes = ui.brushes + ui.customBrushes
        LazyRow(
            Modifier.fillMaxWidth().height(52.dp).testTag("pro_brush_strip"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(brushes, key = { it.id }) { b ->
                val selected = canvas.selectedBrush.id == b.id
                Column(
                    Modifier
                        .width(84.dp)
                        .heightIn(min = StudioTouchTarget)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Selected else Color.Transparent)
                        .clickable {
                            viewModel.drawingController.selectBrush(b)
                            viewModel.selectTool(if (b.brushType.name.startsWith("ERASER")) StudioTool.ERASER else StudioTool.BRUSH)
                        }
                        .semantics(mergeDescendants = true) { contentDescription = b.nameKo; this.selected = selected }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StrokePreview(b, Modifier.fillMaxWidth().height(24.dp))
                    Text(b.nameKo, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFC9C9CF))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        // Layers: thumbnails (top layer first), then the active layer's opacity and blend mode. They follow
        // each stroke, so they read the controller themselves and the brush strip above stays put (ADR-0116).
        ProLayerControls(viewModel)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        // Extended tool bar.
        Row(
            Modifier.fillMaxWidth().height(56.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                Triple(StudioTool.BRUSH, "펜·브러시", Icons.Filled.Brush),
                Triple(StudioTool.ERASER, "지우개", Icons.Filled.AutoFixHigh),
                Triple(StudioTool.SMART_FILL, "채우기", Icons.Filled.FormatColorFill),
                Triple(StudioTool.EYEDROPPER, "스포이트", Icons.Filled.Colorize),
            ).forEach { (tool, label, icon) ->
                val selected = ui.activeTool == tool
                Box(
                    Modifier
                        .size(StudioTouchTarget)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { viewModel.selectTool(tool) }
                        .semantics { contentDescription = label; this.selected = selected },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = Color(0xFFE6E6E8)) }
            }
            Box(
                Modifier
                    .size(StudioTouchTarget)
                    .clickable { viewModel.toggleColorPanel() }
                    .semantics { contentDescription = "색상" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(canvas.selectedColorArgb.toInt())).border(2.dp, Color.White, CircleShape))
            }
            IconButtonLike(Icons.Filled.Brush, "브러시 설정") { viewModel.toggleBrushPanel() }
            IconButtonLike(Icons.Filled.AutoAwesome, "선택·필터·불러오기·가이드") { viewModel.toggleEditPanel() }
        }
    }
}

/** Pro panel's layer thumbnails and the active layer's opacity and blend mode. */
@Composable
private fun ProLayerControls(viewModel: StudioViewModel) {
    val canvas by viewModel.drawingController.state.collectAsStateWithLifecycle()
    val layersTopFirst = canvas.layers.asReversed()
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f).testTag("pro_layer_strip"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(layersTopFirst, key = { it.id }) { layer ->
                val active = layer.id == canvas.activeLayerId
                Box(
                    Modifier
                        .size(StudioTouchTarget)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .border(if (active) 2.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else StudioRaised, RoundedCornerShape(6.dp))
                        .clickable { viewModel.drawingController.selectLayer(layer.id) }
                        .semantics { contentDescription = layer.props.name; this.selected = active },
                ) {
                    layer.rasterBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                        Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        IconButtonLike(Icons.Filled.Layers, "레이어 패널") { viewModel.toggleLayerPanel() }
    }
    val active = canvas.layers.firstOrNull { it.id == canvas.activeLayerId }
    if (active != null) {
        var opacityDraft by remember(active.id, active.props.opacity) { mutableFloatStateOf(active.props.opacity) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${(opacityDraft * 100).toInt()}%", style = MaterialTheme.typography.labelSmall.tnum(), modifier = Modifier.width(40.dp))
            Slider(
                value = opacityDraft,
                onValueChange = { opacityDraft = it },
                onValueChangeFinished = { viewModel.setLayerOpacity(active.id, opacityDraft) },
                modifier = Modifier.weight(1f).semantics { contentDescription = "레이어 불투명도" },
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BLEND_ORDER.forEach { mode ->
                FilterChip(
                    selected = active.props.blendMode == mode,
                    onClick = { viewModel.setLayerBlendMode(active.id, mode) },
                    label = { Text(blendLabelKo(mode)) },
                )
            }
        }
    }
}

@Composable
private fun IconButtonLike(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(StudioTouchTarget)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = Color(0xFFE6E6E8)) }
}
