package com.pashkite.artium.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.model.AcquisitionMode
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.ReferenceBoard
import com.pashkite.artium.core.model.ReferenceBoardItem
import com.pashkite.artium.core.model.ReferenceBoardItemType
import com.pashkite.artium.core.model.RightsStatus
import com.pashkite.artium.core.model.repository.AssetRepository
import com.pashkite.artium.core.model.repository.ReferenceBoardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val labelKo: String) {
    CURATED("큐레이션 자료실"),
    COURSES("외부 강좌"),
    REF_BOARD("레퍼런스 보드"),
}

data class LibraryUiState(
    val activeTab: LibraryTab = LibraryTab.CURATED,
    val searchQuery: String = "",
    val selectedCategory: String? = null,
    val statusMessageKo: String? = null,
    /** Show only works with a bundled picture (link-only entries are still one tap away). */
    val imagesOnly: Boolean = true,
    /** External course tab: track filter (null = all), free-only toggle and its own search. */
    val courseTrack: String? = null,
    val freeCoursesOnly: Boolean = false,
    val courseQuery: String = "",
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val assetRepository: AssetRepository,
    private val boardRepository: ReferenceBoardRepository,
    settingsRepository: com.pashkite.artium.core.model.repository.SettingsRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext appContext: android.content.Context,
) : ViewModel() {

    /** Bundled, licence-checked images (offline). Curated works share ids with their image. */
    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(appContext)

    /** Verified figure studies from other open-access collections (Cleveland, Wellcome, Commons…). */
    private val extraAssets: List<Asset> = images.all().filter { it.id.startsWith("EXT-") || it.id.startsWith("DOT-") }.map { img ->
        Asset(
            id = img.id,
            title = "${img.title} — ${img.author.ifBlank { "작가 미상" }}",
            provider = img.provider,
            category = if (img.id.startsWith("DOT-")) dotCategory(img) else "인체 자료 (크로키·모작)",
            acquisitionMode = AcquisitionMode.LINK,
            rightsStatus = RightsStatus.LINK_ONLY,
            licenseName = img.license,
            licenseUrl = img.licenseUrl.ifBlank { null },
            author = img.author,
            canonicalUrl = img.sourceUrl,
            isClothedSafe = !img.adultNudity,
            tags = listOf(img.provider, "번들 이미지", img.bundledDate),
            createdAtMs = 1_700_000_000_000L,
            updatedAtMs = 1_700_000_000_000L,
        )
    }
    private val allAssets: List<Asset> = CuratedReferenceCatalog.ALL_CURATED_ASSETS + extraAssets

    /** Adult nude anatomy references are listed unless the user turned them off (default on, ADR-0003). */
    private val showAdultNude: StateFlow<Boolean> = settingsRepository.settings
        .map { it.showAdultNudeReferences }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.pashkite.artium.core.model.UserSettings().showAdultNudeReferences)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    val boards: StateFlow<List<ReferenceBoard>> = boardRepository.observeBoards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curatedCategories: List<String> = allAssets.map { it.category }.distinct()
    val curatedCount: Int get() = allAssets.size

    /** Link-only external courses (PRODUCT_SPEC §87), each opened and dated by the content tools. */
    val courses = com.pashkite.artium.core.content.CourseCatalog.of(appContext)

    /** Tracks that have at least one course, in curriculum order. */
    val courseTracks: List<String> by lazy {
        val used = courses.all().flatMap { it.trackIds }.toSet()
        com.pashkite.artium.core.content.CourseCatalog.TRACK_NAMES.keys.filter { it in used }
    }

    fun selectCourseTrack(trackId: String?) {
        _uiState.value = _uiState.value.copy(courseTrack = trackId)
    }

    fun setFreeCoursesOnly(on: Boolean) {
        _uiState.value = _uiState.value.copy(freeCoursesOnly = on)
    }

    fun updateCourseQuery(q: String) {
        _uiState.value = _uiState.value.copy(courseQuery = q)
    }

    fun filteredCourses(): List<com.pashkite.artium.core.content.CourseLink> {
        val s = _uiState.value
        return filterCourses(courses.all(), s.courseTrack, s.freeCoursesOnly, s.courseQuery)
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun updateSearch(q: String) {
        _uiState.value = _uiState.value.copy(searchQuery = q)
    }

    fun selectCategory(cat: String?) {
        _uiState.value = _uiState.value.copy(selectedCategory = cat)
    }

    fun setImagesOnly(on: Boolean) {
        _uiState.value = _uiState.value.copy(imagesOnly = on)
    }

    fun removeBoardItem(board: ReferenceBoard, itemId: String) {
        viewModelScope.launch {
            boardRepository.upsert(board.copy(items = board.items.filterNot { it.itemId == itemId }, updatedAtMs = System.currentTimeMillis()))
        }
    }

    fun filteredCuratedAssets(): List<Asset> {
        val s = _uiState.value
        val q = s.searchQuery.trim()
        return allAssets.filter { asset ->
            (asset.isClothedSafe || showAdultNude.value) &&
                (!s.imagesOnly || images.byId(asset.id) != null) &&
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
            val hasImage = images.byId(asset.id) != null
            val newItem = ReferenceBoardItem(
                itemId = ArtiumId.newUuid(),
                type = if (hasImage) ReferenceBoardItemType.IMAGE_ASSET else ReferenceBoardItemType.LINK,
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

private data class ReferenceBitmapState(val bitmap: android.graphics.Bitmap?, val loading: Boolean)

/** Key both the state and the coroutine: recycled cards cannot display the previous image. */
@Composable
private fun rememberReferenceBitmap(
    library: com.pashkite.artium.core.content.ReferenceImageLibrary,
    image: com.pashkite.artium.core.content.ReferenceImage?,
    maxSide: Int,
): ReferenceBitmapState {
    var state by remember(library, image, maxSide) {
        val cached = image?.let { library.cachedBitmap(it, maxSide) }
        mutableStateOf(ReferenceBitmapState(cached, image != null && cached == null))
    }
    LaunchedEffect(library, image, maxSide) {
        if (image != null && state.loading) {
            state = ReferenceBitmapState(library.bitmapInBackground(image, maxSide), false)
        }
    }
    return state
}

/**
 * UI11–UI13 External Reference Library & PureRef-style Multi-Reference Board (BENCHMARK B11).
 */
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel? = null,
) {
    // Home may still be loading the manifest when a user immediately opens
    // the library. Do not construct the ViewModel (which maps catalog assets)
    // on Main until the shared manifest has been loaded on the IO worker.
    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(
        androidx.compose.ui.platform.LocalContext.current,
    )
    var catalogReady by remember(images) { mutableStateOf(images.cachedAll() != null) }
    LaunchedEffect(images) {
        if (!catalogReady) {
            images.allInBackground()
            catalogReady = true
        }
    }
    if (viewModel == null && !catalogReady) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("자료 목록 불러오는 중", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    LibraryLoadedScreen(modifier, viewModel ?: hiltViewModel())
}

@Composable
private fun LibraryLoadedScreen(modifier: Modifier, viewModel: LibraryViewModel) {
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
                var detail by remember { mutableStateOf<Asset?>(null) }
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ui.searchQuery,
                        onValueChange = viewModel::updateSearch,
                        label = { Text("자료 검색 (해부학, 명화, 크로키, 손, 얼굴...)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = ui.imagesOnly,
                                onClick = { viewModel.setImagesOnly(!ui.imagesOnly) },
                                label = { Text(if (ui.imagesOnly) "그림 있는 자료만" else "링크 자료 포함") },
                            )
                        }
                        item {
                            FilterChip(
                                selected = ui.selectedCategory == null,
                                onClick = { viewModel.selectCategory(null) },
                                label = { Text("전체") },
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
                    Text("${assets.size}개 자료 · 모두 출처와 라이선스 확인됨", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(assets.size, key = { assets[it].id }) { i ->
                            val asset = assets[i]
                            val img = remember(asset.id) { viewModel.images.byId(asset.id) }
                            val thumbState = rememberReferenceBitmap(viewModel.images, img, 320)
                            val thumb = thumbState.bitmap
                            Column(
                                Modifier
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { detail = asset },
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(0.8f).background(androidx.compose.ui.graphics.Color(0xFFF4EFE8)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = asset.title,
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else if (thumbState.loading) {
                                        // Reserve the same card bounds; expose the image title
                                        // only when the actual thumbnail has been decoded.
                                        Text("그림 불러오는 중", style = MaterialTheme.typography.labelSmall)
                                    } else {
                                        Text("링크 자료\n${asset.provider}", style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color(0xFF5A5A60), modifier = Modifier.padding(8.dp))
                                    }
                                }
                                Text(asset.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp))
                                Text(asset.licenseName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                            }
                        }
                    }
                }
                detail?.let { asset ->
                    val img = remember(asset.id) { viewModel.images.byId(asset.id) }
                    val bigState = rememberReferenceBitmap(viewModel.images, img, 960)
                    val big = bigState.bitmap
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { detail = null },
                        title = { Text(asset.title, style = MaterialTheme.typography.titleMedium) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                big?.let {
                                    androidx.compose.foundation.Image(
                                        bitmap = it.asImageBitmap(),
                                        contentDescription = asset.title,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                                    )
                                }
                                if (bigState.loading) {
                                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                                        Text("그림 불러오는 중", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Text(img?.creditKo ?: "${asset.provider} · ${asset.licenseName}", style = MaterialTheme.typography.bodySmall)
                                img?.modificationNote?.takeIf { it.isNotBlank() }?.let { Text("수정: $it", style = MaterialTheme.typography.labelSmall) }
                                img?.whyKo?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                asset.canonicalUrl?.let { url ->
                                    TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) { Text("원본 페이지 열기") }
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { viewModel.pinAssetToDefaultBoard(asset); detail = null }) { Text("레퍼런스 보드에 고정") }
                        },
                        dismissButton = { TextButton(onClick = { detail = null }) { Text("닫기") } },
                    )
                }
            }
            LibraryTab.COURSES -> CourseList(viewModel, ui)
            LibraryTab.REF_BOARD -> ReferenceBoardsContent(
                boards = boards,
                images = viewModel.images,
                onAddNote = viewModel::addNoteToBoard,
                onToggleGrayscale = viewModel::toggleBoardItemGrayscale,
                onRemove = viewModel::removeBoardItem,
            )
        }
    }
}

/**
 * Each board header and each card is a separate lazy item. A large board must
 * not compose/decode all its children just because its header is on screen.
 */
@Composable
fun ReferenceBoardsContent(
    boards: List<ReferenceBoard>,
    images: com.pashkite.artium.core.content.ReferenceImageLibrary,
    onAddNote: (String) -> Unit,
    onToggleGrayscale: (ReferenceBoard, String) -> Unit,
    onRemove: (ReferenceBoard, String) -> Unit,
) {
    var noteInput by remember { mutableStateOf("") }
    val duplicateIdsByBoard = remember(boards) {
        boards.associate { board ->
            val seen = HashSet<String>()
            val duplicates = HashSet<String>()
            board.items.forEach { if (!seen.add(it.itemId)) duplicates.add(it.itemId) }
            board.id to duplicates
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("reference_board_list"),
        contentPadding = PaddingValues(16.dp),
    ) {
        item(key = "note") {
            Text("레퍼런스 보드 (기기에만 저장)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it },
                label = { Text("관찰 메모 추가") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Button(onClick = { onAddNote(noteInput); noteInput = "" }) { Text("보드에 메모 추가") }
        }
        boards.forEach { board ->
            val prefix = "board:${board.id.length}:${board.id}:"
            item(key = prefix + "header") {
                Text(
                    "${board.name} (${board.items.size}개 항목)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(count = board.items.size, key = { index ->
                val id = board.items[index].itemId
                // Stable identity for ordinary cards, including after deletion.
                // A legacy duplicate gets its own position-qualified namespace.
                if (id in duplicateIdsByBoard.getValue(board.id)) {
                    prefix + "duplicate:$index:$id"
                } else {
                    prefix + "item:$id"
                }
            }) { index ->
                val item = board.items[index]
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .testTag(prefix + "card:$index"),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val image = remember(images, item.assetId) { item.assetId?.let(images::byId) }
                        val bitmapState = rememberReferenceBitmap(images, image, 960)
                        bitmapState.bitmap?.let {
                            androidx.compose.foundation.Image(
                                bitmap = it.asImageBitmap(),
                                contentDescription = item.text,
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                colorFilter = if (item.grayscale) {
                                    androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                            )
                        }
                        if (bitmapState.loading) {
                            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                                Text("그림 불러오는 중", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(item.text ?: item.url ?: "이미지 항목", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "출처: ${item.sourceAttribution ?: "-"} · 라이선스: ${item.licenseName ?: "-"} · 흑백: ${if (item.grayscale) "켜짐" else "꺼짐"}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onToggleGrayscale(board, item.itemId) }) { Text("흑백 전환") }
                            TextButton(onClick = { onRemove(board, item.itemId) }) { Text("보드에서 빼기") }
                        }
                    }
                }
            }
        }
    }
}

/** Library category for a 2026-12-06 image (ids DOT-###) from the curriculum track it serves first. */
internal fun dotCategory(img: com.pashkite.artium.core.content.ReferenceImage): String {
    val track = (img.trackIds.firstOrNull() ?: img.lessonIds.firstOrNull()?.take(3)).orEmpty()
    return when {
        track.startsWith("S") -> "사물·동물·배경 자료"
        track == "A04" || track == "A05" -> "게임·애니메이션 자료"
        else -> "인체 자료 (크로키·모작)"
    }
}

/** Track, price and text filter for the external course list (pure, unit-tested). */
internal fun filterCourses(
    all: List<com.pashkite.artium.core.content.CourseLink>,
    trackId: String?,
    freeOnly: Boolean,
    query: String,
): List<com.pashkite.artium.core.content.CourseLink> {
    val q = query.trim()
    return all.filter { c ->
        (trackId == null || trackId in c.trackIds) &&
            (!freeOnly || c.price == "무료") &&
            (q.isEmpty() || c.title.contains(q, ignoreCase = true) || c.site.contains(q, ignoreCase = true) || c.summaryKo.contains(q, ignoreCase = true))
    }
}

@Composable
private fun CourseList(viewModel: LibraryViewModel, ui: LibraryUiState) {
    val catalog = viewModel.courses
    var ready by remember(catalog) { mutableStateOf(catalog.cachedAll() != null) }
    LaunchedEffect(catalog) {
        if (!ready) {
            catalog.allInBackground()
            ready = true
        }
    }
    if (!ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("강좌 목록 불러오는 중", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val list = remember(catalog, ui.courseQuery, ui.courseTrack, ui.freeCoursesOnly) {
        viewModel.filteredCourses()
    }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val names = com.pashkite.artium.core.content.CourseCatalog.TRACK_NAMES
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = ui.courseQuery,
            onValueChange = viewModel::updateCourseQuery,
            label = { Text("강좌 검색 (눈, 채색, 웹툰, 손...)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(selected = ui.freeCoursesOnly, onClick = { viewModel.setFreeCoursesOnly(!ui.freeCoursesOnly) }, label = { Text("무료만") })
            }
            item {
                FilterChip(selected = ui.courseTrack == null, onClick = { viewModel.selectCourseTrack(null) }, label = { Text("전체") })
            }
            items(viewModel.courseTracks) { t ->
                FilterChip(
                    selected = ui.courseTrack == t,
                    onClick = { viewModel.selectCourseTrack(t) },
                    label = { Text("$t ${names[t].orEmpty()}") },
                )
            }
        }
        Text(
            "${list.size}개 강좌 · 원본 링크만 모음(내용은 앱에 넣지 않음) · 인터넷 필요",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri(c.url) } }) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        Text(
                            listOf(c.site, c.kind, c.language).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (c.summaryKo.isNotBlank()) Text(c.summaryKo, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${c.price} · 로그인 ${c.login} · ${c.trackIds.joinToString(" ")} · 확인 ${c.checkedDate}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { runCatching { uriHandler.openUri(c.url) } }) { Text("원본 열기") }
                    }
                }
            }
        }
    }
}
