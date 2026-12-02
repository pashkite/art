package com.pashkite.artium.feature.library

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.ReferenceBoard
import com.pashkite.artium.core.model.ReferenceBoardItem
import com.pashkite.artium.core.model.ReferenceBoardItemType
import com.pashkite.artium.core.model.repository.AssetRepository
import com.pashkite.artium.core.model.repository.ReferenceBoardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryTab(val labelKo: String) {
    CURATED("큐레이션 자료실 (105+)"),
    REF_BOARD("멀티 레퍼런스 보드"),
}

data class LibraryUiState(
    val activeTab: LibraryTab = LibraryTab.CURATED,
    val searchQuery: String = "",
    val selectedCategory: String? = null,
    val statusMessageKo: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val assetRepository: AssetRepository,
    private val boardRepository: ReferenceBoardRepository,
    settingsRepository: com.pashkite.artium.core.model.repository.SettingsRepository,
) : ViewModel() {

    /** Adult nude anatomy references are listed unless the user turned them off (default on, ADR-0003). */
    private val showAdultNude: StateFlow<Boolean> = settingsRepository.settings
        .map { it.showAdultNudeReferences }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.pashkite.artium.core.model.UserSettings().showAdultNudeReferences)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    val boards: StateFlow<List<ReferenceBoard>> = boardRepository.observeBoards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curatedCategories: List<String> = CuratedReferenceCatalog.ALL_CURATED_ASSETS.map { it.category }.distinct()

    fun selectTab(tab: LibraryTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun updateSearch(q: String) {
        _uiState.value = _uiState.value.copy(searchQuery = q)
    }

    fun selectCategory(cat: String?) {
        _uiState.value = _uiState.value.copy(selectedCategory = cat)
    }

    fun filteredCuratedAssets(): List<Asset> {
        val s = _uiState.value
        val q = s.searchQuery.trim()
        return CuratedReferenceCatalog.ALL_CURATED_ASSETS.filter { asset ->
            (asset.isClothedSafe || showAdultNude.value) &&
                (s.selectedCategory == null || asset.category == s.selectedCategory) &&
                (q.isEmpty() || asset.title.contains(q, ignoreCase = true) || asset.provider.contains(q, ignoreCase = true))
        }
    }

    fun pinAssetToDefaultBoard(asset: Asset) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = boards.value.firstOrNull() ?: ReferenceBoard(
                id = ArtiumId.newUuid(),
                name = "내 레퍼런스 보드",
                createdAtMs = now,
                updatedAtMs = now,
            )
            val newItem = ReferenceBoardItem(
                itemId = ArtiumId.newUuid(),
                type = ReferenceBoardItemType.LINK,
                assetId = asset.id,
                text = asset.title,
                url = asset.canonicalUrl,
                x = (existing.items.size % 3) * 160f,
                y = (existing.items.size / 3) * 160f,
                sourceAttribution = "${asset.provider} / ${asset.author.orEmpty()}",
                licenseName = asset.licenseName,
            )
            assetRepository.upsertAsset(asset)
            boardRepository.upsert(existing.copy(items = existing.items + newItem, updatedAtMs = now))
            _uiState.value = _uiState.value.copy(statusMessageKo = "'${asset.title}'을(를) 레퍼런스 보드에 추가했습니다.")
        }
    }

    fun addNoteToBoard(noteText: String) {
        if (noteText.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = boards.value.firstOrNull() ?: ReferenceBoard(
                id = ArtiumId.newUuid(),
                name = "내 레퍼런스 보드",
                createdAtMs = now,
                updatedAtMs = now,
            )
            val item = ReferenceBoardItem(
                itemId = ArtiumId.newUuid(),
                type = ReferenceBoardItemType.NOTE,
                text = noteText.trim(),
                sourceAttribution = "사용자 메모",
                licenseName = "User Owned",
            )
            boardRepository.upsert(existing.copy(items = existing.items + item, updatedAtMs = now))
        }
    }

    fun toggleBoardItemGrayscale(board: ReferenceBoard, itemId: String) {
        viewModelScope.launch {
            val updated = board.copy(
                items = board.items.map { if (it.itemId == itemId) it.copy(grayscale = !it.grayscale) else it },
                updatedAtMs = System.currentTimeMillis(),
            )
            boardRepository.upsert(updated)
        }
    }
}

/**
 * UI11–UI13 External Reference Library & PureRef-style Multi-Reference Board (BENCHMARK B11).
 */
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()
    val boards by viewModel.boards.collectAsState()

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = ui.activeTab.ordinal) {
            LibraryTab.entries.forEach { tab ->
                Tab(selected = ui.activeTab == tab, onClick = { viewModel.selectTab(tab) }, text = { Text(tab.labelKo) })
            }
        }

        ui.statusMessageKo?.let { msg ->
            Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
        }

        when (ui.activeTab) {
            LibraryTab.CURATED -> {
                val assets = viewModel.filteredCuratedAssets()
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ui.searchQuery,
                        onValueChange = viewModel::updateSearch,
                        label = { Text("자료 검색 (해부학, 명화, 크로키, 3D, 배경...)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = ui.selectedCategory == null,
                                onClick = { viewModel.selectCategory(null) },
                                label = { Text("전체 (${CuratedReferenceCatalog.ALL_CURATED_ASSETS.size})") },
                            )
                        }
                        items(viewModel.curatedCategories) { cat ->
                            FilterChip(
                                selected = ui.selectedCategory == cat,
                                onClick = { viewModel.selectCategory(cat) },
                                label = { Text(cat) },
                            )
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(assets, key = { it.id }) { asset ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(asset.title, style = MaterialTheme.typography.titleSmall)
                                    Text("${asset.provider} · ${asset.licenseName}", style = MaterialTheme.typography.bodySmall)
                                    Text(asset.canonicalUrl.orEmpty(), style = MaterialTheme.typography.labelSmall)
                                    OutlinedButton(onClick = { viewModel.pinAssetToDefaultBoard(asset) }) {
                                        Text("레퍼런스 보드에 고정")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            LibraryTab.REF_BOARD -> {
                var noteInput by remember { mutableStateOf("") }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text("멀티 레퍼런스 보드 (오프라인 저장 · B11)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it },
                            label = { Text("관찰 메모 추가") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { viewModel.addNoteToBoard(noteInput); noteInput = "" }) {
                            Text("보드에 메모 추가")
                        }
                    }
                    items(boards, key = { it.id }) { board ->
                        Text("${board.name} (${board.items.size}개 항목)", style = MaterialTheme.typography.titleSmall)
                        board.items.forEach { item ->
                            Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.text ?: item.url ?: "이미지 항목", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "출처: ${item.sourceAttribution ?: "-"} · 라이선스: ${item.licenseName ?: "-"} · 흑백: ${if (item.grayscale) "켜짐" else "꺼짐"}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { viewModel.toggleBoardItemGrayscale(board, item.itemId) }) {
                                            Text("흑백 전환")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
