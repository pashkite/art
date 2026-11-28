package com.pashkite.artium.core.data.backup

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
import kotlinx.serialization.Serializable

@Serializable
data class DatabaseSnapshot(
    val schemaVersion: Int,
    val lessons: List<LessonEntity> = emptyList(),
    val skills: List<SkillEntity> = emptyList(),
    val exercises: List<ExerciseEntity> = emptyList(),
    val attempts: List<AttemptEntity> = emptyList(),
    val skillProgress: List<SkillProgressEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val collectionAssets: List<CollectionAssetCrossRef> = emptyList(),
    val sessions: List<SessionEntity> = emptyList(),
    val sessionItems: List<SessionItemEntity> = emptyList(),
    val feedbacks: List<FeedbackEntity> = emptyList(),
    val studyEvents: List<StudyEventEntity> = emptyList(),
    val referenceBoards: List<ReferenceBoardEntity> = emptyList(),
)
