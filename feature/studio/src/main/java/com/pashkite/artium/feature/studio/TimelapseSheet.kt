package com.pashkite.artium.feature.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.codec.GalleryMediaStoreExporter
import com.pashkite.artium.core.drawing.timelapse.TimelapseResolution
import com.pashkite.artium.core.drawing.timelapse.TimelapseSpeed

/**
 * The one place for timelapse, opened from the REC pill (and from "더보기"): recording state, speed and
 * resolution presets, live encoding progress with cancel, and view/share right after the MP4 is saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimelapseSheet(
    ui: StudioUiState,
    commandCount: Int,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val state = ui.timelapseState
    val encoding = state == TimelapseRecordingState.ENCODING
    val recording = state == TimelapseRecordingState.RECORDING || state == TimelapseRecordingState.PAUSED
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PanelBg,
        modifier = Modifier.testTag("timelapse_sheet"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("타임랩스", style = MaterialTheme.typography.titleLarge)
            Text(
                "${state.labelKo} · 편집 ${commandCount}건 · 참고/비공개 레이어와 화면 UI는 영상에서 빠집니다",
                style = MaterialTheme.typography.bodySmall.tnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Recording controls.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!recording) {
                    Button(onClick = viewModel::startTimelapseRecording, enabled = !encoding, modifier = Modifier.weight(1f).heightIn(min = StudioTouchTarget)) {
                        Icon(Icons.Filled.FiberManualRecord, contentDescription = null, tint = Color(0xFFFF5A5A), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("녹화 시작")
                    }
                } else {
                    OutlinedButton(onClick = viewModel::toggleTimelapsePause, modifier = Modifier.weight(1f).heightIn(min = StudioTouchTarget)) {
                        Text(if (state == TimelapseRecordingState.PAUSED) "재개" else "일시정지")
                    }
                    OutlinedButton(onClick = viewModel::cancelTimelapseRecording, modifier = Modifier.weight(1f).heightIn(min = StudioTouchTarget)) {
                        Text("녹화 취소")
                    }
                }
            }

            // Speed preset, with the resulting video length.
            val drawingMs = remember(commandCount, state) { viewModel.timelapseDrawingMs() }
            Text(
                "배속 · 그린 시간 약 ${formatMinutesKo(drawingMs)} → 영상 약 ${TimelapseSpeed.durationSeconds(drawingMs, ui.timelapseSpeed)}초",
                style = MaterialTheme.typography.labelLarge.tnum(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TimelapseSpeed.OPTIONS.forEach { speed ->
                    FilterChip(
                        selected = ui.timelapseSpeed == speed,
                        onClick = { viewModel.selectTimelapseSpeed(speed) },
                        label = { Text(TimelapseSpeed.label(speed)) },
                        enabled = !encoding,
                    )
                }
            }

            // Resolution preset: 720p and 1080p always; 4K only where the device encodes it.
            Text("해상도", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TimelapseResolution.entries.forEach { res ->
                    FilterChip(
                        selected = ui.timelapseResolution == res,
                        onClick = { viewModel.selectTimelapseResolution(res) },
                        label = { Text(res.labelKo) },
                        enabled = !encoding,
                    )
                }
            }

            // Encode, with live progress and cancel.
            if (encoding) {
                LinearProgressIndicator(
                    progress = { ui.timelapseProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().testTag("timelapse_progress"),
                )
                Row {
                    Text(
                        "MP4 만드는 중 ${(ui.timelapseProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge.tnum(),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(onClick = viewModel::cancelTimelapseRecording, modifier = Modifier.fillMaxWidth().heightIn(min = StudioTouchTarget)) {
                    Text("영상 만들기 취소")
                }
            } else {
                Button(
                    onClick = { viewModel.stopAndExportTimelapseMp4() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = StudioTouchTarget),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("MP4 저장 (갤러리 Movies/Artium)")
                }
            }

            // Right after saving: view in the gallery app, or share.
            ui.lastExportedMp4?.let { mp4 ->
                Text(
                    "저장됨: ${mp4.relativePath}/${mp4.displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { runCatching { context.startActivity(GalleryMediaStoreExporter.createViewIntent(mp4.uri, "video/mp4")) } },
                        modifier = Modifier.weight(1f).heightIn(min = StudioTouchTarget),
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("갤러리에서 보기")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(GalleryMediaStoreExporter.createShareIntent(mp4.uri, "video/mp4", "타임랩스 MP4 공유"))
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = StudioTouchTarget),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("공유")
                    }
                }
            }
        }
    }
}
