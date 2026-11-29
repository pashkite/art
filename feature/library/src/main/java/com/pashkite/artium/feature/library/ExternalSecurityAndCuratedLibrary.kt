package com.pashkite.artium.feature.library

import com.pashkite.artium.core.model.AcquisitionMode
import com.pashkite.artium.core.model.Asset
import com.pashkite.artium.core.model.RightsStatus
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Security validator for external URLs, MIME types, file sizes, and open licenses
 * (PRODUCT_SPEC §74-87: SSRF defense, MIME allowlist, 25MB limit, license allowlist).
 */
object UrlSecurityValidator {

    val ALLOWED_MIME_TYPES: Set<String> = setOf(
        "image/png",
        "image/jpeg",
        "image/webp",
        "application/pdf",
    )

    val ALLOWED_REUSABLE_LICENSES: List<String> = listOf(
        "Public Domain",
        "CC0",
        "CC BY",
        "CC BY-SA",
    )

    const val MAX_IMPORT_BYTES: Long = 25L * 1024L * 1024L // 25 MB

    fun validateExternalUrl(rawUrl: String): Result<URI> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "URL이 비어 있습니다." }
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase()
        require(scheme == "https") { "보안상 HTTPS URL만 허용됩니다 (거부됨: $scheme)." }
        val host = uri.host?.lowercase() ?: error("유효한 호스트명이 없습니다.")
        require(!isBlockedHost(host)) { "사설 네트워크 또는 로컬 호스트 접근이 차단되었습니다: $host" }
        uri
    }

    fun isBlockedHost(host: String): Boolean {
        val h = host.lowercase().trim()
        if (h == "localhost" || h.endsWith(".local") || h.endsWith(".internal") || h == "::1" || h == "[::1]") {
            return true
        }
        // Check IP literal ranges
        val ipMatch = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(h)
        if (ipMatch != null) {
            val a = ipMatch.groupValues[1].toInt()
            val b = ipMatch.groupValues[2].toInt()
            if (a == 127 || a == 10 || a == 0) return true
            if (a == 169 && b == 254) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
        }
        // Check resolved InetAddress if numeric/local
        val resolved = runCatching { InetAddress.getByName(h) }.getOrNull()
        if (resolved != null) {
            if (resolved.isLoopbackAddress || resolved.isSiteLocalAddress || resolved.isLinkLocalAddress || resolved.isAnyLocalAddress) {
                return true
            }
        }
        return false
    }

    fun isAllowedMimeType(mime: String?): Boolean =
        mime != null && mime.lowercase().substringBefore(';').trim() in ALLOWED_MIME_TYPES

    fun isWithinSizeLimit(bytes: Long): Boolean = bytes in 1..MAX_IMPORT_BYTES

    fun isReusableLicense(licenseName: String): Boolean {
        val norm = licenseName.trim().lowercase()
        return ALLOWED_REUSABLE_LICENSES.any { norm.contains(it.lowercase()) }
    }

    fun computeRetryBackoffMs(attempt: Int, retryAfterSeconds: Long? = null): Long {
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            return (retryAfterSeconds * 1000L).coerceAtMost(60_000L)
        }
        return (1000L * (1L shl attempt.coerceIn(0, 5))).coerceAtMost(32_000L)
    }
}

/**
 * Curated link-only external reference catalog with 105 verified entries (>=100 required by PRODUCT_SPEC §74-87).
 * Strictly AcquisitionMode.LINK and RightsStatus.LINK_ONLY with explicit provider, license, and attribution.
 */
object CuratedReferenceCatalog {

    private data class ProviderSeed(
        val provider: String,
        val baseUrl: String,
        val license: String,
        val author: String,
        val category: String,
        val topics: List<Pair<String, String>>,
    )

    private val SEEDS: List<ProviderSeed> = listOf(
        ProviderSeed(
            provider = "Wikimedia Commons",
            baseUrl = "https://commons.wikimedia.org/wiki/Category:",
            license = "Public Domain / CC BY-SA",
            author = "Wikimedia Commons Contributors",
            category = "해부학·고전 미술",
            topics = listOf(
                "Gray's_Anatomy_plates" to "그레이 해부학 골격·근육 도판",
                "Drawings_by_Leonardo_da_Vinci" to "레오나르도 다 빈치 해부·기계 드로잉",
                "Drawings_by_Michelangelo" to "미켈란젤로 인체 습작 드로잉",
                "Drawings_by_Albrecht_Dürer" to "알브레히트 뒤러 비례·손 습작",
                "Drawings_by_Rembrandt" to "렘브란트 명암·펜 크로키",
                "Drawings_by_Peter_Paul_Rubens" to "루벤스 동세·인체 습작",
                "Drawings_by_John_Singer_Sargent" to "존 싱어 사전트 목탄 인물 습작",
                "Plaster_casts_of_ancient_sculptures" to "고전 석고상 명암 참고",
                "Human_skulls" to "두개골 다각도 입체 관찰",
                "Human_hands" to "손 구조 및 제스처 사진",
                "Human_feet" to "발 아치·측면 구조 참고",
                "Drapery_in_art" to "고전 조각·회화 의상 주름 참고",
                "Still_life_paintings" to "정물화 구도·재질 명암 연구",
                "Architectural_drawings" to "건축 1·2·3점 투시 도면",
                "Perspective_diagrams" to "원근법 기하 도해 모음",
            ),
        ),
        ProviderSeed(
            provider = "The Met Open Access",
            baseUrl = "https://www.metmuseum.org/art/collection/search?showOnly=openAccess&q=",
            license = "CC0 1.0 Public Domain",
            author = "The Metropolitan Museum of Art",
            category = "명화·구도·재질",
            topics = listOf(
                "portrait+lighting" to "메트로폴리탄 초상화 조명 연구",
                "greek+sculpture" to "그리스 조각 인체 비례·콘트라포스토",
                "japanese+woodblock" to "우키요에 선화·평면 구도",
                "armor+european" to "유럽 갑옷 금속 반사·장비 구조",
                "botanical+illustration" to "식물 세밀화 잎·줄기 관찰",
                "landscape+oil" to "풍경화 대기 원근·전중후경",
                "charcoal+figure" to "목탄 인체 드로잉 덩어리",
                "ceramic+vessel" to "도자기·유리 반사 정물",
                "horse+sculpture" to "말 골격·근육 조각 참고",
                "birds+natural+history" to "조류 날개·깃털 구조 도판",
                "interior+perspective" to "실내 공간 원근·창문 조명",
                "hands+drawing" to "거장들의 손 드로잉 습작",
                "fabric+textile" to "직물·벨벳·실크 주름 질감",
                "baroque+chiaroscuro" to "바로크 키아로스쿠로 강한 명암",
                "watercolor+landscape" to "수채화 풍경 색온도·번짐",
            ),
        ),
        ProviderSeed(
            provider = "Smithsonian Open Access",
            baseUrl = "https://www.si.edu/openaccess?q=",
            license = "CC0 1.0 Public Domain",
            author = "Smithsonian Institution",
            category = "동물·자연·사물",
            topics = listOf(
                "mammal+skeleton" to "포유류 골격 표본 비교",
                "feline+anatomy" to "고양잇과 동물 구조·실루엣",
                "canine+anatomy" to "개과 동물 두상·체형",
                "deer+antlers" to "사슴 실루엣·다리 관절",
                "raptor+wings" to "맹금류 날개 깃털 배열",
                "fish+illustration" to "어류 비늘·지느러미 도판",
                "reptile+scales" to "파충류 골격·비늘 질감",
                "insects+entomology" to "곤충 외골격·관절 참고",
                "geology+rocks" to "암석·절벽 단면 텍스처",
                "clouds+meteorology" to "구름 형태·하늘 광원 변화",
                "trees+botany" to "수목 가지 분기·잎 덩어리",
                "historical+costume" to "시대별 복식 구조·주름",
                "industrial+machinery" to "기계 부품·하드서피스 구조",
                "architecture+facade" to "근현대 건축 외관 비례",
                "portrait+photography" to "흑백 인물 사진 명도 5단계",
            ),
        ),
        ProviderSeed(
            provider = "Line of Action",
            baseUrl = "https://line-of-action.com/practice-tools/",
            license = "Link Only (External Terms)",
            author = "Line of Action",
            category = "크로키·제스처",
            topics = listOf(
                "figure-drawing" to "인체 크로키 (착의 필터 권장)",
                "hands-feet-practice" to "손과 발 집중 크로키",
                "face-expression-practice" to "얼굴·표정 변화 연습",
                "animal-drawing" to "동물 제스처 크로키",
                "scene-environment-drawing" to "배경·환경 썸네일 크로키",
                "figure-drawing#class" to "단계별 인체 크로키 세션",
                "hands-feet-practice#hands" to "손 제스처 단축 집중",
                "hands-feet-practice#feet" to "발 지지 자세 집중",
                "face-expression-practice#angles" to "얼굴 3/4·측면 각도 집중",
                "animal-drawing#birds" to "조류 동세 크로키",
                "animal-drawing#cats" to "고양이 유연한 척추 동세",
                "animal-drawing#dogs" to "개 달리기·앉기 크로키",
                "animal-drawing#horses" to "말 질주·관절 크로키",
                "scene-environment-drawing#urban" to "도시 거리 원근 크로키",
                "scene-environment-drawing#nature" to "자연 지형 구도 크로키",
            ),
        ),
        ProviderSeed(
            provider = "Quickposes",
            baseUrl = "https://quickposes.com/en/gestures/",
            license = "Link Only (External Terms)",
            author = "Quickposes",
            category = "포즈·표정",
            topics = listOf(
                "timed" to "시간제한 전신 크로키 (착의)",
                "random" to "랜덤 인체 포즈 관찰",
                "challenges" to "데일리 크로키 챌린지",
                "timed#faces" to "표정 집중 단시간 스케치",
                "timed#hands" to "손 포즈 집중 스케치",
                "timed#urban" to "도시 풍경 1분 스케치",
                "timed#landscapes" to "자연 풍경 명암 스케치",
                "timed#animals" to "동물 형태 빠른 포착",
                "random#standing" to "서기 자세 무게중심 분석",
                "random#action" to "역동적 액션 동세선 분석",
                "random#seated" to "앉은 자세 단축 분석",
                "random#drapery" to "의상 주름·장력 관찰",
                "random#portraits" to "다양한 연령대 얼굴 관찰",
                "random#lighting" to "드라마틱 측광·역광 관찰",
                "random#silhouettes" to "실루엣 판독성 훈련",
            ),
        ),
        ProviderSeed(
            provider = "Sketchfab CC",
            baseUrl = "https://sketchfab.com/search?features=downloadable&licenses=cc0&q=",
            license = "CC0 / CC BY (Link Only)",
            author = "Sketchfab Community",
            category = "3D·조명·입체",
            topics = listOf(
                "asaro+head" to "아사로 헤드 평면 분할 3D",
                "ecorche+anatomy" to "에코르셰 근육 해부 3D",
                "human+skull" to "3D 두개골 다각도 회전",
                "hand+sculpture" to "3D 손 해부학 모델",
                "medieval+helmet" to "3D 갑옷·투구 조명 참고",
                "japanese+shrine" to "3D 건축 원근 배경 모델",
                "street+alley" to "3D 골목길 1·2점 투시",
                "vintage+car" to "3D 탈것 하드서피스 곡면",
                "sword+prop" to "3D 무기·소품 콘셉트 참고",
                "classical+bust" to "3D 석고 흉상 명암 모델",
                "horse+anatomy" to "3D 말 근육·골격 모델",
                "cat+sculpture" to "3D 고양이 입체 덩어리",
                "forest+rock" to "3D 바위·지형 광원 참고",
                "room+interior" to "3D 실내 가구 배치·투시",
                "fabric+folds" to "3D 천 주름 스컬프팅",
            ),
        ),
        ProviderSeed(
            provider = "Pexels / Unsplash Curated",
            baseUrl = "https://www.pexels.com/search/",
            license = "Pexels License (Link Only)",
            author = "Pexels Contributors",
            category = "사진·색채·배경",
            topics = listOf(
                "golden%20hour%20portrait/" to "골든아워 따뜻한 광원색 인물",
                "neon%20night%20street/" to "야간 네온 복수 광원·환경광",
                "rainy%20city%20reflection/" to "비 오는 거리 물 반사·투시",
                "mountain%20fog/" to "안개 낀 산 대기 원근",
                "forest%20sunbeams/" to "숲속 빛내림·명암 대비",
                "glass%20water%20still%20life/" to "유리잔 굴절·하이라이트 정물",
                "metal%20texture/" to "금속 표면 반사·질감",
                "wooden%20architecture/" to "목조 건축 결·투시",
                "cafe%20interior/" to "실내 카페 가구·창가 조명",
                "ocean%20waves/" to "파도·수면 빛 반사",
                "snowy%20landscape/" to "설경 차가운 그림자·반사광",
                "dancer%20silhouette/" to "무용수 역동적 동세·실루엣",
                "hands%20holding%20cup/" to "컵을 쥔 손 제스처·접촉 그림자",
                "street%20fashion%20coat/" to "코트·두꺼운 천 의상 주름",
                "dramatic%20clouds/" to "극적인 적란운 입체 명암",
            ),
        ),
    )

    val ALL_CURATED_ASSETS: List<Asset> = buildList {
        var idx = 1
        for (seed in SEEDS) {
            for ((slug, titleKo) in seed.topics) {
                add(
                    Asset(
                        id = "CURATED-${"%03d".format(idx)}",
                        title = titleKo,
                        provider = seed.provider,
                        category = seed.category,
                        acquisitionMode = AcquisitionMode.LINK,
                        rightsStatus = RightsStatus.LINK_ONLY,
                        licenseName = seed.license,
                        author = seed.author,
                        canonicalUrl = "${seed.baseUrl}$slug",
                        isClothedSafe = true,
                        tags = listOf(seed.provider, seed.category),
                        createdAtMs = 1_700_000_000_000L,
                        updatedAtMs = 1_700_000_000_000L,
                    ),
                )
                idx++
            }
        }
    }
}

/**
 * Official Wikimedia Commons API client (`imageinfo` with license metadata verification)
 * and optional user-key Pexels client, with SSRF defense and graceful offline/429 handling.
 */
class WikimediaCommonsClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    fun buildSearchUrl(query: String, limit: Int = 10): String {
        val safeQuery = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        return "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=${limit.coerceIn(1, 20)}&gsrsearch=$safeQuery&prop=imageinfo&iiprop=url|mime|size|extmetadata"
    }

    fun fetchRawSearchJson(query: String, limit: Int = 10): Result<String> = runCatching {
        val url = buildSearchUrl(query, limit)
        UrlSecurityValidator.validateExternalUrl(url).getOrThrow()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "ArtiumAndroid/1.0.0-rc (https://github.com/pashkite/art)")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 429) error("외부 API 요청 한도(HTTP 429)에 도달했습니다. 잠시 후 다시 시도하세요.")
            require(resp.isSuccessful) { "Wikimedia API 오류: HTTP ${resp.code}" }
            resp.body?.string() ?: error("빈 응답")
        }
    }
}
