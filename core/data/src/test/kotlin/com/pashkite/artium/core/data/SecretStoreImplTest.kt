package com.pashkite.artium.core.data

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.data.security.JvmAesGcmSecretCipher
import com.pashkite.artium.core.data.security.SecretStoreImpl
import com.pashkite.artium.core.model.SecretKey
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SecretStoreImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun secrets_areEncryptedOnDisk_roundTripCleanly_andNeverLeakInToString() = runTest {
        val secretFile = File(tempFolder.newFolder(), "artium_secrets.bin")
        val cipher = JvmAesGcmSecretCipher()
        val store = SecretStoreImpl(secretFile, cipher)

        val apiKey = "sk-test-super-secret-artium-key-99999"
        assertThat(store.hasSecret(SecretKey.AI_PROVIDER_API_KEY)).isFalse()

        store.putSecret(SecretKey.AI_PROVIDER_API_KEY, apiKey)
        assertThat(store.hasSecret(SecretKey.AI_PROVIDER_API_KEY)).isTrue()
        assertThat(store.getSecret(SecretKey.AI_PROVIDER_API_KEY)).isEqualTo(apiKey)

        // Raw bytes on disk must NOT contain the plaintext API key
        val rawDiskText = secretFile.readBytes().decodeToString()
        assertThat(rawDiskText).doesNotContain(apiKey)
        assertThat(rawDiskText).doesNotContain("super-secret")

        // toString() must never leak secret values
        assertThat(store.toString()).doesNotContain(apiKey)

        // Delete & clearAll
        store.putSecret(SecretKey.PEXELS_API_KEY, "pexels-key-12345")
        store.deleteSecret(SecretKey.AI_PROVIDER_API_KEY)
        assertThat(store.hasSecret(SecretKey.AI_PROVIDER_API_KEY)).isFalse()
        assertThat(store.getSecret(SecretKey.PEXELS_API_KEY)).isEqualTo("pexels-key-12345")

        store.clearAllSecrets()
        assertThat(store.hasSecret(SecretKey.PEXELS_API_KEY)).isFalse()
        assertThat(secretFile.exists()).isFalse()
    }
}
