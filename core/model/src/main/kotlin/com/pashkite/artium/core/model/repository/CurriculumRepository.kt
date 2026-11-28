package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.Attempt
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.Skill
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import kotlinx.coroutines.flow.Flow

interface CurriculumRepository {
    fun observeLessonsByTrack(trackId: String): Flow<List<Lesson>>
    fun observeAllLessons(): Flow<List<Lesson>>
    fun searchLessons(query: String): Flow<List<Lesson>>
    suspend fun getLesson(lessonId: String): Lesson?
    suspend fun getExercisesForLesson(lessonId: String): List<Exercise>

    /**
     * Upserts bundled curriculum content without wiping existing user [Attempt] or [SkillProgress] records.
     */
    suspend fun upsertBundledContent(
        lessons: List<Lesson>,
        skills: List<Skill>,
        exercises: List<Exercise>,
    )

    suspend fun recordAttempt(attempt: Attempt)
    fun observeAttemptsForExercise(exerciseId: String): Flow<List<Attempt>>
    fun observeAllSkillProgress(): Flow<List<SkillProgress>>
    fun observeReviewDueSkills(nowMs: Long): Flow<List<SkillProgress>>
    suspend fun upsertSkillProgress(progress: SkillProgress)
    suspend fun recordStudyEvent(event: StudyEvent)
    fun observeStudyEventsBetween(startMs: Long, endMs: Long): Flow<List<StudyEvent>>
}
