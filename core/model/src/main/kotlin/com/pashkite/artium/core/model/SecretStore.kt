package com.pashkite.artium.core.model

enum class SecretKey(val storageKey: String) {
    AI_PROVIDER_API_KEY("ai_provider_api_key"),
    PEXELS_API_KEY("pexels_api_key"),
    CUSTOM_PROVIDER_API_KEY("custom_provider_api_key"),
}

/**
 * Hardware-backed encrypted secret storage.
 * Values MUST NEVER be logged or included in SAF backup archives.
 */
interface SecretStore {
    suspend fun putSecret(key: SecretKey, value: String)
    suspend fun getSecret(key: SecretKey): String?
    suspend fun deleteSecret(key: SecretKey)
    suspend fun hasSecret(key: SecretKey): Boolean
    suspend fun clearAllSecrets()
}
