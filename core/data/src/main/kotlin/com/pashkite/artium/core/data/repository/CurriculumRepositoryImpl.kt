package com.pashkite.artium.core.data.repository

import androidx.room.withTransaction
import com.pashkite.artium.core.data.local.ArtiumDatabase
import com.pashkite.artium.core.data.local.dao.CurriculumDao
import com.pashkite.artium.core.data.mapper.toDomain
import com.pashkite.artium.core.data.mapper.toEntity
import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.Skill
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.repository.CurriculumRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CurriculumRepositoryImpl @Inject constructor(
    private val database: ArtiumDatabase,
    private val curriculumDao: CurriculumDao,
) : CurriculumRepository {

    override fun observeLessonsByTrack(trackId: String): Flow<List<Lesson>> =
        curriculumDao.observeLessonsByTrack(trackId).map { list -> list.map { it.toDomain() } }

    override fun observeAllLessons(): Flow<List<Lesson>> =
        curriculumDao.observeAllLessons().map { list -> list.map { it.toDomain() } }

    override fun searchLessons(query: String): Flow<List<Lesson>> =
        curriculumDao.searchLessons(query.trim().lowercase()).map { list -> list.map { it.toDomain() } }

    override suspend fun getLesson(lessonId: String): Lesson? =
        curriculumDao.getLessonById(lessonId)?.toDomain()

    override suspend fun getExercisesForLesson(lessonId: String): List<Exercise> =
        curriculumDao.getExercisesForLesson(lessonId).map { it.toDomain() }

    override suspend fun upsertBundledContent(
        lessons: List<Lesson>,
        skills: List<Skill>,
        exercises: List<Exercise>,
    ) {
        database.withTransaction {
            curriculumDao.upsertSkills(skills.map { it.toEntity() })
            curriculumDao.upsertLessons(lessons.map { it.toEntity() })
            curriculumDao.upsertExercises(exercises.map { it.toEntity() })
        }
    }

    override suspend fun recordAttempt(attempt: Attempt) {
        curriculumDao.upsertAttempt(attempt.toEntity())
    }

    override fun observeAttemptsForExercise(exerciseId: String): Flow<List<Attempt>> =
        curriculumDao.observeAttemptsForExercise(exerciseId).map { list -> list.map { it.toDomain() } }

    override fun observeAllSkillProgress(): Flow<List<SkillProgress>> =
        curriculumDao.observeAllSkillProgress().map { list -> list.map { it.toDomain() } }

    override fun observeReviewDueSkills(nowMs: Long): Flow<List<SkillProgress>> =
        curriculumDao.observeReviewDueSkills(nowMs).map { list -> list.map { it.toDomain() } }

    override suspend fun upsertSkillProgress(progress: SkillProgress) {
        curriculumDao.upsertSkillProgress(progress.toEntity())
    }

    override suspend fun recordStudyEvent(event: StudyEvent) {
        curriculumDao.upsertStudyEvent(event.toEntity())
    }

    override fun observeStudyEventsBetween(startMs: Long, endMs: Long): Flow<List<StudyEvent>> =
        curriculumDao.observeStudyEventsBetween(startMs, endMs).map { list -> list.map { it.toDomain() } }
}
