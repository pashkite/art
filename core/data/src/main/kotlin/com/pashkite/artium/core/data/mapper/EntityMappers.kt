package com.pashkite.artium.core.data.mapper

import com.pashkite.artium.core.data.local.entity.AssetEntity
import com.pashkite.artium.core.data.local.entity.AttemptEntity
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
import com.pashkite.artium.core.model.AcquisitionMode
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.AssetCollection
import com.pashkite.artium.core.model.Attempt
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
import com.pashkite.artium.core.model.RightsStatus
import com.pashkite.artium.core.model.SessionStatus
import com.pashkite.artium.core.model.SessionType
import com.pashkite.artium.core.model.Skill
import com.pashkite.artium.core.model.SkillProgress
import com.pashkite.artium.core.model.StudyEvent
import com.pashkite.artium.core.model.StudyEventType
import kotlinx.serialization.encodeToString

private fun encodeStringList(items: List<String>): String = ArtiumJson.encodeToString(items)

private fun decodeStringList(json: String): List<String> =
    runCatching { ArtiumJson.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())

fun Lesson.toEntity(): LessonEntity = LessonEntity(
    id = id,
    trackId = trackId,
    orderIndex = orderIndex,
    title = title,
    summary = summary,
    difficulty = difficulty.name,
    estimatedMinutes = estimatedMinutes,
    skillIdsJson = encodeStringList(skillIds),
    prerequisiteLessonIdsJson = encodeStringList(prerequisiteLessonIds),
    theoryMarkdown = theoryMarkdown,
    whyItMatters = whyItMatters,
    reviewPrompt = reviewPrompt,
    stepDiagramAssetIdsJson = encodeStringList(stepDiagramAssetIds),
    mistakeDiagramAssetIdsJson = encodeStringList(mistakeDiagramAssetIds),
    demoStrokeAssetId = demoStrokeAssetId,
    tagsJson = encodeStringList(tags),
    searchText = buildString {
        append(id).append(' ')
        append(title).append(' ')
        append(summary).append(' ')
        append(tags.joinToString(" "))
    }.lowercase(),
)

fun LessonEntity.toDomain(): Lesson = Lesson(
    id = id,
    trackId = trackId,
    orderIndex = orderIndex,
    title = title,
    summary = summary,
    difficulty = LessonDifficulty.valueOf(difficulty),
    estimatedMinutes = estimatedMinutes,
    skillIds = decodeStringList(skillIdsJson),
    prerequisiteLessonIds = decodeStringList(prerequisiteLessonIdsJson),
    theoryMarkdown = theoryMarkdown,
    whyItMatters = whyItMatters,
    reviewPrompt = reviewPrompt,
    stepDiagramAssetIds = decodeStringList(stepDiagramAssetIdsJson),
    mistakeDiagramAssetIds = decodeStringList(mistakeDiagramAssetIdsJson),
    demoStrokeAssetId = demoStrokeAssetId,
    tags = decodeStringList(tagsJson),
)

fun Skill.toEntity(): SkillEntity = SkillEntity(
    id = id,
    name = name,
    category = category,
    description = description,
)

fun SkillEntity.toDomain(): Skill = Skill(
    id = id,
    name = name,
    category = category,
    description = description,
)

fun Exercise.toEntity(): ExerciseEntity = ExerciseEntity(
    id = id,
    lessonId = lessonId,
    kind = kind.name,
    title = title,
    instructions = instructions,
    defaultGuideLevel = defaultGuideLevel.name,
    guideSpecJson = guideSpecJson,
    referenceAssetIdsJson = encodeStringList(referenceAssetIds),
    demoStrokeAssetId = demoStrokeAssetId,
    evaluationPolicy = evaluationPolicy.name,
    targetSkillIdsJson = encodeStringList(targetSkillIds),
)

fun ExerciseEntity.toDomain(): Exercise = Exercise(
    id = id,
    lessonId = lessonId,
    kind = ExerciseKind.valueOf(kind),
    title = title,
    instructions = instructions,
    defaultGuideLevel = GuideLevel.valueOf(defaultGuideLevel),
    guideSpecJson = guideSpecJson,
    referenceAssetIds = decodeStringList(referenceAssetIdsJson),
    demoStrokeAssetId = demoStrokeAssetId,
    evaluationPolicy = EvaluationPolicy.valueOf(evaluationPolicy),
    targetSkillIds = decodeStringList(targetSkillIdsJson),
)

fun Attempt.toEntity(): AttemptEntity = AttemptEntity(
    id = id,
    exerciseId = exerciseId,
    projectId = projectId,
    guideLevelUsed = guideLevelUsed.name,
    durationSeconds = durationSeconds,
    objectiveScore = objectiveScore,
    rubricJson = rubricJson,
    algorithmVersion = algorithmVersion,
    flagsJson = encodeStringList(flags),
    createdAtMs = createdAtMs,
)

fun AttemptEntity.toDomain(): Attempt = Attempt(
    id = id,
    exerciseId = exerciseId,
    projectId = projectId,
    guideLevelUsed = GuideLevel.valueOf(guideLevelUsed),
    durationSeconds = durationSeconds,
    objectiveScore = objectiveScore,
    rubricJson = rubricJson,
    algorithmVersion = algorithmVersion,
    flags = decodeStringList(flagsJson),
    createdAtMs = createdAtMs,
)

fun SkillProgress.toEntity(): SkillProgressEntity = SkillProgressEntity(
    skillId = skillId,
    level = level.name,
    attemptCount = attemptCount,
    lastPracticedAtMs = lastPracticedAtMs,
    reviewDueAtMs = reviewDueAtMs,
    intervalDays = intervalDays,
    updatedAtMs = updatedAtMs,
)

fun SkillProgressEntity.toDomain(): SkillProgress = SkillProgress(
    skillId = skillId,
    level = MasteryLevel.valueOf(level),
    attemptCount = attemptCount,
    lastPracticedAtMs = lastPracticedAtMs,
    reviewDueAtMs = reviewDueAtMs,
    intervalDays = intervalDays,
    updatedAtMs = updatedAtMs,
)

fun StudyEvent.toEntity(): StudyEventEntity = StudyEventEntity(
    id = id,
    type = type.name,
    relatedId = relatedId,
    durationSeconds = durationSeconds,
    timestampMs = timestampMs,
    localDateKey = localDateKey,
    notes = notes,
)

fun StudyEventEntity.toDomain(): StudyEvent = StudyEvent(
    id = id,
    type = StudyEventType.valueOf(type),
    relatedId = relatedId,
    durationSeconds = durationSeconds,
    timestampMs = timestampMs,
    localDateKey = localDateKey,
    notes = notes,
)

fun Project.toEntity(): ProjectEntity = ProjectEntity(
    id = id,
    name = name,
    type = type.name,
    widthPx = widthPx,
    heightPx = heightPx,
    dpi = dpi,
    filePath = filePath,
    thumbnailPath = thumbnailPath,
    timelapseEnabled = timelapseEnabled,
    timelapseLogPath = timelapseLogPath,
    tagsJson = encodeStringList(tags),
    tagsText = tags.joinToString(" ").lowercase(),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun ProjectEntity.toDomain(): Project = Project(
    id = id,
    name = name,
    type = ProjectType.valueOf(type),
    widthPx = widthPx,
    heightPx = heightPx,
    dpi = dpi,
    filePath = filePath,
    thumbnailPath = thumbnailPath,
    timelapseEnabled = timelapseEnabled,
    timelapseLogPath = timelapseLogPath,
    tags = decodeStringList(tagsJson),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
    deletedAtMs = deletedAtMs,
)

fun Asset.toEntity(): AssetEntity = AssetEntity(
    id = id,
    title = title,
    provider = provider,
    category = category,
    acquisitionMode = acquisitionMode.name,
    rightsStatus = rightsStatus.name,
    licenseName = licenseName,
    licenseUrl = licenseUrl,
    author = author,
    canonicalUrl = canonicalUrl,
    localPath = localPath,
    thumbnailPath = thumbnailPath,
    sha256 = sha256,
    mimeType = mimeType,
    widthPx = widthPx,
    heightPx = heightPx,
    isClothedSafe = isClothedSafe,
    isFavorite = isFavorite,
    tagsJson = encodeStringList(tags),
    tagsText = tags.joinToString(" ").lowercase(),
    searchText = buildString {
        append(title).append(' ')
        append(provider).append(' ')
        append(category).append(' ')
        if (author != null) append(author).append(' ')
        append(tags.joinToString(" "))
    }.lowercase(),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun AssetEntity.toDomain(): Asset = Asset(
    id = id,
    title = title,
    provider = provider,
    category = category,
    acquisitionMode = AcquisitionMode.valueOf(acquisitionMode),
    rightsStatus = RightsStatus.valueOf(rightsStatus),
    licenseName = licenseName,
    licenseUrl = licenseUrl,
    author = author,
    canonicalUrl = canonicalUrl,
    localPath = localPath,
    thumbnailPath = thumbnailPath,
    sha256 = sha256,
    mimeType = mimeType,
    widthPx = widthPx,
    heightPx = heightPx,
    isClothedSafe = isClothedSafe,
    isFavorite = isFavorite,
    tags = decodeStringList(tagsJson),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun AssetCollection.toEntity(): CollectionEntity = CollectionEntity(
    id = id,
    name = name,
    description = description,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun CollectionEntity.toDomain(): AssetCollection = AssetCollection(
    id = id,
    name = name,
    description = description,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun PracticeSession.toEntity(): SessionEntity = SessionEntity(
    id = id,
    type = type.name,
    status = status.name,
    title = title,
    configJson = configJson,
    currentItemIndex = currentItemIndex,
    elapsedMillis = elapsedMillis,
    startedAtMs = startedAtMs,
    updatedAtMs = updatedAtMs,
    completedAtMs = completedAtMs,
)

fun SessionEntity.toDomain(): PracticeSession = PracticeSession(
    id = id,
    type = SessionType.valueOf(type),
    status = SessionStatus.valueOf(status),
    title = title,
    configJson = configJson,
    currentItemIndex = currentItemIndex,
    elapsedMillis = elapsedMillis,
    startedAtMs = startedAtMs,
    updatedAtMs = updatedAtMs,
    completedAtMs = completedAtMs,
)

fun PracticeSessionItem.toEntity(): SessionItemEntity = SessionItemEntity(
    id = id,
    sessionId = sessionId,
    orderIndex = orderIndex,
    assetId = assetId,
    projectId = projectId,
    targetDurationSeconds = targetDurationSeconds,
    actualDurationSeconds = actualDurationSeconds,
    isTracing = isTracing,
    completed = completed,
    completedAtMs = completedAtMs,
)

fun SessionItemEntity.toDomain(): PracticeSessionItem = PracticeSessionItem(
    id = id,
    sessionId = sessionId,
    orderIndex = orderIndex,
    assetId = assetId,
    projectId = projectId,
    targetDurationSeconds = targetDurationSeconds,
    actualDurationSeconds = actualDurationSeconds,
    isTracing = isTracing,
    completed = completed,
    completedAtMs = completedAtMs,
)

fun Feedback.toEntity(): FeedbackEntity = FeedbackEntity(
    id = id,
    attemptId = attemptId,
    provider = provider,
    summary = summary,
    payloadJson = payloadJson,
    decision = decision.name,
    isAiGenerated = isAiGenerated,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun FeedbackEntity.toDomain(): Feedback = Feedback(
    id = id,
    attemptId = attemptId,
    provider = provider,
    summary = summary,
    payloadJson = payloadJson,
    decision = FeedbackDecision.valueOf(decision),
    isAiGenerated = isAiGenerated,
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun ReferenceBoard.toEntity(): ReferenceBoardEntity = ReferenceBoardEntity(
    id = id,
    name = name,
    linkedProjectId = linkedProjectId,
    itemsJson = ArtiumJson.encodeToString(items),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)

fun ReferenceBoardEntity.toDomain(): ReferenceBoard = ReferenceBoard(
    id = id,
    name = name,
    linkedProjectId = linkedProjectId,
    items = runCatching { ArtiumJson.decodeFromString<List<ReferenceBoardItem>>(itemsJson) }
        .getOrDefault(emptyList()),
    createdAtMs = createdAtMs,
    updatedAtMs = updatedAtMs,
)
