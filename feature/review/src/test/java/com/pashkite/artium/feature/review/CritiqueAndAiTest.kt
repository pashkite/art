package com.pashkite.artium.feature.review

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.Feedback
import com.pashkite.artium.core.model.FeedbackDecision
import com.pashkite.artium.core.model.SecretKey
import com.pashkite.artium.core.model.SecretStore
import com.pashkite.artium.core.model.repository.FeedbackRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CritiqueAndAiTest {

    @Test
    fun aiCritique_defaultsOff_enforcesDailyQuota_andParsesValidJson() = runTest {
        val secrets = InMemorySecretStore()
        val repo = CountingFeedbackRepo(usedToday = 0)
        val coordinator = OptionalAiCritiqueCoordinator(
            secretStore = secrets,
            feedbackRepository = repo,
            remoteInvoker = { _, _ ->
                Result.success("""{"strengthsKo":["동세가 자연스럽습니다"],"improvementsKo":["어깨 비례 점검"],"nextDrillSuggestionKo":"H01-05 연습"}""")
            },
        )
        val checklist = LocalCritiqueEngine.defaultChecklist()

        // 1. AI disabled (default OFF) -> strictly local fallback
        val offRes = coordinator.requestCritique(aiEnabled = false, explicitUserConsent = true, dailyLimit = 10, topicKo = "테스트", checklist = checklist)
        assertThat(offRes.isLocalFallback).isTrue()

        // 2. AI enabled + key present + under quota -> remote JSON parsed
        secrets.putSecret(SecretKey.AI_PROVIDER_API_KEY, "test-key")
        val okRes = coordinator.requestCritique(aiEnabled = true, explicitUserConsent = true, dailyLimit = 10, topicKo = "테스트", checklist = checklist)
        assertThat(okRes.isLocalFallback).isFalse()
        assertThat(okRes.strengthsKo).contains("동세가 자연스럽습니다")

        // 3. Quota exceeded (10/10) -> graceful local fallback with Korean quota message
        repo.usedToday = 10
        val quotaRes = coordinator.requestCritique(aiEnabled = true, explicitUserConsent = true, dailyLimit = 10, topicKo = "테스트", checklist = checklist)
        assertThat(quotaRes.isLocalFallback).isTrue()
        assertThat(quotaRes.improvementsKo.first()).contains("할당량")

        // 4. EXIF-stripped downscale produces non-empty JPEG bytes
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        val jpeg = LocalCritiqueEngine.stripExifAndDownscale(bmp, maxDimPx = 32)
        assertThat(jpeg.size).isGreaterThan(100)
    }

    private class InMemorySecretStore : SecretStore {
        private val map = mutableMapOf<SecretKey, String>()
        override suspend fun putSecret(key: SecretKey, value: String) { map[key] = value }
        override suspend fun getSecret(key: SecretKey): String? = map[key]
        override suspend fun deleteSecret(key: SecretKey) { map.remove(key) }
        override suspend fun hasSecret(key: SecretKey): Boolean = map.containsKey(key)
        override suspend fun clearAllSecrets() { map.clear() }
    }

    private class CountingFeedbackRepo(var usedToday: Int) : FeedbackRepository {
        override fun observeFeedbackForAttempt(attemptId: String): Flow<List<Feedback>> = emptyFlow()
        override suspend fun saveFeedback(feedback: Feedback) = Unit
        override suspend fun updateDecision(feedbackId: String, decision: FeedbackDecision) = Unit
        override suspend fun deleteFeedback(feedbackId: String) = Unit
        override suspend fun countAiRequestsInRange(startMs: Long, endMs: Long): Int = usedToday
    }
}
