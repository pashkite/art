package com.pashkite.artium.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.SecretStore
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.CurriculumRepository
import com.pashkite.artium.core.model.repository.FeedbackRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ReviewTab(val labelKo: String) {
    RECORDS("학습 기록·통계"),
    CRITIQUE("자가 점검·선택형 AI"),
}

data class ReviewUiState(
    val activeTab: ReviewTab = ReviewTab.RECORDS,
    val checklist: List<CritiqueChecklistItem> = LocalCritiqueEngine.defaultChecklist(),
    val latestPayload: AiCritiquePayload? = null,
    val sharePromptPreview: String? = null,
)

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val feedbackRepository: FeedbackRepository,
    private val settingsRepository: SettingsRepository,
    private val secretStore: SecretStore,
) : ViewModel() {

    private val coordinator = OptionalAiCritiqueCoordinator(secretStore, feedbackRepository)

    private val _uiState = MutableStateFlow(ReviewUiState())
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val skillProgress: StateFlow<List<SkillProgress>> = curriculumRepository.observeAllSkillProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentEvents: StateFlow<List<StudyEvent>> = curriculumRepository.observeStudyEventsBetween(
        startMs = 0L,
        endMs = Long.MAX_VALUE,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: ReviewTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun toggleChecklistItem(id: String) {
        _uiState.value = _uiState.value.copy(
            checklist = _uiState.value.checklist.map { if (it.id == id) it.copy(checked = !it.checked) else it },
        )
    }

    fun runLocalCritique() {
        val payload = LocalCritiqueEngine.buildLocalSummary(_uiState.value.checklist)
        _uiState.value = _uiState.value.copy(latestPayload = payload)
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            feedbackRepository.saveFeedback(coordinator.toFeedbackEntity(ArtiumId.newUuid(), null, payload, now))
        }
    }

    fun requestOptionalAiCritique(explicitConsent: Boolean) {
        viewModelScope.launch {
            val s = settings.value
            val now = System.currentTimeMillis()
            val payload = coordinator.requestCritique(
                aiEnabled = s.aiCritiqueEnabled,
                explicitUserConsent = explicitConsent,
                dailyLimit = s.aiDailyLimit,
                topicKo = "최근 드로잉 작업",
                checklist = _uiState.value.checklist,
                nowMs = now,
            )
            _uiState.value = _uiState.value.copy(latestPayload = payload)
            feedbackRepository.saveFeedback(coordinator.toFeedbackEntity(ArtiumId.newUuid(), null, payload, now))
        }
    }

    fun buildExternalSharePrompt() {
        _uiState.value = _uiState.value.copy(
            sharePromptPreview = LocalCritiqueEngine.buildExternalSharePrompt("최근 드로잉 작업", _uiState.value.checklist),
        )
    }
}

/**
 * UI15 Critique/Optional AI (Default OFF) & UI16 Study Records/Progress Screen.
 */
@Composable
fun ReviewScreen(
    modifier: Modifier = Modifier,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val progress by viewModel.skillProgress.collectAsState()
    val events by viewModel.recentEvents.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = ui.activeTab.ordinal) {
            ReviewTab.entries.forEach { tab ->
                Tab(selected = ui.activeTab == tab, onClick = { viewModel.selectTab(tab) }, text = { Text(tab.labelKo) })
            }
        }

        when (ui.activeTab) {
            ReviewTab.RECORDS -> {
                val totalMinutes = events.sumOf { it.durationSeconds } / 60
                val today = remember { java.time.LocalDate.now() }
                val perDay = remember(events) { StudyStats.minutesPerDay(events, today) }
                val streak = remember(events) { StudyStats.streakDays(events, today) }
                val goal = settings.dailyStudyMinutes
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("누적 학습", if (totalMinutes >= 60) "${totalMinutes / 60}시간 ${totalMinutes % 60}분" else "${totalMinutes}분", Modifier.weight(1f))
                            StatTile("연속 학습", "${streak}일", Modifier.weight(1f))
                            StatTile("숙달한 기술", "${progress.count { it.level.name == "PROFICIENT" }} / ${progress.size}", Modifier.weight(1f))
                        }
                    }
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("최근 14일 학습 시간 (목표 하루 ${goal}분)", style = MaterialTheme.typography.titleSmall)
                                val maxMin = maxOf(goal, perDay.maxOfOrNull { it.second } ?: 0, 1)
                                val barColor = MaterialTheme.colorScheme.primary
                                val goalColor = MaterialTheme.colorScheme.onSurfaceVariant
                                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                                    val slot = size.width / perDay.size
                                    perDay.forEachIndexed { i, (_, m) ->
                                        val h = size.height * m / maxMin
                                        drawRoundRect(
                                            color = if (m >= goal) barColor else barColor.copy(alpha = 0.45f),
                                            topLeft = androidx.compose.ui.geometry.Offset(i * slot + slot * 0.18f, size.height - h),
                                            size = androidx.compose.ui.geometry.Size(slot * 0.64f, h),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                                        )
                                    }
                                    val gy = size.height - size.height * goal / maxMin
                                    drawLine(goalColor, androidx.compose.ui.geometry.Offset(0f, gy), androidx.compose.ui.geometry.Offset(size.width, gy), strokeWidth = 2f,
                                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${perDay.first().first.monthValue}/${perDay.first().first.dayOfMonth}", style = MaterialTheme.typography.labelSmall)
                                    Text("오늘 ${perDay.last().second}분", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    item { Text("최근 활동", style = MaterialTheme.typography.titleSmall) }
                    if (events.isEmpty()) {
                        item { Text("아직 기록이 없습니다. 단원 학습·크로키·모작·자유 그리기를 하면 여기에 쌓입니다.", style = MaterialTheme.typography.bodySmall) }
                    }
                    items(events.sortedByDescending { it.timestampMs }.take(40), key = { it.id }) { ev ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(StudyStats.labelKo(ev.type) + (ev.relatedId?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                                Text(ev.localDateKey, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(if (ev.durationSeconds >= 60) "${ev.durationSeconds / 60}분" else "${ev.durationSeconds}초", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            ReviewTab.CRITIQUE -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text("오프라인 자가 점검 루브릭 (UI15)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "선택형 AI 첨삭 상태: ${if (settings.aiCritiqueEnabled) "활성 (일일 한도 ${settings.aiDailyLimit}회)" else "기본 꺼짐 (100% 오프라인 동작)"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    items(ui.checklist, key = { it.id }) { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = item.checked, onCheckedChange = { viewModel.toggleChecklistItem(item.id) })
                            Column {
                                Text(item.categoryKo, style = MaterialTheme.typography.titleSmall)
                                Text(item.questionKo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = viewModel::runLocalCritique) { Text("로컬 루브릭 분석") }
                            OutlinedButton(
                                onClick = { viewModel.requestOptionalAiCritique(explicitConsent = true) },
                                enabled = settings.aiCritiqueEnabled,
                            ) {
                                Text("선택형 AI 첨삭")
                            }
                            OutlinedButton(onClick = viewModel::buildExternalSharePrompt) { Text("외부 공유 프롬프트") }
                        }
                    }
                    ui.latestPayload?.let { payload ->
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        if (payload.isLocalFallback) "로컬 루브릭 분석 결과" else "AI 첨삭 결과",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    payload.strengthsKo.forEach { Text("✓ $it", style = MaterialTheme.typography.bodySmall) }
                                    payload.improvementsKo.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                    Text("다음 연습 제안: ${payload.nextDrillSuggestionKo}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    ui.sharePromptPreview?.let { prompt ->
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text("외부 AI 앱 공유용 프롬프트", style = MaterialTheme.typography.titleSmall)
                                    Text(prompt, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}
