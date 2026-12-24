package com.pashkite.artium.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.InputMode
import com.pashkite.artium.core.model.StudioMode
import com.pashkite.artium.core.model.ThemeMode
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<UserSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs -> prefs.toUserSettings() }

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toUserSettings()
            val updated = transform(current)
            prefs[KEY_DAILY_STUDY_MINUTES] = updated.dailyStudyMinutes
            prefs[KEY_HAND_MODE] = updated.handMode.name
            prefs[KEY_INPUT_MODE] = updated.inputMode.name
            prefs[KEY_SPEN_ONLY] = updated.sPenOnly
            prefs[KEY_TWO_FINGER_UNDO] = updated.twoFingerUndoEnabled
            prefs[KEY_THREE_FINGER_REDO] = updated.threeFingerRedoEnabled
            prefs[KEY_PEN_DIAGNOSTICS] = updated.penDiagnosticsEnabled
            prefs[KEY_STUDIO_SUBTOOL_EXPANDED] = updated.studioSubToolPanelExpanded
            prefs[KEY_STUDIO_COLOR_LAYER_EXPANDED] = updated.studioColorLayerPanelExpanded
            prefs[KEY_TIMELAPSE_FREE_DRAWING_DEFAULT] = updated.timelapseFreeDrawingDefaultOn
            prefs[KEY_TIMELAPSE_LEARNING_DEFAULT] = updated.timelapseLearningDefaultOn
            prefs[KEY_TIMELAPSE_BUDGET_MB] = updated.timelapseStorageBudgetMb
            prefs[KEY_AI_CRITIQUE_ENABLED] = updated.aiCritiqueEnabled
            prefs[KEY_AI_DAILY_LIMIT] = updated.aiDailyLimit
            prefs[KEY_CACHE_LIMIT_MB] = updated.cacheLimitMb
            prefs[KEY_ONBOARDING_COMPLETED] = updated.onboardingCompleted
            prefs[KEY_STUDIO_MODE] = updated.studioMode.name
            prefs[KEY_THEME_MODE] = updated.themeMode.name
            prefs[KEY_SELECTED_GOAL_TRACKS] = updated.selectedGoalTracks
            prefs[KEY_SHOW_ADULT_NUDE_REFERENCES] = updated.showAdultNudeReferences
            prefs[KEY_STROKE_POST_CORRECTION] = updated.strokePostCorrection
            prefs[KEY_PEN_PREDICTION] = updated.penPrediction
        }
    }

    override suspend fun resetToDefaults() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun Preferences.toUserSettings(): UserSettings {
        val defaults = UserSettings()
        return UserSettings(
            dailyStudyMinutes = this[KEY_DAILY_STUDY_MINUTES] ?: defaults.dailyStudyMinutes,
            handMode = this[KEY_HAND_MODE]?.let { runCatching { HandMode.valueOf(it) }.getOrNull() }
                ?: defaults.handMode,
            inputMode = this[KEY_INPUT_MODE]?.let { runCatching { InputMode.valueOf(it) }.getOrNull() }
                ?: defaults.inputMode,
            sPenOnly = this[KEY_SPEN_ONLY] ?: defaults.sPenOnly,
            twoFingerUndoEnabled = this[KEY_TWO_FINGER_UNDO] ?: defaults.twoFingerUndoEnabled,
            threeFingerRedoEnabled = this[KEY_THREE_FINGER_REDO] ?: defaults.threeFingerRedoEnabled,
            penDiagnosticsEnabled = this[KEY_PEN_DIAGNOSTICS] ?: defaults.penDiagnosticsEnabled,
            studioSubToolPanelExpanded = this[KEY_STUDIO_SUBTOOL_EXPANDED] ?: defaults.studioSubToolPanelExpanded,
            studioColorLayerPanelExpanded = this[KEY_STUDIO_COLOR_LAYER_EXPANDED] ?: defaults.studioColorLayerPanelExpanded,
            timelapseFreeDrawingDefaultOn = this[KEY_TIMELAPSE_FREE_DRAWING_DEFAULT]
                ?: defaults.timelapseFreeDrawingDefaultOn,
            timelapseLearningDefaultOn = this[KEY_TIMELAPSE_LEARNING_DEFAULT]
                ?: defaults.timelapseLearningDefaultOn,
            timelapseStorageBudgetMb = this[KEY_TIMELAPSE_BUDGET_MB] ?: defaults.timelapseStorageBudgetMb,
            aiCritiqueEnabled = this[KEY_AI_CRITIQUE_ENABLED] ?: defaults.aiCritiqueEnabled,
            showAdultNudeReferences = this[KEY_SHOW_ADULT_NUDE_REFERENCES] ?: defaults.showAdultNudeReferences,
            strokePostCorrection = this[KEY_STROKE_POST_CORRECTION] ?: defaults.strokePostCorrection,
            penPrediction = this[KEY_PEN_PREDICTION] ?: defaults.penPrediction,
            aiDailyLimit = this[KEY_AI_DAILY_LIMIT] ?: defaults.aiDailyLimit,
            cacheLimitMb = this[KEY_CACHE_LIMIT_MB] ?: defaults.cacheLimitMb,
            onboardingCompleted = this[KEY_ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted,
            studioMode = this[KEY_STUDIO_MODE]?.let { runCatching { StudioMode.valueOf(it) }.getOrNull() }
                ?: defaults.studioMode,
            themeMode = this[KEY_THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: defaults.themeMode,
            selectedGoalTracks = this[KEY_SELECTED_GOAL_TRACKS] ?: defaults.selectedGoalTracks,
        )
    }

    companion object {
        private val KEY_DAILY_STUDY_MINUTES = intPreferencesKey("daily_study_minutes")
        private val KEY_HAND_MODE = stringPreferencesKey("hand_mode")
        private val KEY_INPUT_MODE = stringPreferencesKey("input_mode")
        private val KEY_SPEN_ONLY = booleanPreferencesKey("spen_only")
        private val KEY_TWO_FINGER_UNDO = booleanPreferencesKey("two_finger_undo_enabled")
        private val KEY_THREE_FINGER_REDO = booleanPreferencesKey("three_finger_redo_enabled")
        private val KEY_PEN_DIAGNOSTICS = booleanPreferencesKey("pen_diagnostics_enabled")
        private val KEY_STUDIO_SUBTOOL_EXPANDED = booleanPreferencesKey("studio_subtool_panel_expanded")
        private val KEY_STUDIO_COLOR_LAYER_EXPANDED = booleanPreferencesKey("studio_color_layer_panel_expanded")
        private val KEY_TIMELAPSE_FREE_DRAWING_DEFAULT =
            booleanPreferencesKey("timelapse_free_drawing_default_on")
        private val KEY_TIMELAPSE_LEARNING_DEFAULT =
            booleanPreferencesKey("timelapse_learning_default_on")
        private val KEY_TIMELAPSE_BUDGET_MB = intPreferencesKey("timelapse_storage_budget_mb")
        private val KEY_AI_CRITIQUE_ENABLED = booleanPreferencesKey("ai_critique_enabled")
        private val KEY_SHOW_ADULT_NUDE_REFERENCES = booleanPreferencesKey("show_adult_nude_references")
        private val KEY_STROKE_POST_CORRECTION = booleanPreferencesKey("stroke_post_correction")
        private val KEY_PEN_PREDICTION = booleanPreferencesKey("pen_prediction")
        private val KEY_AI_DAILY_LIMIT = intPreferencesKey("ai_daily_limit")
        private val KEY_CACHE_LIMIT_MB = intPreferencesKey("cache_limit_mb")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_STUDIO_MODE = stringPreferencesKey("studio_mode")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_SELECTED_GOAL_TRACKS = stringSetPreferencesKey("selected_goal_tracks")
    }
}
