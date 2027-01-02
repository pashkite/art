package com.pashkite.artium.core.content

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.pashkite.artium.core.model.ArtiumJson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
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
    private data class Catalog(val images: List<ReferenceImage>, val byId: Map<String, ReferenceImage>)

    @Volatile
    private var cached: Catalog? = null
    private val decodeLocks = Array(16) { Mutex() }
    private val catalogLoadLock = Mutex()
    private val bitmaps = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun catalog(): Catalog {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val list = runCatching {
                context.assets.open(MANIFEST).use { ArtiumJson.decodeFromStream<List<ReferenceImage>>(it) }
            }.getOrDefault(emptyList())
            // Preserve the original firstOrNull behaviour even for duplicate ids.
            val index = LinkedHashMap<String, ReferenceImage>(list.size)
            list.forEach { index.putIfAbsent(it.id, it) }
            return Catalog(list, index).also { cached = it }
        }
    }

    fun all(): List<ReferenceImage> = catalog().images

    /** Memory-only access: null means the manifest has not been loaded, not an empty catalog. */
    fun cachedAll(): List<ReferenceImage>? = cached?.images

    /** Coalesce cold asynchronous requests without blocking their caller or consuming IO threads waiting. */
    suspend fun allInBackground(): List<ReferenceImage> {
        cachedAll()?.let { return it }
        return catalogLoadLock.withLock {
            cachedAll() ?: withContext(Dispatchers.IO) { all() }
        }
    }

    fun byId(id: String): ReferenceImage? = catalog().byId[id]

    /** Images allowed for [use], hiding adult nude works unless [showAdultNude]. */
    fun forUse(use: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { use in it.uses && (showAdultNude || !it.adultNudity) }

    fun forLesson(lessonId: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { lessonId in it.lessonIds && (showAdultNude || !it.adultNudity) }

    /** Images for a whole curriculum track: tied to one of its lessons, or to the track itself. */
    fun forTrack(trackId: String, showAdultNude: Boolean): List<ReferenceImage> =
        all().filter { (trackId in it.trackIds || it.lessonIds.any { l -> l.startsWith(trackId) }) && (showAdultNude || !it.adultNudity) }

    private fun bitmapKey(image: ReferenceImage, maxSide: Int) = "${image.id}@$maxSide"

    /** Memory-only lookup: safe to use from a composition; never opens an asset. */
    fun cachedBitmap(image: ReferenceImage, maxSide: Int): Bitmap? =
        bitmaps.get(bitmapKey(image, maxSide))

    /** Cold decode off the caller thread. Cancelled callers do not receive a stale result. */
    suspend fun bitmapInBackground(image: ReferenceImage, maxSide: Int): Bitmap? {
        cachedBitmap(image, maxSide)?.let { return it }
        val key = bitmapKey(image, maxSide)
        // Striped locks bound lock storage; a matching request rechecks the cache
        // rather than repeating the decode. Semaphore bounds work across instances.
        val lock = decodeLocks[(key.hashCode() and Int.MAX_VALUE) % decodeLocks.size]
        return withContext(Dispatchers.IO) {
            lock.withLock {
                cachedBitmap(image, maxSide) ?: decodePermits.withPermit {
                    bitmap(image, maxSide)
                }
            }
        }
    }

    /** Decodes the image (downsampled to about [maxSide] px), cached in memory. Null if missing. */
    fun bitmap(image: ReferenceImage, maxSide: Int = 960): Bitmap? {
        val key = bitmapKey(image, maxSide)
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
        private val decodePermits = Semaphore(2)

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
