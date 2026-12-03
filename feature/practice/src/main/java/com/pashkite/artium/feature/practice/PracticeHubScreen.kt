package com.pashkite.artium.feature.practice

import androidx.compose.foundation.Image
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * Practice Hub Screen (UI05, UI07–UI10, UI14):
 * Croquis (15-min class + 108 offline poses), Copy Study (split/overlay/tracing separation),
 * 3D Articulated Mannequin (52 joints incl. fingers + 20 presets), and Paper Sketch Capture (B03).
 */
@Composable
fun PracticeHubScreen(
    modifier: Modifier = Modifier,
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = ui.activeTab.ordinal) {
            PracticeHubTab.entries.forEach { tab ->
                Tab(
                    selected = ui.activeTab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text(tab.labelKo) },
                )
            }
        }

        ui.statusMessageKo?.let { msg ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }

        when (ui.activeTab) {
            PracticeHubTab.CROQUIS -> CroquisTabContent(ui, viewModel)
            PracticeHubTab.COPY_STUDY -> CopyStudyTabContent(ui, viewModel)
            PracticeHubTab.MANNEQUIN_3D -> Mannequin3DTabContent(ui, viewModel)
            PracticeHubTab.PAPER_SKETCH -> PaperSketchTabContent()
        }
    }
}

@Composable
private fun ReferenceImageView(
    image: com.pashkite.artium.core.content.ReferenceImage?,
    viewModel: PracticeViewModel,
    modifier: Modifier = Modifier,
    grayscale: Boolean = false,
    flip: Boolean = false,
    alpha: Float = 1f,
    grid: Boolean = false,
) {
    val bmp = remember(image?.id) { image?.let { viewModel.images.bitmap(it, 1280) } }
    Box(modifier = modifier.background(androidx.compose.ui.graphics.Color(0xFFF4EFE8))) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = image?.let { "${it.title}, ${it.author}" },
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alpha = alpha,
                colorFilter = if (grayscale) {
                    androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (flip) -1f else 1f },
            )
        } else {
            Text("자료 이미지가 없습니다", modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodySmall)
        }
        if (grid) GridOverlay(Modifier.fillMaxSize())
    }
}

@Composable
private fun GridOverlay(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val c = androidx.compose.ui.graphics.Color(0x665B8DEF)
        for (k in 1..3) {
            val x = size.width * k / 4f
            val y = size.height * k / 4f
            drawLine(c, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1.5f)
            drawLine(c, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.5f)
        }
    }
}

/** Simple pressure-aware sketch pad for croquis and copy study (S Pen pressure changes the line width). */
@Composable
private fun SketchPad(modifier: Modifier, clearKey: Any, grid: Boolean = false) {
    val strokes = remember(clearKey) { androidx.compose.runtime.mutableStateListOf<List<Pair<androidx.compose.ui.geometry.Offset, Float>>>() }
    val current = remember(clearKey) { androidx.compose.runtime.mutableStateListOf<Pair<androidx.compose.ui.geometry.Offset, Float>>() }
    Column(modifier) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color.White)
                .pointerInput(clearKey) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        current.clear()
                        current += down.position to down.pressure
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            current += ch.position to ch.pressure
                            ch.consume()
                        }
                        if (current.size > 1) strokes += current.toList()
                        current.clear()
                    }
                },
        ) {
            if (grid) GridOverlay(Modifier.fillMaxSize())
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                fun draw(pts: List<Pair<androidx.compose.ui.geometry.Offset, Float>>) {
                    for (i in 0 until pts.lastIndex) {
                        val w = 1.5f + 5f * pts[i + 1].second.coerceIn(0f, 1f)
                        drawLine(androidx.compose.ui.graphics.Color(0xFF202024), pts[i].first, pts[i + 1].first, w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                strokes.forEach { draw(it) }
                draw(current)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }) { Text("되돌리기") }
            OutlinedButton(onClick = { strokes.clear() }) { Text("모두 지우기") }
        }
    }
}

@Composable
private fun CroquisTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    val step = ui.croquisSteps.getOrNull(ui.currentCroquisIndex)
    val image = ui.croquisImages.getOrNull(ui.currentCroquisIndex)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) viewModel.onAppBackgrounded()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!ui.croquisRunning) {
            Text("크로키", style = MaterialTheme.typography.titleLarge)
            Text("시간 안에 포즈의 흐름과 비율만 빠르게 잡는 연습입니다. 자료는 앱에 들어 있는 인체 습작·조각·해부도에서 매번 다르게 고릅니다.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CroquisPreset.entries.toList()) { p ->
                    FilterChip(
                        selected = ui.croquisPreset == p,
                        onClick = { viewModel.selectCroquisPreset(p) },
                        label = { Text("${p.labelKo} · ${p.totalSeconds / 60}분") },
                    )
                }
            }
            Button(onClick = { viewModel.startCroquis() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (ui.croquisFinished) "다시 시작 (${ui.croquisPreset.labelKo})" else "시작 (${ui.croquisPreset.labelKo})")
            }
            if (ui.croquisFinished) {
                Text("수고했어요. 방금 그린 그림은 아래에서 원본과 비교해 볼 수 있습니다.", style = MaterialTheme.typography.bodyMedium)
            } else {
                val preview = ui.croquisPreview
                Text("이런 자료가 나옵니다", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(preview, key = { it.id }) { img ->
                        val thumb = remember(img.id) { viewModel.images.bitmap(img, 240) }
                        Box(Modifier.size(width = 84.dp, height = 112.dp).background(androidx.compose.ui.graphics.Color(0xFFF4EFE8))) {
                            thumb?.let { Image(it.asImageBitmap(), contentDescription = img.title, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        } else if (step != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${ui.currentCroquisIndex + 1} / ${ui.croquisSteps.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = viewModel::toggleCroquisPause) { Text(if (ui.croquisPaused) "재개" else "일시정지") }
                OutlinedButton(onClick = viewModel::nextCroquisPose) { Text("다음") }
                OutlinedButton(onClick = viewModel::stopCroquis) { Text("끝내기") }
            }
            androidx.compose.material3.LinearProgressIndicator(
                progress = { 1f - ui.croquisRemainingSeconds / step.durationSeconds.toFloat().coerceAtLeast(1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (ui.croquisRunning || ui.croquisFinished) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val wide = maxWidth > maxHeight
                val ref: @Composable (Modifier) -> Unit = { m ->
                    Box(m) {
                        ReferenceImageView(image, viewModel, Modifier.fillMaxSize())
                        if (ui.croquisRunning) {
                            Surface(
                                color = androidx.compose.ui.graphics.Color(0xCC1E1F22),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            ) {
                                val r = ui.croquisRemainingSeconds
                                Text(
                                    (if (ui.croquisPaused) "일시정지 " else "") + "%d:%02d".format(r / 60, r % 60),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
                if (wide) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ref(Modifier.weight(1f).fillMaxSize())
                        SketchPad(Modifier.weight(1f).fillMaxSize(), clearKey = ui.currentCroquisIndex)
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ref(Modifier.fillMaxWidth().weight(1f))
                        SketchPad(Modifier.fillMaxWidth().weight(1f), clearKey = ui.currentCroquisIndex)
                    }
                }
            }
            image?.let { Text(it.creditKo, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun CopyStudyTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    val cs = ui.copyStudy
    val original = ui.copyOriginals.firstOrNull { it.id == ui.copyOriginalId }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("모작 원본 고르기 · ${ui.copyOriginals.size}점", style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ui.copyOriginals, key = { it.id }) { img ->
                val thumb = remember(img.id) { viewModel.images.bitmap(img, 240) }
                val selected = img.id == ui.copyOriginalId
                Box(
                    Modifier
                        .size(width = 76.dp, height = 96.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color(0xFFF4EFE8))
                        .padding(if (selected) 3.dp else 0.dp)
                        .clickable { viewModel.selectCopyOriginal(img.id) },
                ) {
                    thumb?.let {
                        Image(it.asImageBitmap(), contentDescription = img.title, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)))
                    }
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CopyStudyDisplayMode.entries.toList()) { mode ->
                FilterChip(selected = cs.displayMode == mode, onClick = { viewModel.setCopyDisplayMode(mode) }, label = { Text(mode.labelKo) })
            }
            item { FilterChip(selected = cs.grayscaleReference, onClick = viewModel::toggleCopyGrayscale, label = { Text("흑백") }) }
            item { FilterChip(selected = cs.flipHorizontal, onClick = viewModel::toggleCopyFlip, label = { Text("좌우 반전") }) }
            item { FilterChip(selected = cs.showGrid, onClick = viewModel::toggleCopyGrid, label = { Text("격자") }) }
        }
        if (cs.displayMode != CopyStudyDisplayMode.SPLIT) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("원본 투명도 ${(cs.overlayOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = cs.overlayOpacity, onValueChange = viewModel::setCopyOpacity, valueRange = 0.05f..1f, modifier = Modifier.weight(1f))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            if (cs.displayMode == CopyStudyDisplayMode.SPLIT) {
                val wide = maxWidth > maxHeight
                if (wide) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReferenceImageView(original, viewModel, Modifier.weight(1f).fillMaxSize(), cs.grayscaleReference, cs.flipHorizontal, grid = cs.showGrid)
                        SketchPad(Modifier.weight(1f).fillMaxSize(), clearKey = original?.id ?: "", grid = cs.showGrid)
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReferenceImageView(original, viewModel, Modifier.fillMaxWidth().weight(1f), cs.grayscaleReference, cs.flipHorizontal, grid = cs.showGrid)
                        SketchPad(Modifier.fillMaxWidth().weight(1f), clearKey = original?.id ?: "", grid = cs.showGrid)
                    }
                }
            } else {
                // Overlay compare / tracing: the original lies under the drawing at the chosen opacity.
                Box(Modifier.fillMaxSize()) {
                    ReferenceImageView(original, viewModel, Modifier.fillMaxSize(), cs.grayscaleReference, cs.flipHorizontal, alpha = cs.overlayOpacity, grid = cs.showGrid)
                    SketchPadTransparent(Modifier.fillMaxSize(), clearKey = original?.id ?: "")
                }
            }
        }
        original?.let { Text(it.creditKo + (if (it.modificationNote.isNotBlank()) " · 수정: ${it.modificationNote}" else ""), style = MaterialTheme.typography.labelSmall) }
        Button(onClick = viewModel::logCopyStudyAttempt) {
            Text(if (cs.isTracingSession) "트레이싱 연습으로 완료 기록" else "모작 완료 기록")
        }
    }
}

/** Drawing layer without its own background, for drawing on top of the original. */
@Composable
private fun SketchPadTransparent(modifier: Modifier, clearKey: Any) {
    val strokes = remember(clearKey) { androidx.compose.runtime.mutableStateListOf<List<Pair<androidx.compose.ui.geometry.Offset, Float>>>() }
    val current = remember(clearKey) { androidx.compose.runtime.mutableStateListOf<Pair<androidx.compose.ui.geometry.Offset, Float>>() }
    androidx.compose.foundation.Canvas(
        modifier.pointerInput(clearKey) {
            awaitEachGesture {
                val down = awaitFirstDown()
                current.clear()
                current += down.position to down.pressure
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    current += ch.position to ch.pressure
                    ch.consume()
                }
                if (current.size > 1) strokes += current.toList()
                current.clear()
            }
        },
    ) {
        fun draw(pts: List<Pair<androidx.compose.ui.geometry.Offset, Float>>) {
            for (i in 0 until pts.lastIndex) {
                val w = 1.5f + 5f * pts[i + 1].second.coerceIn(0f, 1f)
                drawLine(androidx.compose.ui.graphics.Color(0xFFD03A3A), pts[i].first, pts[i + 1].first, w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        strokes.forEach { draw(it) }
        draw(current)
    }
}

private val FINGER_PREFIXES = listOf("thumb", "index", "middle", "ring", "pinky")

@Composable
private fun Mannequin3DTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    // Rendering takes ~15-50 ms on the CPU; keep it off the main thread so sliders and dragging stay smooth.
    val rendered by produceState<android.graphics.Bitmap?>(initialValue = null, ui.skeleton, ui.camera) {
        value = withContext(Dispatchers.Default) { Mannequin3DEngine.renderToBitmap(ui.skeleton, ui.camera, 560, 560) }
    }
    val selectedJoint = ui.skeleton.firstOrNull { it.id == ui.selectedJointId }
    var showFingers by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("3D 관절 인체 마네킹 (${ui.skeleton.size}관절 · 손가락 리깅 포함)", style = MaterialTheme.typography.titleMedium)
            Text("그림을 끌어 돌려 보세요. 빛 방향을 바꾸면 그림자와 바닥 그림자가 함께 바뀝니다.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        // One finger turns the view around the figure; two fingers move it and pinch to zoom.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    val pan = event.calculatePan()
                                    viewModel.panZoomCamera(pan.x / size.width * 2.9f, -pan.y / size.height * 2.9f, event.calculateZoom())
                                } else if (pressed.size == 1) {
                                    val d = pressed[0].positionChange()
                                    viewModel.orbitCamera(d.x * 0.4f, d.y * 0.3f)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                rendered?.let {
                    Image(bitmap = it.asImageBitmap(), contentDescription = "3D 인체 마네킹 (입체 렌더)", modifier = Modifier.fillMaxSize())
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CameraViewPreset.entries) { vp ->
                    FilterChip(
                        selected = ui.camera.yawDeg == vp.yawDeg && ui.camera.pitchDeg == vp.pitchDeg,
                        onClick = { viewModel.setCameraPreset(vp) },
                        label = { Text(vp.labelKo) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("직교 투영")
                Switch(checked = ui.camera.orthographic, onCheckedChange = { viewModel.toggleOrthographic() })
                Text("바닥 그림자")
                Switch(checked = ui.camera.showFloorShadow, onCheckedChange = { viewModel.toggleFloorShadow() })
            }
            Text("좌우 회전 ${ui.camera.yawDeg.toInt()}° · 위아래 ${ui.camera.pitchDeg.toInt()}°", style = MaterialTheme.typography.bodySmall)
            Slider(value = ui.camera.yawDeg, onValueChange = viewModel::setCameraYaw, valueRange = -180f..180f)
            Slider(value = ui.camera.pitchDeg, onValueChange = viewModel::setCameraPitch, valueRange = -30f..80f)
            Text("거리(확대) ${"%.1f".format(ui.camera.distance)}", style = MaterialTheme.typography.bodySmall)
            Slider(value = ui.camera.distance, onValueChange = viewModel::setCameraDistance, valueRange = 1.6f..6f)
            Text("빛 방향 ${ui.camera.lightAzimuthDeg.toInt()}° · 빛 높이 ${ui.camera.lightElevationDeg.toInt()}°", style = MaterialTheme.typography.bodySmall)
            Slider(value = ui.camera.lightAzimuthDeg, onValueChange = viewModel::setLightAzimuth, valueRange = -180f..180f)
            Slider(value = ui.camera.lightElevationDeg, onValueChange = viewModel::setLightElevation, valueRange = 10f..85f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::resetMannequinView) { Text("시점 초기화") }
                Button(onClick = viewModel::exportMannequinPng, enabled = !ui.mannequinExporting) {
                    Text(if (ui.mannequinExporting) "저장 중…" else "PNG로 저장")
                }
            }
        }
        item {
            var poseName by remember { mutableStateOf("") }
            Text("내 포즈 저장·불러오기", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = poseName,
                    onValueChange = { poseName = it.take(40) },
                    label = { Text("포즈 이름") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { viewModel.saveMannequinPose(poseName); poseName = "" }) { Text("저장") }
            }
            if (ui.savedPoses.isEmpty()) {
                Text("저장한 포즈가 없습니다.", style = MaterialTheme.typography.bodySmall)
            } else {
                ui.savedPoses.forEach { pose ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(pose.name, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.loadMannequinPose(pose) }) { Text("불러오기") }
                        TextButton(onClick = { viewModel.deleteMannequinPose(pose) }) { Text("지우기") }
                    }
                }
            }
        }
        item {
            Text("내장 포즈 프리셋 (${Mannequin3DEngine.PRESETS.size}종)", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Mannequin3DEngine.PRESETS, key = { it.id }) { preset ->
                    OutlinedButton(onClick = { viewModel.applyMannequinPreset(preset) }) {
                        Text(preset.nameKo)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("관절 고르기", style = MaterialTheme.typography.titleSmall)
                FilterChip(selected = showFingers, onClick = { showFingers = !showFingers }, label = { Text("손가락") })
            }
            val joints = ui.skeleton.filter { j -> FINGER_PREFIXES.any { j.id.startsWith(it) } == showFingers }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(joints, key = { it.id }) { j ->
                    FilterChip(selected = j.id == ui.selectedJointId, onClick = { viewModel.selectJoint(j.id) }, label = { Text(j.nameKo) })
                }
            }
        }
        if (selectedJoint != null) {
            item {
                val l = selectedJoint.limits
                Text("${selectedJoint.nameKo} 회전", style = MaterialTheme.typography.titleSmall)
                AxisSlider("앞뒤(X)", selectedJoint.rotXDeg, l.minXDeg, l.maxXDeg) { viewModel.rotateSelectedJoint(it, selectedJoint.rotYDeg, selectedJoint.rotZDeg) }
                AxisSlider("비틀기(Y)", selectedJoint.rotYDeg, l.minYDeg, l.maxYDeg) { viewModel.rotateSelectedJoint(selectedJoint.rotXDeg, it, selectedJoint.rotZDeg) }
                AxisSlider("좌우(Z)", selectedJoint.rotZDeg, l.minZDeg, l.maxZDeg) { viewModel.rotateSelectedJoint(selectedJoint.rotXDeg, selectedJoint.rotYDeg, it) }
                OutlinedButton(onClick = { viewModel.applyMannequinPreset(Mannequin3DEngine.PRESETS.first()) }) { Text("기본 자세로") }
            }
        }
    }
}

@Composable
private fun AxisSlider(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    if (min >= max) {
        Text("$label: 이 관절은 이 방향으로 움직이지 않습니다", style = MaterialTheme.typography.bodySmall)
        return
    }
    Text("$label ${value.toInt()}° (${min.toInt()}°~${max.toInt()}°)", style = MaterialTheme.typography.bodySmall)
    Slider(value = value, onValueChange = onChange, valueRange = min..max)
}

@Composable
private fun PaperSketchTabContent() {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("종이 스케치 촬영 및 보정", style = MaterialTheme.typography.titleLarge)
        Text(
            "종이 스케치북에 그린 그림을 카메라/갤러리로 불러오면 4모서리 원근 보정(Homography), 90° 회전, 명암 대비 정리 후 오프라인 루브릭 점검으로 연결할 수 있습니다.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("보정 파이프라인 준비 완료", style = MaterialTheme.typography.titleSmall)
                Text("• 4점 원근 투시 평면화 (`PaperSketchCorrector.correctFourCornerPerspective`)\n• 90° 단위 회전 및 흑백 명암 강화\n• 외부 서버 전송 없이 100% 기기 내 처리", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
