package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.produceState
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.asImageBitmap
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
private fun CroquisTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    val step = ui.croquisSteps.getOrNull(ui.currentCroquisIndex)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("크로키 연습 (오프라인 ${OfflineCroquisPool.ALL_POSES.size}종 · 착의 기본 필터)", style = MaterialTheme.typography.titleLarge)
            Text("15분 단계 수업: 30초×6 + 60초×4 + 120초×4 · 일시정지 시 참고 포즈를 가리지 않습니다.", style = MaterialTheme.typography.bodySmall)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::start15MinCroquisClass) { Text("15분 단계 수업 시작") }
                OutlinedButton(onClick = viewModel::toggleCroquisPause) {
                    Text(if (ui.croquisPaused) "재개" else "일시정지")
                }
                OutlinedButton(onClick = viewModel::nextCroquisPose) { Text("다음 포즈") }
            }
        }
        if (step != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "단계 ${ui.currentCroquisIndex + 1} / ${ui.croquisSteps.size} · 남은 시간 ${ui.croquisRemainingSeconds}초",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(step.pose.titleKo, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "동세 기울기: ${step.pose.gestureCurveAngleDeg}° · 어깨 기울기: ${step.pose.shoulderTiltDeg}° · 골반: ${step.pose.hipTiltDeg}° · 지지발: ${step.pose.supportFoot}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyStudyTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    val cs = ui.copyStudy
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("모작 스튜디오 (UI10)", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CopyStudyDisplayMode.entries.forEach { mode ->
                FilterChip(
                    selected = cs.displayMode == mode,
                    onClick = { viewModel.setCopyDisplayMode(mode) },
                    label = { Text(mode.labelKo) },
                )
            }
        }
        Text("오버레이 불투명도: ${(cs.overlayOpacity * 100).toInt()}%")
        Slider(value = cs.overlayOpacity, onValueChange = viewModel::setCopyOpacity, valueRange = 0.05f..1f)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("흑백 명도 관찰")
            Switch(checked = cs.grayscaleReference, onCheckedChange = { viewModel.toggleCopyGrayscale() })
            Text("좌우 반전")
            Switch(checked = cs.flipHorizontal, onCheckedChange = { viewModel.toggleCopyFlip() })
        }

        Button(onClick = viewModel::logCopyStudyAttempt) {
            Text(if (cs.isTracingSession) "트레이싱 연습으로 완료 기록" else "독립 모작으로 완료 기록")
        }
    }
}

@Composable
private fun Mannequin3DTabContent(ui: PracticeUiState, viewModel: PracticeViewModel) {
    // Rendered off the main thread; a new pose/camera cancels the previous render.
    val rendered by produceState<Bitmap?>(initialValue = null, ui.skeleton, ui.camera, ui.selectedJointId) {
        value = withContext(Dispatchers.Default) {
            MannequinRenderer.render(ui.skeleton, ui.camera, 560, 560, selectedJointId = ui.selectedJointId)
        }
    }
    val selectedJoint = ui.skeleton.firstOrNull { it.id == ui.selectedJointId }
    val cam = ui.camera

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("3D 관절 인체 마네킹 (${ui.skeleton.size}관절 · 손가락 리깅 포함)", style = MaterialTheme.typography.titleMedium)
            Text(
                "몸을 누르면 그 관절이 선택되고, 끌면 카메라가 돕니다. 이 마네킹은 자세·비례 참고용이며 근육 해부학 자료가 아닙니다.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            viewModel.pickJointAt(pos.x / size.width, pos.y / size.height)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            viewModel.orbitCamera(drag.x / size.width, drag.y / size.height)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = rendered
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "3D 인체 마네킹",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        }
        item {
            Text("관절 선택", style = MaterialTheme.typography.titleSmall)
            MannequinJointGroups.forEach { (groupKo, ids) ->
                Text(groupKo, style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ids, key = { it }) { id ->
                        val joint = ui.skeleton.firstOrNull { it.id == id } ?: return@items
                        FilterChip(
                            selected = id == ui.selectedJointId,
                            onClick = { viewModel.selectJoint(id) },
                            label = { Text(joint.nameKo) },
                        )
                    }
                }
            }
        }
        if (selectedJoint != null) {
            item {
                Text("관절 조절: ${selectedJoint.nameKo}", style = MaterialTheme.typography.titleSmall)
                val l = selectedJoint.limits
                AxisSlider("X (앞뒤 굽힘)", selectedJoint.rotXDeg, l.minXDeg, l.maxXDeg) {
                    viewModel.rotateSelectedJoint(it, selectedJoint.rotYDeg, selectedJoint.rotZDeg)
                }
                AxisSlider("Y (비틀기)", selectedJoint.rotYDeg, l.minYDeg, l.maxYDeg) {
                    viewModel.rotateSelectedJoint(selectedJoint.rotXDeg, it, selectedJoint.rotZDeg)
                }
                AxisSlider("Z (옆으로)", selectedJoint.rotZDeg, l.minZDeg, l.maxZDeg) {
                    viewModel.rotateSelectedJoint(selectedJoint.rotXDeg, selectedJoint.rotYDeg, it)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("관절 축 표시")
                    Switch(checked = cam.showJointAxes, onCheckedChange = { on -> viewModel.updateCamera { it.copy(showJointAxes = on) } })
                    OutlinedButton(onClick = { viewModel.resetMannequinPose() }) { Text("자세 초기화") }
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
            Text("카메라", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CameraViewPreset.entries, key = { it.name }) { vp ->
                    FilterChip(
                        selected = cam.yawDeg == vp.yawDeg && cam.pitchDeg == vp.pitchDeg,
                        onClick = { viewModel.setCameraPreset(vp) },
                        label = { Text(vp.labelKo) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("직교 투영")
                Switch(checked = cam.orthographic, onCheckedChange = { viewModel.toggleOrthographic() })
            }
            AxisSlider("회전", cam.yawDeg, -180f, 180f) { v -> viewModel.updateCamera { it.copy(yawDeg = v) } }
            AxisSlider("높이(내려다보기)", cam.pitchDeg, -30f, 85f) { v -> viewModel.updateCamera { it.copy(pitchDeg = v) } }
            AxisSlider("거리(확대/축소)", cam.distance, 1.6f, 7f, unit = "") { v -> viewModel.updateCamera { it.copy(distance = v) } }
            AxisSlider("좌우 이동", cam.panX, -1.5f, 1.5f, unit = "") { v -> viewModel.updateCamera { it.copy(panX = v) } }
            AxisSlider("상하 이동", cam.panY, -1.5f, 1.5f, unit = "") { v -> viewModel.updateCamera { it.copy(panY = v) } }
        }
        item {
            Text("조명 · 바닥", style = MaterialTheme.typography.titleSmall)
            AxisSlider("빛 방향", cam.lightAzimuthDeg, -180f, 180f) { v -> viewModel.updateCamera { it.copy(lightAzimuthDeg = v) } }
            AxisSlider("빛 높이", cam.lightElevationDeg, 5f, 89f) { v -> viewModel.updateCamera { it.copy(lightElevationDeg = v) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("바닥 그림자")
                Switch(checked = cam.showFloorShadow, onCheckedChange = { on -> viewModel.updateCamera { it.copy(showFloorShadow = on) } })
            }
        }
        item {
            val p = ui.proportions
            Text("체형 비례", style = MaterialTheme.typography.titleSmall)
            val range = MannequinProportions.MIN..MannequinProportions.MAX
            AxisSlider("머리 크기", p.headSize, range.start, range.endInclusive, unit = "×") { viewModel.setProportions(p.copy(headSize = it)) }
            AxisSlider("어깨 너비", p.shoulderWidth, range.start, range.endInclusive, unit = "×") { viewModel.setProportions(p.copy(shoulderWidth = it)) }
            AxisSlider("몸통 길이", p.torsoLength, range.start, range.endInclusive, unit = "×") { viewModel.setProportions(p.copy(torsoLength = it)) }
            AxisSlider("팔 길이", p.armLength, range.start, range.endInclusive, unit = "×") { viewModel.setProportions(p.copy(armLength = it)) }
            AxisSlider("다리 길이", p.legLength, range.start, range.endInclusive, unit = "×") { viewModel.setProportions(p.copy(legLength = it)) }
        }
        item {
            Text("저장 · 내보내기", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.saveMannequinPose() }) { Text("자세 저장") }
                OutlinedButton(onClick = { viewModel.sendMannequinToStudio() }) { Text("드로잉으로 보내기") }
                Button(onClick = { viewModel.exportMannequinPng() }, enabled = !ui.mannequinExporting) {
                    Text(if (ui.mannequinExporting) "PNG 저장 중…" else "PNG로 갤러리 저장")
                }
            }
        }
        items(ui.savedPoses, key = { it.id }) { pose ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pose.nameKo, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { viewModel.loadMannequinPose(pose) }) { Text("불러오기") }
                OutlinedButton(onClick = { viewModel.deleteMannequinPose(pose) }) { Text("삭제") }
            }
        }
    }
}

@Composable
private fun AxisSlider(label: String, value: Float, min: Float, max: Float, unit: String = "°", onChange: (Float) -> Unit) {
    if (max <= min) return // axis locked for this joint (e.g. a knee only bends one way)
    val shown = if (unit == "°") "${value.toInt()}°" else "%.2f%s".format(value, unit)
    Text("$label: $shown", style = MaterialTheme.typography.bodySmall)
    Slider(value = value.coerceIn(min, max), onValueChange = onChange, valueRange = min..max)
}

private val MannequinJointGroups: List<Pair<String, List<String>>> = buildList {
    add("몸통" to listOf("pelvis", "spine", "chest", "neck", "head"))
    add("팔" to listOf("L", "R").flatMap { s -> listOf("clavicle_$s", "shoulder_$s", "elbow_$s", "wrist_$s") })
    add("다리" to listOf("L", "R").flatMap { s -> listOf("hip_$s", "knee_$s", "ankle_$s", "foot_$s") })
    for (s in listOf("L", "R")) {
        val sideKo = if (s == "L") "왼손" else "오른손"
        add(sideKo to listOf("thumb", "index", "middle", "ring", "pinky").flatMap { f -> (1..3).map { "${f}_${it}_$s" } })
    }
}

@Composable
private fun PaperSketchTabContent() {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("종이 스케치 촬영 및 보정 (B03)", style = MaterialTheme.typography.titleLarge)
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
