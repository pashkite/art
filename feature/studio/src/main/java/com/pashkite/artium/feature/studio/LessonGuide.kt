package com.pashkite.artium.feature.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.content.BundledCurriculum
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.content.DemoStrokeSequence
import com.pashkite.artium.core.content.DiagramSpec
import com.pashkite.artium.core.content.LessonReference
import com.pashkite.artium.core.model.repository.SettingsRepository
import com.pashkite.artium.feature.learning.DiagramCanvas
import com.pashkite.artium.feature.learning.LessonReferencesCard
import com.pashkite.artium.feature.learning.StrokeDemoPlayerCard
import com.pashkite.artium.feature.learning.renderLessonDiagramBitmap
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

/** What the studio shows beside the canvas for a lesson opened from 학습. */
data class LessonGuide(
    val lessonId: String,
    val title: String,
    val diagrams: List<DiagramSpec>,
    val demo: DemoStrokeSequence?,
    val references: List<LessonReference>,
)

/** Builds the guide for [lessonId] from the bundled curriculum; null if there is no such lesson. */
internal fun buildLessonGuide(bundle: BundledCurriculum, lessonId: String, showAdultNude: Boolean): LessonGuide? {
    val lesson = bundle.lessons.firstOrNull { it.id == lessonId } ?: return null
    return LessonGuide(
        lessonId = lesson.id,
        title = "${lesson.id} · ${lesson.title}",
        diagrams = (lesson.stepDiagramAssetIds + lesson.mistakeDiagramAssetIds).mapNotNull { bundle.diagramsByAssetId[it] },
        demo = lesson.demoStrokeAssetId?.let { bundle.demosByAssetId[it] },
        references = bundle.referencesByLessonId[lesson.id].orEmpty().filter { showAdultNude || !it.adultNudity },
    )
}

/** Loads the lesson guide for the studio (offline, from the APK's curriculum assets). */
@HiltViewModel
class LessonGuideViewModel @Inject constructor(
    private val curriculumLoader: CurriculumLoader,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _guide = MutableStateFlow<LessonGuide?>(null)
    val guide: StateFlow<LessonGuide?> = _guide.asStateFlow()

    private val _step = MutableStateFlow(0)
    /** Index of the diagram shown (and sent to the canvas). */
    val step: StateFlow<Int> = _step.asStateFlow()

    private var loadedFor: String? = null

    fun load(lessonId: String?) {
        if (lessonId == null || lessonId == loadedFor) return
        loadedFor = lessonId
        viewModelScope.launch {
            val g = withContext(Dispatchers.IO) {
                runCatching {
                    val showAdult = settingsRepository.settings.first().showAdultNudeReferences
                    buildLessonGuide(curriculumLoader.load(), lessonId, showAdult)
                }.getOrNull()
            }
            _step.value = 0
            _guide.value = g
        }
    }

    fun setStep(index: Int) {
        val n = _guide.value?.diagrams?.size ?: 0
        if (n > 0) _step.value = index.coerceIn(0, n - 1)
    }

    /** Hides the guide for this visit (the lesson stays where it was in 학습). */
    fun close() {
        _guide.value = null
    }
}

/** Width limits of the tablet split pane. */
internal val LESSON_PANE_MIN = 320.dp
internal val LESSON_PANE_MAX = 380.dp

internal fun clampLessonPaneWidth(width: Dp): Dp = width.coerceIn(LESSON_PANE_MIN, LESSON_PANE_MAX)

/** Renders the shown diagram at the document size and places it as a tracing-guide layer. */
@Composable
private fun rememberSendToCanvas(guide: LessonGuide, step: Int, viewModel: StudioViewModel): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        guide.diagrams.getOrNull(step)?.let { diagram ->
            scope.launch {
                val doc = viewModel.drawingController.state.value
                // Fit 800 x 640 diagram space into the document, capped so a huge canvas does not need a huge bitmap.
                val scale = minOf(doc.widthPx / 800f, doc.heightPx / 640f, 2048f / 800f)
                val bmp = withContext(Dispatchers.Default) {
                    renderLessonDiagramBitmap(diagram, (800 * scale).roundToInt(), (640 * scale).roundToInt(), strokeScale = 1.6f)
                }
                if (viewModel.drawingController.state.value.projectId != doc.projectId) return@launch
                viewModel.placeLessonGuide(bmp, "레슨 가이드 ${guide.lessonId} (${step + 1})")
            }
        }
    }
}

/** Diagram with a step pager and the one-tap "send to canvas" button. */
@Composable
private fun LessonStepView(guide: LessonGuide, step: Int, onStep: (Int) -> Unit, onSend: () -> Unit, compact: Boolean) {
    val diagram = guide.diagrams.getOrNull(step)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (diagram != null) {
            DiagramCanvas(
                diagram,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(800f / 640f)
                    .background(Color(0xFFF7F4EE), RoundedCornerShape(8.dp)),
                strokeScale = if (compact) 1.8f else 1f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onStep(step - 1) }, enabled = step > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "이전 도해")
                }
                Text(
                    "${step + 1} / ${guide.diagrams.size}",
                    style = MaterialTheme.typography.labelMedium.tnum(),
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { onStep(step + 1) }, enabled = step < guide.diagrams.size - 1) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "다음 도해")
                }
            }
            if (!compact) Text(diagram.captionKo, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = onSend,
                modifier = Modifier.fillMaxWidth().heightIn(min = StudioTouchTarget).testTag("send_guide_to_canvas"),
            ) {
                // Icon-only on the small phone card, so it carries the label for TalkBack.
                Icon(Icons.Filled.Download, contentDescription = if (compact) "캔버스 가이드로 보내기" else null, modifier = Modifier.size(18.dp))
                if (!compact) {
                    Spacer(Modifier.width(6.dp))
                    Text("캔버스 가이드로 보내기")
                }
            }
        } else {
            Text("이 단원에는 도해가 없습니다.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Tablet: the lesson docked to the right of the canvas, 320–380dp wide (drag the left edge), with the
 * diagrams, the stroke demo and the reference works. Collapses to a 48dp rail.
 */
@Composable
internal fun LessonSplitPane(
    guide: LessonGuide,
    step: Int,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    viewModel: StudioViewModel,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var widthDp by rememberSaveable { mutableFloatStateOf(LESSON_PANE_MIN.value) }
    val density = LocalDensity.current
    val send = rememberSendToCanvas(guide, step, viewModel)
    if (collapsed) {
        Column(
            Modifier.width(StudioTouchTarget).fillMaxHeight().background(StripBg).testTag("lesson_pane_collapsed"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconButton(onClick = { collapsed = false }) {
                Icon(Icons.Filled.MenuBook, contentDescription = "레슨 패널 펼치기", tint = MaterialTheme.colorScheme.primary)
            }
        }
        return
    }
    Row(Modifier.width(clampLessonPaneWidth(widthDp.dp)).fillMaxHeight().background(PanelBg).testTag("lesson_split_pane")) {
        // Resize handle (also a 48dp-wide touch strip would steal canvas room; 12dp visual, drag anywhere on it).
        Box(
            Modifier
                .width(12.dp)
                .fillMaxHeight()
                .background(StudioRaised)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dx ->
                        widthDp = clampLessonPaneWidth((widthDp - with(density) { dx.toDp() }.value).dp).value
                    }
                }
                .semantics { contentDescription = "레슨 패널 너비 조절" },
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(guide.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { collapsed = true }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "레슨 패널 접기")
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "레슨 닫기") }
            }
            LessonStepView(guide, step, onStep, send, compact = false)
            guide.demo?.let { StrokeDemoPlayerCard(it, canvasHeight = 140.dp) }
            if (guide.references.isNotEmpty()) LessonReferencesCard(guide.references)
        }
    }
}

/**
 * Phone: a 168dp picture-in-picture lesson card over the canvas. Drag it by its header; it folds to a
 * 48dp button. The diagram pager and "send to canvas" are on the card.
 */
@Composable
internal fun LessonPipCard(
    guide: LessonGuide,
    step: Int,
    onStep: (Int) -> Unit,
    onClose: () -> Unit,
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier,
    atStart: Boolean = true,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var dx by rememberSaveable { mutableFloatStateOf(0f) }
    var dy by rememberSaveable { mutableFloatStateOf(0f) }
    val send = rememberSendToCanvas(guide, step, viewModel)
    var container by remember { mutableStateOf(IntSize.Zero) }
    var card by remember { mutableStateOf(IntSize.Zero) }
    val left = atStart == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val travelX = (container.width - card.width).coerceAtLeast(0).toFloat()
    val travelY = (container.height - card.height).coerceAtLeast(0).toFloat()
    fun boundX(x: Float) = if (left) x.coerceIn(0f, travelX) else x.coerceIn(-travelX, 0f)
    fun boundY(y: Float) = y.coerceIn(0f, travelY)

    // Keep restored offsets until both measurements exist, then save the corrected position.
    if (container != IntSize.Zero && card != IntSize.Zero) {
        LaunchedEffect(travelX, travelY, left) {
            dx = boundX(dx)
            dy = boundY(dy)
        }
    }
    val drag = Modifier.pointerInput(travelX, travelY, left) {
        detectDragGestures { change, amount ->
            change.consume()
            dx = boundX(dx + amount.x)
            dy = boundY(dy + amount.y)
        }
    }
    Box(modifier.onSizeChanged { container = it }, contentAlignment = if (atStart) Alignment.TopStart else Alignment.TopEnd) {
        Surface(
            modifier = Modifier.onSizeChanged { card = it }
                .absoluteOffset { IntOffset(boundX(dx).roundToInt(), boundY(dy).roundToInt()) }
                .testTag("lesson_pip"),
            shape = RoundedCornerShape(14.dp),
            color = StudioPanel.copy(alpha = 0.97f),
            shadowElevation = 6.dp,
        ) {
            if (collapsed) {
                Box(drag) {
                    IconButton(onClick = { collapsed = false }) {
                        Icon(Icons.Filled.MenuBook, contentDescription = "레슨 가이드 펼치기", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                return@Surface
            }
            Column(Modifier.width(PIP_WIDTH).padding(6.dp)) {
                Row(drag.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(guide.lessonId, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 1)
                    IconButton(onClick = { collapsed = true }) { Icon(Icons.Filled.ExpandLess, contentDescription = "레슨 가이드 접기") }
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "레슨 닫기") }
                }
                Box(Modifier.verticalScroll(rememberScrollState())) {
                    LessonStepView(guide, step, onStep, send, compact = true)
                }
            }
        }
    }
}

/** PiP card width (within the requested 140–180dp). */
internal val PIP_WIDTH = 168.dp
