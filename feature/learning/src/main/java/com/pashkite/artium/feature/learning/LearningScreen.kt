package com.pashkite.artium.feature.learning

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pashkite.artium.core.content.DemoStrokeSequence
import com.pashkite.artium.core.content.DiagnosisMode
import com.pashkite.artium.core.content.DiagramSpec
import com.pashkite.artium.core.content.FindingStatus
import com.pashkite.artium.core.content.SelfRating
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.Lesson
import kotlinx.coroutines.delay

/**
 * UI01 Home Screen: Today's daily routine, spaced-repetition review queue,
 * quick access to free-nav learning & studio, zero streak-penalty messaging.
 */
@Composable
fun HomeDashboardScreen(
    onOpenLessonTab: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenPractice: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LearningViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()
    val progress by viewModel.allSkillProgress.collectAsState()
    val recommended = remember(ui.isLoaded, progress) { viewModel.getDailyRecommendedLessons() }

    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(androidx.compose.ui.platform.LocalContext.current)
    val next = recommended.firstOrNull()
    val nextImage = remember(next?.id) { next?.let { images.forLesson(it.id, showAdultNude = false).firstOrNull() } }
    val warmupImage = remember { images.forUse("croquis", showAdultNude = false).randomOrNull() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text("하루 목표 ${ui.dailyStudyMinutes}분 · 쉬어도 감점 없음", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("오늘 할 것", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            androidx.compose.foundation.layout.BoxWithConstraints {
                val wide = maxWidth > 720.dp
                val cards: @Composable (Modifier) -> Unit = { m ->
                    HomeImageCard(
                        label = "이어서 배우기",
                        title = next?.let { "${it.id} ${it.title}" } ?: "단원 고르기",
                        detail = next?.let { "약 ${it.estimatedMinutes}분" } ?: "20개 트랙 300단원",
                        image = nextImage,
                        images = images,
                        primary = true,
                        buttonText = if (next != null) "계속하기" else "단원 보기",
                        onClick = {
                            next?.let { viewModel.openLesson(it) }
                            onOpenLessonTab()
                        },
                        modifier = m,
                    )
                    HomeImageCard(
                        label = "워밍업",
                        title = "크로키 15분 단계 수업",
                        detail = "30초×6 → 60초×4 → 120초×4",
                        image = warmupImage,
                        images = images,
                        primary = false,
                        buttonText = "시작",
                        onClick = onOpenPractice,
                        modifier = m,
                    )
                    HomeImageCard(
                        label = "자유 그리기",
                        title = "스튜디오",
                        detail = "작품 이어 그리기 · 새 캔버스",
                        image = null,
                        images = images,
                        primary = false,
                        buttonText = "열기",
                        onClick = onOpenStudio,
                        modifier = m,
                    )
                }
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { cards(Modifier.weight(1f)) }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.fillMaxWidth()) }
                }
            }
        }
        item {
            val proficientCount = progress.count { it.level.name == "PROFICIENT" }
            val practicingCount = progress.count { it.level.name == "PRACTICING" }
            Text("숙달 ${proficientCount} · 연습 중 ${practicingCount} · 전체 300단원", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (recommended.size > 1) {
            item { Text("오늘 추천 단원", style = MaterialTheme.typography.titleMedium) }
        }
        items(recommended.drop(1), key = { it.id }) { lesson ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable {
                        viewModel.openLesson(lesson)
                        onOpenLessonTab()
                    }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LessonThumbnail(lesson, viewModel, images, 64.dp)
                Column(Modifier.weight(1f)) {
                    Text("${lesson.id} · ${lesson.title}", style = MaterialTheme.typography.titleSmall)
                    Text(lesson.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${lesson.estimatedMinutes}분", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun HomeImageCard(
    label: String,
    title: String,
    detail: String,
    image: com.pashkite.artium.core.content.ReferenceImage?,
    images: com.pashkite.artium.core.content.ReferenceImageLibrary,
    primary: Boolean,
    buttonText: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val bmp = remember(image?.id) { image?.let { images.bitmap(it, 720) } }
    Column(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val cover = if (bmp != null) {
            Modifier.background(androidx.compose.ui.graphics.Color(0xFFF4EFE8))
        } else {
            // No picture (the studio card): a quiet accent gradient with a large brush icon, not an empty paper box.
            Modifier.background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surfaceVariant),
                ),
            )
        }
        Box(Modifier.fillMaxWidth().height(170.dp).then(cover)) {
            if (bmp != null) {
                androidx.compose.foundation.Image(
                    bmp.asImageBitmap(),
                    contentDescription = image?.let { "${it.title}, ${it.author}" },
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Filled.Brush,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(56.dp).align(Alignment.Center),
                )
            }
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            if (primary) {
                Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(buttonText) }
            } else {
                OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(buttonText) }
            }
        }
    }
}

/**
 * UI02–UI04 Learning Hub:
 * - UI02: Free-navigation searchable 20-track map (NO locks!)
 * - UI03: Lesson detail with Korean theory, 3+ step diagrams, 1+ mistake diagram, playable vector stroke demo (B04)
 * - UI04: 3-level Guided / Independent exercise practice with honest Objective Evaluator / Self-Rubric
 */
@Composable
fun LearningHubScreen(
    modifier: Modifier = Modifier,
    viewModel: LearningViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsState()

    when (ui.subScreen) {
        LearningSubScreen.TRACK_MAP -> TrackMapView(ui = ui, viewModel = viewModel, modifier = modifier)
        LearningSubScreen.LESSON_DETAIL -> LessonDetailView(ui = ui, viewModel = viewModel, modifier = modifier)
        LearningSubScreen.EXERCISE_PRACTICE -> ExercisePracticeView(ui = ui, viewModel = viewModel, modifier = modifier)
        LearningSubScreen.DIAGNOSIS -> DiagnosisView(ui = ui, viewModel = viewModel, modifier = modifier)
    }
}

/** Korean track names (CURRICULUM.md). */
internal val TRACK_NAMES_KO = mapOf(
    "F01" to "선과 도형", "F02" to "관찰과 형태", "F03" to "입체와 공간", "F04" to "원근법", "F05" to "빛과 명암",
    "F06" to "색채와 디지털 채색", "F07" to "구도와 시각 연출", "H01" to "인체 기초와 동세", "H02" to "인체 해부학",
    "H03" to "얼굴과 표정", "H04" to "손과 발", "H05" to "머리카락과 의상", "S01" to "사물·재질·정물", "S02" to "동물과 생물",
    "S03" to "환경과 배경", "A01" to "일본풍 캐릭터 일러스트", "A02" to "웹툰과 만화", "A03" to "실사 인물화",
    "A04" to "게임 일러스트·콘셉트 아트", "A05" to "애니메이션과 독립 창작",
)

private fun trackColor(id: String) = when (id.first()) {
    'F' -> androidx.compose.ui.graphics.Color(0xFF9CC3FF)
    'H' -> androidx.compose.ui.graphics.Color(0xFFF2B8A0)
    'S' -> androidx.compose.ui.graphics.Color(0xFFA8D8B0)
    else -> androidx.compose.ui.graphics.Color(0xFFD9A6E8)
}

@Composable
private fun TrackMapView(
    ui: LearningUiState,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
) {
    val tracks = viewModel.getAllTracks()
    val lessons = viewModel.getLessonsForCurrentFilter()
    val progress by viewModel.allSkillProgress.collectAsState()
    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(androidx.compose.ui.platform.LocalContext.current)

    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth > 840.dp
        val trackList: @Composable (Modifier) -> Unit = { m ->
            LazyColumn(m, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(tracks) { tid ->
                    val selected = ui.selectedTrackId == tid && ui.searchQuery.isBlank()
                    val (done, total) = viewModel.trackProgress(tid, progress)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                viewModel.updateSearchQuery("")
                                viewModel.selectTrack(tid)
                            }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(42.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).background(trackColor(tid)), contentAlignment = Alignment.Center) {
                            Text(tid, style = MaterialTheme.typography.labelLarge, color = androidx.compose.ui.graphics.Color(0xFF1E1F22))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(TRACK_NAMES_KO[tid] ?: tid, style = MaterialTheme.typography.bodyMedium)
                            if (total > 0) {
                                LinearProgressIndicator(progress = { done / total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                                Text("$done / $total 단원", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        val lessonList: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (ui.searchQuery.isBlank()) "${ui.selectedTrackId} ${TRACK_NAMES_KO[ui.selectedTrackId] ?: ""}" else "검색 결과",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    AssistChip(onClick = viewModel::openDiagnosis, label = { Text("실력 확인") })
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lessons, key = { it.id }) { lesson ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { viewModel.openLesson(lesson) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LessonThumbnail(lesson, viewModel, images, 72.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(lesson.id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(lesson.title, style = MaterialTheme.typography.titleSmall)
                                Text(lesson.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${lesson.estimatedMinutes}분", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = ui.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                label = { Text("주제 검색 (예: 눈, 원근, 옷 주름, F01-08)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    trackList(Modifier.width(300.dp).fillMaxHeight())
                    lessonList(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(tracks) { tid ->
                        FilterChip(
                            selected = ui.selectedTrackId == tid && ui.searchQuery.isBlank(),
                            onClick = {
                                viewModel.updateSearchQuery("")
                                viewModel.selectTrack(tid)
                            },
                            label = { Text("$tid ${TRACK_NAMES_KO[tid] ?: ""}") },
                        )
                    }
                }
                lessonList(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun LessonDetailView(
    ui: LearningUiState,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
) {
    val lesson = ui.selectedLesson ?: return
    val exercises = remember(lesson.id) { viewModel.getExercisesForLesson(lesson.id) }
    val demo = remember(lesson.id) { viewModel.getDemoForLesson(lesson) }
    val diagrams = remember(lesson.id) { viewModel.getDiagramsForLesson(lesson) }
    val references = remember(lesson.id) { viewModel.getReferencesForLesson(lesson.id) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::navigateBackToMap) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "커리큘럼 목록으로")
                }
                Text("${lesson.id} · ${lesson.title}", style = MaterialTheme.typography.titleLarge)
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("핵심 이론", style = MaterialTheme.typography.titleMedium)
                    Text(lesson.theoryMarkdown, style = MaterialTheme.typography.bodyMedium)
                    Text("왜 중요한가", style = MaterialTheme.typography.titleSmall)
                    Text(lesson.whyItMatters, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (demo != null) {
            item {
                StrokeDemoPlayerCard(demo = demo)
            }
        }

        item {
            Text("단계 도해 (${lesson.stepDiagramAssetIds.size}) 및 흔한 실수 (${lesson.mistakeDiagramAssetIds.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(diagrams, key = { it.assetId }) { diag ->
            VectorDiagramCard(diagram = diag)
        }

        item {
            Text("실습 과제 (가이드 G · 독립 응용 I)", style = MaterialTheme.typography.titleMedium)
        }

        items(exercises, key = { it.id }) { ex ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${ex.id} · ${ex.title}", style = MaterialTheme.typography.titleSmall)
                    Text(ex.instructions, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "평가 방식: " + when (ex.evaluationPolicy) {
                            com.pashkite.artium.core.model.EvaluationPolicy.OBJECTIVE -> "자동 측정"
                            com.pashkite.artium.core.model.EvaluationPolicy.RUBRIC_ONLY -> "스스로 점검"
                        },
                        style = MaterialTheme.typography.labelSmall)
                    Button(onClick = { viewModel.startExercise(ex) }) {
                        Text("실습 시작")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("복습 질문", style = MaterialTheme.typography.titleSmall)
                    Text(lesson.reviewPrompt, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (references.isNotEmpty()) {
            item { LessonReferencesCard(references) }
        }
    }
}

/**
 * Verified external reference works (official open-access sources, licence and check date shown).
 * Works are not bundled: "원본 열기" opens the original page, so this part needs internet while the
 * lesson itself stays offline.
 */
@Composable
private fun LessonReferencesCard(references: List<com.pashkite.artium.core.content.LessonReference>) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val images = com.pashkite.artium.core.content.ReferenceImageLibrary.of(androidx.compose.ui.platform.LocalContext.current)
    Card(modifier = Modifier.fillMaxWidth().testTag("lesson_references")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("참고 자료", style = MaterialTheme.typography.titleSmall)
            Text("공식 공개 자료에서 라이선스를 확인한 작품입니다. 그림은 앱에 들어 있어 인터넷 없이 보이고, 원본 열기만 인터넷이 필요합니다.", style = MaterialTheme.typography.labelSmall)
            references.forEach { ref ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val img = remember(ref.id) { images.byId(ref.id) }
                    val bmp = remember(ref.id) { img?.let { images.bitmap(it, 960) } }
                    if (bmp != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "${ref.title}, ${ref.author}",
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        )
                    }
                    Text(ref.whyKo, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${ref.title} — ${ref.author}" + (if (ref.date.isNotBlank()) " (${ref.date})" else ""),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text("${ref.provider} · ${ref.license} · 확인일 ${ref.verifiedDate}", style = MaterialTheme.typography.labelSmall)
                    img?.modificationNote?.takeIf { it.isNotBlank() }?.let {
                        Text("수정: $it", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { runCatching { uriHandler.openUri(ref.sourceUrl) } }) { Text("원본 열기") }
                }
            }
        }
    }
}

/**
 * Playable Vector Stroke Demonstration Player (BENCHMARK B04).
 */
@Composable
private fun StrokeDemoPlayerCard(demo: DemoStrokeSequence) {
    var isPlaying by remember(demo.assetId) { mutableStateOf(false) }
    var progress by remember(demo.assetId) { mutableFloatStateOf(1f) }

    LaunchedEffect(isPlaying, demo.assetId) {
        if (isPlaying) {
            progress = 0f
            while (progress < 1f && isPlaying) {
                delay(32L)
                progress = (progress + 0.025f).coerceAtMost(1f)
            }
            isPlaying = false
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("벡터 획 시연 플레이어", style = MaterialTheme.typography.titleMedium)
                Row {
                    IconButton(onClick = { isPlaying = !isPlaying }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "시연 재생")
                    }
                    IconButton(onClick = { isPlaying = false; progress = 0f; isPlaying = true }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "다시 재생")
                    }
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp)),
            ) {
                val sx = size.width / demo.canvasSize.toFloat()
                val sy = size.height / demo.canvasSize.toFloat()
                val totalPoints = demo.strokes.sumOf { it.points.size }.coerceAtLeast(1)
                var budget = (totalPoints * progress).toInt().coerceAtLeast(1)

                for (stroke in demo.strokes) {
                    if (budget <= 0) break
                    val takeCount = minOf(stroke.points.size, budget)
                    if (takeCount >= 2) {
                        val path = Path().apply {
                            moveTo(stroke.points[0].x * sx, stroke.points[0].y * sy)
                            for (i in 1 until takeCount) {
                                lineTo(stroke.points[i].x * sx, stroke.points[i].y * sy)
                            }
                        }
                        val demoColor = stroke.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                            ?: Color(0xFF4F46E5)
                        val demoWidth = stroke.widthPx?.let { it * minOf(sx, sy) } ?: 4f
                        drawPath(path, color = demoColor, style = Stroke(width = demoWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    budget -= takeCount
                }
            }
            demo.strokes.forEach { s ->
                Text("• ${s.labelKo}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun VectorDiagramCard(diagram: DiagramSpec) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(diagram.captionKo, style = MaterialTheme.typography.bodySmall)
            DiagramCanvas(
                diagram,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(800f / 640f)
                    .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp)),
            )
        }
    }
}

/** Draws a lesson diagram (800 x 640 diagram space) scaled uniformly into [modifier]'s bounds. */
@Composable
internal fun DiagramCanvas(diagram: DiagramSpec, modifier: Modifier = Modifier, strokeScale: Float = 1f) {
    Canvas(modifier = modifier.clipToBounds()) {
        // Uniform scale so circles stay circles (diagram space is 800 x 640).
        val k = minOf(size.width / 800f, size.height / 640f)
        val ox = (size.width - 800f * k) / 2f
        val oy = (size.height - 640f * k) / 2f
        fun pt(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
        for (p in diagram.primitives) {
            val c = runCatching { Color(android.graphics.Color.parseColor(p.color)) }.getOrDefault(Color(0xFF4F46E5))
            val w = (p.width * k * 1.6f * strokeScale).coerceAtLeast(1.5f)
            val effect = if (p.dashed) PathEffect.dashPathEffect(floatArrayOf(10f * k * 1.6f, 7f * k * 1.6f)) else null
            val stroke = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)
            val fill = p.fill?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
            if (fill != null) {
                when (p.shape) {
                    "RECT" -> drawRect(fill, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k))
                    "OVAL" -> drawOval(fill, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k))
                    "POLYLINE" -> if (p.points.size >= 6) {
                        drawPath(
                            Path().apply {
                                val s0 = pt(p.points[0], p.points[1])
                                moveTo(s0.x, s0.y)
                                var i = 2
                                while (i + 1 < p.points.size) {
                                    val q = pt(p.points[i], p.points[i + 1]); lineTo(q.x, q.y); i += 2
                                }
                                close()
                            },
                            fill,
                        )
                    }
                }
            }
            when (p.shape) {
                "LINE" -> drawLine(c, pt(p.x1, p.y1), pt(p.x2, p.y2), strokeWidth = w, cap = StrokeCap.Round, pathEffect = effect)
                "ARROW" -> {
                    val a = pt(p.x1, p.y1)
                    val b = pt(p.x2, p.y2)
                    drawLine(c, a, b, strokeWidth = w, cap = StrokeCap.Round)
                    val ang = kotlin.math.atan2(b.y - a.y, b.x - a.x)
                    val head = 14f * k * 1.6f
                    for (spread in floatArrayOf(2.6f, -2.6f)) {
                        drawLine(
                            c, b,
                            Offset(b.x + head * kotlin.math.cos(ang + spread), b.y + head * kotlin.math.sin(ang + spread)),
                            strokeWidth = w, cap = StrokeCap.Round,
                        )
                    }
                }
                "RECT" -> drawRect(c, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k), style = stroke)
                "OVAL" -> drawOval(c, pt(p.x1, p.y1), Size((p.x2 - p.x1) * k, (p.y2 - p.y1) * k), style = stroke)
                "DOT" -> drawCircle(c, radius = (p.x2 * k * 1.6f).coerceAtLeast(2f), center = pt(p.x1, p.y1))
                "POLYLINE" -> if (p.points.size >= 4) {
                    val path = Path().apply {
                        val s = pt(p.points[0], p.points[1])
                        moveTo(s.x, s.y)
                        var i = 2
                        while (i + 1 < p.points.size) {
                            val q = pt(p.points[i], p.points[i + 1])
                            lineTo(q.x, q.y)
                            i += 2
                        }
                    }
                    drawPath(path, c, style = stroke)
                }
            }
        }
    }
}

/**
 * A lesson's thumbnail: its own finished construction diagram on paper, so the list shows what the lesson
 * teaches. Falls back to a matching reference picture when a lesson has no diagram.
 */
@Composable
internal fun LessonThumbnail(
    lesson: com.pashkite.artium.core.model.Lesson,
    viewModel: LearningViewModel,
    images: com.pashkite.artium.core.content.ReferenceImageLibrary,
    size: androidx.compose.ui.unit.Dp,
) {
    val diagram = remember(lesson.id) { viewModel.thumbnailDiagram(lesson) }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF7F4EE)),
    ) {
        if (diagram != null) {
            // Small thumbnails need heavier lines than the full-size diagram to stay readable.
            DiagramCanvas(diagram, Modifier.fillMaxSize().padding(4.dp), strokeScale = 2.4f)
        } else {
            val img = remember(lesson.id) { images.forLesson(lesson.id, showAdultNude = false).firstOrNull() }
            val thumb = remember(lesson.id) { img?.let { images.bitmap(it, 240) } }
            thumb?.let {
                androidx.compose.foundation.Image(it.asImageBitmap(), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun ExercisePracticeView(
    ui: LearningUiState,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
) {
    val ex = ui.selectedExercise ?: return
    val guide = remember(ex.id, ui.activeGuideLevel) {
        PracticeGuideGeometry.build(ex.guideSpecJson, ui.activeGuideLevel)
    }
    var mirrored by remember(ex.id) { mutableStateOf(false) }

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::navigateBackToMap) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text("${ex.id} · ${ex.title}", style = MaterialTheme.typography.titleMedium)
        }
    }
    val instructions: @Composable () -> Unit = { Text(ex.instructions, style = MaterialTheme.typography.bodySmall) }
    val guideChips: @Composable () -> Unit = {
        // 3-level guide selector (FULL / KEY_POINTS / NONE) — drawn on the canvas.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GuideLevel.entries.forEach { level ->
                FilterChip(
                    selected = ui.activeGuideLevel == level,
                    onClick = { viewModel.setGuideLevel(level) },
                    label = {
                        Text(
                            when (level) {
                                GuideLevel.FULL -> "전체 가이드"
                                GuideLevel.KEY_POINTS -> "핵심 점만"
                                GuideLevel.NONE -> "무가이드"
                            },
                        )
                    },
                )
            }
        }
    }
    val canvas: @Composable () -> Unit = {
        PracticeCanvas(
            strokes = ui.practiceStrokes,
            guide = guide,
            onStrokeFinished = viewModel::addPracticeStroke,
            mirrored = mirrored,
            activeColorArgb = ui.practiceColorArgb,
            activeSizePx = ui.practiceColorSpec?.brushPx ?: PracticeStrokeFactory.PENCIL_PX,
        )
    }
    val controls: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ui.practiceColorSpec?.let { colorSpec ->
                PracticeColorBar(spec = colorSpec, selectedArgb = ui.practiceColorArgb, onSelect = viewModel::setPracticeColor)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mirrored, onClick = { mirrored = !mirrored }, label = { Text("좌우 반전 보기") })
                when {
                    mirrored -> Text("보기 전용: 반전 중에는 그릴 수 없습니다.", style = MaterialTheme.typography.labelSmall)
                    guide.hideReferenceWhileDrawing -> Text("기억 과제: 그리기 시작하면 모델이 사라집니다.", style = MaterialTheme.typography.labelSmall)
                    guide.isEmpty && guide.reference.isEmpty() && ui.activeGuideLevel != GuideLevel.NONE ->
                        Text("기하 목표가 없는 자가 점검 과제라 가이드 선이 표시되지 않습니다.", style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = viewModel::undoPracticeStroke, enabled = ui.practiceStrokes.isNotEmpty()) {
                    Text("되돌리기")
                }
                OutlinedButton(onClick = viewModel::clearPractice, enabled = ui.practiceStrokes.isNotEmpty() || ui.lastEvaluation != null) {
                    Text(if (ui.lastEvaluation != null) "다시 하기" else "모두 지우기")
                }
                Button(onClick = viewModel::submitCurrentExercise, modifier = Modifier.testTag("practice_submit")) {
                    Text("제출 및 평가")
                }
            }
            ui.practiceNoticeKo?.let { notice ->
                Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            ui.lastEvaluation?.let { eval ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (eval.score != null) "기하 평가 점수: ${eval.score}점" else "자가 점검 루브릭 평가 (단일 점수 없음)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(eval.rubricSummaryKo, style = MaterialTheme.typography.bodySmall)
                        eval.detailsKo.forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().padding(16.dp)) {
        // Read once here: the Row/Column scopes below cannot reach the constraints scope implicitly.
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        if (availableWidth > availableHeight) {
            // Landscape / short windows: canvas on the left at full height, everything else in a
            // scrollable side panel, so colour controls and long feedback never shrink the canvas.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { canvas() }
                Column(
                    modifier = Modifier
                        .width(minOf(380.dp, availableWidth * 0.45f))
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    header()
                    instructions()
                    guideChips()
                    controls()
                }
            }
        } else {
            val panelMax = availableHeight * 0.38f
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                header()
                // Instructions and controls scroll inside capped heights; the canvas keeps the rest.
                Box(Modifier.heightIn(max = availableHeight * 0.14f).verticalScroll(rememberScrollState())) { instructions() }
                guideChips()
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { canvas() }
                Box(Modifier.heightIn(max = panelMax).verticalScroll(rememberScrollState())) { controls() }
            }
        }
    }
}

@Composable
private fun DiagnosisView(
    ui: LearningUiState,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
) {
    val d = ui.diagnosis
    val task = d.currentTask

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::navigateBackToMap) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text("선택형 수준 진단", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (task != null) {
                TextButton(onClick = viewModel::skipRemainingDiagnosis) { Text("전체 건너뛰기") }
            }
        }
        d.lastFeedbackKo?.let { Text("방금 과제 — $it", style = MaterialTheme.typography.bodySmall) }

        if (task != null) {
            Text(
                "과제 ${d.taskIndex + 1}/${d.tasks.size} · ${task.skill.labelKo}" +
                    if (task.mode == DiagnosisMode.OBJECTIVE) " · 자동 측정" else " · 자가 점검",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(task.instructionKo, style = MaterialTheme.typography.bodyMedium)
            val guide = remember(task.id) {
                // Objective tasks show only key points (where to start/end), never the full answer path.
                PracticeGuideGeometry.build(task.guideSpecJson, GuideLevel.KEY_POINTS)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                PracticeCanvas(strokes = d.strokes, guide = guide, onStrokeFinished = viewModel::addDiagnosisStroke)
            }
            if (task.mode == DiagnosisMode.SELF_RATED) {
                task.selfCheckKo.forEach { Text("□ $it", style = MaterialTheme.typography.bodySmall) }
            }
            d.noticeKo?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = viewModel::undoDiagnosisStroke, enabled = d.strokes.isNotEmpty()) { Text("되돌리기") }
                OutlinedButton(onClick = viewModel::clearDiagnosisStrokes, enabled = d.strokes.isNotEmpty()) { Text("지우기") }
                TextButton(onClick = viewModel::skipDiagnosisTask) { Text("건너뛰기") }
                if (task.mode == DiagnosisMode.OBJECTIVE) {
                    Button(onClick = viewModel::submitDiagnosisTask, modifier = Modifier.testTag("diagnosis_submit")) { Text("측정") }
                }
            }
            if (task.mode == DiagnosisMode.SELF_RATED) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SelfRating.entries.forEach { r ->
                        OutlinedButton(onClick = { viewModel.rateDiagnosisTask(r) }) { Text(r.labelKo, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        } else {
            DiagnosisSummary(ui = ui, viewModel = viewModel)
        }
    }
}

@Composable
private fun DiagnosisSummary(ui: LearningUiState, viewModel: LearningViewModel) {
    var confidence by remember { mutableIntStateOf(3) }
    var goalTrack by remember { mutableStateOf("") }
    val report = ui.diagnosisReport

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (report == null) {
            item {
                Text("마지막으로 두 가지만 알려주세요. 둘 다 추천 경로에만 쓰이며 점수가 아닙니다.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text("현재 드로잉 자신감 (1~5): $confidence")
                Slider(value = confidence.toFloat(), onValueChange = { confidence = it.toInt() }, valueRange = 1f..5f, steps = 3)
                Text("관심 분야 트랙 (선택)")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("H01", "S02", "S03", "A01", "A02", "A03", "A04", "A05")) { t ->
                        FilterChip(selected = goalTrack == t, onClick = { goalTrack = if (goalTrack == t) "" else t }, label = { Text(t) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { viewModel.finishDiagnosis(confidence, goalTrack) }) { Text("결과 보기") }
            }
        } else {
            item { Text("기술별 결과 (총합 점수 없음)", style = MaterialTheme.typography.titleMedium) }
            items(report.findings, key = { it.skill.name }) { f ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            when (f.status) {
                                FindingStatus.MEASURED -> "측정"
                                FindingStatus.SELF_RATED -> "자가 점검"
                                FindingStatus.UNMEASURED -> "미측정"
                            } + " · ${f.skill.labelKo}",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(f.evidenceKo, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("추천 시작 트랙: ${report.recommendedTrackIds.joinToString(", ") { "$it ${TRACK_NAMES_KO[it] ?: ""}".trim() }}", style = MaterialTheme.typography.titleMedium)
                        report.rationaleKo.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            item { OutlinedButton(onClick = viewModel::openDiagnosis) { Text("진단 다시 하기") } }
        }
    }
}
