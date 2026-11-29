package com.pashkite.artium.feature.review

import android.graphics.Bitmap
import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.Feedback
import com.pashkite.artium.core.model.SecretKey
import com.pashkite.artium.core.model.SecretStore
import com.pashkite.artium.core.model.repository.FeedbackRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import kotlin.math.max

@Serializable
data class CritiqueChecklistItem(
    val id: String,
    val categoryKo: String,
    val questionKo: String,
    val checked: Boolean = false,
)

@Serializable
data class AiCritiquePayload(
    val strengthsKo: List<String>,
    val improvementsKo: List<String>,
    val nextDrillSuggestionKo: String,
    val isLocalFallback: Boolean = false,
)

/**
 * 100% offline local critique rubric & external prompt builder (PRODUCT_SPEC §91-92).
 */
object LocalCritiqueEngine {

    fun defaultChecklist(): List<CritiqueChecklistItem> = listOf(
        CritiqueChecklistItem("c1", "비례와 구조", "전체 큰 실루엣과 주요 랜드마크 비율이 기준과 일치하나요?"),
        CritiqueChecklistItem("c2", "좌우 반전", "캔버스를 좌우 반전했을 때 기울어지거나 치우친 부분이 없나요?"),
        CritiqueChecklistItem("c3", "원근과 입체", "눈높이(수평선)와 소실점 방향이 모든 물체에 일관되게 적용되었나요?"),
        CritiqueChecklistItem("c4", "명암 계층", "흑백으로 확인했을 때 밝은 면·중간 면·어두운 면이 명확히 구분되나요?"),
        CritiqueChecklistItem("c5", "초점과 가독성", "가장 강조하고 싶은 시선 초점에 대비와 밀도가 집중되어 있나요?"),
    )

    fun buildLocalSummary(checklist: List<CritiqueChecklistItem>): AiCritiquePayload {
        val checkedItems = checklist.filter { it.checked }
        val uncheckedItems = checklist.filterNot { it.checked }
        val strengths = if (checkedItems.isEmpty()) {
            listOf("완성된 작업을 객관적으로 점검하려는 시도가 훌륭합니다.")
        } else {
            checkedItems.map { "[${it.categoryKo}] 기준을 스스로 확인했습니다." }
        }
        val improvements = if (uncheckedItems.isEmpty()) {
            listOf("모든 핵심 점검 항목을 통과했습니다. 조건을 바꿔 독립 응용을 시도해 보세요.")
        } else {
            uncheckedItems.map { "[${it.categoryKo}] ${it.questionKo}" }
        }
        return AiCritiquePayload(
            strengthsKo = strengths,
            improvementsKo = improvements,
            nextDrillSuggestionKo = uncheckedItems.firstOrNull()?.let {
                "다음 연습에서는 '${it.categoryKo}' 항목을 우선 목표로 잡아 10분 스케치를 진행해 보세요."
            } ?: "자유 창작 스튜디오에서 새 구도로 응용 작품을 제작해 보세요.",
            isLocalFallback = true,
        )
    }

    /**
     * Strips EXIF metadata by re-encoding a downscaled pixel-only JPEG (<= 1024px) before optional AI upload.
     */
    fun stripExifAndDownscale(bitmap: Bitmap, maxDimPx: Int = 1024): ByteArray {
        val maxSide = max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val scaled = if (maxSide > maxDimPx) {
            val ratio = maxDimPx.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    fun buildExternalSharePrompt(topicKo: String, checklist: List<CritiqueChecklistItem>): String {
        val focus = checklist.filterNot { it.checked }.joinToString(", ") { it.categoryKo }.ifBlank { "전체 완성도" }
        return """
            |[Artium 미술 첨삭 요청]
            |- 주제/단원: $topicKo
            |- 집중 피드백 요청 항목: $focus
            |- 요청 형식: (1) 잘된 점 2가지, (2) 구체적 개선점 2가지, (3) 다음 10분 연습 과제 1가지
            |- 단일 점수 매기기 대신 구조·비례·명암 근거 중심으로 한국어로 답변해 주세요.
        """.trimMargin()
    }
}

/**
 * Optional AI Critique Coordinator (PRODUCT_SPEC §91-92):
 * - Default OFF (requires explicit user toggle + per-request consent)
 * - Enforces daily quota cap (default 10/day)
 * - Reads user API key strictly from Android Keystore (`SecretStore`)
 * - Strictly parses JSON schema response; gracefully falls back to `LocalCritiqueEngine` on offline/quota/error.
 */
class OptionalAiCritiqueCoordinator(
    private val secretStore: SecretStore,
    private val feedbackRepository: FeedbackRepository,
    private val remoteInvoker: suspend (apiKey: String, prompt: String) -> Result<String> = { _, _ ->
        Result.failure(IllegalStateException("오프라인 상태 또는 원격 AI 엔드포인트 미연결"))
    },
) {
    suspend fun requestCritique(
        aiEnabled: Boolean,
        explicitUserConsent: Boolean,
        dailyLimit: Int,
        topicKo: String,
        checklist: List<CritiqueChecklistItem>,
        nowMs: Long = System.currentTimeMillis(),
    ): AiCritiquePayload {
        if (!aiEnabled || !explicitUserConsent) {
            return LocalCritiqueEngine.buildLocalSummary(checklist)
        }
        val dayStart = nowMs - 86_400_000L
        val usedToday = feedbackRepository.countAiRequestsInRange(dayStart, nowMs)
        if (usedToday >= dailyLimit) {
            return LocalCritiqueEngine.buildLocalSummary(checklist).copy(
                improvementsKo = listOf("일일 AI 첨삭 할당량(${dailyLimit}회)을 초과하여 로컬 루브릭 분석으로 전환했습니다.") +
                    LocalCritiqueEngine.buildLocalSummary(checklist).improvementsKo,
            )
        }
        val apiKey = secretStore.getSecret(SecretKey.AI_PROVIDER_API_KEY)
        if (apiKey.isNullOrBlank()) {
            return LocalCritiqueEngine.buildLocalSummary(checklist)
        }

        val prompt = LocalCritiqueEngine.buildExternalSharePrompt(topicKo, checklist)
        val raw = remoteInvoker(apiKey, prompt).getOrNull()
            ?: return LocalCritiqueEngine.buildLocalSummary(checklist)

        return runCatching {
            ArtiumJson.decodeFromString<AiCritiquePayload>(raw).copy(isLocalFallback = false)
        }.getOrElse {
            LocalCritiqueEngine.buildLocalSummary(checklist)
        }
    }

    fun toFeedbackEntity(
        id: String,
        attemptId: String?,
        payload: AiCritiquePayload,
        nowMs: Long,
    ): Feedback = Feedback(
        id = id,
        attemptId = attemptId,
        provider = if (payload.isLocalFallback) "local" else "user_ai",
        summary = payload.nextDrillSuggestionKo,
        payloadJson = ArtiumJson.encodeToString(payload),
        isAiGenerated = !payload.isLocalFallback,
        createdAtMs = nowMs,
        updatedAtMs = nowMs,
    )
}
