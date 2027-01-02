package com.pashkite.artium.core.content

import android.content.Context
import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One external course page (link only — nothing of the course is bundled), PRODUCT_SPEC §87.
 * Each entry was opened by the content tools on [checkedDate] ([checkMethod]); price and login are
 * what the page showed then, or "미확인" when it could not be told.
 */
@Serializable
data class CourseLink(
    val id: String,
    val title: String,
    val url: String,
    /** 영상 / 재생목록 / 글 / 강좌사이트 */
    val kind: String,
    val site: String,
    val language: String,
    /** 무료 / 유료 / 미확인 */
    val price: String,
    /** 예 / 아니오 / 미확인 */
    val login: String,
    val trackIds: List<String>,
    val summaryKo: String,
    val checkedDate: String,
    val checkMethod: String,
    /** Title the page (or YouTube oEmbed) returned when checked. */
    val pageTitle: String = "",
    /** Who gathered the candidate before it was checked. */
    val collectedBy: String = "",
)

class CourseCatalog(private val context: Context) {
    @Volatile
    private var cached: List<CourseLink>? = null

    private val loadLock = Mutex()

    fun cachedAll(): List<CourseLink>? = cached

    suspend fun allInBackground(): List<CourseLink> {
        cachedAll()?.let { return it }
        return loadLock.withLock { cachedAll() ?: withContext(Dispatchers.IO) { all() } }
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun all(): List<CourseLink> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val list = runCatching {
                context.assets.open(ASSET).use { ArtiumJson.decodeFromStream<List<CourseLink>>(it) }
            }.getOrDefault(emptyList())
            cached = list
            return list
        }
    }

    fun forTrack(trackId: String): List<CourseLink> = all().filter { trackId in it.trackIds }

    companion object {
        const val ASSET = "courses/courses.json"

        val TRACK_NAMES: Map<String, String> = linkedMapOf(
            "F01" to "선과 도형", "F02" to "관찰과 형태", "F03" to "입체와 공간", "F04" to "원근법",
            "F05" to "빛과 명암", "F06" to "색채와 디지털 채색", "F07" to "구도와 시각 연출",
            "H01" to "인체 기초와 동세", "H02" to "인체 해부학", "H03" to "얼굴과 표정", "H04" to "손과 발",
            "H05" to "머리카락과 의상", "S01" to "사물·재질·정물", "S02" to "동물과 생물", "S03" to "환경과 배경",
            "A01" to "일본풍 캐릭터 일러스트", "A02" to "웹툰과 만화", "A03" to "실사 인물화",
            "A04" to "게임 일러스트·콘셉트 아트", "A05" to "애니메이션과 독립 창작",
        )

        @Volatile
        private var shared: CourseCatalog? = null

        fun of(context: Context): CourseCatalog =
            shared ?: synchronized(this) { shared ?: CourseCatalog(context.applicationContext).also { shared = it } }
    }
}
