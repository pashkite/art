package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.UserSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun update(transform: (UserSettings) -> UserSettings)
    suspend fun resetToDefaults()
}
