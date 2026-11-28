package com.pashkite.artium.core.model

import kotlinx.serialization.Serializable

@Serializable
data class BackupManifest(
    val formatVersion: Int = 1,
    val schemaVersion: Int,
    val appVersion: String,
    val createdAtMs: Long,
    val excludesSecrets: Boolean = true,
    val includesTimelapse: Boolean = false,
    val projectCount: Int,
    val assetCount: Int,
    val totalUncompressedBytes: Long,
    val entryChecksums: Map<String, String>,
)

@Serializable
enum class RestoreConflictStrategy {
    KEEP_BOTH,
    MERGE_BY_ID,
    REPLACE,
}

@Serializable
enum class RestoreErrorCode {
    INVALID_ARCHIVE,
    ZIP_SLIP_DETECTED,
    MISSING_MANIFEST,
    FUTURE_SCHEMA_UNSUPPORTED,
    CHECKSUM_MISMATCH,
    INSUFFICIENT_DISK_SPACE,
    ARCHIVE_TOO_LARGE,
    TRANSACTION_FAILED,
}

data class RestorePreview(
    val manifest: BackupManifest,
    val incomingProjects: Int,
    val conflictingProjectIds: Set<String>,
    val incomingAssets: Int,
    val conflictingAssetIds: Set<String>,
    val requiredBytes: Long,
    val availableBytes: Long,
)

sealed interface BackupResult {
    data class Success(
        val manifest: BackupManifest,
        val archiveBytes: Long,
    ) : BackupResult

    data class Failure(
        val message: String,
        val cause: Throwable? = null,
    ) : BackupResult
}

sealed interface RestoreResult {
    data class Success(
        val strategy: RestoreConflictStrategy,
        val restoredProjects: Int,
        val restoredAssets: Int,
        val remappedProjectIds: Map<String, String> = emptyMap(),
    ) : RestoreResult

    data class Failure(
        val errorCode: RestoreErrorCode,
        val message: String,
        val rolledBack: Boolean,
        val cause: Throwable? = null,
    ) : RestoreResult
}
