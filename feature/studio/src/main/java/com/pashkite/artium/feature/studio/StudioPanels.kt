package com.pashkite.artium.feature.studio

import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import com.pashkite.artium.core.drawing.brush.BrushPreviewRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.brush.BrushPreset
import com.pashkite.artium.core.drawing.engine.CanvasState
import com.pashkite.artium.core.model.LayerType


private data class ToolEntry(val tool: StudioTool, val labelKo: String, val icon: ImageVector)

private val TOOLS = listOf(
    ToolEntry(StudioTool.BRUSH, "펜·브러시", Icons.Filled.Brush),
    ToolEntry(StudioTool.ERASER, "지우개", Icons.Filled.AutoFixHigh),
    ToolEntry(StudioTool.SMART_FILL, "채우기", Icons.Filled.FormatColorFill),
    ToolEntry(StudioTool.EYEDROPPER, "스포이트", Icons.Filled.Colorize),
    ToolEntry(StudioTool.LIQUIFY, "리퀴파이", Icons.Filled.Tune),
    ToolEntry(StudioTool.LASSO, "올가미 선택", Icons.Filled.Gesture),
    ToolEntry(StudioTool.MOVE, "이동·변형", Icons.Filled.OpenWith),
    ToolEntry(StudioTool.GRADIENT, "그라데이션", Icons.Filled.Gradient),
    ToolEntry(StudioTool.SHAPE, "도형", Icons.Filled.Category),
    ToolEntry(StudioTool.TEXT, "텍스트", Icons.Filled.TextFields),
    ToolEntry(StudioTool.RULER, "자", Icons.Filled.Straighten),
)

private fun BrushPreset.isEraser() = brushType.name.startsWith("ERASER")

/** Vertical tool strip (left), like CLIP STUDIO's tool palette. */
@Composable
internal fun StudioToolStrip(
    ui: StudioUiState,
    viewModel: StudioViewModel,
    subToolOpen: Boolean,
    onToggleSubTool: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(StripBg)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(StudioTouchTarget)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleSubTool)
                .semantics { contentDescription = if (subToolOpen) "보조 도구 패널 접기" else "보조 도구 패널 펼치기" }
                .testTag("studio_subtool_toggle"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (subToolOpen) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFFA9A9B0),
            )
        }
        Box(Modifier.width(32.dp).height(1.dp).background(Divider))
        TOOLS.forEach { t ->
            val selected = ui.activeTool == t.tool
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Color(0xFF3D6FD8) else Color.Transparent)
                    .clickable { viewModel.selectTool(t.tool) }
                    .semantics { contentDescription = t.labelKo },
                contentAlignment = Alignment.Center,
            ) {
                Icon(t.icon, contentDescription = null, tint = Color(0xFFE6E6E8))
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (ui.showEditPanel) Color(0xFF3D6FD8) else Color.Transparent)
                .clickable { viewModel.toggleEditPanel() }
                .semantics { contentDescription = "선택·필터·불러오기·가이드" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color(0xFFE6E6E8))
        }
    }
}

/** Sub tools (brushes of the active tool) with stroke previews, then the tool properties. */
@Composable
internal fun SubToolPanel(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel, onCollapse: () -> Unit) {
    val forEraser = ui.activeTool == StudioTool.ERASER
    val brushes = ui.brushes.filter { it.isEraser() == forEraser }
    Column(modifier = Modifier.width(232.dp).fillMaxHeight().background(PanelBg).testTag("studio_subtool_panel")) {
        PanelHeader(
            if (forEraser) "보조 도구 · 지우개" else "보조 도구 · 펜·브러시",
            collapseDescription = "보조 도구 패널 접기",
            collapseIcon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            onCollapse = onCollapse,
        )
        LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(brushes, key = { it.id }) { b ->
                val selected = canvas.selectedBrush.id == b.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(StudioTouchTarget)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) Selected else Color.Transparent)
                        .clickable { viewModel.drawingController.selectBrush(b) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StrokePreview(b, Modifier.width(72.dp).height(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(b.nameKo, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        Column(
            // Capped so the brush list above keeps room for several brushes; the properties scroll.
            modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("도구 속성", style = MaterialTheme.typography.labelMedium, color = Color(0xFFA9A9B0))
            PropertySlider("브러시 크기", "${canvas.brushSizePx.toInt()} px", canvas.brushSizePx, 1f..400f) { viewModel.drawingController.setBrushSize(it) }
            PropertySlider("불투명도", "${(canvas.brushOpacity * 100).toInt()}%", canvas.brushOpacity, 0.05f..1f) { viewModel.drawingController.setBrushOpacity(it) }
            PropertySlider("손떨림 보정", "${canvas.stabilization}", canvas.stabilization.toFloat(), 0f..100f) { viewModel.drawingController.setStabilization(it.toInt()) }
            StudioPreferenceControls(ui, viewModel, compact = true)
            Text(
                "필압 → 크기 ${(canvas.selectedBrush.pressureSizeInfluence * 100).toInt()}% · 농도 ${(canvas.selectedBrush.pressureOpacityInfluence * 100).toInt()}%" +
                    if (canvas.selectedBrush.tiltSupported) " · 기울기 반영" else "",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFA9A9B0),
            )
        }
    }
}

@Composable
private fun PropertySlider(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall.tnum())
    }
    Slider(value = v.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
}

/**
 * The brush's real stroke: the brush engine (distance stamping, paper grain; ADR-0012) draws a sample
 * S-curve light → hard → light into an offscreen bitmap, cached by brush id + engine version
 * ([BrushPreviewRenderer]). Drawn off the main thread the first time; instant from the cache after.
 */
@Composable
internal fun StrokePreview(b: BrushPreset, modifier: Modifier, ink: Color = Color(0xFFE6E6E8)) {
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val inkArgb = ink.toArgb()
    val bitmap by produceState(
        initialValue = if (size.width > 0) BrushPreviewRenderer.cached(b, size.width, size.height, inkArgb) else null,
        b, size, inkArgb,
    ) {
        if (size.width > 0 && size.height > 0) {
            value = BrushPreviewRenderer.cached(b, size.width, size.height, inkArgb)
                ?: withContext(Dispatchers.Default) { BrushPreviewRenderer.preview(b, size.width, size.height, inkArgb) }
        }
    }
    Box(modifier.onSizeChanged { size = it }.testTag("brush_preview_${b.id}")) {
        bitmap?.let { bmp ->
            Image(bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSize())
        }
    }
}

/** Panel title row with a 48dp collapse button. */
@Composable
private fun PanelHeader(title: String, collapseDescription: String, collapseIcon: ImageVector, onCollapse: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = Color(0xFFA9A9B0), modifier = Modifier.weight(1f))
        IconButton(onClick = onCollapse) {
            Icon(collapseIcon, contentDescription = collapseDescription, tint = Color(0xFFA9A9B0))
        }
    }
}

/**
 * The colour and layer panel when closed: a 56dp rail with the current colour and a layers button.
 * Either one opens the panel again.
 */
@Composable
internal fun CollapsedColorLayerRail(canvas: CanvasState, onExpand: () -> Unit) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(StripBg)
            .padding(vertical = 6.dp)
            .testTag("studio_color_layer_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onExpand) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "색상·레이어 패널 펼치기", tint = Color(0xFFA9A9B0))
        }
        Box(
            Modifier
                .size(StudioTouchTarget)
                .clickable(onClick = onExpand)
                .semantics { contentDescription = "현재 색상 · 패널 펼치기" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(canvas.selectedColorArgb.toInt()))
                    .border(2.dp, Color.White, CircleShape),
            )
        }
        IconButton(onClick = onExpand) {
            Icon(Icons.Filled.Layers, contentDescription = "레이어 · 패널 펼치기", tint = Color(0xFFE6E6E8))
        }
    }
}

/** Right column: colour (palettes + HSV sliders) on top, layers below. */
@Composable
internal fun ColorAndLayerPanel(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel, onCollapse: () -> Unit) {
    Column(
        modifier = Modifier
            .width(276.dp)
            .fillMaxHeight()
            .background(PanelBg)
            .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.End))
            .testTag("studio_color_layer_panel"),
    ) {
        PanelHeader(
            "색상 · 레이어",
            collapseDescription = "색상·레이어 패널 접기",
            collapseIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            onCollapse = onCollapse,
        )
        ColorSection(ui, canvas, viewModel)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        LayerSection(ui, canvas, viewModel, Modifier.weight(1f))
    }
}

@Composable
private fun ColorSection(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel) {
    val argb = canvas.selectedColorArgb
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(argb.toInt(), it) }
    fun set(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2]) {
        viewModel.drawingController.setBrushColor(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL)
    }
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color(argb)).border(1.dp, Color(0xFF4A4B50), RoundedCornerShape(6.dp)))
            Spacer(Modifier.width(8.dp))
            Text("색  H ${hsv[0].toInt()}°  S ${(hsv[1] * 100).toInt()}%  V ${(hsv[2] * 100).toInt()}%", style = MaterialTheme.typography.labelMedium.tnum())
        }
        HueBar(hsv[0]) { set(h = it) }
        Slider(value = hsv[1], onValueChange = { set(s = it) }, valueRange = 0f..1f, modifier = Modifier.height(28.dp))
        Slider(value = hsv[2], onValueChange = { set(v = it) }, valueRange = 0f..1f, modifier = Modifier.height(28.dp))
        ui.palettes.firstOrNull()?.let { palette ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                palette.colorsArgb.take(9).forEach { c ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(c))
                            .border(if (c == argb) 2.dp else 1.dp, if (c == argb) Color(0xFF5B8DEF) else Color(0xFF4A4B50), RoundedCornerShape(4.dp))
                            .clickable { viewModel.commitBrushColor(c) },
                    )
                }
            }
        }
        if (ui.recentColors.isNotEmpty()) {
            Text("최근 색", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA9A9B0))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ui.recentColors.take(9).forEach { c ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(1.dp, Color(0xFF4A4B50), CircleShape)
                            .clickable { viewModel.commitBrushColor(c) },
                    )
                }
            }
        }
        TextButton(onClick = viewModel::toggleColorPanel) { Text("색상환·HEX 열기") }
    }
}

@Composable
private fun HueBar(hue: Float, onHue: (Float) -> Unit) {
    Box(Modifier.fillMaxWidth().height(28.dp)) {
        Canvas(Modifier.fillMaxWidth().height(10.dp).align(Alignment.Center)) {
            val steps = 36
            for (i in 0 until steps) {
                val c = Color(android.graphics.Color.HSVToColor(floatArrayOf(i * 360f / steps, 1f, 1f)))
                drawRect(c, topLeft = Offset(size.width * i / steps, 0f), size = androidx.compose.ui.geometry.Size(size.width / steps + 1f, size.height))
            }
        }
        Slider(value = hue, onValueChange = onHue, valueRange = 0f..359.9f, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun LayerSection(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("레이어 ${canvas.layers.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { viewModel.addLayer(LayerType.RASTER) }) { Text("＋ 레이어") }
            TextButton(onClick = { viewModel.addLayer(LayerType.VECTOR) }) { Text("＋ 벡터") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(canvas.layers.reversed(), key = { it.id }) { layer ->
                val active = canvas.activeLayerId == layer.id
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) Selected else Color.Transparent)
                        .clickable { viewModel.drawingController.selectLayer(layer.id) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.toggleLayerVisibility(layer.id) }, modifier = Modifier.size(StudioTouchTarget)) {
                            Icon(if (layer.props.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, contentDescription = "레이어 표시 전환")
                        }
                        Box(Modifier.width(4.dp).height(28.dp).background(if (layer.props.clippingMask) Color(0xFF5B8DEF) else Color.Transparent))
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(layer.props.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${blendKo(layer.props.blendMode.name)} · ${(layer.props.opacity * 100).toInt()}%" + if (layer.type == LayerType.VECTOR) " · 벡터" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8F8F97),
                            )
                        }
                    }
                    if (active) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = { viewModel.cycleLayerBlendMode(layer.id) }) { Text("혼합") }
                            TextButton(onClick = { viewModel.toggleLayerClipping(layer.id) }) { Text(if (layer.props.clippingMask) "클리핑 해제" else "클리핑") }
                            TextButton(onClick = { viewModel.toggleLayerAlphaLock(layer.id) }) { Text(if (layer.props.alphaLock) "잠금 해제" else "투명 잠금") }
                        }
                        LayerActions(
                            layer = layer,
                            isTop = canvas.layers.lastOrNull()?.id == layer.id,
                            isBottom = canvas.layers.firstOrNull()?.id == layer.id,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
    }
}

private fun blendKo(name: String) = when (name) {
    "NORMAL" -> "보통"
    "MULTIPLY" -> "곱하기"
    "SCREEN" -> "스크린"
    "OVERLAY" -> "오버레이"
    "ADD" -> "더하기"
    else -> name
}

/** Brush families for the pen picker tabs (like CLIP STUDIO's tool groups). */
private enum class BrushFamily(val labelKo: String) { ALL("전체"), PEN("펜"), PENCIL("연필"), PAINT("붓·채색"), AIR("에어·질감"), BLEND("섞기"), ERASER("지우개") }

private fun BrushPreset.family(): BrushFamily = when (brushType.name) {
    "INK_PEN", "MARKER" -> BrushFamily.PEN
    "PENCIL" -> BrushFamily.PENCIL
    "ROUND_BRUSH", "WATERCOLOR_STYLE", "OIL_STYLE" -> BrushFamily.PAINT
    "AIRBRUSH", "TEXTURE" -> BrushFamily.AIR
    "SMUDGE" -> BrushFamily.BLEND
    else -> BrushFamily.ERASER
}

/**
 * Pen picker window: brush families, every brush with a stroke preview, and the selected brush's
 * settings. Values the engine does not let the user edit yet (pressure curve, spacing) are shown
 * read-only rather than as controls that do nothing.
 */
@Composable
internal fun BrushPickerWindow(
    ui: StudioUiState,
    canvas: CanvasState,
    viewModel: StudioViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var family by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(BrushFamily.ALL) }
    val shown = (ui.customBrushes + ui.brushes).filter { family == BrushFamily.ALL || it.family() == family }
    val sel = canvas.selectedBrush
    Surface(color = PanelBg, shape = RoundedCornerShape(16.dp), tonalElevation = 8.dp, modifier = modifier) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("브러시 선택", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("닫기") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushFamily.entries.forEach { f ->
                    val on = f == family
                    Surface(
                        onClick = { family = f },
                        shape = RoundedCornerShape(14.dp),
                        color = if (on) Color(0xFF3D6FD8) else StudioRaised,
                    ) {
                        Text(f.labelKo, style = MaterialTheme.typography.labelMedium, color = Color.White, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(shown, key = { it.id }) { b ->
                    val selected = sel.id == b.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Selected else Color.Transparent)
                            .clickable {
                                viewModel.drawingController.selectBrush(b)
                                viewModel.selectTool(if (b.isEraser()) StudioTool.ERASER else StudioTool.BRUSH)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StrokePreview(b, Modifier.width(96.dp).height(30.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (b.isCustom) "★ ${b.nameKo}" else b.nameKo, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    b.family().labelKo,
                                    "필압 크기 ${(b.pressureSizeInfluence * 100).toInt()}%",
                                    if (b.tiltSupported) "기울기" else null,
                                    if (b.textureGrain > 0f) "질감" else null,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA9A9B0),
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
            Text("${sel.nameKo} 설정", style = MaterialTheme.typography.labelLarge)
            Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF4F1EA)), contentAlignment = Alignment.Center) {
                StrokePreview(sel, Modifier.fillMaxWidth(0.9f).height(34.dp), ink = Color(canvas.selectedColorArgb.toInt()))
            }
            PropertySlider("브러시 크기", "${canvas.brushSizePx.toInt()} px", canvas.brushSizePx, 1f..400f) { viewModel.drawingController.setBrushSize(it) }
            PropertySlider("불투명도", "${(canvas.brushOpacity * 100).toInt()}%", canvas.brushOpacity, 0.05f..1f) { viewModel.drawingController.setBrushOpacity(it) }
            PropertySlider("손떨림 보정", "${canvas.stabilization}", canvas.stabilization.toFloat(), 0f..100f) { viewModel.drawingController.setStabilization(it.toInt()) }
            StudioPreferenceControls(ui, viewModel, compact = true)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("도형 자동 보정", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(
                    checked = canvas.shapeAutoCorrectionEnabled,
                    onCheckedChange = viewModel.drawingController::setShapeAutoCorrection,
                )
            }
            // Spacing, pressure response and tilt are editable and recorded into each stroke.
            BrushSettingsSection(sel, viewModel)
            if (sel.isCustom) {
                TextButton(onClick = { viewModel.deleteCustomBrush(sel.id) }) { Text("이 내 브러시 삭제") }
            }
        }
    }
}

/**
 * Phone "full tools" layout: a quick size/opacity bar above a bottom bar with every tool, the current
 * colour, the pen picker and the layer panel.
 */
@Composable
internal fun MobileToolBars(ui: StudioUiState, canvas: CanvasState, viewModel: StudioViewModel, onOpenBrushPicker: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(StripBg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(onClick = onOpenBrushPicker, shape = RoundedCornerShape(8.dp), color = StudioRaised) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StrokePreview(canvas.selectedBrush, Modifier.width(40.dp).height(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(canvas.selectedBrush.nameKo, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 72.dp))
                }
            }
            Text("${canvas.brushSizePx.toInt()}", style = MaterialTheme.typography.labelSmall.tnum(), modifier = Modifier.width(28.dp))
            Slider(value = canvas.brushSizePx, onValueChange = viewModel.drawingController::setBrushSize, valueRange = 1f..400f, modifier = Modifier.weight(1f).semantics { contentDescription = "브러시 크기" })
            Text("${(canvas.brushOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall.tnum(), modifier = Modifier.width(34.dp))
            Slider(value = canvas.brushOpacity, onValueChange = viewModel.drawingController::setBrushOpacity, valueRange = 0.05f..1f, modifier = Modifier.weight(0.7f).semantics { contentDescription = "불투명도" })
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TOOLS.forEach { t ->
                val selected = ui.activeTool == t.tool
                Box(
                    Modifier
                        .size(StudioTouchTarget)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFF3D6FD8) else Color.Transparent)
                        .clickable { viewModel.selectTool(t.tool) }
                        .semantics { contentDescription = t.labelKo },
                    contentAlignment = Alignment.Center,
                ) { Icon(t.icon, contentDescription = null, tint = Color(0xFFE6E6E8)) }
            }
            Box(
                Modifier
                    .size(StudioTouchTarget)
                    .clickable { viewModel.toggleColorPanel() }
                    .semantics { contentDescription = "색상" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(canvas.selectedColorArgb.toInt()))
                        .border(2.dp, Color.White, CircleShape),
                )
            }
            IconButton(onClick = viewModel::toggleLayerPanel) { Icon(Icons.Filled.Layers, contentDescription = "레이어") }
            IconButton(onClick = viewModel::toggleEditPanel) { Icon(Icons.Filled.AutoAwesome, contentDescription = "선택·필터·불러오기·가이드") }
        }
    }
}

/**
 * "나중에 보정" switch (ADR-0013). Off: the line is smoothed while drawing and stays exactly as shown
 * when the pen is lifted. On: the line is shown as drawn and smoothed after the pen is lifted.
 */
@Composable
internal fun PostCorrectionToggle(ui: StudioUiState, viewModel: StudioViewModel, labelColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("나중에 보정", style = MaterialTheme.typography.bodySmall, color = labelColor)
            Text(
                if (ui.strokePostCorrection) "펜을 뗀 뒤 선을 다듬어요" else "그리는 동안 다듬어요 · 뗀 뒤에도 그대로",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF8E8E96),
            )
        }
        androidx.compose.material3.Switch(
            checked = ui.strokePostCorrection,
            onCheckedChange = viewModel::setStrokePostCorrection,
        )
    }
}
