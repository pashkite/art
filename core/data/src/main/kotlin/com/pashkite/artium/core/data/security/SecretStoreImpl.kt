package com.pashkite.artium.core.data.security

import com.pashkite.artium.core.model.ArtiumJson
import com.pashkite.artium.core.model.SecretKey
import com.pashkite.artium.core.model.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * Encrypted local secret store backed by [SecretCipher] in `noBackupFilesDir`.
 * Secret values are never logged or exposed via [toString].
 */
class SecretStoreImpl(
    private val storageFile: File,
    private val cipher: SecretCipher,
) : SecretStore {

    private val mutex = Mutex()

    override suspend fun putSecret(key: SecretKey, value: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val map = readMapLocked().toMutableMap()
            map[key.storageKey] = value
            writeMapLocked(map)
        }
    }

    override suspend fun getSecret(key: SecretKey): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            readMapLocked()[key.storageKey]
        }
    }

    override suspend fun deleteSecret(key: SecretKey) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val map = readMapLocked().toMutableMap()
            if (map.remove(key.storageKey) != null) {
                if (map.isEmpty()) {
                    storageFile.delete()
                } else {
                    writeMapLocked(map)
                }
            }
        }
    }

    override suspend fun hasSecret(key: SecretKey): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            readMapLocked().containsKey(key.storageKey)
        }
    }

    override suspend fun clearAllSecrets() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (storageFile.exists()) {
                storageFile.delete()
            }
        }
    }

    override fun toString(): String = "SecretStoreImpl(redacted)"

    private fun readMapLocked(): Map<String, String> {
        if (!storageFile.exists() || storageFile.length() == 0L) return emptyMap()
        val encrypted = storageFile.readBytes()
        val decrypted = cipher.decrypt(encrypted)
        return ArtiumJson.decodeFromString<Map<String, String>>(decrypted.decodeToString())
    }

    private fun writeMapLocked(map: Map<String, String>) {
        storageFile.parentFile?.mkdirs()
        val plaintext = ArtiumJson.encodeToString(map).encodeToByteArray()
        val encrypted = cipher.encrypt(plaintext)
        val tmpFile = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmpFile.writeBytes(encrypted)
        if (!tmpFile.renameTo(storageFile)) {
            storageFile.writeBytes(encrypted)
            tmpFile.delete()
        }
    }
}
