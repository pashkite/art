package com.pashkite.artium.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.pashkite.artium.core.data.local.dao.AssetDao
import com.pashkite.artium.core.data.local.dao.CurriculumDao
import com.pashkite.artium.core.data.local.dao.FeedbackDao
import com.pashkite.artium.core.data.local.dao.PracticeDao
import com.pashkite.artium.core.data.local.dao.ProjectDao
import com.pashkite.artium.core.data.local.dao.ReferenceBoardDao
import com.pashkite.artium.core.data.local.entity.AssetEntity
import com.pashkite.artium.core.data.local.entity.AttemptEntity
import com.pashkite.artium.core.data.local.entity.CollectionAssetCrossRef
import com.pashkite.artium.core.data.local.entity.CollectionEntity
import com.pashkite.artium.core.data.local.entity.ExerciseEntity
import com.pashkite.artium.core.data.local.entity.FeedbackEntity
import com.pashkite.artium.core.data.local.entity.LessonEntity
import com.pashkite.artium.core.data.local.entity.ProjectEntity
import com.pashkite.artium.core.data.local.entity.ReferenceBoardEntity
import com.pashkite.artium.core.data.local.entity.SessionEntity
import com.pashkite.artium.core.data.local.entity.SessionItemEntity
import com.pashkite.artium.core.data.local.entity.SkillEntity
import com.pashkite.artium.core.data.local.entity.SkillProgressEntity
import com.pashkite.artium.core.data.local.entity.StudyEventEntity

@Database(
    entities = [
        LessonEntity::class,
        SkillEntity::class,
        ExerciseEntity::class,
        AttemptEntity::class,
        SkillProgressEntity::class,
        ProjectEntity::class,
        AssetEntity::class,
        CollectionEntity::class,
        CollectionAssetCrossRef::class,
        SessionEntity::class,
        SessionItemEntity::class,
        FeedbackEntity::class,
        StudyEventEntity::class,
        ReferenceBoardEntity::class,
    ],
    version = ArtiumDatabase.CURRENT_SCHEMA_VERSION,
    exportSchema = true,
)
abstract class ArtiumDatabase : RoomDatabase() {
    abstract fun curriculumDao(): CurriculumDao
    abstract fun projectDao(): ProjectDao
    abstract fun assetDao(): AssetDao
    abstract fun practiceDao(): PracticeDao
    abstract fun feedbackDao(): FeedbackDao
    abstract fun referenceBoardDao(): ReferenceBoardDao

    companion object {
        const val DATABASE_NAME = "artium.db"
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
