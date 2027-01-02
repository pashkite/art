package com.pashkite.artium.feature.practice

import android.content.Context
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.PracticeSession
import com.pashkite.artium.core.model.PracticeSessionItem
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.PracticeRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Release smoke test, 2026-12-16 (ADR-0014): opening the practice tab crashed with a
 * NullPointerException. init started a coroutine on Main.immediate; when the settings were already
 * loaded it ran to its end inside the constructor and read `_uiState`, which was declared after init.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PracticeViewModelInitTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun constructing_withSettingsAlreadyLoaded_doesNotCrash() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val vm = PracticeViewModel(FakePracticeRepository(), context, LoadedSettings())
        try {
            assertThat(vm.uiState.value).isNotNull()
            val loaded = withTimeout(20_000) { vm.uiState.first { it.referenceCatalogReady } }
            val nude = UserSettings().showAdultNudeReferences
            val expected = vm.images.forUse("copy", nude)
            assertThat(loaded.copyOriginals).containsExactlyElementsIn(expected).inOrder()
            assertThat(loaded.copyOriginalId).isEqualTo(expected.firstOrNull()?.id)
            assertThat(loaded.croquisPreview).containsExactlyElementsIn(vm.images.forUse("croquis", nude).take(12)).inOrder()
            assertThat(loaded.croquisRunning).isFalse()
        } finally {
            vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    private class LoadedSettings : SettingsRepository {
        private val state = MutableStateFlow(UserSettings())
        override val settings: Flow<UserSettings> = state
        override suspend fun update(transform: (UserSettings) -> UserSettings) { state.value = transform(state.value) }
        override suspend fun resetToDefaults() { state.value = UserSettings() }
    }

    private class FakePracticeRepository : PracticeRepository {
        override suspend fun upsertSession(session: PracticeSession) = Unit
        override suspend fun getSession(sessionId: String): PracticeSession? = null
        override suspend fun getLatestActiveSession(): PracticeSession? = null
        override fun observeSessions(): Flow<List<PracticeSession>> = flowOf(emptyList())
        override suspend fun upsertSessionItem(item: PracticeSessionItem) = Unit
        override fun observeSessionItems(sessionId: String): Flow<List<PracticeSessionItem>> = flowOf(emptyList())
    }
}
