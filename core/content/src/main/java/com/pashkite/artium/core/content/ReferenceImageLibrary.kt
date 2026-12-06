package com.pashkite.artium.core.content

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.pashkite.artium.core.model.ArtiumJson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A reference image bundled in the APK (tools/content_validator/bundle_images.py): a licence-checked
 * work from an open-access collection, shrunk to <= 960 px. The provenance fields are shown wherever
 * the image is shown (CC BY / CC BY-SA need the attribution and the modification note).
 */
@Serializable
data class ReferenceImage(
    val id: String,
    val file: String,
    val sha256: String,
    val width: Int,
    val height: Int,
    val title: String,
    val author: String = "",
    val date: String = "",
    val provider: String,
    val sourceUrl: String,
    val license: String,
    val licenseUrl: String = "",
    val attribution: String = "",
    val modificationNote: String = "",
    val adultNudity: Boolean = false,
    val lessonIds: List<String> = emptyList(),
    /** Curriculum tracks the image serves when it is not tied to one lesson (e.g. "H05"). */
    val trackIds: List<String> = emptyList(),
    /** Where the image may appear: "lesson", "croquis", "copy", "library". */
    val uses: List<String> = emptyList(),
    val whyKo: String = "",
    val bundledDate: String = "",
    /** Owner's own study material without a public licence (ADR-0005): private builds only, never distributed. */
    val personalUseOnly: Boolean = false,
) {
    /** One line for captions: title · author · provider · licence. */
    val creditKo: String
        get() = listOf(title, author.ifBlank { "작가 미상" }, provider, if (personalUseOnly) "개인 학습용(배포 금지)" else license).joinToString(" · ")
}

/**
 * Offline access to the bundled reference images. Works with no network; an APK without the
 * manifest simply has no images (screens fall back to text).
 */
@Singleton
class ReferenceImageLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var cached: List<ReferenceImage>? = null
    private val bitmaps = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun all(): List<ReferenceImage> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val list = runCatching {
                context.assets.open(MANIFEST).bufferedReader().use { ArtiumJson.decodeFromString<List<ReferenceImage>>(it.readText()) }
            }.getOrDefault(emptyList())
            cached = list
            return list
        }
    }

    fun byId(id: String): ReferenceImage? = all().firstOrNull { it.id == id }

    /** Images allowed for [use], hiding adult nude works unless [showAdultNude]. */
    fun forUse(use: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { use in it.uses && (showAdultNude || !it.adultNudity) }

    fun forLesson(lessonId: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { lessonId in it.lessonIds && (showAdultNude || !it.adultNudity) }

    /** Images for a whole curriculum track: tied to one of its lessons, or to the track itself. */
    fun forTrack(trackId: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { (trackId in it.trackIds || it.lessonIds.any { l -> l.startsWith(trackId) }) && (showAdultNude || !it.adultNudity) }

    /** Decodes the image (downsampled to about [maxSide] px), cached in memory. Null if missing. */
    fun bitmap(image: ReferenceImage, maxSide: Int = 960): Bitmap? {
        val key = "${image.id}@$maxSide"
        bitmaps.get(key)?.let { return it }
        val bmp = runCatching {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(maxOf(image.width, image.height), maxSide)
            }
            context.assets.open(image.file).use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull() ?: return null
        bitmaps.put(key, bmp)
        return bmp
    }

    companion object {
        const val MANIFEST = "references/images.json"

        @Volatile
        private var shared: ReferenceImageLibrary? = null

        /** Process-wide instance for screens and view models outside Hilt injection. */
        fun of(context: Context): ReferenceImageLibrary =
            shared ?: synchronized(this) { shared ?: ReferenceImageLibrary(context.applicationContext).also { shared = it } }

        internal fun sampleSize(longSide: Int, maxSide: Int): Int {
            var s = 1
            while (longSide / (s * 2) >= maxSide) s *= 2
            return s
        }
    }
}
