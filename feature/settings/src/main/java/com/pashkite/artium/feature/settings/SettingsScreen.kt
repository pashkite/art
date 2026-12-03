package com.pashkite.artium.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.RestoreConflictStrategy
import com.pashkite.artium.core.model.SecretKey
import com.pashkite.artium.core.model.SecretStore
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.ThemeMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.BackupRepository
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val hasAiKey: Boolean = false,
    val selectedRestoreStrategy: RestoreConflictStrategy = RestoreConflictStrategy.KEEP_BOTH,
    val statusMessageKo: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
    private val projectRepository: ProjectRepository,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(hasAiKey = secretStore.hasSecret(SecretKey.AI_PROVIDER_API_KEY))
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun saveAiApiKey(rawKey: String) {
        if (rawKey.isBlank()) return
        viewModelScope.launch {
            secretStore.putSecret(SecretKey.AI_PROVIDER_API_KEY, rawKey.trim())
            _uiState.value = _uiState.value.copy(
                hasAiKey = true,
                statusMessageKo = "AI API 키를 Android Keystore(AES-256-GCM)에 안전하게 저장했습니다. 백업 파일에는 절대 포함되지 않습니다.",
            )
        }
    }

    fun deleteAiApiKey() {
        viewModelScope.launch {
            secretStore.deleteSecret(SecretKey.AI_PROVIDER_API_KEY)
            settingsRepository.update { it.copy(aiCritiqueEnabled = false) }
            _uiState.value = _uiState.value.copy(
                hasAiKey = false,
                statusMessageKo = "저장된 AI API 키를 삭제하고 AI 첨삭을 비활성화했습니다.",
            )
        }
    }

    fun clearTemporaryCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = projectRepository.clearCache()
            _uiState.value = _uiState.value.copy(
                statusMessageKo = "임시 캐시 ${freed / 1024}KB를 정리했습니다. (작품·휴지통·학습 기록은 보존됨)",
            )
        }
    }

    fun selectRestoreStrategy(strategy: RestoreConflictStrategy) {
        _uiState.value = _uiState.value.copy(selectedRestoreStrategy = strategy)
    }

    fun exportSafBackup(outputStream: OutputStream, includeTimelapse: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val msg = when (val res = backupRepository.createBackup(outputStream, includeTimelapse)) {
                is com.pashkite.artium.core.model.BackupResult.Success ->
                    "SAF 백업 완료 (프로젝트 ${res.manifest.projectCount}건, ${res.archiveBytes / 1024}KB · API 키 제외됨)"
                is com.pashkite.artium.core.model.BackupResult.Failure ->
                    "백업 실패: ${res.message}"
            }
            _uiState.value = _uiState.value.copy(statusMessageKo = msg)
        }
    }

    fun importSafBackup(inputStream: InputStream) {
        viewModelScope.launch(Dispatchers.IO) {
            val msg = when (val res = backupRepository.restoreBackup(inputStream, _uiState.value.selectedRestoreStrategy)) {
                is com.pashkite.artium.core.model.RestoreResult.Success ->
                    "복원 완료 (프로젝트 ${res.restoredProjects}건, 자료 ${res.restoredAssets}건 · 전략: ${res.strategy.name})"
                is com.pashkite.artium.core.model.RestoreResult.Failure ->
                    "복원 실패 (${res.errorCode.name}, 롤백=${res.rolledBack}): ${res.message}"
            }
            _uiState.value = _uiState.value.copy(statusMessageKo = msg)
        }
    }
}

/**
 * UI18 Settings & UI19 SAF Backup/Restore Screen.
 */
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val s by viewModel.settings.collectAsState()
    val ui by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var apiKeyInput by remember { mutableStateOf("") }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                viewModel.exportSafBackup(os)
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.let { ins ->
                viewModel.importSafBackup(ins)
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Artium 설정 및 백업 (v1.0.0-rc2)", style = MaterialTheme.typography.headlineSmall)
        }

        ui.statusMessageKo?.let { msg ->
            item {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        }

        // Drawing & S-Pen ergonomics
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("드로잉 및 S펜 설정", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HandMode.entries.forEach { hm ->
                            FilterChip(
                                selected = s.handMode == hm,
                                onClick = { viewModel.updateSettings { it.copy(handMode = hm) } },
                                label = { Text(if (hm == HandMode.RIGHT) "오른손 UI" else "왼손 미러 UI") },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioMode.entries.forEach { sm ->
                            FilterChip(
                                selected = s.studioMode == sm,
                                onClick = { viewModel.updateSettings { it.copy(studioMode = sm) } },
                                label = { Text(if (sm == StudioMode.BEGINNER) "초보자 모드" else "전문가 모드") },
                            )
                        }
                    }
                    Text("휴대폰 화면 스튜디오 배치", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.pashkite.artium.core.model.MobileStudioLayout.entries.forEach { ml ->
                            FilterChip(
                                selected = s.mobileStudioLayout == ml,
                                onClick = { viewModel.updateSettings { it.copy(mobileStudioLayout = ml) } },
                                label = { Text(if (ml == com.pashkite.artium.core.model.MobileStudioLayout.FULL) "전체 도구" else "간단히") },
                            )
                        }
                    }
                    Text(
                        "전체 도구: 아래 도구 막대·크기/불투명도 막대·색/브러시/레이어 버튼. 간단히: 떠 있는 도구 막대만. 태블릿은 항상 전체 패널.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("S펜 전용 드로잉 (손가락 터치 차단)")
                        Switch(
                            checked = s.sPenOnly,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings {
                                    it.copy(
                                        sPenOnly = checked,
                                        inputMode = if (checked) InputMode.STYLUS_ONLY else InputMode.STYLUS_AND_TOUCH,
                                    )
                                }
                            },
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("두 손가락 탭 실행 취소 (Undo)")
                        Switch(checked = s.twoFingerUndoEnabled, onCheckedChange = { c -> viewModel.updateSettings { it.copy(twoFingerUndoEnabled = c) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("세 손가락 탭 다시 실행 (Redo)")
                        Switch(checked = s.threeFingerRedoEnabled, onCheckedChange = { c -> viewModel.updateSettings { it.copy(threeFingerRedoEnabled = c) } })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("새 자유 그림·웹툰 타임랩스 자동 녹화")
                        Switch(
                            checked = s.timelapseFreeDrawingDefaultOn,
                            onCheckedChange = { c -> viewModel.updateSettings { it.copy(timelapseFreeDrawingDefaultOn = c) } },
                        )
                    }
                    Text(
                        "켜 두면 새 작품을 만들 때부터 녹화합니다. 이미 만든 작품에는 영향이 없고, 작품마다 타임랩스 패널에서 일시정지·재개할 수 있습니다. 일시정지한 동안의 편집은 작품을 다시 열어도 영상에 들어가지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Theme & Study Goal
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("테마 및 일일 학습 목표", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { tm ->
                            FilterChip(
                                selected = s.themeMode == tm,
                                onClick = { viewModel.updateSettings { it.copy(themeMode = tm) } },
                                label = { Text(tm.name) },
                            )
                        }
                    }
                    Text("일일 학습 목표: ${s.dailyStudyMinutes}분")
                    Slider(
                        value = s.dailyStudyMinutes.toFloat(),
                        onValueChange = { m -> viewModel.updateSettings { it.copy(dailyStudyMinutes = m.toInt()) } },
                        valueRange = 5f..120f,
                    )
                }
            }
        }

        // Adult anatomy references (on by default, can be turned off; ADR-0003)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("인체 해부학 참고 자료", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("성인 누드 해부학 자료 보기", modifier = Modifier.weight(1f))
                        Switch(
                            checked = s.showAdultNudeReferences,
                            onCheckedChange = { c -> viewModel.updateSettings { it.copy(showAdultNudeReferences = c) } },
                            modifier = Modifier.testTag("setting_adult_nude_references"),
                        )
                    }
                    Text(
                        "인체 비례와 구조를 정확히 익히도록 고전 조각·아카데미 인체 습작 같은 성인 누드 참고 자료를 단원과 자료실에 함께 보여 줍니다. " +
                            "기본은 켜짐이며, 끄면 옷 입은 자료만 보입니다. 미성년자가 나오거나 성적 표현이 목적인 자료는 설정과 관계없이 수집하지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Optional AI (Default OFF, Keystore)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("선택형 AI 첨삭 (기본 꺼짐 · Keystore 보호)", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("AI 첨삭 활성화")
                        Switch(
                            checked = s.aiCritiqueEnabled,
                            onCheckedChange = { c -> viewModel.updateSettings { it.copy(aiCritiqueEnabled = c) } },
                        )
                    }
                    Text("저장된 키 상태: ${if (ui.hasAiKey) "암호화 저장됨 (Keystore)" else "없음"} · 일일 한도: ${s.aiDailyLimit}회")
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("사용자 API 키 입력 (선택)") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.saveAiApiKey(apiKeyInput); apiKeyInput = "" }) { Text("안전 저장") }
                        OutlinedButton(onClick = viewModel::deleteAiApiKey, enabled = ui.hasAiKey) { Text("키 삭제") }
                    }
                }
            }
        }

        // SAF Backup & Restore (UI19) + Cache
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("백업·복원 및 저장공간", style = MaterialTheme.typography.titleMedium)
                    Text("백업에는 API 키 등 비밀값이 제외되며, 복원 시 SHA-256 검증 및 실패 시 원자적 롤백을 수행합니다.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RestoreConflictStrategy.entries.forEach { st ->
                            FilterChip(
                                selected = ui.selectedRestoreStrategy == st,
                                onClick = { viewModel.selectRestoreStrategy(st) },
                                label = { Text(st.name) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { backupLauncher.launch("artium_backup.zip") }) { Text("SAF 백업 내보내기") }
                        OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/zip")) }) { Text("SAF 백업 복원") }
                    }
                    OutlinedButton(onClick = viewModel::clearTemporaryCache) {
                        Text("임시 캐시 정리 (작품·휴지통 안전 보존)")
                    }
                }
            }
        }
    }
}
