package com.pashkite.artium.feature.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.tools.PixelAdjust
import com.pashkite.artium.core.model.Adjustment
import com.pashkite.artium.core.model.AdjustmentKind
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.MaskAction
import com.pashkite.artium.core.model.ToneKind
import com.pashkite.artium.core.model.Vec2
import kotlin.math.hypot
import kotlin.math.roundToInt

/* Masks, adjustment layers and blend modes of the selected layer (ADR-0036). */

/** From darkening through lightening to contrast and colour, as they are usually grouped. */
internal val BLEND_ORDER = with(BlendModeType.NORMAL) {
    listOf(
        this, BlendModeType.DARKEN, BlendModeType.MULTIPLY, BlendModeType.COLOR_BURN,
        BlendModeType.LIGHTEN, BlendModeType.SCREEN, BlendModeType.COLOR_DODGE, BlendModeType.ADD,
        BlendModeType.OVERLAY, BlendModeType.SOFT_LIGHT, BlendModeType.HARD_LIGHT, BlendModeType.DIFFERENCE, BlendModeType.EXCLUSION,
        BlendModeType.HUE, BlendModeType.SATURATION, BlendModeType.COLOR, BlendModeType.LUMINOSITY,
    )
}

internal fun blendLabelKo(mode: BlendModeType): String = when (mode) {
    BlendModeType.NORMAL -> "표준"
    BlendModeType.DARKEN -> "어둡게"
    BlendModeType.MULTIPLY -> "곱하기"
    BlendModeType.COLOR_BURN -> "색상 번"
    BlendModeType.LIGHTEN -> "밝게"
    BlendModeType.SCREEN -> "스크린"
    BlendModeType.COLOR_DODGE -> "색상 닷지"
    BlendModeType.ADD -> "더하기 (발광)"
    BlendModeType.OVERLAY -> "오버레이"
    BlendModeType.SOFT_LIGHT -> "소프트 라이트"
    BlendModeType.HARD_LIGHT -> "하드 라이트"
    BlendModeType.DIFFERENCE -> "차이"
    BlendModeType.EXCLUSION -> "제외"
    BlendModeType.HUE -> "색조"
    BlendModeType.SATURATION -> "채도"
    BlendModeType.COLOR -> "색상"
    BlendModeType.LUMINOSITY -> "광도"
}

/** A button that opens a list; [entries] are labels with what they do. */
@Composable
internal fun MenuButton(label: String, entries: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { open = true }, enabled = enabled) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { (text, act) -> DropdownMenuItem(text = { Text(text) }, onClick = { open = false; act() }) }
        }
    }
}

@Composable
internal fun BlendModeButton(layer: DrawingLayer, viewModel: StudioViewModel) {
    if (layer.type == LayerType.ADJUSTMENT) return
    MenuButton("혼합: ${blendLabelKo(layer.props.blendMode)}", BLEND_ORDER.map { m -> blendLabelKo(m) to { viewModel.setLayerBlendMode(layer.id, m) } })
}

/** The mask of the layer, the settings of an adjustment layer, and the button that adds one. */
@Composable
internal fun MaskAndAdjustment(layer: DrawingLayer, viewModel: StudioViewModel) {
    val canvas by viewModel.drawingController.state.collectAsStateWithLifecycle()
    if (layer.type == LayerType.ADJUSTMENT) {
        layer.props.adjustment?.let { a ->
            AdjustmentEditor(a, onChange = { viewModel.previewAdjustment(layer.id, it) }, onDone = { viewModel.commitAdjustment(layer.id, it) })
        }
        if (layer.maskBitmap == null) {
            Text("아래 레이어 전체에 적용돼요. 일부만 바꾸려면 마스크를 추가하세요.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    layer.props.tone?.takeIf { layer.type == LayerType.TONE }?.let { t ->
        ToneEditor(t, canvas.widthPx, canvas.heightPx, { viewModel.previewTone(layer.id, it) }, { viewModel.commitTone(layer.id, it) }, { viewModel.currentColor })
    }
    if (layer.type == LayerType.TEXT) TextButton(onClick = { viewModel.selectTool(StudioTool.TEXT) }) { Text("글자·말풍선 고치기") }
    if (layer.type == LayerType.PANELS) TextButton(onClick = { viewModel.selectTool(StudioTool.PANELS) }) { Text("컷 고치기") }
    if (layer.type == LayerType.GROUP) return
    val scroll = rememberScrollState()
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (layer.maskBitmap == null) {
            val add = ArrayList<Pair<String, () -> Unit>>()
            if (viewModel.hasSelection) {
                add += "선택한 곳만 보이기" to { viewModel.changeMask(layer.id, MaskAction.SHOW_SELECTION) }
                add += "선택한 곳 숨기기" to { viewModel.changeMask(layer.id, MaskAction.HIDE_SELECTION) }
            }
            add += "모두 보이게 시작" to { viewModel.changeMask(layer.id, MaskAction.REVEAL_ALL) }
            add += "모두 숨기고 시작" to { viewModel.changeMask(layer.id, MaskAction.HIDE_ALL) }
            MenuButton("＋ 마스크", add)
        } else {
            FilterChip(canvas.editingMask, { viewModel.editMask(!canvas.editingMask) }, { Text("마스크 칠하기") }, enabled = layer.props.hasLayerMask)
            FilterChip(layer.props.hasLayerMask, { viewModel.toggleMask(layer.id) }, { Text("마스크 켜기") })
            val more = arrayListOf("반전" to { viewModel.changeMask(layer.id, MaskAction.INVERT) })
            if (layer.type == LayerType.RASTER || layer.type == LayerType.REFERENCE) more += "그림에 적용하고 없애기" to { viewModel.changeMask(layer.id, MaskAction.APPLY) }
            more += "마스크 삭제" to { viewModel.changeMask(layer.id, MaskAction.REMOVE) }
            MenuButton("마스크 메뉴", more)
        }
        MenuButton("＋ 톤", ToneKind.entries.map { k -> k.labelKo to { viewModel.addToneLayer(k) } })
        MenuButton("＋ 보정 레이어", AdjustmentKind.entries.map { k -> k.labelKo to { viewModel.addAdjustmentLayer(k) } })
    }
    if (canvas.editingMask) {
        Text(if (layer.type == LayerType.TONE) "브러시로 칠한 곳에 톤이 나타나고, 지우개로 지우면 없어져요." else "브러시로 칠하면 보이고, 지우개로 지우면 숨겨져요. 그림은 그대로 남아요.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Colour gradients offered for the gradient map, dark to light. */
private val TONE_MAPS = listOf(
    "노을" to listOf(0xFF2B2140, 0xFFB5566B, 0xFFFFE6C4),
    "밤" to listOf(0xFF0B1026, 0xFF35528C, 0xFFD7E8F7),
    "봄" to listOf(0xFF4A3352, 0xFFE58FA8, 0xFFFFF6EC),
    "숲" to listOf(0xFF14251F, 0xFF4F8A5B, 0xFFF1F3C9),
    "세피아" to listOf(0xFF2A1B10, 0xFF9A7650, 0xFFFBF1DE),
    "흑백" to listOf(0xFF000000, 0xFFFFFFFF),
)

/** [onChange] while a value moves, [onDone] when it is let go. */
@Composable
internal fun AdjustmentEditor(value: Adjustment, onChange: (Adjustment) -> Unit, onDone: (Adjustment) -> Unit) {
    var draft by remember(value) { mutableStateOf(value) }

    @Composable
    fun amount(label: String, now: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String = { "${(it * 100).roundToInt()}" }, set: (Float) -> Adjustment) {
        Text("$label ${show(now)}", style = MaterialTheme.typography.labelSmall.tnum())
        Slider(value = now.coerceIn(range), onValueChange = { draft = set(it); onChange(draft) }, onValueChangeFinished = { onDone(draft) }, valueRange = range, modifier = Modifier.height(32.dp).semantics { contentDescription = label })
    }

    fun put(a: Adjustment) { draft = a; onDone(a) }
    val a = draft
    Column(Modifier.testTag("adjustment_editor"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (a.kind) {
            AdjustmentKind.HUE -> {
                amount("색조", a.hue, -180f..180f, { "${it.roundToInt()}°" }) { a.copy(hue = it) }
                amount("채도", a.saturation, -1f..1f) { a.copy(saturation = it) }
                amount("명도", a.lightness, -1f..1f) { a.copy(lightness = it) }
            }
            AdjustmentKind.LEVELS -> {
                amount("어두운 쪽", a.black, 0f..0.95f) { a.copy(black = it) }
                amount("중간", a.gamma, 0.2f..4f, { "%.2f".format(it) }) { a.copy(gamma = it) }
                amount("밝은 쪽", a.white, 0.05f..1f) { a.copy(white = it) }
            }
            AdjustmentKind.CURVES -> CurveEditor(a, onChange = { draft = it; onChange(it) }, onDone = ::put)
            AdjustmentKind.BRIGHTNESS -> {
                amount("밝기", a.brightness, -1f..1f) { a.copy(brightness = it) }
                amount("대비", a.contrast, -1f..1f) { a.copy(contrast = it) }
            }
            AdjustmentKind.BALANCE -> {
                amount("청록 ↔ 빨강", a.red, -1f..1f) { a.copy(red = it) }
                amount("자홍 ↔ 초록", a.green, -1f..1f) { a.copy(green = it) }
                amount("노랑 ↔ 파랑", a.blue, -1f..1f) { a.copy(blue = it) }
            }
            AdjustmentKind.GRADIENT_MAP -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TONE_MAPS.forEach { (name, stops) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { put(a.copy(stops = stops)) }.padding(vertical = 4.dp)) {
                        Box(
                            Modifier.size(56.dp, 28.dp).clip(RoundedCornerShape(6.dp)).background(Brush.horizontalGradient(stops.map { Color(it) }))
                                .border(if (a.stops == stops) 2.dp else 1.dp, if (a.stops == stops) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                        )
                        Text(name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            AdjustmentKind.POSTERIZE -> amount("단계", a.steps.toFloat(), 2f..16f, { "${it.roundToInt()}" }) { a.copy(steps = it.roundToInt()) }
            AdjustmentKind.THRESHOLD -> amount("기준", a.threshold, 0.02f..0.98f) { a.copy(threshold = it) }
            AdjustmentKind.INVERT -> Text("색을 반대로 바꿔요.", style = MaterialTheme.typography.labelSmall)
        }
        if (a != Adjustment(a.kind)) TextButton(onClick = { put(Adjustment(a.kind)) }) { Text("처음 값으로") }
    }
}

private enum class CurveChannel(val labelKo: String, val color: Color) { ALL("전체", Color(0xFFE6E6E8)), RED("빨강", Color(0xFFFF6B6B)), GREEN("초록", Color(0xFF5BD68A)), BLUE("파랑", Color(0xFF6EA8FF)) }

private fun Adjustment.points(c: CurveChannel) = when (c) { CurveChannel.ALL -> curve; CurveChannel.RED -> curveRed; CurveChannel.GREEN -> curveGreen; CurveChannel.BLUE -> curveBlue }
private fun Adjustment.with(c: CurveChannel, p: List<Vec2>) = when (c) { CurveChannel.ALL -> copy(curve = p); CurveChannel.RED -> copy(curveRed = p); CurveChannel.GREEN -> copy(curveGreen = p); CurveChannel.BLUE -> copy(curveBlue = p) }

/** Touch the line to add a point, drag to bend, drag a point well out of the box to remove it. */
@Composable
private fun CurveEditor(value: Adjustment, onChange: (Adjustment) -> Unit, onDone: (Adjustment) -> Unit) {
    var channel by remember { mutableStateOf(CurveChannel.ALL) }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        CurveChannel.entries.forEach { c -> FilterChip(channel == c, { channel = c }, { Text(c.labelKo) }) }
    }
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier.widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f).padding(8.dp).testTag("curve_box").pointerInput(channel) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun at(o: Offset) = Vec2(o.x / size.width, 1f - o.y / size.height)
                val reach = 28.dp.toPx() / size.width
                val start = now.points(channel).sortedBy { it.x }
                val p = at(down.position)
                var index = start.indices.minByOrNull { hypot(start[it].x - p.x, start[it].y - p.y) }?.takeIf { hypot(start[it].x - p.x, start[it].y - p.y) < reach } ?: -1
                val base = if (index >= 0) start else (start + Vec2(p.x.coerceIn(0.01f, 0.99f), p.y.coerceIn(0f, 1f))).sortedBy { it.x }.also { s -> index = s.indexOfFirst { it.x == p.x.coerceIn(0.01f, 0.99f) } }
                val end = index == 0 || index == base.lastIndex
                var latest = now.with(channel, base)
                change(latest)
                do {
                    val event = awaitPointerEvent()
                    val c = event.changes.first()
                    val q = at(c.position)
                    c.consume()
                    val out = q.x < -0.2f || q.x > 1.2f || q.y < -0.2f || q.y > 1.2f
                    val points = if (out && !end && base.size > 2) base.filterIndexed { i, _ -> i != index } else {
                        // A point stays between its neighbours, so that the line keeps running to the right.
                        val lo = if (index == 0) 0f else base[index - 1].x + 0.01f
                        val hi = if (index == base.lastIndex) 1f else base[index + 1].x - 0.01f
                        base.mapIndexed { i, b -> if (i == index) Vec2(q.x.coerceIn(lo, maxOf(lo, hi)), q.y.coerceIn(0f, 1f)) else b }
                    }
                    latest = now.with(channel, points)
                    if (c.pressed) change(latest)
                } while (event.changes.any { it.pressed })
                done(latest)
            }
        },
    ) {
        drawRect(Color(0xFF17171B))
        for (k in 1..3) {
            drawLine(Color(0xFF34343A), Offset(size.width * k / 4, 0f), Offset(size.width * k / 4, size.height))
            drawLine(Color(0xFF34343A), Offset(0f, size.height * k / 4), Offset(size.width, size.height * k / 4))
        }
        for (c in CurveChannel.entries) {
            val points = value.points(c)
            if (c != channel && points == Adjustment.STRAIGHT) continue
            val f = PixelAdjust.curve(points)
            val path = Path()
            for (i in 0..64) { val x = i / 64f; val y = (1f - f(x)) * size.height; if (i == 0) path.moveTo(0f, y) else path.lineTo(x * size.width, y) }
            drawPath(path, c.color.copy(alpha = if (c == channel) 1f else 0.35f), style = Stroke(if (c == channel) 2.dp.toPx() else 1.dp.toPx()))
        }
        for (p in value.points(channel)) {
            val o = Offset(p.x * size.width, (1f - p.y) * size.height)
            drawCircle(Color(0xFF17171B), 7.dp.toPx(), o)
            drawCircle(channel.color, 7.dp.toPx(), o, style = Stroke(2.dp.toPx()))
        }
    }
    Text("선을 눌러 점을 만들고 끌어서 휘게 해요. 점을 상자 밖으로 끌면 지워져요.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
