package com.clipvault.app.features.backup

import com.clipvault.app.data.local.BackupMetadata
import java.io.InputStream
import java.io.OutputStream

class FakeBackupService : BackupService {

    var exportResult: BackupResult<BackupMetadata> = BackupResult.Success(
        BackupMetadata(timestamp = 1000L, clipCount = 5, vaultCount = 2),
    )
    var verifyResult: BackupResult<Unit> = BackupResult.Success(Unit)
    var previewResult: BackupResult<BackupPreview> = BackupResult.Success(
        BackupPreview(
            backupDate = 1000L,
            appVersion = 1,
            schemaVersion = 1,
            clipCount = 5,
            vaultCount = 2,
            includeTrash = false,
            fileSizeBytes = 2048L,
        ),
    )
    var restoreResult: BackupResult<RestoreSummary> = BackupResult.Success(
        RestoreSummary(
            clipsAdded = 5,
            clipsMerged = 0,
            clipsSkipped = 0,
            pinsLimited = 0,
            expiredSkipped = 0,
            vaultAdded = 2,
            vaultSkipped = 0,
            vaultRenamed = 0,
        ),
    )

    var lastExportOptions: BackupExportOptions? = null
    var lastRestoreMode: RestoreMode? = null
    var lastRestoreParts: RestoreParts? = null

    override suspend fun exportBackup(
        outputStreamOpener: () -> OutputStream,
        verifyInputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        options: BackupExportOptions,
        onProgress: (BackupProgress) -> Unit,
    ): BackupResult<BackupMetadata> {
        lastExportOptions = options
        onProgress(BackupProgress(1, 2, BackupStage.ENCRYPTING))
        onProgress(BackupProgress(2, 2, BackupStage.VERIFYING))
        return exportResult
    }

    override suspend fun verifyExport(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        expectedClips: Int,
        expectedVault: Int,
    ): BackupResult<Unit> = verifyResult

    override suspend fun previewBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        fileSizeBytes: Long,
    ): BackupResult<BackupPreview> = previewResult

    override suspend fun restoreBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        mode: RestoreMode,
        parts: RestoreParts,
        onProgress: (BackupProgress) -> Unit,
    ): BackupResult<RestoreSummary> {
        lastRestoreMode = mode
        lastRestoreParts = parts
        onProgress(BackupProgress(1, 2, BackupStage.RESTORING))
        return restoreResult
    }
}

