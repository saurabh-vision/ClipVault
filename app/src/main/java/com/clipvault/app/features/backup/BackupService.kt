package com.clipvault.app.features.backup

import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.data.local.BackupPreferences
import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.FolderDao
import com.clipvault.app.data.local.dao.TemplateDao
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.data.local.entity.TemplateEntity
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.folders.FolderColors
import com.clipvault.app.features.folders.FolderIcons
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.folders.FolderValidation
import com.clipvault.app.features.templates.DefaultTemplateRepository
import com.clipvault.app.features.vault.PayloadDecodeResult
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultPayloadJson
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.features.vault.VaultValidation
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Contract for creating encrypted backups, authenticating previews, and executing atomic restores.
 */
interface BackupService {

    suspend fun exportBackup(
        outputStreamOpener: () -> OutputStream,
        verifyInputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        options: BackupExportOptions,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupResult<BackupMetadata>

    suspend fun verifyExport(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        expectedClips: Int,
        expectedVault: Int,
    ): BackupResult<Unit>

    suspend fun previewBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        fileSizeBytes: Long,
    ): BackupResult<BackupPreview>

    suspend fun restoreBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        mode: RestoreMode,
        parts: RestoreParts,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupResult<RestoreSummary>
}

/**
 * Production implementation of [BackupService] providing end-to-end authenticated, streaming backups.
 */
@Singleton
@Suppress(
    "TooManyFunctions",
    "LongMethod",
    "CyclomaticComplexMethod",
    "NestedBlockDepth",
    "TooGenericExceptionCaught",
    "LongParameterList",
    "SwallowedException",
    "LoopWithTooManyJumpStatements",
    "LargeClass",
)
class DefaultBackupService @Inject constructor(
    private val backupFormat: BackupFormat,
    private val clipDao: ClipDao,
    private val vaultDao: VaultDao,
    private val vaultRepository: VaultRepository,
    private val templateDao: TemplateDao,
    private val folderDao: FolderDao,
    private val transactionRunner: TransactionRunner,
    private val lockManager: LockManager,
    private val backupPreferences: BackupPreferences,
    private val timeProvider: TimeProvider,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:Named("preRestoreDir") private val preRestoreDir: File,
) : BackupService {

    override suspend fun exportBackup(
        outputStreamOpener: () -> OutputStream,
        verifyInputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        options: BackupExportOptions,
        onProgress: (BackupProgress) -> Unit,
    ): BackupResult<BackupMetadata> = withContext(ioDispatcher) {
        if (!options.includeClips && !options.includeVault && !options.includeTemplates) {
            val msg = "Must include clips, vault, templates, or all"
            return@withContext BackupResult.Failure(BackupError.Malformed(msg))
        }

        if (options.includeVault && lockManager.state.value !is LockState.Unlocked) {
            return@withContext BackupResult.Failure(BackupError.VaultLocked)
        }

        try {
            val allClips = if (options.includeClips) clipDao.getAll() else emptyList()
            val clipsToExport = allClips.filter { clip ->
                val trashAllowed = options.includeTrash || clip.deletedAt == null
                val sensitiveAllowed = options.includeSensitiveClips || !clip.isSensitive
                trashAllowed && sensitiveAllowed
            }

            val vaultSummariesToExport = if (options.includeVault) {
                val summariesResult = vaultRepository.observeSummaries().first()
                val activeSummaries = when (summariesResult) {
                    is VaultResult.Success -> summariesResult.data
                    else -> emptyList()
                }
                if (options.includeTrash) {
                    val trashResult = vaultRepository.observeTrash().first()
                    val trashSummaries = when (trashResult) {
                        is VaultResult.Success -> trashResult.data
                        else -> emptyList()
                    }
                    activeSummaries + trashSummaries
                } else {
                    activeSummaries
                }
            } else {
                emptyList()
            }

            val templatesToExport = if (options.includeTemplates) {
                templateDao.getAllSync()
            } else {
                emptyList()
            }

            val foldersToExport = mutableListOf<Pair<FolderEntity, Int>>()
            var folderRefCounter = 1
            val folderIdToRef = mutableMapOf<Long, Int>()

            if (options.includeClips) {
                val clipFolders = folderDao.getByScopeSync(FolderScope.CLIPS)
                for (folder in clipFolders) {
                    val ref = folderRefCounter++
                    foldersToExport.add(folder to ref)
                    folderIdToRef[folder.id] = ref
                }
            }
            if (options.includeTemplates) {
                val templateFolders = folderDao.getByScopeSync(FolderScope.TEMPLATES)
                for (folder in templateFolders) {
                    val ref = folderRefCounter++
                    foldersToExport.add(folder to ref)
                    folderIdToRef[folder.id] = ref
                }
            }
            if (options.includeVault) {
                val vaultFolders = folderDao.getByScopeSync(FolderScope.VAULT)
                for (folder in vaultFolders) {
                    val ref = folderRefCounter++
                    foldersToExport.add(folder to ref)
                    folderIdToRef[folder.id] = ref
                }
            }

            val totalRecords = clipsToExport.size + vaultSummariesToExport.size +
                templatesToExport.size + foldersToExport.size
            onProgress(BackupProgress(0, totalRecords, BackupStage.ENCRYPTING))

            val now = timeProvider.nowMillis()
            val outputStream = outputStreamOpener()

            outputStream.use { out ->
                val header = backupFormat.writeHeader(
                    out = out,
                    iterations = BackupConstants.DEFAULT_PBKDF2_ITERATIONS,
                )
                val backupKey = backupFormat.deriveBackupKey(passphrase, header)

                try {
                    val writer = backupFormat.createBackupOutputStream(out, backupKey, header)
                    writer.use { w ->
                        w.writeManifest(
                            BackupManifest(
                                appVersion = 1,
                                createdAt = now,
                                clipCount = clipsToExport.size,
                                vaultCount = vaultSummariesToExport.size,
                                templateCount = templatesToExport.size,
                                folderCount = foldersToExport.size,
                                includeTrash = options.includeTrash,
                                schemaVersion = BackupConstants.CURRENT_SCHEMA_VERSION,
                            ),
                        )

                        var processed = 0

                        for ((folder, ref) in foldersToExport) {
                            if (!coroutineContext.isActive) throw BackupException(BackupError.Cancelled)
                            w.writeFolder(
                                BackupFolderRecord(
                                    scope = folder.scope.name,
                                    name = folder.name,
                                    iconKey = folder.iconKey,
                                    colorHex = folder.colorHex,
                                    sortOrder = folder.sortOrder,
                                    folderRef = ref,
                                ),
                            )
                            processed++
                            onProgress(BackupProgress(processed, totalRecords, BackupStage.ENCRYPTING))
                        }

                        for (clip in clipsToExport) {
                            if (!coroutineContext.isActive) throw BackupException(BackupError.Cancelled)
                            w.writeClip(
                                BackupClipRecord(
                                    content = clip.content,
                                    clipType = clip.type.name,
                                    source = clip.source.name,
                                    sourcePackage = clip.sourcePackage,
                                    flags = clip.toBackupFlags(),
                                    copyCount = clip.copyCount,
                                    createdAt = clip.createdAt,
                                    updatedAt = clip.updatedAt,
                                    lastUsedAt = clip.lastUsedAt,
                                    expiresAt = clip.expiresAt,
                                    deletedAt = clip.deletedAt,
                                    folderRef = clip.folderId?.let { folderIdToRef[it] },
                                ),
                            )
                            processed++
                            onProgress(BackupProgress(processed, totalRecords, BackupStage.ENCRYPTING))
                        }

                        for (summary in vaultSummariesToExport) {
                            if (!coroutineContext.isActive) throw BackupException(BackupError.Cancelled)
                            if (lockManager.getUnlockedSession() == null) {
                                throw BackupException(BackupError.VaultLocked)
                            }

                            when (val entryRes = vaultRepository.getEntry(summary.id, markUsed = false)) {
                                is VaultResult.Success -> {
                                    val entry = entryRes.data
                                    val payloadBytes = VaultPayloadJson.encodeToBytes(entry.payload)
                                    val payloadJson = String(payloadBytes, Charsets.UTF_8)
                                    Arrays.fill(payloadBytes, 0.toByte())

                                    w.writeVault(
                                        BackupVaultRecord(
                                            entryType = entry.type.name,
                                            title = entry.title,
                                            payloadJson = payloadJson,
                                            isFavorite = entry.isFavorite,
                                            createdAt = entry.createdAt,
                                            updatedAt = entry.updatedAt,
                                            lastUsedAt = entry.lastUsedAt,
                                            folderRef = entry.folderId?.let { folderIdToRef[it] },
                                        ),
                                    )
                                }
                                is VaultResult.Locked -> throw BackupException(BackupError.VaultLocked)
                                else -> { /* Skip corrupted or unreadable items */ }
                            }
                            processed++
                            onProgress(BackupProgress(processed, totalRecords, BackupStage.ENCRYPTING))
                        }

                        for (template in templatesToExport) {
                            if (!coroutineContext.isActive) throw BackupException(BackupError.Cancelled)
                            w.writeTemplate(
                                BackupTemplateRecord(
                                    title = template.title,
                                    body = template.body,
                                    isFavorite = template.isFavorite,
                                    useCount = template.useCount,
                                    createdAt = template.createdAt,
                                    updatedAt = template.updatedAt,
                                    lastUsedAt = template.lastUsedAt,
                                    folderRef = template.folderId?.let { folderIdToRef[it] },
                                ),
                            )
                            processed++
                            onProgress(BackupProgress(processed, totalRecords, BackupStage.ENCRYPTING))
                        }
                    }
                } finally {
                    backupKey.wipe()
                }
            }

            onProgress(BackupProgress(totalRecords, totalRecords, BackupStage.VERIFYING))

            // Verify immediately after export
            val verifyResult = verifyExport(
                inputStreamOpener = verifyInputStreamOpener,
                passphrase = passphrase,
                expectedClips = clipsToExport.size,
                expectedVault = vaultSummariesToExport.size,
            )
            if (verifyResult is BackupResult.Failure) {
                return@withContext BackupResult.Failure(verifyResult.error)
            }

            backupPreferences.recordBackup(
                timestamp = now,
                clipCount = clipsToExport.size,
                vaultCount = vaultSummariesToExport.size,
            )

            BackupResult.Success(
                BackupMetadata(
                    timestamp = now,
                    clipCount = clipsToExport.size,
                    vaultCount = vaultSummariesToExport.size,
                ),
            )
        } catch (e: BackupException) {
            BackupResult.Failure(e.error)
        } catch (e: CancellationException) {
            BackupResult.Failure(BackupError.Cancelled)
        } catch (e: Exception) {
            BackupResult.Failure(BackupError.IoError(e.message ?: "Failed to write backup"))
        }
    }

    override suspend fun verifyExport(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        expectedClips: Int,
        expectedVault: Int,
    ): BackupResult<Unit> = withContext(ioDispatcher) {
        try {
            val input = inputStreamOpener()
            input.use { s ->
                val header = backupFormat.readHeader(s)
                val backupKey = backupFormat.deriveBackupKey(passphrase, header)
                try {
                    val reader = backupFormat.openBackupInputStream(s, backupKey, header)
                    reader.use { r ->
                        val manifestRecord = r.readNextRecord()
                        if (manifestRecord !is BackupManifest) {
                            return@withContext BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
                        }
                        if (manifestRecord.clipCount != expectedClips || manifestRecord.vaultCount != expectedVault) {
                            return@withContext BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
                        }

                        var clipsFound = 0
                        var vaultFound = 0
                        while (true) {
                            val rec = r.readNextRecord() ?: break
                            when (rec) {
                                is BackupClipRecord -> clipsFound++
                                is BackupVaultRecord -> vaultFound++
                            }
                        }
                        r.verifyEndMarker()

                        if (clipsFound != expectedClips || vaultFound != expectedVault) {
                            return@withContext BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
                        }
                    }
                } finally {
                    backupKey.wipe()
                }
            }
            BackupResult.Success(Unit)
        } catch (e: BackupException) {
            BackupResult.Failure(e.error)
        } catch (e: Exception) {
            BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
        }
    }

    override suspend fun previewBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        fileSizeBytes: Long,
    ): BackupResult<BackupPreview> = withContext(ioDispatcher) {
        try {
            val input = inputStreamOpener()
            input.use { s ->
                val header = backupFormat.readHeader(s, fileSizeBytes)
                val backupKey = backupFormat.deriveBackupKey(passphrase, header)

                try {
                    val reader = backupFormat.openBackupInputStream(s, backupKey, header)
                    reader.use { r ->
                        val firstRecord = r.readNextRecord()
                        if (firstRecord !is BackupManifest) {
                            return@withContext BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
                        }

                        if (firstRecord.schemaVersion > BackupConstants.CURRENT_SCHEMA_VERSION) {
                            return@withContext BackupResult.Failure(BackupError.TooNew(firstRecord.schemaVersion))
                        }

                        var clipsCount = 0
                        var vaultCount = 0
                        var templateCount = 0
                        var folderCount = 0

                        while (true) {
                            val record = r.readNextRecord() ?: break
                            when (record) {
                                is BackupClipRecord -> clipsCount++
                                is BackupVaultRecord -> vaultCount++
                                is BackupTemplateRecord -> templateCount++
                                is BackupFolderRecord -> folderCount++
                            }
                        }

                        r.verifyEndMarker()

                        BackupResult.Success(
                            BackupPreview(
                                backupDate = firstRecord.createdAt,
                                appVersion = firstRecord.appVersion,
                                schemaVersion = firstRecord.schemaVersion,
                                clipCount = clipsCount,
                                vaultCount = vaultCount,
                                templateCount = templateCount,
                                folderCount = folderCount,
                                includeTrash = firstRecord.includeTrash,
                                fileSizeBytes = fileSizeBytes,
                            ),
                        )
                    }
                } finally {
                    backupKey.wipe()
                }
            }
        } catch (e: BackupException) {
            BackupResult.Failure(e.error)
        } catch (e: Exception) {
            BackupResult.Failure(BackupError.WrongPassphraseOrCorrupt)
        }
    }

    override suspend fun restoreBackup(
        inputStreamOpener: () -> InputStream,
        passphrase: CharArray,
        mode: RestoreMode,
        parts: RestoreParts,
        onProgress: (BackupProgress) -> Unit,
    ): BackupResult<RestoreSummary> = withContext(ioDispatcher) {
        if (parts.includeVault && lockManager.getUnlockedSession() == null) {
            return@withContext BackupResult.Failure(BackupError.VaultLocked)
        }

        val hasAnyPart = parts.includeClips || parts.includeVault || parts.includeTemplates
        val snapshotFile: File? = if (mode == RestoreMode.REPLACE && hasAnyPart) {
            preRestoreDir.mkdirs()
            val file = File(preRestoreDir, PRE_RESTORE_SNAPSHOT_FILE_NAME)
            val snapshotPassphrase = passphrase.copyOf()
            val snapshotRes = try {
                exportBackup(
                    outputStreamOpener = { file.outputStream().buffered() },
                    verifyInputStreamOpener = { file.inputStream().buffered() },
                    passphrase = snapshotPassphrase,
                    options = BackupExportOptions(
                        includeClips = parts.includeClips,
                        includeVault = parts.includeVault,
                        includeTemplates = parts.includeTemplates,
                        includeTrash = true,
                        includeSensitiveClips = true,
                    ),
                )
            } finally {
                Arrays.fill(snapshotPassphrase, '\u0000')
            }
            if (snapshotRes is BackupResult.Failure) {
                file.delete()
                return@withContext BackupResult.Failure(snapshotRes.error)
            }
            file
        } else {
            null
        }

        try {
            val summary = transactionRunner.inTransaction {
                val input = inputStreamOpener()
                input.use { s ->
                    val header = backupFormat.readHeader(s)
                    val backupKey = backupFormat.deriveBackupKey(passphrase, header)

                    try {
                        val reader = backupFormat.openBackupInputStream(s, backupKey, header)
                        reader.use { r ->
                            val manifest = r.readNextRecord()
                            if (manifest !is BackupManifest) {
                                throw BackupException(BackupError.WrongPassphraseOrCorrupt)
                            }
                            if (manifest.schemaVersion > BackupConstants.CURRENT_SCHEMA_VERSION) {
                                throw BackupException(BackupError.TooNew(manifest.schemaVersion))
                            }

                            val totalToProcess = (if (parts.includeClips) manifest.clipCount else 0) +
                                (if (parts.includeVault) manifest.vaultCount else 0) +
                                (if (parts.includeTemplates) manifest.templateCount else 0) +
                                manifest.folderCount
                            var processed = 0
                            onProgress(BackupProgress(0, totalToProcess, BackupStage.RESTORING))

                            if (mode == RestoreMode.REPLACE) {
                                if (parts.includeClips) {
                                    clipDao.deleteAll()
                                    folderDao.deleteByScope(FolderScope.CLIPS)
                                }
                                if (parts.includeVault) {
                                    vaultDao.deleteAll()
                                    folderDao.deleteByScope(FolderScope.VAULT)
                                }
                                if (parts.includeTemplates) {
                                    templateDao.deleteAll()
                                    folderDao.deleteByScope(FolderScope.TEMPLATES)
                                }
                            }

                            val existingFolders = mutableMapOf<FolderScope, MutableList<FolderEntity>>()
                            for (s in FolderScope.entries) {
                                existingFolders[s] = folderDao.getByScopeSync(s).toMutableList()
                            }
                            val folderRefToId = HashMap<Int, Long>()
                            var foldersAdded = 0
                            var foldersMatched = 0
                            var foldersOverflowCount = 0

                            val now = timeProvider.nowMillis()
                            var clipsAdded = 0
                            var clipsMerged = 0
                            var clipsSkipped = 0
                            var pinsLimited = 0
                            var expiredSkipped = 0
                            var vaultAdded = 0
                            var vaultSkipped = 0
                            var vaultRenamed = 0
                            var templatesAdded = 0
                            var templatesSkipped = 0
                            var templatesMerged = 0

                            val existingActiveClips = if (mode == RestoreMode.MERGE && parts.includeClips) {
                                clipDao.getAll().filter { it.deletedAt == null }
                            } else {
                                emptyList()
                            }
                            var currentPinnedCount = existingActiveClips.count { it.isPinned }

                            // Vault deduplication structures for MERGE
                            val ephemeralHmacKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
                            val existingVaultHmacs = HashSet<String>()

                            try {
                                if (mode == RestoreMode.MERGE && parts.includeVault) {
                                    val summariesRes = vaultRepository.observeSummaries().first()
                                    val activeSummaries = (summariesRes as? VaultResult.Success)?.data ?: emptyList()
                                    for (sum in activeSummaries) {
                                        when (val getRes = vaultRepository.getEntry(sum.id, markUsed = false)) {
                                            is VaultResult.Success -> {
                                                val entry = getRes.data
                                                val payloadBytes = VaultPayloadJson.encodeToBytes(entry.payload)
                                                val hmac = computeHmacHex(ephemeralHmacKey, payloadBytes)
                                                Arrays.fill(payloadBytes, 0.toByte())
                                                existingVaultHmacs.add("${entry.type.name}:${entry.title}:$hmac")
                                            }
                                            is VaultResult.Locked -> throw BackupException(BackupError.VaultLocked)
                                            else -> { /* ignore */ }
                                        }
                                    }
                                }

                                while (true) {
                                    if (!coroutineContext.isActive) throw BackupException(BackupError.Cancelled)
                                    val rec = r.readNextRecord() ?: break

                                    when (rec) {
                                        is BackupFolderRecord -> {
                                            val scope = rec.resolveScope()
                                            val isIncluded = when (scope) {
                                                FolderScope.CLIPS -> parts.includeClips
                                                FolderScope.VAULT ->
                                                    parts.includeVault && lockManager.getUnlockedSession() != null
                                                FolderScope.TEMPLATES -> parts.includeTemplates
                                            }
                                            if (isIncluded) {
                                                val scopeList = existingFolders.getOrPut(scope) { mutableListOf() }
                                                val trimmedName = rec.name.trim().take(FolderValidation.MAX_NAME_LENGTH)
                                                val match = scopeList.firstOrNull {
                                                    it.name.equals(trimmedName, ignoreCase = true)
                                                }
                                                if (match != null) {
                                                    folderRefToId[rec.folderRef] = match.id
                                                    foldersMatched++
                                                } else if (scopeList.size < FolderValidation.MAX_FOLDERS_PER_SCOPE) {
                                                    val entity = FolderEntity(
                                                        scope = scope,
                                                        name = trimmedName.ifEmpty { "Restored Folder" },
                                                        iconKey = if (FolderIcons.isValid(rec.iconKey)) {
                                                            rec.iconKey
                                                        } else {
                                                            FolderIcons.DEFAULT_KEY
                                                        },
                                                        colorHex = FolderColors.parseAndNormalizeHex(rec.colorHex)
                                                            ?: FolderColors.DEFAULT_HEX,
                                                        sortOrder = rec.sortOrder,
                                                        createdAt = now,
                                                        updatedAt = now,
                                                    )
                                                    val insertedId = folderDao.insert(entity)
                                                    val saved = entity.copy(id = insertedId)
                                                    scopeList.add(saved)
                                                    folderRefToId[rec.folderRef] = insertedId
                                                    foldersAdded++
                                                } else {
                                                    foldersOverflowCount++
                                                }
                                            }
                                            processed++
                                            onProgress(BackupProgress(processed, totalToProcess, BackupStage.RESTORING))
                                        }

                                        is BackupClipRecord -> {
                                            if (!parts.includeClips) continue

                                            val targetFolderId = rec.folderRef?.let { folderRefToId[it] }
                                            val normalizedContent = ContentHasher.normalize(rec.content)
                                            val contentHash = ContentHasher.sha256Hex(normalizedContent)

                                            if (mode == RestoreMode.MERGE) {
                                                val existing = clipDao.findByHash(contentHash)
                                                if (existing != null) {
                                                    val shouldRevive = existing.deletedAt != null &&
                                                        rec.deletedAt == null &&
                                                        rec.updatedAt > existing.deletedAt

                                                    val updatedPinned = if (existing.isPinned) {
                                                        true
                                                    } else if (rec.isPinned) {
                                                        val pinLimit = BackupConstants.DEFAULT_MAX_PINNED_CLIPS
                                                        if (currentPinnedCount < pinLimit) {
                                                            currentPinnedCount++
                                                            true
                                                        } else {
                                                            pinsLimited++
                                                            false
                                                        }
                                                    } else {
                                                        false
                                                    }

                                                    val updated = existing.copy(
                                                        copyCount = maxOf(existing.copyCount, rec.copyCount),
                                                        isPinned = updatedPinned,
                                                        isFavorite = existing.isFavorite || rec.isFavorite,
                                                        updatedAt = maxOf(existing.updatedAt, rec.updatedAt),
                                                        lastUsedAt = maxOf(
                                                            existing.lastUsedAt ?: 0L,
                                                            rec.lastUsedAt ?: 0L,
                                                        ).takeIf { it > 0L },
                                                        deletedAt = if (shouldRevive) null else existing.deletedAt,
                                                        folderId = existing.folderId ?: targetFolderId,
                                                    )
                                                    clipDao.update(updated)
                                                    clipsMerged++
                                                } else {
                                                    val isExpired = rec.expiresAt != null && rec.expiresAt <= now
                                                    if (isExpired) {
                                                        expiredSkipped++
                                                    } else {
                                                        val effectivePinned = if (rec.isPinned) {
                                                            val pinLimit = BackupConstants.DEFAULT_MAX_PINNED_CLIPS
                                                        if (currentPinnedCount < pinLimit) {
                                                                currentPinnedCount++
                                                                true
                                                            } else {
                                                                pinsLimited++
                                                                false
                                                            }
                                                        } else {
                                                            false
                                                        }

                                                        val entity = ClipEntity(
                                                            content = rec.content,
                                                            contentHash = contentHash,
                                                            type = rec.resolveClipType(),
                                                            source = rec.resolveClipSource(),
                                                            sourcePackage = rec.sourcePackage,
                                                            isPinned = effectivePinned,
                                                            isFavorite = rec.isFavorite,
                                                            isSensitive = rec.isSensitive,
                                                            copyCount = rec.copyCount,
                                                            folderId = targetFolderId,
                                                            createdAt = rec.createdAt,
                                                            updatedAt = rec.updatedAt,
                                                            lastUsedAt = rec.lastUsedAt,
                                                            expiresAt = rec.expiresAt,
                                                            deletedAt = rec.deletedAt,
                                                        )
                                                        clipDao.insert(entity)
                                                        clipsAdded++
                                                    }
                                                }
                                            } else {
                                                // REPLACE mode
                                                val effectivePinned = if (rec.isPinned) {
                                                    val pinLimit = BackupConstants.DEFAULT_MAX_PINNED_CLIPS
                                                    if (currentPinnedCount < pinLimit) {
                                                        currentPinnedCount++
                                                        true
                                                    } else {
                                                        pinsLimited++
                                                        false
                                                    }
                                                } else {
                                                    false
                                                }

                                                val entity = ClipEntity(
                                                    content = rec.content,
                                                    contentHash = contentHash,
                                                    type = rec.resolveClipType(),
                                                    source = rec.resolveClipSource(),
                                                    sourcePackage = rec.sourcePackage,
                                                    isPinned = effectivePinned,
                                                    isFavorite = rec.isFavorite,
                                                    isSensitive = rec.isSensitive,
                                                    copyCount = rec.copyCount,
                                                    folderId = targetFolderId,
                                                    createdAt = rec.createdAt,
                                                    updatedAt = rec.updatedAt,
                                                    lastUsedAt = rec.lastUsedAt,
                                                    expiresAt = rec.expiresAt,
                                                    deletedAt = rec.deletedAt,
                                                )
                                                clipDao.insert(entity)
                                                clipsAdded++
                                            }

                                            processed++
                                            onProgress(BackupProgress(processed, totalToProcess, BackupStage.RESTORING))
                                        }

                                        is BackupVaultRecord -> {
                                            if (!parts.includeVault) continue
                                            if (lockManager.getUnlockedSession() == null) {
                                                throw BackupException(BackupError.VaultLocked)
                                            }

                                            val targetFolderId = rec.folderRef?.let { folderRefToId[it] }
                                            val entryType = rec.resolveVaultEntryType() ?: continue
                                            val decodeRes = VaultPayloadJson.decodeFromString(rec.payloadJson)
                                            if (decodeRes !is PayloadDecodeResult.Success) {
                                                continue
                                            }

                                            val payload = decodeRes.payload

                                            if (mode == RestoreMode.MERGE) {
                                                val payloadBytes = VaultPayloadJson.encodeToBytes(payload)
                                                val incomingHmac = computeHmacHex(ephemeralHmacKey, payloadBytes)
                                                Arrays.fill(payloadBytes, 0.toByte())

                                                val exactKey =
                                                    "${entryType.name}:${rec.title}:$incomingHmac"
                                                if (existingVaultHmacs.contains(exactKey)) {
                                                    vaultSkipped++
                                                } else {
                                                    // Check if title collides with existing active entry
                                                    // having different payload
                                                    val prefix = "${entryType.name}:${rec.title}:"
                                                    val hasTitleCollision =
                                                        existingVaultHmacs.any { it.startsWith(prefix) }

                                                    val finalTitle = if (hasTitleCollision) {
                                                        val suffix = " (restored)"
                                                        val maxLen = VaultValidation.MAX_TITLE_LENGTH - suffix.length
                                                        val truncated = rec.title.take(maxLen)
                                                        vaultRenamed++
                                                        "$truncated$suffix"
                                                    } else {
                                                        rec.title
                                                    }

                                                    val createRes = vaultRepository.createEntry(
                                                        type = entryType,
                                                        title = finalTitle,
                                                        payload = payload,
                                                        folderId = targetFolderId,
                                                    )
                                                    if (createRes is VaultResult.Success) {
                                                        if (rec.isFavorite) {
                                                            vaultRepository.setFavorite(
                                                            createRes.data,
                                                            true,
                                                        )
                                                        }
                                                        vaultAdded++
                                                        val key = "${entryType.name}:$finalTitle:$incomingHmac"
                                                        existingVaultHmacs.add(key)
                                                    } else if (createRes is VaultResult.Locked) {
                                                        throw BackupException(BackupError.VaultLocked)
                                                    }
                                                }
                                            } else {
                                                // REPLACE mode
                                                val createRes = vaultRepository.createEntry(
                                                    type = entryType,
                                                    title = rec.title,
                                                    payload = payload,
                                                    folderId = targetFolderId,
                                                )
                                                if (createRes is VaultResult.Success) {
                                                    if (rec.isFavorite) {
                                                        vaultRepository.setFavorite(
                                                            createRes.data,
                                                            true,
                                                        )
                                                    }
                                                    vaultAdded++
                                                } else if (createRes is VaultResult.Locked) {
                                                    throw BackupException(BackupError.VaultLocked)
                                                }
                                            }

                                            processed++
                                            onProgress(BackupProgress(processed, totalToProcess, BackupStage.RESTORING))
                                        }

                                        is BackupTemplateRecord -> {
                                            if (!parts.includeTemplates) continue

                                            val targetFolderId = rec.folderRef?.let { folderRefToId[it] }

                                            if (mode == RestoreMode.MERGE) {
                                                val existing = templateDao.getAllSync()
                                                if (existing.any {
                                                    it.title.equals(rec.title.trim(), ignoreCase = true) &&
                                                        it.body == rec.body
                                                }) {
                                                    templatesSkipped++
                                                } else {
                                                    val count = templateDao.getCount()
                                                    if (count < DefaultTemplateRepository.MAX_TEMPLATES) {
                                                        templateDao.insert(
                                                            TemplateEntity(
                                                                title = rec.title,
                                                                body = rec.body,
                                                                isFavorite = rec.isFavorite,
                                                                useCount = rec.useCount,
                                                                folderId = targetFolderId,
                                                                createdAt = rec.createdAt,
                                                                updatedAt = rec.updatedAt,
                                                                lastUsedAt = rec.lastUsedAt,
                                                            ),
                                                        )
                                                        templatesAdded++
                                                    } else {
                                                        templatesSkipped++
                                                    }
                                                }
                                            } else {
                                                val count = templateDao.getCount()
                                                if (count < DefaultTemplateRepository.MAX_TEMPLATES) {
                                                    templateDao.insert(
                                                        TemplateEntity(
                                                            title = rec.title,
                                                            body = rec.body,
                                                            isFavorite = rec.isFavorite,
                                                            useCount = rec.useCount,
                                                            folderId = targetFolderId,
                                                            createdAt = rec.createdAt,
                                                            updatedAt = rec.updatedAt,
                                                            lastUsedAt = rec.lastUsedAt,
                                                        ),
                                                    )
                                                    templatesAdded++
                                                } else {
                                                    templatesSkipped++
                                                }
                                            }

                                            processed++
                                            onProgress(BackupProgress(processed, totalToProcess, BackupStage.RESTORING))
                                        }
                                    }
                                }

                                r.verifyEndMarker()
                            } finally {
                                Arrays.fill(ephemeralHmacKey, 0.toByte())
                            }

                            RestoreSummary(
                                clipsAdded = clipsAdded,
                                clipsMerged = clipsMerged,
                                clipsSkipped = clipsSkipped,
                                pinsLimited = pinsLimited,
                                expiredSkipped = expiredSkipped,
                                vaultAdded = vaultAdded,
                                vaultSkipped = vaultSkipped,
                                vaultRenamed = vaultRenamed,
                                templatesAdded = templatesAdded,
                                templatesSkipped = templatesSkipped,
                                templatesMerged = templatesMerged,
                                foldersAdded = foldersAdded,
                                foldersMatched = foldersMatched,
                                foldersOverflowCount = foldersOverflowCount,
                            )
                        }
                    } finally {
                        backupKey.wipe()
                    }
                }
            }

            snapshotFile?.delete()
            BackupResult.Success(summary)
        } catch (e: BackupException) {
            BackupResult.Failure(e.error)
        } catch (e: CancellationException) {
            BackupResult.Failure(BackupError.Cancelled)
        } catch (e: Exception) {
            BackupResult.Failure(BackupError.Malformed(e.message ?: "Restore transaction failed"))
        }
    }

    private fun computeHmacHex(key: ByteArray, data: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val digest = mac.doFinal(data)
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PRE_RESTORE_SNAPSHOT_FILE_NAME = "pre_restore_snapshot.cvbak"
    }
}

