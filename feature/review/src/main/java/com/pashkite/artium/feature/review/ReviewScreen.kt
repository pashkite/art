package com.pashkite.artium.feature.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("학습 기록 요약 (UI16)", style = MaterialTheme.typography.titleMedium)
                                Text("누적 학습 시간: ${totalMinutes}분 · 기록된 세션: ${events.size}건")
                                Text("추적 중인 기술: ${progress.size}개 · 숙달(PROFICIENT): ${progress.count { it.level.name == "PROFICIENT" }}개")
                            }
                        }
                    }
                    item { Text("최근 활동 기록", style = MaterialTheme.typography.titleSmall) }
                    items(events.take(30), key = { it.id }) { ev ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${ev.type.name} · ${ev.relatedId ?: "-"}", style = MaterialTheme.typography.bodyMedium)
                                Text("${ev.localDateKey} · ${ev.durationSeconds}초", style = MaterialTheme.typography.labelSmall)
                            }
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
