package com.pashkite.artium.feature.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.content.BundledCurriculum
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.content.DemoStrokeSequence
import com.pashkite.artium.core.content.DiagramSpec
import com.pashkite.artium.core.content.EvaluationResult
import com.pashkite.artium.core.content.DiagnosisMode
import com.pashkite.artium.core.content.DiagnosisReport
import com.pashkite.artium.core.content.DiagnosisTask
import com.pashkite.artium.core.content.DiagnosisTaskResult
import com.pashkite.artium.core.content.DiagnosisTasks
import com.pashkite.artium.core.content.LevelDiagnosisEngine
import com.pashkite.artium.core.content.SelfRating
import com.pashkite.artium.core.content.MasteryScheduler
import com.pashkite.artium.core.content.ObjectiveEvaluator
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.MasteryLevel
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StudyEventType
import com.pashkite.artium.core.model.TimeUtils
import com.pashkite.artium.core.model.repository.CurriculumRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LearningSubScreen {
    TRACK_MAP,
    LESSON_DETAIL,
    EXERCISE_PRACTICE,
    DIAGNOSIS,
}

data class LearningUiState(
    val isLoaded: Boolean = false,
    val subScreen: LearningSubScreen = LearningSubScreen.TRACK_MAP,
    val selectedTrackId: String = "F01",
    val searchQuery: String = "",
    val selectedLesson: Lesson? = null,
    val selectedExercise: Exercise? = null,
    val activeGuideLevel: GuideLevel = GuideLevel.FULL,
    val lastEvaluation: EvaluationResult? = null,
    /** Learner strokes on the practice canvas (1080 x 1080 exercise space), oldest first. */
    val practiceStrokes: List<StrokeRecord> = emptyList(),
    val exerciseStartedAtMs: Long = 0L,
    /** Colour exercises only: allowed colours and marker width; null keeps the thin ink pencil. */
    val practiceColorSpec: PracticeColorSpec? = null,
    /** Colour the next practice stroke is painted with. */
    val practiceColorArgb: Long = PracticeStrokeFactory.INK_ARGB,
    /** Set when a submission was not recorded (e.g. nothing drawn yet). */
    val practiceNoticeKo: String? = null,
    val diagnosis: DiagnosisSessionState = DiagnosisSessionState(),
    val diagnosisReport: DiagnosisReport? = null,
    val dailyStudyMinutes: Int = 15,
    val onboardingCompleted: Boolean = false,
)

/** Progress through the optional diagnosis (PRODUCT_SPEC §1); every task can be skipped. */
data class DiagnosisSessionState(
    val taskIndex: Int = 0,
    val strokes: List<StrokeRecord> = emptyList(),
    val results: Map<String, DiagnosisTaskResult> = emptyMap(),
    /** Feedback for the task just finished, e.g. its objective score. */
    val lastFeedbackKo: String? = null,
    val noticeKo: String? = null,
) {
    val tasks: List<DiagnosisTask> get() = DiagnosisTasks.ALL
    val currentTask: DiagnosisTask? get() = tasks.getOrNull(taskIndex)
    val allTasksDone: Boolean get() = taskIndex >= tasks.size
}

@HiltViewModel
class LearningViewModel @Inject constructor(
    private val curriculumLoader: CurriculumLoader,
    private val curriculumRepository: CurriculumRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private var bundle: BundledCurriculum? = null

    /** Injectable clock so tests can check recorded durations. */
    internal var clock: () -> Long = { System.currentTimeMillis() }

    val allSkillProgress: StateFlow<List<SkillProgress>> = curriculumRepository.observeAllSkillProgress()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Mirrors UserSettings.showAdultNudeReferences (default on, ADR-0003). */
    @Volatile
    private var showAdultNudeReferences: Boolean = com.pashkite.artium.core.model.UserSettings().showAdultNudeReferences
    private val _uiState = MutableStateFlow(LearningUiState())
    val uiState: StateFlow<LearningUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = curriculumLoader.loadInBackground()
            bundle = loaded
            // Sync bundled 300 lessons & 600 exercises into Room without overwriting user progress
            curriculumRepository.upsertBundledContent(
                lessons = loaded.lessons,
                skills = loaded.skills,
                exercises = loaded.exercises,
            )
            _uiState.value = _uiState.value.copy(isLoaded = true)
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                showAdultNudeReferences = settings.showAdultNudeReferences
                _uiState.value = _uiState.value.copy(
                    dailyStudyMinutes = settings.dailyStudyMinutes,
                    onboardingCompleted = settings.onboardingCompleted,
                )
            }
        }
    }

    fun getAllTracks(): List<String> = ArtiumId.TRACK_IDS

    /** Lessons in [trackId] whose own (lesson-level) skill has been practised at least once, and the total. */
    fun trackProgress(trackId: String, progress: List<SkillProgress>): Pair<Int, Int> {
        val lessons = bundle?.lessons?.filter { it.trackId == trackId }.orEmpty()
        val practised = progress.filter { it.attemptCount > 0 || it.level.rank >= MasteryLevel.PRACTICING.rank }.map { it.skillId }.toSet()
        val done = lessons.count { l -> l.skillIds.drop(1).ifEmpty { l.skillIds }.any { it in practised } }
        return done to lessons.size
    }

    fun getLessonsForCurrentFilter(): List<Lesson> {
        val b = bundle ?: return emptyList()
        val q = _uiState.value.searchQuery.trim()
        return if (q.isNotEmpty()) {
            b.lessons.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.id.contains(q, ignoreCase = true) ||
                    it.summary.contains(q, ignoreCase = true)
            }
        } else {
            b.lessons.filter { it.trackId == _uiState.value.selectedTrackId }
        }
    }

    fun getExercisesForLesson(lessonId: String): List<Exercise> =
        bundle?.exercises?.filter { it.lessonId == lessonId }.orEmpty()

    fun getDemoForLesson(lesson: Lesson): DemoStrokeSequence? =
        lesson.demoStrokeAssetId?.let { bundle?.demosByAssetId?.get(it) }

    fun getDiagramsForLesson(lesson: Lesson): List<DiagramSpec> =
        (lesson.stepDiagramAssetIds + lesson.mistakeDiagramAssetIds).mapNotNull {
            bundle?.diagramsByAssetId?.get(it)
        }

    /** The lesson's last step diagram (the finished construction), used as its list thumbnail. */
    fun thumbnailDiagram(lesson: Lesson): DiagramSpec? =
        lesson.stepDiagramAssetIds.lastOrNull()?.let { bundle?.diagramsByAssetId?.get(it) }

    fun getDailyRecommendedLessons(): List<Lesson> {
        val b = bundle ?: return emptyList()
        val now = System.currentTimeMillis()
        val dueSkillIds = allSkillProgress.value
            .filter { MasteryScheduler.resolveEffectiveLevel(it, now).name == "REVIEW_DUE" }
            .map { it.skillId }
            .toSet()
        val dueLessons = b.lessons.filter { l -> l.skillIds.any { it in dueSkillIds } }.take(2)
        val nextNew = b.lessons.firstOrNull { l ->
            allSkillProgress.value.none { it.skillId in l.skillIds }
        }
        return (dueLessons + listOfNotNull(nextNew)).distinctBy { it.id }.ifEmpty { b.lessons.take(3) }
    }

    /** Verified external reference works for a lesson (links to original pages; may be empty). */
    fun getReferencesForLesson(lessonId: String): List<com.pashkite.artium.core.content.LessonReference> =
        bundle?.referencesByLessonId?.get(lessonId).orEmpty().filter { showAdultNudeReferences || !it.adultNudity }


    fun selectTrack(trackId: String) {
        _uiState.value = _uiState.value.copy(selectedTrackId = trackId, subScreen = LearningSubScreen.TRACK_MAP)
    }

    fun updateSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun openLesson(lesson: Lesson) {
        _uiState.value = _uiState.value.copy(
            selectedLesson = lesson,
            subScreen = LearningSubScreen.LESSON_DETAIL,
            lastEvaluation = null,
        )
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val primarySkill = lesson.skillIds.lastOrNull() ?: return@launch
            val existing = allSkillProgress.value.firstOrNull { it.skillId == primarySkill }
            curriculumRepository.upsertSkillProgress(MasteryScheduler.onLessonViewed(existing, primarySkill, now))
            curriculumRepository.recordStudyEvent(
                StudyEvent(
                    id = ArtiumId.newUuid(),
                    type = StudyEventType.LESSON_VIEWED,
                    relatedId = lesson.id,
                    durationSeconds = 60,
                    timestampMs = now,
                    localDateKey = TimeUtils.toLocalDateKey(now),
                ),
            )
        }
    }

    fun startExercise(exercise: Exercise) {
        val colorSpec = PracticeColorSpec.parse(exercise.guideSpecJson)
        _uiState.value = _uiState.value.copy(
            practiceColorSpec = colorSpec,
            practiceColorArgb = colorSpec?.initialColor ?: PracticeStrokeFactory.INK_ARGB,
            selectedExercise = exercise,
            activeGuideLevel = exercise.defaultGuideLevel,
            subScreen = LearningSubScreen.EXERCISE_PRACTICE,
            lastEvaluation = null,
            practiceStrokes = emptyList(),
            exerciseStartedAtMs = clock(),
            practiceNoticeKo = null,
        )
    }

    /** Picks the paint colour for the next strokes. Ignored outside colour exercises, and limited to the palette when free colour is off. */
    fun setPracticeColor(argb: Long) {
        val spec = _uiState.value.practiceColorSpec ?: return
        if (!spec.freeColor && argb !in spec.palette) return
        _uiState.value = _uiState.value.copy(practiceColorArgb = 0xFF000000L or (argb and 0xFFFFFFL))
    }

    fun addPracticeStroke(rawPoints: List<RawStylusPoint>) {
        val ui = _uiState.value
        val stroke = PracticeStrokeFactory.fromRaw(
            ArtiumId.newUuid(), rawPoints, clock(),
            colorArgb = ui.practiceColorArgb,
            sizePx = ui.practiceColorSpec?.brushPx ?: PracticeStrokeFactory.PENCIL_PX,
        ) ?: return
        _uiState.value = _uiState.value.copy(
            practiceStrokes = _uiState.value.practiceStrokes + stroke,
            practiceNoticeKo = null,
        )
    }

    fun undoPracticeStroke() {
        _uiState.value = _uiState.value.copy(practiceStrokes = _uiState.value.practiceStrokes.dropLast(1))
    }

    /** Clears the canvas for another try; the timer restarts so durations stay honest. */
    fun clearPractice() {
        _uiState.value = _uiState.value.copy(
            practiceStrokes = emptyList(),
            lastEvaluation = null,
            practiceNoticeKo = null,
            exerciseStartedAtMs = clock(),
        )
    }

    fun setGuideLevel(level: GuideLevel) {
        _uiState.value = _uiState.value.copy(activeGuideLevel = level)
    }

    fun submitCurrentExercise() {
        val exercise = _uiState.value.selectedExercise ?: return
        val strokes = _uiState.value.practiceStrokes
        if (strokes.isEmpty()) {
            // Nothing drawn: do not record an attempt or touch mastery (no fake 0-point history).
            _uiState.value = _uiState.value.copy(
                practiceNoticeKo = "아직 그린 선이 없습니다. 캔버스에 그린 뒤 제출하세요. (기록되지 않았습니다)",
            )
            return
        }
        val eval = ObjectiveEvaluator.evaluate(
            policy = exercise.evaluationPolicy,
            guideSpecJson = exercise.guideSpecJson,
            strokes = strokes,
        )
        val now = clock()
        val durationSeconds = ((now - _uiState.value.exerciseStartedAtMs) / 1000L).toInt().coerceAtLeast(1)
        val guideLevelUsed = _uiState.value.activeGuideLevel
        _uiState.value = _uiState.value.copy(lastEvaluation = eval, practiceNoticeKo = null)

        viewModelScope.launch {
            curriculumRepository.recordAttempt(
                Attempt(
                    id = ArtiumId.newUuid(),
                    exerciseId = exercise.id,
                    guideLevelUsed = guideLevelUsed,
                    durationSeconds = durationSeconds,
                    objectiveScore = eval.score,
                    rubricJson = eval.rubricJson,
                    algorithmVersion = eval.algorithmVersion,
                    flags = eval.flags,
                    createdAtMs = now,
                ),
            )
            for (skillId in exercise.targetSkillIds) {
                val existing = allSkillProgress.value.firstOrNull { it.skillId == skillId }
                curriculumRepository.upsertSkillProgress(
                    MasteryScheduler.onExerciseCompleted(existing, skillId, eval.score, now),
                )
            }
            curriculumRepository.recordStudyEvent(
                StudyEvent(
                    id = ArtiumId.newUuid(),
                    type = StudyEventType.EXERCISE_COMPLETED,
                    relatedId = exercise.id,
                    durationSeconds = durationSeconds,
                    timestampMs = now,
                    localDateKey = TimeUtils.toLocalDateKey(now),
                ),
            )
        }
    }

    fun openDiagnosis() {
        _uiState.value = _uiState.value.copy(
            subScreen = LearningSubScreen.DIAGNOSIS,
            diagnosis = DiagnosisSessionState(),
            diagnosisReport = null,
        )
    }

    private fun updateDiagnosis(transform: (DiagnosisSessionState) -> DiagnosisSessionState) {
        _uiState.value = _uiState.value.copy(diagnosis = transform(_uiState.value.diagnosis))
    }

    fun addDiagnosisStroke(rawPoints: List<RawStylusPoint>) {
        val stroke = PracticeStrokeFactory.fromRaw(ArtiumId.newUuid(), rawPoints, clock()) ?: return
        updateDiagnosis { it.copy(strokes = it.strokes + stroke, noticeKo = null) }
    }

    fun undoDiagnosisStroke() = updateDiagnosis { it.copy(strokes = it.strokes.dropLast(1)) }

    fun clearDiagnosisStrokes() = updateDiagnosis { it.copy(strokes = emptyList(), noticeKo = null) }

    private fun advanceDiagnosis(result: DiagnosisTaskResult?, feedbackKo: String) = updateDiagnosis { d ->
        d.copy(
            taskIndex = d.taskIndex + 1,
            strokes = emptyList(),
            results = if (result != null) d.results + (result.taskId to result) else d.results - (d.currentTask?.id ?: ""),
            lastFeedbackKo = feedbackKo,
            noticeKo = null,
        )
    }

    /** Scores an objective diagnosis task from the learner's real strokes. */
    fun submitDiagnosisTask() {
        val d = _uiState.value.diagnosis
        val task = d.currentTask ?: return
        if (task.mode != DiagnosisMode.OBJECTIVE) return
        if (d.strokes.isEmpty()) {
            updateDiagnosis { it.copy(noticeKo = "그린 선이 없습니다. 그리거나 '건너뛰기'를 누르세요(건너뛴 과제는 미측정으로 남습니다).") }
            return
        }
        val eval = ObjectiveEvaluator.evaluate(task.mode.toPolicy(), task.guideSpecJson, d.strokes)
        val score = eval.score
        if (score == null) {
            advanceDiagnosis(null, "${task.skill.labelKo}: 평가할 수 없어 미측정으로 남깁니다. (${eval.rubricSummaryKo})")
        } else {
            advanceDiagnosis(DiagnosisTaskResult(task.id, objectiveScore = score), "${task.skill.labelKo}: ${score}점 · ${eval.rubricSummaryKo}")
        }
    }

    /** Self rating for tasks with no objective score; requires a drawing so the rating refers to real work. */
    fun rateDiagnosisTask(rating: SelfRating) {
        val d = _uiState.value.diagnosis
        val task = d.currentTask ?: return
        if (task.mode != DiagnosisMode.SELF_RATED) return
        if (d.strokes.isEmpty()) {
            updateDiagnosis { it.copy(noticeKo = "먼저 그린 뒤 점검 항목을 보고 평가하세요. 그리지 않을 거라면 '건너뛰기'를 누르세요.") }
            return
        }
        advanceDiagnosis(DiagnosisTaskResult(task.id, selfRating = rating), "${task.skill.labelKo}: 자가 점검 '${rating.labelKo}'")
    }

    fun skipDiagnosisTask() {
        val task = _uiState.value.diagnosis.currentTask ?: return
        advanceDiagnosis(null, "${task.skill.labelKo}: 건너뜀 (미측정)")
    }

    /** "전 단계 건너뛰기": go straight to the summary; untouched tasks stay unmeasured. */
    fun skipRemainingDiagnosis() = updateDiagnosis {
        it.copy(taskIndex = it.tasks.size, strokes = emptyList(), lastFeedbackKo = null, noticeKo = null)
    }

    fun finishDiagnosis(confidence: Int, goalTrack: String) {
        val report = LevelDiagnosisEngine.report(
            results = _uiState.value.diagnosis.results.values.toList(),
            confidenceSelfCheck = confidence,
            preferredGoalTrack = goalTrack,
        )
        _uiState.value = _uiState.value.copy(diagnosisReport = report)
        viewModelScope.launch {
            settingsRepository.update {
                it.copy(
                    onboardingCompleted = true,
                    selectedGoalTracks = report.recommendedTrackIds.toSet(),
                )
            }
        }
    }

    private fun DiagnosisMode.toPolicy(): EvaluationPolicy =
        if (this == DiagnosisMode.OBJECTIVE) EvaluationPolicy.OBJECTIVE else EvaluationPolicy.RUBRIC_ONLY

    fun navigateBackToMap() {
        _uiState.value = _uiState.value.copy(subScreen = LearningSubScreen.TRACK_MAP)
    }
}
