package com.pashkite.artium.feature.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.tools.FontBook
import com.pashkite.artium.core.drawing.tools.Lettering
import com.pashkite.artium.core.drawing.tools.Panels
import com.pashkite.artium.core.drawing.vector.LineEditing
import com.pashkite.artium.core.model.Balloon
import com.pashkite.artium.core.model.BalloonShape
import com.pashkite.artium.core.model.TextLook
import com.pashkite.artium.core.model.TextSide
import com.pashkite.artium.core.model.ToneKind
import com.pashkite.artium.core.model.ToneSpec
import com.pashkite.artium.core.model.Vec2
import kotlin.math.roundToInt

/* Bars and settings for lines, lettering, panels and tones (ADR-0037). */

/** What the tool in hand offers, above the canvas. */
@Composable
internal fun ComicToolBar(ui: StudioUiState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    // Read, so that the bar follows undo and a change of layer.
    val canvas by viewModel.drawingController.state.collectAsStateWithLifecycle()
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), tonalElevation = 4.dp) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp).testTag("comic_bar"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (ui.activeTool) {
                StudioTool.LINE_EDIT -> LineBar(viewModel, canvas.revision)
                StudioTool.PANELS -> PanelBar(viewModel, canvas.revision)
                StudioTool.TEXT -> LetteringBar(viewModel, canvas.revision)
                else -> Unit
            }
        }
    }
}

@Composable
private fun LineBar(viewModel: StudioViewModel, @Suppress("UNUSED_PARAMETER") revision: Any?) {
    val e = viewModel.lineEditor
    LineEditor.Mode.entries.forEach { m -> FilterChip(e.mode == m, { e.mode = m }, { Text(m.labelKo) }) }
    if (e.mode == LineEditor.Mode.BEND || e.mode == LineEditor.Mode.WIDTH) MenuButton("점 ${e.detail.labelKo}", LineEditing.Detail.entries.map { d -> d.labelKo to { e.detail = d } })
    if (e.line == null) {
        Text(if (e.mode == LineEditor.Mode.CUT) "자를 자리를 누르세요" else "고칠 선을 누르세요", style = MaterialTheme.typography.labelMedium)
        return
    }
    if (e.mode == LineEditor.Mode.JOIN) Text("이을 다른 선을 누르세요", style = MaterialTheme.typography.labelMedium)
    TextButton(onClick = { e.thicker(1.15f) }) { Text("굵게") }
    TextButton(onClick = { e.thicker(1 / 1.15f) }) { Text("가늘게") }
    TextButton(onClick = e::smooth) { Text("매끈하게") }
    TextButton(onClick = e::recolour) { Text("지금 색으로") }
    TextButton(onClick = e::rebrush) { Text("지금 브러시로") }
    TextButton(onClick = e::delete) { Text("선 삭제") }
}

@Composable
private fun PanelBar(viewModel: StudioViewModel, @Suppress("UNUSED_PARAMETER") revision: Any?) {
    val e = viewModel.panelEditor
    MenuButton(if (e.spec == null) "컷 만들기" else "새 모양", Panels.Layout.entries.map { l -> l.labelKo to { viewModel.makePanels(l) } })
    val spec = e.spec ?: return
    if (e.picked in spec.frames.indices) {
        FilterChip(e.joining, { e.joining = !e.joining }, { Text(if (e.joining) "합칠 컷을 누르세요" else "합치기") })
        TextButton(onClick = viewModel::selectPanel) { Text("이 컷만 선택") }
        TextButton(onClick = e::removePicked) { Text("컷 삭제") }
    } else Text("선을 그어 나누고, 눌러서 고르세요", style = MaterialTheme.typography.labelMedium)
    MenuButton("테두리 ${spec.borderPx.roundToInt()}px", listOf(0, 2, 4, 6, 8, 12).map { n -> "${n}px" to { e.set(spec.copy(borderPx = n.toFloat())) } })
    MenuButton("옆 간격 ${spec.gutterX.roundToInt()}px", listOf(0, 10, 20, 30, 50).map { n -> "${n}px" to { e.set(spec.copy(gutterX = n.toFloat())) } })
    MenuButton("위아래 간격 ${spec.gutterY.roundToInt()}px", listOf(0, 10, 20, 30, 50, 100, 200).map { n -> "${n}px" to { e.set(spec.copy(gutterY = n.toFloat())) } })
}

@Composable
private fun LetteringBar(viewModel: StudioViewModel, @Suppress("UNUSED_PARAMETER") revision: Any?) {
    val e = viewModel.lettering
    val t = e.content ?: return Text("캔버스를 눌러 글자를 넣고, 글자를 눌러 고르세요", style = MaterialTheme.typography.labelMedium)
    val look = t.look ?: TextLook()
    var size by remember { mutableStateOf(48f) }
    TextButton(onClick = viewModel::rewriteText) { Text("내용 고치기") }
    FontButton(look.font, viewModel) { id -> e.look { it.copy(font = id) } }
    Text("크기", style = MaterialTheme.typography.labelMedium)
    Slider(
        value = t.fontSizePx.coerceIn(8f, 300f), valueRange = 8f..300f, modifier = Modifier.width(120.dp).semantics { contentDescription = "글자 크기" },
        onValueChange = { v -> size = v; e.preview { it.copy(fontSizePx = v) } }, onValueChangeFinished = { e.finish { it.copy(fontSizePx = size) } },
    )
    BalloonButton(look.balloon?.shape ?: BalloonShape.NONE) { shape -> e.change { withBalloon(it, shape) } }
    look.balloon?.takeIf { it.shape != BalloonShape.NONE }?.let { b ->
        FilterChip(b.tail != null, { e.look { it.copy(balloon = b.copy(tail = if (b.tail != null) null else tailFor(t.position, b))) } }, { Text("꼬리") })
        TextButton(onClick = { e.change { withBalloon(it, b.shape, refit = true) } }) { Text("글자에 맞추기") }
    }
    FilterChip(t.bold, { e.change { it.copy(bold = !it.bold) } }, { Text("굵게") })
    FilterChip(look.vertical, { e.change { c -> c.copy(look = look.copy(vertical = !look.vertical)) } }, { Text("세로쓰기") })
    MenuButton("정렬 ${look.side.labelKo}", TextSide.entries.map { s -> s.labelKo to { e.look { it.copy(side = s) } } })
    MenuButton("줄 간격 ${(look.lineSpacing * 100).roundToInt()}%", listOf(100, 115, 130, 150, 180).map { n -> "$n%" to { e.look { it.copy(lineSpacing = n / 100f) } } })
    MenuButton("자간 ${(look.letterSpacing * 100).roundToInt()}%", listOf(-10, -5, 0, 5, 10, 20).map { n -> "$n%" to { e.look { it.copy(letterSpacing = n / 100f) } } })
    MenuButton("외곽선 ${look.outlinePx.roundToInt()}px", listOf(0, 2, 4, 6, 10, 16).map { n -> "${n}px" to { e.look { it.copy(outlinePx = n.toFloat()) } } })
    MenuButton("기울기 ${look.rotationDeg.roundToInt()}°", listOf(-30, -15, -8, 0, 8, 15, 30, 90).map { n -> "$n°" to { e.look { it.copy(rotationDeg = n.toFloat()) } } })
    MenuButton(
        "지금 색으로",
        listOf(
            "글자" to { e.change { it.copy(colorArgb = viewModel.currentColor) } },
            "외곽선" to { e.look { it.copy(outlineArgb = viewModel.currentColor) } },
            "말풍선 안" to { e.look { l -> l.copy(balloon = l.balloon?.copy(fillArgb = viewModel.currentColor)) } },
            "말풍선 선" to { e.look { l -> l.copy(balloon = l.balloon?.copy(lineArgb = viewModel.currentColor)) } },
        ),
    )
}

private fun tailFor(at: Vec2, b: Balloon) = Vec2(at.x + b.halfWidth * 0.5f, at.y + b.halfHeight * 1.7f)

internal fun withBalloon(t: com.pashkite.artium.core.drawing.layer.TextLayerContent, shape: BalloonShape, refit: Boolean = false): com.pashkite.artium.core.drawing.layer.TextLayerContent {
    val look = t.look ?: TextLook()
    if (shape == BalloonShape.NONE) return t.copy(look = look.copy(balloon = null))
    val old = look.balloon
    val (w, h) = Lettering.fit(t, shape)
    val b = when {
        old == null -> Balloon(shape, w, h, lineWidthPx = (t.fontSizePx * 0.08f).coerceIn(2f, 12f)).let { if (shape == BalloonShape.BOX) it else it.copy(tail = tailFor(t.position, it)) }
        refit -> old.copy(shape = shape, halfWidth = w, halfHeight = h)
        else -> old.copy(shape = shape, halfWidth = maxOf(old.halfWidth, w), halfHeight = maxOf(old.halfHeight, h))
    }
    return t.copy(look = look.copy(balloon = b))
}

@Composable
private fun BalloonButton(now: BalloonShape, pick: (BalloonShape) -> Unit) = MenuButton("말풍선 ${now.labelKo}", BalloonShape.entries.map { s -> s.labelKo to { pick(s) } })

@Composable
private fun FontButton(now: String, viewModel: StudioViewModel, pick: (String) -> Unit) {
    val own by viewModel.ownFonts.collectAsStateWithLifecycle()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importFont(uri, pick) }
    val all = FontBook.BUILT_IN + own
    MenuButton("글꼴 ${all.firstOrNull { it.id == now }?.name ?: "없는 글꼴"}", all.map { f -> f.name to { pick(f.id) } } + ("＋ 내 글꼴 파일 (TTF·OTF)" to { open.launch(arrayOf("*/*")) }))
}

/** New text where the canvas was tapped, or other words for the text that is selected. */
@Composable
internal fun LetteringDialog(rewrite: Boolean, viewModel: StudioViewModel) {
    val old = if (rewrite) viewModel.lettering.content else null
    var text by remember { mutableStateOf(old?.text.orEmpty()) }
    var shape by remember { mutableStateOf(viewModel.newBalloon) }
    var font by remember { mutableStateOf(viewModel.newFont) }
    AlertDialog(
        onDismissRequest = viewModel::cancelText,
        title = { Text(if (rewrite) "내용 고치기" else "글자 넣기") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(1000) }, label = { Text("내용") }, minLines = 2, modifier = Modifier.heightIn(max = 220.dp).testTag("lettering_text"))
                if (!rewrite) {
                    Row { BalloonButton(shape) { shape = it }; FontButton(font, viewModel) { font = it } }
                    Text("크기, 색, 모양은 넣은 뒤에 위쪽 막대에서 언제든 고칠 수 있어요.", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (rewrite) viewModel.commitRewrite(text) else viewModel.commitText(text, shape, font) }) { Text(if (rewrite) "고치기" else "넣기") } },
        dismissButton = { TextButton(onClick = viewModel::cancelText) { Text("취소") } },
    )
}

private enum class ToneShade(val labelKo: String) { EVEN("고르게"), DOWN("위에서 아래로 옅게"), UP("아래에서 위로 옅게"), RIGHT("왼쪽에서 오른쪽으로 옅게"), LEFT("오른쪽에서 왼쪽으로 옅게") }

/** [onChange] while a value moves, [onDone] when it is let go. */
@Composable
internal fun ToneEditor(value: ToneSpec, width: Int, height: Int, onChange: (ToneSpec) -> Unit, onDone: (ToneSpec) -> Unit, currentColor: () -> Long) {
    var t by remember(value) { mutableStateOf(value) }
    fun put(n: ToneSpec) { t = n; onDone(n) }

    @Composable
    fun amount(label: String, now: Float, range: ClosedFloatingPointRange<Float>, show: String, set: (Float) -> ToneSpec) {
        Text("$label $show", style = MaterialTheme.typography.labelSmall.tnum())
        Slider(value = now.coerceIn(range), onValueChange = { t = set(it); onChange(t) }, onValueChangeFinished = { onDone(t) }, valueRange = range, modifier = Modifier.height(32.dp).semantics { contentDescription = label })
    }
    val w = width.toFloat(); val h = height.toFloat()
    val rays = t.kind == ToneKind.FOCUS || t.kind == ToneKind.SPEED
    Column(Modifier.testTag("tone_editor"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ToneKind.entries.forEach { k -> FilterChip(t.kind == k, { put(t.copy(kind = k, angleDeg = if (k == ToneKind.SPEED && t.kind != k) 0f else t.angleDeg)) }, { Text(k.labelKo) }) }
        }
        amount(if (rays) "굵기" else "진하기", t.density, 0.02f..0.95f, "${(t.density * 100).roundToInt()}%") { t.copy(density = it) }
        amount("간격", t.spacingPx, 4f..80f, "${t.spacingPx.roundToInt()}px") { t.copy(spacingPx = it) }
        if (t.kind != ToneKind.SAND && t.kind != ToneKind.FOCUS) amount("각도", t.angleDeg, -90f..90f, "${t.angleDeg.roundToInt()}°") { t.copy(angleDeg = it) }
        if (t.kind == ToneKind.FOCUS) {
            val c = t.center ?: Vec2(w / 2, h / 2)
            amount("가운데 비우기", t.clear, 0.02f..0.95f, "${(t.clear * 100).roundToInt()}%") { t.copy(clear = it) }
            amount("중심 가로", c.x / w, 0f..1f, "${(c.x / w * 100).roundToInt()}%") { t.copy(center = Vec2(it * w, c.y)) }
            amount("중심 세로", c.y / h, 0f..1f, "${(c.y / h * 100).roundToInt()}%") { t.copy(center = Vec2(c.x, it * h)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (rays) TextButton(onClick = { put(t.copy(seed = t.seed + 1)) }) { Text("다시 뿌리기") }
            else MenuButton("그라데이션", ToneShade.entries.map { s ->
                s.labelKo to {
                    val ends = when (s) {
                        ToneShade.EVEN -> null to null
                        ToneShade.DOWN -> Vec2(0f, 0f) to Vec2(0f, h)
                        ToneShade.UP -> Vec2(0f, h) to Vec2(0f, 0f)
                        ToneShade.RIGHT -> Vec2(0f, 0f) to Vec2(w, 0f)
                        ToneShade.LEFT -> Vec2(w, 0f) to Vec2(0f, 0f)
                    }
                    put(t.copy(from = ends.first, to = ends.second))
                }
            })
            TextButton(onClick = { put(t.copy(colorArgb = currentColor())) }) { Text("지금 색으로") }
        }
        if (t.from != null && !rays) amount("끝 진하기", t.densityEnd, 0f..0.95f, "${(t.densityEnd * 100).roundToInt()}%") { t.copy(densityEnd = it) }
    }
}
