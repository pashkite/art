package com.pashkite.artium.feature.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pashkite.artium.core.content.BundledCurriculum
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.content.DemoStrokeSequence
import com.pashkite.artium.core.content.DiagramSpec
import com.pashkite.artium.core.content.EvaluationResult
import com.pashkite.artium.core.content.LevelDiagnosisEngine
import com.pashkite.artium.core.content.MasteryScheduler
import com.pashkite.artium.core.content.ObjectiveEvaluator
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.RawStylusPoint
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
    /** Set when a submission was not recorded (e.g. nothing drawn yet). */
    val practiceNoticeKo: String? = null,
    val diagnosisResult: LevelDiagnosisEngine.DiagnosisRecommendation? = null,
    val dailyStudyMinutes: Int = 15,
    val onboardingCompleted: Boolean = false,
)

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

    private val _uiState = MutableStateFlow(LearningUiState())
    val uiState: StateFlow<LearningUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = curriculumLoader.load()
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
                _uiState.value = _uiState.value.copy(
                    dailyStudyMinutes = settings.dailyStudyMinutes,
                    onboardingCompleted = settings.onboardingCompleted,
                )
            }
        }
    }

    fun getAllTracks(): List<String> = ArtiumId.TRACK_IDS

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
        _uiState.value = _uiState.value.copy(
            selectedExercise = exercise,
            activeGuideLevel = exercise.defaultGuideLevel,
            subScreen = LearningSubScreen.EXERCISE_PRACTICE,
            lastEvaluation = null,
            practiceStrokes = emptyList(),
            exerciseStartedAtMs = clock(),
            practiceNoticeKo = null,
        )
    }

    fun addPracticeStroke(rawPoints: List<RawStylusPoint>) {
        val stroke = PracticeStrokeFactory.fromRaw(ArtiumId.newUuid(), rawPoints, clock()) ?: return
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
        _uiState.value = _uiState.value.copy(subScreen = LearningSubScreen.DIAGNOSIS)
    }

    fun runDiagnosis(confidence: Int, goalTrack: String) {
        val rec = LevelDiagnosisEngine.recommend(
            LevelDiagnosisEngine.DiagnosisInput(
                lineScore = 65,
                circleScore = 65,
                perspectiveScore = 60,
                confidenceSelfCheck = confidence,
                preferredGoalTrack = goalTrack,
            ),
        )
        _uiState.value = _uiState.value.copy(diagnosisResult = rec)
        viewModelScope.launch {
            settingsRepository.update {
                it.copy(
                    onboardingCompleted = true,
                    selectedGoalTracks = rec.recommendedTrackIds.toSet(),
                )
            }
        }
    }

    fun navigateBackToMap() {
        _uiState.value = _uiState.value.copy(subScreen = LearningSubScreen.TRACK_MAP)
    }
}
