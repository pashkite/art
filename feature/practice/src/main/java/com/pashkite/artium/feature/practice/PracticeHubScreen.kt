package com.pashkite.artium.feature.practice

import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.LaunchedEffect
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
            PracticeHubTab.PAPER_SKETCH -> PaperSketchTabContent(ui, viewModel)
        }
    }
}

private data class PracticeReferenceBitmap(val bitmap: android.graphics.Bitmap?, val loading: Boolean)

@Composable
private fun rememberPracticeReferenceBitmap(
    image: com.pashkite.artium.core.content.ReferenceImage?,
    viewModel: PracticeViewModel,
    maxSide: Int,
): PracticeReferenceBitmap {
    val library = viewModel.images
    var result by remember(library, image, maxSide) {
        val cached = image?.let { library.cachedBitmap(it, maxSide) }
        mutableStateOf(PracticeReferenceBitmap(cached, image != null && cached == null))
    }
    LaunchedEffect(library, image, maxSide) {
        if (image != null && result.loading) {
            result = PracticeReferenceBitmap(library.bitmapInBackground(image, maxSide), false)
        }
    }
    return result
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
    timedPose: Boolean = false,
) {
    // Timed croquis keeps the existing synchronous pose contract until the
    // timer can wait for explicit image readiness at each transition.
    val reference = if (timedPose) {
        PracticeReferenceBitmap(remember(image?.id) { image?.let { viewModel.images.bitmap(it, 1280) } }, false)
    } else {
        rememberPracticeReferenceBitmap(image, viewModel, 1280)
    }
    val bmp = reference.bitmap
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
            Text(if (reference.loading) "자료 이미지 불러오는 중" else "자료 이미지가 없습니다", modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodySmall)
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
            Button(onClick = { viewModel.startCroquis() }, enabled = ui.referenceCatalogReady, modifier = Modifier.fillMaxWidth()) {
                Text(if (!ui.referenceCatalogReady) "자료 목록 불러오는 중" else if (ui.croquisFinished) "다시 시작 (${ui.croquisPreset.labelKo})" else "시작 (${ui.croquisPreset.labelKo})")
            }
            if (ui.croquisFinished) {
                Text("수고했어요. 방금 그린 그림은 아래에서 원본과 비교해 볼 수 있습니다.", style = MaterialTheme.typography.bodyMedium)
            } else {
                val preview = ui.croquisPreview
                Text("이런 자료가 나옵니다", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(preview, key = { it.id }) { img ->
                        val thumb = rememberPracticeReferenceBitmap(img, viewModel, 240).bitmap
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
                        ReferenceImageView(image, viewModel, Modifier.fillMaxSize(), timedPose = true)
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
                val thumb = rememberPracticeReferenceBitmap(img, viewModel, 240).bitmap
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
                OutlinedButton(onClick = viewModel::sendMannequinToStudio) { Text("드로잉으로 보내기") }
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
private fun PaperSketchTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    val paper = ui.paper
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.loadPaperPhoto(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> viewModel.onPaperCameraResult(ok) }
    val reference = ui.copyOriginals.firstOrNull { it.id == paper.referenceId }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("종이 스케치 촬영·보정", style = MaterialTheme.typography.titleLarge)
            Text(
                "스케치북에 그린 그림을 찍거나 사진에서 골라, 비스듬히 찍힌 종이를 반듯하게 펴고 원본과 비교한 뒤 스스로 점검합니다. 사진은 기기 밖으로 나가지 않습니다.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !paper.busy) {
                    Text("사진 고르기")
                }
                OutlinedButton(
                    onClick = {
                        try {
                            takePhoto.launch(viewModel.paperCameraUri())
                        } catch (e: android.content.ActivityNotFoundException) {
                            viewModel.reportPaperError("카메라 앱을 찾지 못했습니다. '사진 고르기'를 쓰세요.")
                        }
                    },
                    enabled = !paper.busy,
                ) { Text("카메라로 찍기") }
                if (paper.source != null) TextButton(onClick = viewModel::clearPaperPhoto) { Text("닫기") }
            }
            if (paper.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        if (paper.source != null && paper.quad != null) {
            item {
                Text("1. 종이 네 모서리 맞추기", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (paper.autoDetected) "자동으로 찾은 모서리입니다. 어긋나면 점을 끌어 고치세요." else "파란 점 네 개를 종이 모서리로 끌어 맞추세요. 끄는 동안 확대경이 나옵니다.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                PaperCornerEditor(paper, viewModel)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = viewModel::autoDetectPaper) { Text("자동 찾기") }
                    TextButton(onClick = viewModel::resetPaperCorners) { Text("사진 전체") }
                    TextButton(onClick = { viewModel.rotatePaper(-90) }) { Text("↺ 90°") }
                    TextButton(onClick = { viewModel.rotatePaper(90) }) { Text("↻ 90°") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("연필 선 진하게·종이 하얗게")
                    Switch(checked = paper.enhance, onCheckedChange = { viewModel.togglePaperEnhance() })
                }
            }
            item {
                Text("2. 보정 결과와 원본 비교", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = paper.referenceId == null, onClick = { viewModel.setPaperReference(null) }, label = { Text("비교 안 함") }) }
                    items(ui.copyOriginals, key = { it.id }) { img ->
                        FilterChip(selected = paper.referenceId == img.id, onClick = { viewModel.setPaperReference(img.id) }, label = { Text(img.title.take(14)) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                val preview = paper.preview
                if (reference == null) {
                    Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
                        if (preview != null) Image(preview.asImageBitmap(), "보정한 스케치", Modifier.fillMaxSize()) else CircularProgressIndicator()
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(300.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReferenceImageView(reference, viewModel, Modifier.weight(1f).fillMaxSize())
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (preview != null) Image(preview.asImageBitmap(), "보정한 스케치", Modifier.fillMaxSize())
                            if (paper.overlayAlpha > 0f) ReferenceImageView(reference, viewModel, Modifier.fillMaxSize(), alpha = paper.overlayAlpha)
                        }
                    }
                    Text("오른쪽에 원본 겹쳐 보기 ${(paper.overlayAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    Slider(value = paper.overlayAlpha, onValueChange = viewModel::setPaperOverlay, valueRange = 0f..0.8f)
                }
            }
            item {
                Text("3. 자가 점검", style = MaterialTheme.typography.titleSmall)
                Text(
                    "1(아쉬움)~5(만족)로 직접 매깁니다. 앱이 그림을 채점한 점수가 아닙니다. 자동(AI) 평가는 제공하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall,
                )
                SketchCheckItem.entries.forEach { item ->
                    Text("${item.labelKo} — ${item.hintKo}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..5).forEach { r ->
                            val selected = paper.selfCheck[item] == r
                            FilterChip(selected = selected, onClick = { viewModel.setPaperCheck(item, if (selected) null else r) }, label = { Text("$r") })
                        }
                    }
                }
                OutlinedTextField(
                    value = paper.memo,
                    onValueChange = viewModel::setPaperMemo,
                    label = { Text("다음에 고칠 점 (메모)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { viewModel.savePaperSketch(alsoToGallery = false) }, enabled = !paper.busy && paper.preview != null) { Text("앱에 저장") }
                    OutlinedButton(onClick = { viewModel.savePaperSketch(alsoToGallery = true) }, enabled = !paper.busy && paper.preview != null) { Text("앱 + 사진 앱에 저장") }
                }
            }
        }
        item {
            Text("저장한 스케치 ${paper.saved.size}장", style = MaterialTheme.typography.titleSmall)
            if (paper.saved.isEmpty()) Text("아직 저장한 스케치가 없습니다.", style = MaterialTheme.typography.bodySmall)
        }
        items(paper.saved, key = { it.record.id }) { entry ->
            SavedSketchRow(entry, ui, onDelete = { viewModel.deletePaperSketch(entry) })
        }
    }
}

@Composable
private fun PaperCornerEditor(paper: PaperSketchUi, viewModel: PracticeViewModel) {
    val src = paper.source ?: return
    val quad = paper.quad ?: return
    val image = remember(src) { src.asImageBitmap() }
    val currentQuad by rememberUpdatedState(quad)
    var dragIndex by remember { mutableIntStateOf(-1) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(8.dp)).background(androidx.compose.ui.graphics.Color(0xFF2B2B2B))) {
        val bw = constraints.maxWidth.toFloat()
        val bh = constraints.maxHeight.toFloat()
        val scale = minOf(bw / src.width, bh / src.height)
        val ox = (bw - src.width * scale) / 2f
        val oy = (bh - src.height * scale) / 2f
        Canvas(
            Modifier.fillMaxSize().pointerInput(src, scale) {
                detectDragGestures(
                    onDragStart = { pos ->
                        val pts = currentQuad.points.map { Offset(ox + it.x * scale, oy + it.y * scale) }
                        val i = pts.indices.minBy { (pts[it] - pos).getDistance() }
                        dragIndex = if ((pts[i] - pos).getDistance() < 56.dp.toPx()) i else -1
                    },
                    onDrag = { change, _ ->
                        if (dragIndex >= 0) {
                            change.consume()
                            viewModel.movePaperCorner(dragIndex, (change.position.x - ox) / scale, (change.position.y - oy) / scale)
                        }
                    },
                    onDragEnd = {
                        if (dragIndex >= 0) viewModel.refreshPaperPreview()
                        dragIndex = -1
                    },
                    onDragCancel = { dragIndex = -1 },
                )
            },
        ) {
            drawImage(
                image,
                dstOffset = IntOffset(ox.toInt(), oy.toInt()),
                dstSize = IntSize((src.width * scale).toInt(), (src.height * scale).toInt()),
            )
            val pts = quad.points.map { Offset(ox + it.x * scale, oy + it.y * scale) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                pts.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(path, androidx.compose.ui.graphics.Color(0xFF4FC3F7), style = Stroke(2.5.dp.toPx()))
            pts.forEachIndexed { i, p ->
                drawCircle(androidx.compose.ui.graphics.Color.White, 13.dp.toPx(), p)
                drawCircle(if (i == dragIndex) androidx.compose.ui.graphics.Color(0xFFFF7043) else androidx.compose.ui.graphics.Color(0xFF0288D1), 9.dp.toPx(), p)
            }
            // Magnifier: 3× view of the photo around the corner being dragged, in the opposite top corner.
            if (dragIndex >= 0) {
                val c = quad.points[dragIndex]
                val loupe = 120.dp.toPx()
                val srcHalf = (loupe / scale / 3f / 2f).toInt().coerceAtLeast(4)
                val sx = (c.x.toInt() - srcHalf).coerceIn(0, maxOf(0, src.width - 2 * srcHalf))
                val sy = (c.y.toInt() - srcHalf).coerceIn(0, maxOf(0, src.height - 2 * srcHalf))
                val lx = if (pts[dragIndex].x < size.width / 2) size.width - loupe - 8.dp.toPx() else 8.dp.toPx()
                val ly = 8.dp.toPx()
                drawImage(
                    image,
                    srcOffset = IntOffset(sx, sy),
                    srcSize = IntSize(minOf(2 * srcHalf, src.width - sx), minOf(2 * srcHalf, src.height - sy)),
                    dstOffset = IntOffset(lx.toInt(), ly.toInt()),
                    dstSize = IntSize(loupe.toInt(), loupe.toInt()),
                )
                val mx = lx + (c.x - sx) / (2f * srcHalf) * loupe
                val my = ly + (c.y - sy) / (2f * srcHalf) * loupe
                drawRect(androidx.compose.ui.graphics.Color.White, Offset(lx, ly), androidx.compose.ui.geometry.Size(loupe, loupe), style = Stroke(2.dp.toPx()))
                drawLine(androidx.compose.ui.graphics.Color(0xFFFF7043), Offset(mx - 10.dp.toPx(), my), Offset(mx + 10.dp.toPx(), my), 2.dp.toPx())
                drawLine(androidx.compose.ui.graphics.Color(0xFFFF7043), Offset(mx, my - 10.dp.toPx()), Offset(mx, my + 10.dp.toPx()), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun SavedSketchRow(entry: PaperSketchStore.Entry, ui: PracticeUiState, onDelete: () -> Unit) {
    val thumb by produceState<android.graphics.Bitmap?>(initialValue = null, entry.image.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
                android.graphics.BitmapFactory.decodeFile(entry.image.path, opts)
            }.getOrNull()
        }
    }
    val rec = entry.record
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).background(androidx.compose.ui.graphics.Color(0xFFEFEFEF)), contentAlignment = Alignment.Center) {
                thumb?.let { Image(it.asImageBitmap(), rec.title, Modifier.fillMaxSize()) }
            }
            Column(Modifier.weight(1f)) {
                Text(rec.title, style = MaterialTheme.typography.bodyMedium)
                val refTitle = rec.referenceImageId?.let { id -> ui.copyOriginals.firstOrNull { it.id == id }?.title ?: id }
                if (refTitle != null) Text("비교 원본: $refTitle", style = MaterialTheme.typography.bodySmall)
                val checks = SketchCheckItem.entries.mapNotNull { item -> rec.selfCheck[item.name]?.let { "${item.labelKo} $it" } }
                Text(if (checks.isEmpty()) "자가 점검 안 함" else "자가 점검: " + checks.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                if (rec.memo.isNotBlank()) Text("메모: ${rec.memo}", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onDelete) { Text("지우기") }
        }
    }
}
