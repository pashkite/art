package com.pashkite.artium.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
    val driveLink: DriveBackupLink = DriveBackupLink(uri = null),
    val driveBusy: Boolean = false,
    val statusMessageKo: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
    private val projectRepository: ProjectRepository,
    private val backupRepository: BackupRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(hasAiKey = secretStore.hasSecret(SecretKey.AI_PROVIDER_API_KEY))
        }
        reloadDriveLink()
    }

    private fun reloadDriveLink() {
        viewModelScope.launch(Dispatchers.IO) {
            val link = DriveBackupStore.forContext(appContext).load()
            _uiState.value = _uiState.value.copy(driveLink = link)
        }
    }

    /** The user picked (created) the backup file in Google Drive: keep access and back up right away. */
    fun linkDriveFile(uri: Uri) {
        DriveBackupRunner.takePermission(appContext, uri)
        viewModelScope.launch(Dispatchers.IO) {
            val store = DriveBackupStore.forContext(appContext)
            store.save(store.load().copy(uri = uri.toString(), lastError = null))
            backupToDriveInternal()
        }
    }

    fun backupToDrive() {
        viewModelScope.launch(Dispatchers.IO) { backupToDriveInternal() }
    }

    private suspend fun backupToDriveInternal() {
        _uiState.value = _uiState.value.copy(driveBusy = true)
        val msg = DriveBackupRunner.backupNow(appContext, backupRepository)
        _uiState.value = _uiState.value.copy(
            driveBusy = false,
            statusMessageKo = msg,
            driveLink = DriveBackupStore.forContext(appContext).load(),
        )
    }

    fun setDriveAutoBackup(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val store = DriveBackupStore.forContext(appContext)
            store.save(store.load().copy(autoBackup = enabled))
            _uiState.value = _uiState.value.copy(driveLink = store.load())
        }
    }

    fun unlinkDrive() {
        viewModelScope.launch(Dispatchers.IO) {
            val store = DriveBackupStore.forContext(appContext)
            store.load().uri?.let { u ->
                runCatching {
                    appContext.contentResolver.releasePersistableUriPermission(
                        Uri.parse(u),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
            store.save(DriveBackupLink(uri = null))
            _uiState.value = _uiState.value.copy(driveLink = store.load(), statusMessageKo = "구글 드라이브 연결을 해제했습니다. 드라이브에 있는 백업 파일은 그대로 남습니다.")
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

    val driveLinkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? -> if (uri != null) viewModel.linkDriveFile(uri) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("설정 및 백업", style = MaterialTheme.typography.headlineSmall)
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
                                label = { Text(if (sm == StudioMode.BEGINNER) "간단 모드" else "전문가 모드") },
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text("펜 진단 표시")
                            Text(
                                "스튜디오 위쪽에 진단 버튼이 생깁니다. 이 기기의 펜이 보내는 필압·기울기·방향 값을 그리면서 확인할 수 있습니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = s.penDiagnosticsEnabled, onCheckedChange = { c -> viewModel.updateSettings { it.copy(penDiagnosticsEnabled = c) } })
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
                                label = {
                                    Text(
                                        when (tm) {
                                            ThemeMode.SYSTEM -> "기기 설정 따르기"
                                            ThemeMode.LIGHT -> "밝게"
                                            ThemeMode.DARK -> "어둡게"
                                        },
                                    )
                                },
                            )
                        }
                    }
                    Text("일일 학습 목표: ${s.dailyStudyMinutes}분")
                    // Preset chips read and tap more easily than a long slider whose track is hard to see on dark.
                    Row(
                        modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (m in listOf(5, 10, 15, 20, 30, 45, 60, 90, 120)) {
                            FilterChip(
                                selected = s.dailyStudyMinutes == m,
                                onClick = { viewModel.updateSettings { it.copy(dailyStudyMinutes = m) } },
                                label = { Text("${m}분") },
                            )
                        }
                    }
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

        // AI critique: the remote call was never connected (KNOWN_ISSUES G18), so it is not offered.
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("그림 평가", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "그림 평가는 기기 안에서만 하는 루브릭 점검으로 제공돼요. AI 첨삭은 이 버전에 없어요. " +
                            "그림과 기록은 기기 밖으로 보내지 않아요.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Google Drive backup (through the Drive app's file provider)
        item {
            val link = ui.driveLink
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("구글 드라이브 백업", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "드라이브에 백업 파일 하나를 만들어 두고, 그 파일을 최신 백업으로 덮어씁니다. 다른 기기에서는 아래 '백업 파일에서 복원'에서 그 파일을 고르면 됩니다. 구글 드라이브 앱이 설치·로그인되어 있어야 하며, 업로드는 드라이브 앱이 인터넷 연결 시 합니다. API 키는 백업에 들어가지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (!link.isLinked) {
                        Button(onClick = { driveLinkLauncher.launch("artium_backup.zip") }) { Text("드라이브에 백업 파일 만들기") }
                        Text("파일 선택 창 왼쪽 메뉴에서 'Google Drive'를 고르고 저장하세요.", style = MaterialTheme.typography.labelSmall)
                    } else {
                        val last = if (link.lastBackupAtMs > 0) java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.KOREA).format(java.util.Date(link.lastBackupAtMs)) else "아직 없음"
                        Text("마지막 백업: $last", style = MaterialTheme.typography.bodySmall)
                        link.lastError?.let { Text("마지막 오류: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = viewModel::backupToDrive, enabled = !ui.driveBusy) { Text(if (ui.driveBusy) "백업 중…" else "지금 백업") }
                            OutlinedButton(onClick = viewModel::unlinkDrive) { Text("연결 해제") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("자동 백업 (앱을 나갈 때, 6시간마다 최대 1번)", modifier = Modifier.weight(1f))
                            Switch(checked = link.autoBackup, onCheckedChange = viewModel::setDriveAutoBackup)
                        }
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
                                label = {
                                    Text(
                                        when (st) {
                                            RestoreConflictStrategy.KEEP_BOTH -> "둘 다 보관"
                                            RestoreConflictStrategy.MERGE_BY_ID -> "같은 항목은 합치기"
                                            RestoreConflictStrategy.REPLACE -> "백업으로 모두 바꾸기"
                                        },
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { backupLauncher.launch("artium_backup.zip") }) { Text("백업 파일 내보내기") }
                        OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/zip")) }) { Text("백업 파일에서 복원") }
                    }
                    OutlinedButton(onClick = viewModel::clearTemporaryCache) {
                        Text("임시 캐시 정리 (작품·휴지통 안전 보존)")
                    }
                }
            }
        }

        item { AboutCard() }
    }
}

/** App version, privacy policy, open-source licences and image credits (docs/RELEASE.md). */
@Composable
private fun AboutCard() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
    var shown by remember { androidx.compose.runtime.mutableStateOf<Pair<String, String>?>(null) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("앱 정보", style = MaterialTheme.typography.titleMedium)
            Text("Artium $version", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { shown = "개인정보 처리방침" to LegalTexts.PRIVACY_POLICY_KO }) { Text("개인정보 처리방침") }
                OutlinedButton(onClick = { shown = "오픈소스 라이선스" to LegalTexts.OPEN_SOURCE_KO }) { Text("오픈소스 라이선스") }
            }
            OutlinedButton(onClick = {
                val licences = listOf("jua", "do-hyeon", "black-han-sans", "nanum-myeongjo", "nanum-pen-script")
                    .joinToString("\n\n") { id ->
                        runCatching { context.assets.open("fonts/OFL-$id.txt").bufferedReader().use { it.readText() } }
                            .getOrElse { "$id: https://openfontlicense.org" }
                    }
                shown = "글꼴 라이선스" to licences
            }) { Text("글꼴 라이선스") }
            OutlinedButton(onClick = { shown = "참고 그림 출처" to LegalTexts.IMAGE_CREDITS_KO }) { Text("참고 그림 출처") }
        }
    }
    shown?.let { (title, body) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    Text(body, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { shown = null }) { Text("닫기") } },
        )
    }
}
