package com.pashkite.artium.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.preferences.SettingsRepositoryImpl
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.ThemeMode
import com.pashkite.artium.core.model.UserSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exactSpecDefaults_updatesAndResetToDefaults_workCleanly() = runTest {
        val dataStoreScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { File(tempFolder.newFolder(), "test_settings.preferences_pb") },
        )
        val repo = SettingsRepositoryImpl(dataStore)

        val initial = repo.settings.first()
        assertThat(initial.dailyStudyMinutes).isEqualTo(15)
        assertThat(initial.handMode).isEqualTo(HandMode.RIGHT)
        assertThat(initial.inputMode).isEqualTo(InputMode.STYLUS_AND_TOUCH)
        assertThat(initial.sPenOnly).isFalse()
        assertThat(initial.twoFingerUndoEnabled).isTrue()
        assertThat(initial.threeFingerRedoEnabled).isTrue()
        assertThat(initial.timelapseFreeDrawingDefaultOn).isTrue()
        assertThat(initial.timelapseLearningDefaultOn).isFalse()
        assertThat(initial.timelapseStorageBudgetMb).isEqualTo(512)
        assertThat(initial.aiCritiqueEnabled).isFalse()
        assertThat(initial.showAdultNudeReferences).isTrue() // default on, can be turned off (ADR-0003)
        assertThat(initial.aiDailyLimit).isEqualTo(10)
        assertThat(initial.cacheLimitMb).isEqualTo(500)
        assertThat(initial.onboardingCompleted).isFalse()
        assertThat(initial.studioMode).isEqualTo(StudioMode.BEGINNER)
        assertThat(initial.themeMode).isEqualTo(ThemeMode.DARK)
        assertThat(initial.selectedGoalTracks).isEmpty()
        assertThat(initial.penDiagnosticsEnabled).isFalse()
        assertThat(initial.studioSubToolPanelExpanded).isTrue()
        assertThat(initial.studioColorLayerPanelExpanded).isTrue()

        repo.update { current ->
            current.copy(
                dailyStudyMinutes = 30,
                handMode = HandMode.LEFT,
                inputMode = InputMode.STYLUS_ONLY,
                sPenOnly = true,
                aiCritiqueEnabled = true,
                showAdultNudeReferences = false, // turning the default off must persist
                studioMode = StudioMode.ADVANCED,
                themeMode = ThemeMode.LIGHT,
                onboardingCompleted = true,
                selectedGoalTracks = setOf("F01", "H01"),
                penDiagnosticsEnabled = true,
                studioSubToolPanelExpanded = false,
                studioColorLayerPanelExpanded = false,
            )
        }

        val updated = repo.settings.first()
        assertThat(updated.dailyStudyMinutes).isEqualTo(30)
        assertThat(updated.handMode).isEqualTo(HandMode.LEFT)
        assertThat(updated.inputMode).isEqualTo(InputMode.STYLUS_ONLY)
        assertThat(updated.sPenOnly).isTrue()
        assertThat(updated.aiCritiqueEnabled).isTrue()
        assertThat(updated.showAdultNudeReferences).isFalse()
        assertThat(updated.studioMode).isEqualTo(StudioMode.ADVANCED)
        assertThat(updated.themeMode).isEqualTo(ThemeMode.LIGHT)
        assertThat(updated.studioSubToolPanelExpanded).isFalse()
        assertThat(updated.studioColorLayerPanelExpanded).isFalse()
        assertThat(updated.onboardingCompleted).isTrue()
        assertThat(updated.selectedGoalTracks).containsExactly("F01", "H01")
        assertThat(updated.penDiagnosticsEnabled).isTrue()

        repo.resetToDefaults()
        assertThat(repo.settings.first()).isEqualTo(UserSettings())
    }
}
