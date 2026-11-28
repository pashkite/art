package com.pashkite.artium.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.pashkite.artium.core.data.local.entity.AttemptEntity
import com.pashkite.artium.core.data.local.entity.ExerciseEntity
import com.pashkite.artium.core.data.local.entity.LessonEntity
import com.pashkite.artium.core.data.local.entity.SkillEntity
import com.pashkite.artium.core.data.local.entity.SkillProgressEntity
import com.pashkite.artium.core.data.local.entity.StudyEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CurriculumDao {
    @Upsert
    suspend fun upsertLessons(lessons: List<LessonEntity>)

    @Upsert
    suspend fun upsertSkills(skills: List<SkillEntity>)

    @Upsert
    suspend fun upsertExercises(exercises: List<ExerciseEntity>)

    @Query("SELECT * FROM lessons WHERE trackId = :trackId ORDER BY orderIndex ASC")
    fun observeLessonsByTrack(trackId: String): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons ORDER BY trackId ASC, orderIndex ASC")
    fun observeAllLessons(): Flow<List<LessonEntity>>

    @Query(
        """
        SELECT * FROM lessons
        WHERE searchText LIKE '%' || :query || '%'
        ORDER BY trackId ASC, orderIndex ASC
        """
    )
    fun searchLessons(query: String): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE id = :lessonId")
    suspend fun getLessonById(lessonId: String): LessonEntity?

    @Query("SELECT * FROM exercises WHERE lessonId = :lessonId ORDER BY id ASC")
    suspend fun getExercisesForLesson(lessonId: String): List<ExerciseEntity>

    @Upsert
    suspend fun upsertAttempt(attempt: AttemptEntity)

    @Upsert
    suspend fun upsertAttempts(attempts: List<AttemptEntity>)

    @Query("SELECT * FROM attempts WHERE exerciseId = :exerciseId ORDER BY createdAtMs DESC")
    fun observeAttemptsForExercise(exerciseId: String): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM attempts WHERE id = :attemptId")
    suspend fun getAttemptById(attemptId: String): AttemptEntity?

    @Upsert
    suspend fun upsertSkillProgress(progress: SkillProgressEntity)

    @Upsert
    suspend fun upsertSkillProgressList(progressList: List<SkillProgressEntity>)

    @Query("SELECT * FROM skill_progress ORDER BY skillId ASC")
    fun observeAllSkillProgress(): Flow<List<SkillProgressEntity>>

    @Query(
        """
        SELECT * FROM skill_progress
        WHERE reviewDueAtMs IS NOT NULL AND reviewDueAtMs <= :nowMs
        ORDER BY reviewDueAtMs ASC
        """
    )
    fun observeReviewDueSkills(nowMs: Long): Flow<List<SkillProgressEntity>>

    @Upsert
    suspend fun upsertStudyEvent(event: StudyEventEntity)

    @Upsert
    suspend fun upsertStudyEvents(events: List<StudyEventEntity>)

    @Query(
        """
        SELECT * FROM study_events
        WHERE timestampMs >= :startMs AND timestampMs <= :endMs
        ORDER BY timestampMs ASC
        """
    )
    fun observeStudyEventsBetween(startMs: Long, endMs: Long): Flow<List<StudyEventEntity>>

    // Snapshot & restore helpers
    @Query("SELECT * FROM lessons")
    suspend fun getAllLessonsOnce(): List<LessonEntity>

    @Query("SELECT * FROM skills")
    suspend fun getAllSkillsOnce(): List<SkillEntity>

    @Query("SELECT * FROM exercises")
    suspend fun getAllExercisesOnce(): List<ExerciseEntity>

    @Query("SELECT * FROM attempts")
    suspend fun getAllAttemptsOnce(): List<AttemptEntity>

    @Query("SELECT * FROM skill_progress")
    suspend fun getAllSkillProgressOnce(): List<SkillProgressEntity>

    @Query("SELECT * FROM study_events")
    suspend fun getAllStudyEventsOnce(): List<StudyEventEntity>

    @Query("DELETE FROM study_events")
    suspend fun deleteAllStudyEvents()

    @Query("DELETE FROM skill_progress")
    suspend fun deleteAllSkillProgress()

    @Query("DELETE FROM attempts")
    suspend fun deleteAllAttempts()

    @Query("DELETE FROM exercises")
    suspend fun deleteAllExercises()

    @Query("DELETE FROM skills")
    suspend fun deleteAllSkills()

    @Query("DELETE FROM lessons")
    suspend fun deleteAllLessons()
}
