package com.pashkite.artium.core.model.repository

import com.pashkite.artium.core.model.BackupResult
import com.pashkite.artium.core.model.RestoreConflictStrategy
import com.pashkite.artium.core.model.RestorePreview
import com.pashkite.artium.core.model.RestoreResult
import java.io.InputStream
import java.io.OutputStream

interface BackupRepository {
    suspend fun createBackup(
        outputStream: OutputStream,
        includeTimelapse: Boolean = false,
    ): BackupResult

    suspend fun inspectBackup(inputStream: InputStream): Result<RestorePreview>

    suspend fun restoreBackup(
        inputStream: InputStream,
        strategy: RestoreConflictStrategy,
    ): RestoreResult
}
