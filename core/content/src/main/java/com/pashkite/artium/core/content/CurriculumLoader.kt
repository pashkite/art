package com.pashkite.artium.core.content

import android.content.Context
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.Exercise
import com.pashkite.artium.core.model.Lesson
import com.pashkite.artium.core.model.Skill
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class DemoPoint(
    val x: Float,
    val y: Float,
    val t: Long,
)

@Serializable
data class DemoStroke(
    val labelKo: String,
    val points: List<DemoPoint>,
    /** Colour demos: paint colour (#RRGGBB) and brush width in demo canvas px; null = default demo ink. */
    val color: String? = null,
    val widthPx: Float? = null,
)

@Serializable
data class DemoStrokeSequence(
    val assetId: String,
    val lessonId: String,
    val canvasSize: Int = 1080,
    val strokes: List<DemoStroke>,
)

@Serializable
data class DiagramPrimitive(
    /** LINE, ARROW, RECT, OVAL, DOT (x1,y1 = centre, x2 = radius) or POLYLINE ([points] = x0,y0,x1,y1,…). */
    val shape: String,
    val x1: Float = 0f,
    val y1: Float = 0f,
    val x2: Float = 0f,
    val y2: Float = 0f,
    val color: String,
    val points: List<Float> = emptyList(),
    /** Stroke width in diagram units (800 x 640 space). */
    val width: Float = 3f,
    val dashed: Boolean = false,
    /** Optional fill colour (#RRGGBB) for RECT, OVAL and closed POLYLINE, painted under the outline. */
    val fill: String? = null,
)

@Serializable
data class DiagramSpec(
    val assetId: String,
    val lessonId: String,
    val kind: String,
    val captionKo: String,
    val primitives: List<DiagramPrimitive>,
)

@Serializable
data class ContentAssetManifestEntry(
    val assetId: String,
    val type: String,
    val path: String,
    val sha256: String,
    val author: String,
    val sourceUrl: String,
    val license: String,
    val modificationNote: String,
)

/**
 * A verified external reference work for a lesson (tools/content_validator/fetch_references.py):
 * collected only from official open-access APIs, licence recorded, URLs checked on [verifiedDate].
 * Nothing of the work is bundled; the lesson links to the original page (needs internet).
 */
@Serializable
data class LessonReference(
    val id: String,
    val lessonIds: List<String>,
    val whyKo: String,
    val verifiedDate: String,
    val provider: String,
    val title: String,
    val author: String,
    val date: String = "",
    val medium: String = "",
    val license: String,
    val licenseUrl: String = "",
    val sourceUrl: String,
    val imageUrl: String = "",
    /** Adult nude figure reference (anatomy); shown only when the user opted in (UserSettings). */
    val adultNudity: Boolean = false,
)

data class BundledCurriculum(
    val lessons: List<Lesson>,
    val exercises: List<Exercise>,
    val skills: List<Skill>,
    val demosByAssetId: Map<String, DemoStrokeSequence>,
    val diagramsByAssetId: Map<String, DiagramSpec>,
    val manifestEntries: List<ContentAssetManifestEntry>,
    val referencesByLessonId: Map<String, List<LessonReference>> = emptyMap(),
)

/**
 * Loads all 300 offline Korean lessons, 600 exercises, 320 skills, 300 playable stroke demos,
 * 1,200 vector step/mistake diagrams, and SHA-256 asset manifest from APK assets.
 */
@Singleton
class CurriculumLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var cached: BundledCurriculum? = null

    /** Cold bundled JSON parsing must not occupy the UI thread. Cached bundles return immediately. */
    suspend fun loadInBackground(): BundledCurriculum = cached ?: withContext(Dispatchers.IO) { load() }

    fun load(): BundledCurriculum {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val lessons = decodeAsset<List<Lesson>>("curriculum/lessons.json")
            val exercises = decodeAsset<List<Exercise>>("curriculum/exercises.json")
            val skills = decodeAsset<List<Skill>>("curriculum/skills.json")
            val demos = decodeAsset<List<DemoStrokeSequence>>("curriculum/demos.json")
            val diagrams = decodeAsset<List<DiagramSpec>>("curriculum/diagrams.json")
            val manifest = decodeAsset<List<ContentAssetManifestEntry>>("curriculum/assets_manifest.json")
            // Optional: lessons stay fully usable offline without any reference list.
            val references = runCatching {
                decodeAsset<List<LessonReference>>("curriculum/references.json")
            }.getOrDefault(emptyList())

            return BundledCurriculum(
                lessons = lessons,
                exercises = exercises,
                skills = skills,
                demosByAssetId = demos.associateBy { it.assetId },
                diagramsByAssetId = diagrams.associateBy { it.assetId },
                manifestEntries = manifest,
                referencesByLessonId = references
                    .filter { it.sourceUrl.startsWith("https://") }
                    .flatMap { ref -> ref.lessonIds.map { it to ref } }
                    .groupBy({ it.first }, { it.second }),
            ).also { cached = it }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private inline fun <reified T> decodeAsset(path: String): T =
        context.assets.open(path).use { ArtiumJson.decodeFromStream<T>(it) }
}
