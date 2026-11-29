package com.pashkite.artium.feature.practice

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
    val rendered = remember(ui.skeleton, ui.camera) {
        Mannequin3DEngine.renderToBitmap(ui.skeleton, ui.camera, 440, 440)
    }
    val selectedJoint = ui.skeleton.firstOrNull { it.id == ui.selectedJointId }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("3D 관절 인체 마네킹 (${ui.skeleton.size}관절 · 손가락 리깅 포함)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Image(
                bitmap = rendered.asImageBitmap(),
                contentDescription = "3D 인체 마네킹 미리보기",
                modifier = Modifier.fillMaxWidth().height(260.dp),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CameraViewPreset.entries.forEach { vp ->
                    FilterChip(
                        selected = ui.camera.yawDeg == vp.yawDeg && ui.camera.pitchDeg == vp.pitchDeg,
                        onClick = { viewModel.setCameraPreset(vp) },
                        label = { Text(vp.labelKo) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("직교 투영(Orthographic)")
                Switch(checked = ui.camera.orthographic, onCheckedChange = { viewModel.toggleOrthographic() })
            }
            Text("카메라 회전 (Yaw): ${ui.camera.yawDeg.toInt()}°")
            Slider(value = ui.camera.yawDeg, onValueChange = viewModel::setCameraYaw, valueRange = -180f..180f)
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
        if (selectedJoint != null) {
            item {
                Text("관절 조절: ${selectedJoint.nameKo} (X: ${selectedJoint.rotXDeg.toInt()}°)", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = selectedJoint.rotXDeg,
                    onValueChange = { viewModel.rotateSelectedJoint(it, selectedJoint.rotYDeg, selectedJoint.rotZDeg) },
                    valueRange = selectedJoint.limits.minXDeg..selectedJoint.limits.maxXDeg,
                )
            }
        }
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
