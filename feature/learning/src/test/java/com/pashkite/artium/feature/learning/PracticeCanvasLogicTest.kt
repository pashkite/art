package com.pashkite.artium.feature.learning

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.CurriculumLoader
import com.pashkite.artium.core.content.DiagnosisSkill
import com.pashkite.artium.core.content.FindingStatus
import com.pashkite.artium.core.content.SelfRating
import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.ExerciseKind
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.Skill
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.Vec2
import com.pashkite.artium.core.model.repository.CurriculumRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PracticeCanvasLogicTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    // ---------------- guide overlay ----------------

    @Test
    fun guideLevels_fullShowsPathsAndPoints_keyPointsOnlyPoints_noneNothing() {
        val spec = """{"targetType":"LINE_SEGMENTS","segments":[
            {"x1":160,"y1":760,"x2":360,"y2":320},{"x1":360,"y1":320,"x2":560,"y2":760},
            {"x1":100,"y1":100,"x2":200,"y2":100}]}"""
        val full = PracticeGuideGeometry.build(spec, GuideLevel.FULL)
        assertThat(full.paths).hasSize(2) // zigzag joined into one polyline + separate segment
        assertThat(full.paths[0]).containsExactly(Vec2(160f, 760f), Vec2(360f, 320f), Vec2(560f, 760f)).inOrder()
        assertThat(full.keyPoints).containsAtLeast(Vec2(160f, 760f), Vec2(360f, 320f), Vec2(560f, 760f), Vec2(100f, 100f))

        val keys = PracticeGuideGeometry.build(spec, GuideLevel.KEY_POINTS)
        assertThat(keys.paths).isEmpty()
        assertThat(keys.keyPoints).isEqualTo(full.keyPoints)

        assertThat(PracticeGuideGeometry.build(spec, GuideLevel.NONE).isEmpty).isTrue()
    }

    @Test
    fun guideOverlay_coversCurveEllipsePressureAndRubric() {
        val curve = PracticeGuideGeometry.build(
            """{"targetType":"CURVE_PATH","curves":[[{"x":0,"y":0},{"x":100,"y":200},{"x":200,"y":0},{"x":300,"y":200}]]}""",
            GuideLevel.FULL,
        )
        assertThat(curve.paths.single().first()).isEqualTo(Vec2(0f, 0f))
        assertThat(curve.paths.single().last()).isEqualTo(Vec2(300f, 200f))

        val ellipse = PracticeGuideGeometry.build(
            """{"targetType":"ELLIPSE","cx":500,"cy":500,"rx":300,"ry":100,"rotationDeg":90}""",
            GuideLevel.FULL,
        )
        // Rotated 90°: the major-axis end moves from (800,500) to (500,800).
        assertThat(ellipse.keyPoints[1].x).isWithin(0.5f).of(500f)
        assertThat(ellipse.keyPoints[1].y).isWithin(0.5f).of(800f)

        val ramp = PracticeGuideGeometry.build(
            """{"targetType":"PRESSURE_RAMP","start":{"x":10,"y":20},"end":{"x":30,"y":40},"expectedProfile":"HEAVY_TO_LIGHT"}""",
            GuideLevel.FULL,
        )
        assertThat(ramp.paths.single()).containsExactly(Vec2(10f, 20f), Vec2(30f, 40f)).inOrder()

        assertThat(PracticeGuideGeometry.build("""{"targetType":"RUBRIC_COMPOSITION"}""", GuideLevel.FULL).isEmpty).isTrue()
        assertThat(PracticeGuideGeometry.build("not json", GuideLevel.FULL).isEmpty).isTrue()
    }

    @Test
    fun referenceModel_isShownAtEveryLevel_authoredKeyPointsWin_andMemoryFlagIsRead() {
        val spec = """{"targetType":"LINE_SEGMENTS","segments":[{"x1":600,"y1":100,"x2":900,"y2":100},{"x1":900,"y1":100,"x2":900,"y2":400}],
            "reference":[[100,100,400,100,400,400]],"keyPoints":[{"x":600,"y":100}],"hideReferenceWhileDrawing":true}"""
        for (level in GuideLevel.entries) {
            val o = PracticeGuideGeometry.build(spec, level)
            assertThat(o.reference.single()).containsExactly(Vec2(100f, 100f), Vec2(400f, 100f), Vec2(400f, 400f)).inOrder()
            assertThat(o.hideReferenceWhileDrawing).isTrue()
        }
        assertThat(PracticeGuideGeometry.build(spec, GuideLevel.KEY_POINTS).keyPoints).containsExactly(Vec2(600f, 100f))
        assertThat(PracticeGuideGeometry.build(spec, GuideLevel.FULL).paths).hasSize(1)
        assertThat(PracticeGuideGeometry.build(spec, GuideLevel.NONE).paths).isEmpty()
        assertThat(PracticeGuideGeometry.build(spec, GuideLevel.NONE).keyPoints).isEmpty()
    }

    // ---------------- view model practice flow ----------------

    private val lineExercise = Exercise(
        id = "T-01-G",
        lessonId = "T-01",
        kind = ExerciseKind.GUIDED,
        title = "test",
        instructions = "test",
        defaultGuideLevel = GuideLevel.FULL,
        guideSpecJson = """{"targetType":"LINE_SEGMENTS","segments":[{"x1":100,"y1":500,"x2":900,"y2":500}],"tolerancePx":26.0}""",
        evaluationPolicy = EvaluationPolicy.OBJECTIVE,
        targetSkillIds = listOf("SKILL-T-01"),
    )

    private fun line(y: Float) = (0..40).map { i ->
        RawStylusPoint(100f + i * 20f, y, i * 10L, 0.6f, 0f, 0f, StylusToolType.STYLUS)
    }

    private suspend fun newVm(repo: FakeCurriculumRepository): LearningViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return LearningViewModel(CurriculumLoader(ctx), repo, FakeSettingsRepository()).also {
            it.uiState.first { state -> state.isLoaded }
        }
    }

    private val colorSpecJson = """{"targetType":"COLOR_REGIONS","palette":["#E8731C","#2F6FD6"],"freeColor":false,"brushPx":40,
        "regions":[{"id":"a","labelKo":"왼쪽","polygon":[100,100,500,100,500,500,100,500],"hue":{"from":0,"to":60},"example":"#E8731C"},
                   {"id":"b","labelKo":"오른쪽","polygon":[580,100,980,100,980,500,580,500],"hue":{"from":180,"to":260},"example":"#2F6FD6"}]}"""

    private val colorExercise = lineExercise.copy(id = "T-COLOR-G", guideSpecJson = colorSpecJson)

    /** Zig-zag marker fill of a rectangle, one brush width apart, as a learner would paint it. */
    private fun fill(x1: Float, y1: Float, x2: Float, y2: Float, brush: Float = 40f): List<RawStylusPoint> {
        val pts = mutableListOf<RawStylusPoint>()
        var y = y1 + brush / 2
        var t = 0L
        var ltr = true
        while (y <= y2 - brush / 2 + 1) {
            val (a, b) = if (ltr) (x1 + brush / 2) to (x2 - brush / 2) else (x2 - brush / 2) to (x1 + brush / 2)
            pts += RawStylusPoint(a, y, t, 0.6f, 0f, 0f, StylusToolType.STYLUS); t += 10
            pts += RawStylusPoint(b, y, t, 0.6f, 0f, 0f, StylusToolType.STYLUS); t += 10
            ltr = !ltr
            y += brush * 0.8f
        }
        return pts
    }

    @Test
    fun colorSpec_parsesPaletteBrushAndFreeColor() {
        val spec = PracticeColorSpec.parse(colorSpecJson)!!
        assertThat(spec.palette).containsExactly(0xFFE8731CL, 0xFF2F6FD6L).inOrder()
        assertThat(spec.freeColor).isFalse()
        assertThat(spec.brushPx).isEqualTo(40f)
        assertThat(spec.initialColor).isEqualTo(0xFFE8731CL)
        // No palette means free colour; line exercises have no colour spec at all.
        assertThat(PracticeColorSpec.parse("""{"targetType":"COLOR_REGIONS","regions":[]}""")!!.freeColor).isTrue()
        assertThat(PracticeColorSpec.parse(lineExercise.guideSpecJson)).isNull()
    }

    @Test
    fun hsvToArgb_matchesKnownColors() {
        assertThat(hsvToArgb(0f, 1f, 1f)).isEqualTo(0xFFFF0000L)
        assertThat(hsvToArgb(120f, 1f, 1f)).isEqualTo(0xFF00FF00L)
        assertThat(hsvToArgb(240f, 1f, 1f)).isEqualTo(0xFF0000FFL)
        assertThat(hsvToArgb(60f, 1f, 1f)).isEqualTo(0xFFFFFF00L)
        assertThat(hsvToArgb(200f, 0f, 0.5f)).isEqualTo(0xFF808080L)
        assertThat(hsvToArgb(360f, 1f, 1f)).isEqualTo(0xFFFF0000L)
    }

    @Test
    fun colorGuide_outlinesAlways_exampleFillAtFull_swatchAtKeyPoints() {
        val none = PracticeGuideGeometry.build(colorSpecJson, GuideLevel.NONE)
        assertThat(none.reference).hasSize(2) // region outlines: where to paint is part of the task
        assertThat(none.regionHints).isEmpty()
        val full = PracticeGuideGeometry.build(colorSpecJson, GuideLevel.FULL)
        assertThat(full.regionHints.map { it.filled }).containsExactly(true, true)
        assertThat(full.regionHints.map { it.argb }).containsExactly(0xFFE8731CL, 0xFF2F6FD6L)
        val keys = PracticeGuideGeometry.build(colorSpecJson, GuideLevel.KEY_POINTS)
        assertThat(keys.regionHints.map { it.filled }).containsExactly(false, false)
    }

    @Test
    fun colorGuide_drawsHoleOutlines_andFullHintCarriesHoles() {
        val spec = """{"targetType":"COLOR_REGIONS","regions":[{"id":"sky","polygon":[100,100,900,100,900,500,100,500],
            "holes":[[400,200,600,200,600,400,400,400]],"example":"#2F6FD6","hue":{"from":190,"to":240}}]}"""
        val none = PracticeGuideGeometry.build(spec, GuideLevel.NONE)
        assertThat(none.reference).hasSize(2) // outer outline + hole outline, no bridging line
        val full = PracticeGuideGeometry.build(spec, GuideLevel.FULL)
        assertThat(full.regionHints.single().holes).hasSize(1)
    }

    @Test
    fun colorExercise_strokesCarryChosenColorAndMarkerWidth_andAreScored() = runTest(dispatcher) {
        val repo = FakeCurriculumRepository()
        val vm = newVm(repo)
        advanceUntilIdle()
        vm.startExercise(colorExercise)
        assertThat(vm.uiState.value.practiceColorArgb).isEqualTo(0xFFE8731CL)

        vm.addPracticeStroke(fill(100f, 100f, 500f, 500f))
        vm.setPracticeColor(0xFF123456L) // not in the palette and free colour is off: ignored
        assertThat(vm.uiState.value.practiceColorArgb).isEqualTo(0xFFE8731CL)
        vm.setPracticeColor(0xFF2F6FD6L)
        vm.addPracticeStroke(fill(580f, 100f, 980f, 500f))

        val strokes = vm.uiState.value.practiceStrokes
        assertThat(strokes.map { it.style.colorArgb }).containsExactly(0xFFE8731CL, 0xFF2F6FD6L).inOrder()
        assertThat(strokes.all { it.style.sizePx == 40f }).isTrue()
        vm.submitCurrentExercise()
        advanceUntilIdle()
        assertThat(repo.attempts.single().objectiveScore).isAtLeast(95)

        // Leaving for a line exercise restores the thin ink pencil.
        vm.startExercise(lineExercise)
        assertThat(vm.uiState.value.practiceColorSpec).isNull()
        assertThat(vm.uiState.value.practiceColorArgb).isEqualTo(PracticeStrokeFactory.INK_ARGB)
        vm.setPracticeColor(0xFF2F6FD6L)
        assertThat(vm.uiState.value.practiceColorArgb).isEqualTo(PracticeStrokeFactory.INK_ARGB)
    }

    @Test
    fun emptySubmission_isNotRecorded_andShowsNotice() = runTest(dispatcher) {
        val repo = FakeCurriculumRepository()
        val vm = newVm(repo)
        advanceUntilIdle()
        vm.startExercise(lineExercise)
        vm.submitCurrentExercise()
        advanceUntilIdle()

        assertThat(repo.attempts).isEmpty()
        assertThat(repo.progressWrites).isEmpty()
        assertThat(vm.uiState.value.practiceNoticeKo).contains("기록되지 않았습니다")
        assertThat(vm.uiState.value.lastEvaluation).isNull()
    }

    @Test
    fun drawnStrokes_areEvaluated_withRealDurationAndGuideLevel() = runTest(dispatcher) {
        val repo = FakeCurriculumRepository()
        val vm = newVm(repo)
        advanceUntilIdle()
        var now = 1_000_000L
        vm.clock = { now }
        vm.startExercise(lineExercise)
        vm.setGuideLevel(GuideLevel.KEY_POINTS)

        vm.addPracticeStroke(line(500f))
        now += 42_000L
        vm.submitCurrentExercise()
        advanceUntilIdle()

        val attempt = repo.attempts.single()
        assertThat(attempt.objectiveScore).isAtLeast(90)
        assertThat(attempt.durationSeconds).isEqualTo(42)
        assertThat(attempt.guideLevelUsed).isEqualTo(GuideLevel.KEY_POINTS)
        assertThat(vm.uiState.value.lastEvaluation?.score).isAtLeast(90)
    }

    @Test
    fun undoRemovesStrokeFromEvaluation_andClearRestartsTimer() = runTest(dispatcher) {
        val repo = FakeCurriculumRepository()
        val vm = newVm(repo)
        advanceUntilIdle()
        var now = 5_000L
        vm.clock = { now }
        vm.startExercise(lineExercise)

        vm.addPracticeStroke(line(500f)) // on target
        vm.addPracticeStroke(line(900f)) // far off target
        vm.undoPracticeStroke() // removes the off-target stroke
        assertThat(vm.uiState.value.practiceStrokes).hasSize(1)
        vm.submitCurrentExercise()
        advanceUntilIdle()
        assertThat(repo.attempts.single().objectiveScore).isAtLeast(90)

        now += 10_000L
        vm.clearPractice()
        assertThat(vm.uiState.value.practiceStrokes).isEmpty()
        assertThat(vm.uiState.value.lastEvaluation).isNull()
        assertThat(vm.uiState.value.exerciseStartedAtMs).isEqualTo(now)

        // A single-point "stroke" (tap) is ignored rather than stored.
        vm.addPracticeStroke(line(500f).take(1))
        assertThat(vm.uiState.value.practiceStrokes).isEmpty()
    }


    // ---------------- diagnosis (G06) ----------------

    @Test
    fun diagnosis_measuresRealStrokes_skipsStayUnmeasured_selfRatingNeedsDrawing() = runTest(dispatcher) {
        val repo = FakeCurriculumRepository()
        val vm = newVm(repo)
        advanceUntilIdle()
        vm.openDiagnosis()

        // Task 1 (horizontal line 200..880 at y=320): draw it accurately.
        assertThat(vm.uiState.value.diagnosis.currentTask?.id).isEqualTo("DX-LINE-1")
        vm.submitDiagnosisTask() // nothing drawn yet
        assertThat(vm.uiState.value.diagnosis.taskIndex).isEqualTo(0)
        assertThat(vm.uiState.value.diagnosis.noticeKo).contains("건너뛰기")
        vm.addDiagnosisStroke((0..34).map { i -> RawStylusPoint(200f + i * 20f, 320f, i * 10L, 0.6f, 0f, 0f, StylusToolType.STYLUS) })
        vm.submitDiagnosisTask()
        val lineScore = vm.uiState.value.diagnosis.results["DX-LINE-1"]?.objectiveScore
        assertThat(lineScore).isAtLeast(90)
        assertThat(vm.uiState.value.diagnosis.strokes).isEmpty() // canvas cleared for the next task

        // Skip the rest of the objective tasks.
        repeat(6) { vm.skipDiagnosisTask() }
        assertThat(vm.uiState.value.diagnosis.currentTask?.id).isEqualTo("DX-VALUE-1")

        // Self rating is refused until something is drawn.
        vm.rateDiagnosisTask(SelfRating.PARTLY)
        assertThat(vm.uiState.value.diagnosis.currentTask?.id).isEqualTo("DX-VALUE-1")
        vm.addDiagnosisStroke(line(500f))
        vm.rateDiagnosisTask(SelfRating.PARTLY)
        assertThat(vm.uiState.value.diagnosis.results["DX-VALUE-1"]?.selfRating).isEqualTo(SelfRating.PARTLY)

        vm.skipRemainingDiagnosis()
        assertThat(vm.uiState.value.diagnosis.allTasksDone).isTrue()
        vm.finishDiagnosis(confidence = 3, goalTrack = "A01")
        advanceUntilIdle()

        val report = vm.uiState.value.diagnosisReport!!
        val line = report.findings.single { it.skill == DiagnosisSkill.LINE }
        assertThat(line.status).isEqualTo(FindingStatus.MEASURED)
        assertThat(line.meanScore).isEqualTo(lineScore)
        assertThat(line.measuredTasks).isEqualTo(1)
        assertThat(report.findings.single { it.skill == DiagnosisSkill.CIRCLE }.status).isEqualTo(FindingStatus.UNMEASURED)
        assertThat(report.findings.single { it.skill == DiagnosisSkill.GESTURE }.status).isEqualTo(FindingStatus.UNMEASURED)
        assertThat(report.recommendedTrackIds).contains("A01")
        // The diagnosis never writes practice attempts or mastery.
        assertThat(repo.attempts).isEmpty()
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(UserSettings())
        override val settings: Flow<UserSettings> = flow
        override suspend fun update(transform: (UserSettings) -> UserSettings) { flow.value = transform(flow.value) }
        override suspend fun resetToDefaults() { flow.value = UserSettings() }
    }

    private class FakeCurriculumRepository : CurriculumRepository {
        val attempts = mutableListOf<Attempt>()
        val progressWrites = mutableListOf<SkillProgress>()
        override fun observeLessonsByTrack(trackId: String): Flow<List<Lesson>> = flowOf(emptyList())
        override fun observeAllLessons(): Flow<List<Lesson>> = flowOf(emptyList())
        override fun searchLessons(query: String): Flow<List<Lesson>> = flowOf(emptyList())
        override suspend fun getLesson(lessonId: String): Lesson? = null
        override suspend fun getExercisesForLesson(lessonId: String): List<Exercise> = emptyList()
        override suspend fun upsertBundledContent(lessons: List<Lesson>, skills: List<Skill>, exercises: List<Exercise>) = Unit
        override suspend fun recordAttempt(attempt: Attempt) { attempts += attempt }
        override fun observeAttemptsForExercise(exerciseId: String): Flow<List<Attempt>> = flowOf(emptyList())
        override fun observeAllSkillProgress(): Flow<List<SkillProgress>> = flowOf(emptyList())
        override fun observeReviewDueSkills(nowMs: Long): Flow<List<SkillProgress>> = flowOf(emptyList())
        override suspend fun upsertSkillProgress(progress: SkillProgress) { progressWrites += progress }
        override suspend fun recordStudyEvent(event: StudyEvent) = Unit
        override fun observeStudyEventsBetween(startMs: Long, endMs: Long): Flow<List<StudyEvent>> = flowOf(emptyList())
    }
}
