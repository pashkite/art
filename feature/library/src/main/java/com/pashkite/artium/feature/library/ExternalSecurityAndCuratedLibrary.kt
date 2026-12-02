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
 * Curated library entries: every one is a single work verified through an official open-access API
 * (The Met Open Access / Wikimedia Commons) with its licence, author and source page recorded, and
 * linked to the lesson it illustrates (tools/content_validator/fetch_references.py). Earlier builds
 * listed search-result and category URLs as if they were curated works; those were removed.
 */
object CuratedReferenceCatalog {
    val ALL_CURATED_ASSETS: List<Asset> = VerifiedReferenceData.ALL.map { ref ->
        Asset(
            id = ref.id,
            title = "${ref.title} — ${ref.author}",
            provider = ref.provider,
            category = ref.trackName,
            acquisitionMode = AcquisitionMode.LINK,
            rightsStatus = RightsStatus.LINK_ONLY,
            licenseName = ref.license,
            licenseUrl = ref.licenseUrl.ifBlank { null },
            author = ref.author,
            canonicalUrl = ref.sourceUrl,
            isClothedSafe = !ref.adultNudity, // adult anatomy works are shown only after the user opts in
            tags = listOf(ref.provider, ref.trackName, ref.lessonId, "확인일 ${ref.verifiedDate}"),
            createdAtMs = 1_700_000_000_000L,
            updatedAtMs = 1_700_000_000_000L,
        )
    }
}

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
