package com.pashkite.artium.core.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.data.repository.AssetRepositoryImpl
import com.pashkite.artium.core.data.repository.CurriculumRepositoryImpl
import com.pashkite.artium.core.data.repository.FeedbackRepositoryImpl
import com.pashkite.artium.core.data.repository.PracticeRepositoryImpl
import com.pashkite.artium.core.data.repository.ReferenceBoardRepositoryImpl
import com.pashkite.artium.core.model.AcquisitionMode
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.AssetCollection
import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.ClockProvider
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.ExerciseKind
import com.pashkite.artium.core.model.Feedback
import com.pashkite.artium.core.model.FeedbackDecision
import com.pashkite.artium.core.model.GuideLevel
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.LessonDifficulty
import com.pashkite.artium.core.model.MasteryLevel
import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.ProjectType
import com.pashkite.artium.core.model.ReferenceBoard
import com.pashkite.artium.core.model.ReferenceBoardItem
import com.pashkite.artium.core.model.ReferenceBoardItemType
import com.pashkite.artium.core.model.RightsStatus
import com.pashkite.artium.core.model.SessionStatus
import com.pashkite.artium.core.model.SessionType
import com.pashkite.artium.core.model.Skill
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StudyEventType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArtiumDatabaseTest {

    private lateinit var db: ArtiumDatabase
    private lateinit var curriculumRepo: CurriculumRepositoryImpl
    private lateinit var assetRepo: AssetRepositoryImpl
    private lateinit var practiceRepo: PracticeRepositoryImpl
    private lateinit var feedbackRepo: FeedbackRepositoryImpl
    private lateinit var boardRepo: ReferenceBoardRepositoryImpl

    private val fixedClock = object : ClockProvider {
        override fun nowMillis(): Long = 1_700_000_000_000L
        override fun zoneId(): ZoneId = ZoneId.of("Asia/Seoul")
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ArtiumDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        curriculumRepo = CurriculumRepositoryImpl(db, db.curriculumDao())
        assetRepo = AssetRepositoryImpl(db.assetDao(), fixedClock)
        practiceRepo = PracticeRepositoryImpl(db.practiceDao())
        feedbackRepo = FeedbackRepositoryImpl(db.feedbackDao(), fixedClock)
        boardRepo = ReferenceBoardRepositoryImpl(db.referenceBoardDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun all14Entities_crudAndQueriesWorkCleanly() = runTest {
        val skill = Skill("skill-line", "직선 제어", "기초", "일정한 압력으로 직선을 긋는 능력")
        val lesson = Lesson(
            id = "F01-01",
            trackId = "F01",
            orderIndex = 1,
            title = "직선 긋기 기초",
            summary = "팔 움직임으로 직선을 긋는 법",
            difficulty = LessonDifficulty.BEGINNER,
            estimatedMinutes = 10,
            skillIds = listOf(skill.id),
            theoryMarkdown = "어깨와 팔꿈치를 사용해 직선을 긋습니다.",
            whyItMatters = "모든 형태 파악의 기초입니다.",
            reviewPrompt = "선 끝이 흔들리지 않았는지 확인하세요.",
            tags = listOf("직선", "기초"),
        )
        val exercise = Exercise(
            id = "F01-01-G",
            lessonId = "F01-01",
            kind = ExerciseKind.GUIDED,
            title = "직선 가이드 따라 긋기",
            instructions = "시작점에서 끝점까지 한 번에 그으세요.",
            defaultGuideLevel = GuideLevel.FULL,
            guideSpecJson = """{"type":"line"}""",
            evaluationPolicy = EvaluationPolicy.OBJECTIVE,
            targetSkillIds = listOf(skill.id),
        )
        curriculumRepo.upsertBundledContent(listOf(lesson), listOf(skill), listOf(exercise))

        val project = Project(
            id = "proj-1",
            name = "연습작 1",
            type = ProjectType.LEARNING_EXERCISE,
            widthPx = 2048,
            heightPx = 2048,
            filePath = "/tmp/proj-1.artium",
            tags = listOf("직선"),
            createdAtMs = 1000L,
            updatedAtMs = 1000L,
        )
        db.projectDao().upsert(project.toEntity())

        val attempt = Attempt(
            id = "att-1",
            exerciseId = exercise.id,
            projectId = project.id,
            guideLevelUsed = GuideLevel.FULL,
            durationSeconds = 90,
            objectiveScore = 88,
            rubricJson = """{"straightness":88}""",
            algorithmVersion = "1.0",
            createdAtMs = 2000L,
        )
        curriculumRepo.recordAttempt(attempt)

        val progressDue = SkillProgress(
            skillId = skill.id,
            level = MasteryLevel.REVIEW_DUE,
            attemptCount = 2,
            lastPracticedAtMs = 2000L,
            reviewDueAtMs = 5000L,
            intervalDays = 3,
            updatedAtMs = 2000L,
        )
        curriculumRepo.upsertSkillProgress(progressDue)

        val studyEvent = StudyEvent(
            id = "evt-1",
            type = StudyEventType.EXERCISE_COMPLETED,
            relatedId = exercise.id,
            durationSeconds = 90,
            timestampMs = 2000L,
            localDateKey = "2026-11-28",
        )
        curriculumRepo.recordStudyEvent(studyEvent)

        val asset = Asset(
            id = "asset-1",
            title = "인체 크로키 포즈 01",
            provider = "bundled",
            category = "croquis",
            acquisitionMode = AcquisitionMode.BUNDLED,
            rightsStatus = RightsStatus.VERIFIED_REUSABLE,
            licenseName = "CC0",
            tags = listOf("크로키", "전신"),
            createdAtMs = 1000L,
            updatedAtMs = 1000L,
        )
        assetRepo.upsertAsset(asset)

        val collection = AssetCollection(
            id = "col-1",
            name = "인체 자료",
            createdAtMs = 1000L,
            updatedAtMs = 1000L,
        )
        assetRepo.upsertCollection(collection)
        assetRepo.addAssetToCollection(collection.id, asset.id, 1500L)

        val session = PracticeSession(
            id = "sess-1",
            type = SessionType.CROQUIS_CLASS,
            status = SessionStatus.IN_PROGRESS,
            title = "15분 크로키",
            startedAtMs = 3000L,
            updatedAtMs = 3500L,
        )
        practiceRepo.upsertSession(session)

        val sessionItem = PracticeSessionItem(
            id = "item-1",
            sessionId = session.id,
            orderIndex = 0,
            assetId = asset.id,
            projectId = project.id,
            targetDurationSeconds = 30,
        )
        practiceRepo.upsertSessionItem(sessionItem)

        val feedbackLocal = Feedback(
            id = "fb-1",
            attemptId = attempt.id,
            provider = "local",
            summary = "시작점과 끝점이 안정적입니다.",
            payloadJson = """{"notes":["good"]}""",
            decision = FeedbackDecision.ACCEPTED,
            isAiGenerated = false,
            createdAtMs = 4000L,
            updatedAtMs = 4000L,
        )
        val feedbackAi = Feedback(
            id = "fb-2",
            attemptId = attempt.id,
            provider = "openai",
            summary = "중간 구간의 속도를 조금 더 일정하게 유지해보세요.",
            payloadJson = """{"tips":["speed"]}""",
            decision = FeedbackDecision.PENDING,
            isAiGenerated = true,
            createdAtMs = 4500L,
            updatedAtMs = 4500L,
        )
        feedbackRepo.saveFeedback(feedbackLocal)
        feedbackRepo.saveFeedback(feedbackAi)

        val board = ReferenceBoard(
            id = "board-1",
            name = "인체 참고 보드",
            linkedProjectId = project.id,
            items = listOf(
                ReferenceBoardItem(
                    itemId = "bi-1",
                    type = ReferenceBoardItemType.IMAGE_ASSET,
                    assetId = asset.id,
                    x = 120f,
                    y = 80f,
                ),
            ),
            createdAtMs = 5000L,
            updatedAtMs = 5000L,
        )
        boardRepo.upsert(board)

        // Verify queries across all 14 tables
        assertThat(curriculumRepo.searchLessons("직선").first()).hasSize(1)
        assertThat(curriculumRepo.observeReviewDueSkills(nowMs = 6000L).first()).containsExactly(progressDue)
        assertThat(curriculumRepo.observeStudyEventsBetween(1000L, 3000L).first()).containsExactly(studyEvent)
        assertThat(assetRepo.observeAssets(query = "크로키").first()).containsExactly(asset)
        assertThat(assetRepo.observeAssetsInCollection(collection.id).first()).containsExactly(asset)
        assertThat(practiceRepo.getLatestActiveSession()).isEqualTo(session)
        assertThat(practiceRepo.observeSessionItems(session.id).first()).containsExactly(sessionItem)
        assertThat(feedbackRepo.observeFeedbackForAttempt(attempt.id).first()).hasSize(2)
        assertThat(feedbackRepo.countAiRequestsInRange(4000L, 5000L)).isEqualTo(1)
        assertThat(boardRepo.observeBoardsForProject(project.id).first()).containsExactly(board)
    }

    @Test
    fun foreignKeys_enforceIntegrity_andUpsertBundledContentPreservesUserAttempts() = runTest {
        // 1. Inserting Exercise with missing Lesson throws SQLiteConstraintException
        val orphanExercise = Exercise(
            id = "F01-01-G",
            lessonId = "F01-01",
            kind = ExerciseKind.GUIDED,
            title = "Orphan",
            instructions = "None",
            defaultGuideLevel = GuideLevel.FULL,
            guideSpecJson = "{}",
            evaluationPolicy = EvaluationPolicy.OBJECTIVE,
        )
        try {
            db.curriculumDao().upsertExercises(listOf(orphanExercise.toEntity()))
            fail("Expected SQLiteConstraintException for missing lessonId FK")
        } catch (_: SQLiteConstraintException) {
            // expected
        }

        // 2. Upserting bundled Lesson/Exercise preserves existing user Attempt rows (NO REPLACE wipe!)
        val skill = Skill("skill-1", "선 연습", "기초", "설명")
        val lesson = Lesson(
            id = "F01-01",
            trackId = "F01",
            orderIndex = 1,
            title = "초기 제목",
            summary = "요약",
            difficulty = LessonDifficulty.BEGINNER,
            estimatedMinutes = 10,
            skillIds = listOf(skill.id),
            theoryMarkdown = "이론",
            whyItMatters = "이유",
            reviewPrompt = "복습",
        )
        val exercise = orphanExercise.copy(title = "초기 과제")
        curriculumRepo.upsertBundledContent(listOf(lesson), listOf(skill), listOf(exercise))

        val project = Project(
            id = "proj-fk",
            name = "프로젝트",
            type = ProjectType.LEARNING_EXERCISE,
            widthPx = 1024,
            heightPx = 1024,
            filePath = "/tmp/fk.artium",
            createdAtMs = 1000L,
            updatedAtMs = 1000L,
        )
        db.projectDao().upsert(project.toEntity())

        val attempt = Attempt(
            id = "att-keep",
            exerciseId = exercise.id,
            projectId = project.id,
            guideLevelUsed = GuideLevel.KEY_POINTS,
            durationSeconds = 45,
            objectiveScore = 92,
            createdAtMs = 2000L,
        )
        curriculumRepo.recordAttempt(attempt)

        // Update bundled lesson & exercise via upsertBundledContent
        curriculumRepo.upsertBundledContent(
            lessons = listOf(lesson.copy(title = "갱신된 제목")),
            skills = listOf(skill),
            exercises = listOf(exercise.copy(title = "갱신된 과제")),
        )

        val storedAttempts = curriculumRepo.observeAttemptsForExercise(exercise.id).first()
        assertThat(storedAttempts).hasSize(1)
        assertThat(storedAttempts.first().id).isEqualTo("att-keep")
        assertThat(curriculumRepo.getLesson("F01-01")?.title).isEqualTo("갱신된 제목")

        // 3. Deleting Project sets Attempt.projectId to null (SET_NULL) without deleting Attempt
        db.projectDao().deleteById(project.id)
        val attemptAfterProjectDelete = db.curriculumDao().getAttemptById(attempt.id)
        assertThat(attemptAfterProjectDelete).isNotNull()
        assertThat(attemptAfterProjectDelete?.projectId).isNull()

        // 4. Deleting Collection cascades cross-ref without deleting Asset
        val asset = Asset(
            id = "asset-keep",
            title = "자료",
            provider = "bundled",
            category = "hand",
            acquisitionMode = AcquisitionMode.BUNDLED,
            rightsStatus = RightsStatus.VERIFIED_REUSABLE,
            licenseName = "CC0",
            createdAtMs = 1000L,
            updatedAtMs = 1000L,
        )
        val col = AssetCollection("col-del", "삭제될 컬렉션", createdAtMs = 1000L, updatedAtMs = 1000L)
        assetRepo.upsertAsset(asset)
        assetRepo.upsertCollection(col)
        assetRepo.addAssetToCollection(col.id, asset.id, 1000L)

        assetRepo.deleteCollection(col.id)
        assertThat(assetRepo.getById(asset.id)).isNotNull()
        assertThat(assetRepo.observeAssetsInCollection(col.id).first()).isEmpty()
    }
}
