package com.clipvault.app.features.importer

import com.clipvault.app.data.local.TransactionRunner
import com.clipvault.app.di.DefaultDispatcher
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderColors
import com.clipvault.app.features.folders.FolderIcons
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.folders.FolderValidation
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.vault.CardPayload
import com.clipvault.app.features.vault.IdentityPayload
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.SecureNotePayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultPayload
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.features.vault.WifiPayload
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Arrays
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Outcome returned from Pass 1 file/text analysis before user confirmation.
 */
sealed interface ImportAnalyzeOutcome {
    data class Ready(val session: ImportSession) : ImportAnalyzeOutcome
    data class NeedsColumnMapping(
        val csvTable: CsvTable,
        val suggestedMapping: GenericCsvMapping,
        val maskedSampleRows: List<List<String>>,
    ) : ImportAnalyzeOutcome

    data object Locked : ImportAnalyzeOutcome
    data object Cancelled : ImportAnalyzeOutcome
    data class Failure(
        val error: ImportError,
        val isIoError: Boolean = false,
    ) : ImportAnalyzeOutcome
}

/**
 * Ephemeral in-memory analysis session held only while the wizard is open.
 *
 * Cleared on completion, cancel, back, error, or vault lock. Never persisted or logged.
 */
class ImportSession internal constructor(
    val format: ImportFormat,
    internal var parseResult: ParseResult?,
    internal val csvTable: CsvTable? = null,
    val preview: ImportPreview,
) {
    fun clear() {
        parseResult = null
    }

    override fun toString(): String = "ImportSession(format=$format, cleared=${parseResult == null})"
}

/**
 * Two-pass, atomic, 100% offline vault import coordinator.
 */
@Singleton
@Suppress("TooManyFunctions", "LongParameterList")
class ImportService @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val folderRepository: FolderRepository,
    private val transactionRunner: TransactionRunner,
    private val lockManager: LockManager,
    private val totpEngine: TotpEngine,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {

    private val bitwardenJsonParser = BitwardenJsonParser(totpEngine)
    private val bitwardenCsvParser = BitwardenCsvParser(totpEngine)
    private val keePassXmlParser = KeePassXmlParser(totpEngine)
    private val keePassXcCsvParser = KeePassXcCsvParser(totpEngine)
    private val genericCsvMapper = GenericCsvMapper(totpEngine)

    fun buildMaskedSamples(
        table: CsvTable,
        mapping: GenericCsvMapping,
        maxRows: Int = 5,
    ): List<List<String>> = genericCsvMapper.buildMaskedSampleRows(table, mapping, maxRows)

    @Suppress("TooGenericExceptionCaught")
    suspend fun analyzeStream(
        streamOpener: () -> InputStream,
        formatOverride: ImportFormat? = null,
        options: ImportOptions = ImportOptions(),
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportAnalyzeOutcome {
        if (lockManager.state.value !is LockState.Unlocked) {
            return ImportAnalyzeOutcome.Locked
        }
        return try {
            val parseOutcome = withContext(ioDispatcher) {
                currentCoroutineContext().ensureActive()
                onProgress(ImportProgress(ImportStage.PARSING, 0, 1))
                parseStreamWithDetection(streamOpener, formatOverride, options)
            }
            handleStreamParseOutcome(parseOutcome, formatOverride, options, onProgress)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            ImportAnalyzeOutcome.Failure(ImportError.UNKNOWN, isIoError = true)
        } catch (_: Exception) {
            ImportAnalyzeOutcome.Failure(ImportError.UNKNOWN, isIoError = false)
        }
    }

    suspend fun analyzeGenericCsv(
        table: CsvTable,
        mapping: GenericCsvMapping,
        options: ImportOptions = ImportOptions(),
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportAnalyzeOutcome {
        if (lockManager.state.value !is LockState.Unlocked) {
            return ImportAnalyzeOutcome.Locked
        }
        val parseOutcome = withContext(defaultDispatcher) {
            currentCoroutineContext().ensureActive()
            onProgress(ImportProgress(ImportStage.PARSING, 0, 1))
            genericCsvMapper.mapTable(table, mapping, options.importTotp)
        }
        return when (parseOutcome) {
            is ParserOutcome.Failure -> ImportAnalyzeOutcome.Failure(parseOutcome.error)
            is ParserOutcome.Success -> buildAnalyzeReadyOutcome(parseOutcome.result, table, options, onProgress)
        }
    }

    suspend fun analyzeMigrationText(
        rawText: String,
        options: ImportOptions = ImportOptions(),
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportAnalyzeOutcome {
        if (lockManager.state.value !is LockState.Unlocked) {
            return ImportAnalyzeOutcome.Locked
        }
        val parsed = withContext(defaultDispatcher) {
            currentCoroutineContext().ensureActive()
            onProgress(ImportProgress(ImportStage.PARSING, 0, 1))
            GoogleMigrationParser.parseText(rawText)
        }
        return when (parsed) {
            is ParserOutcome.Failure -> ImportAnalyzeOutcome.Failure(parsed.error)
            is ParserOutcome.Success -> buildAnalyzeReadyOutcome(parsed.result, null, options, onProgress)
        }
    }

    suspend fun rebuildPreview(
        session: ImportSession,
        options: ImportOptions,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportAnalyzeOutcome {
        if (lockManager.state.value !is LockState.Unlocked) {
            return ImportAnalyzeOutcome.Locked
        }
        val parseResult = session.parseResult ?: return ImportAnalyzeOutcome.Failure(ImportError.EMPTY)
        return buildAnalyzeReadyOutcome(parseResult, session.csvTable, options, onProgress)
    }

    @Suppress("TooGenericExceptionCaught")
    suspend fun executeImport(
        session: ImportSession,
        options: ImportOptions,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportServiceResult<ImportResultSummary> {
        if (lockManager.state.value !is LockState.Unlocked) {
            session.clear()
            return ImportServiceResult.Locked
        }
        val parseResult = session.parseResult ?: return ImportServiceResult.Failure(ImportError.EMPTY)

        val hmacKey = ByteArray(HMAC_KEY_BYTES)
        SecureRandom().nextBytes(hmacKey)
        return try {
            val entries = ImportPlanLogic.filterImportableCandidates(parseResult.entries, options)
            if (entries.isEmpty()) {
                return ImportServiceResult.Success(emptySummary(parseResult))
            }
            withContext(defaultDispatcher) {
                commitInTransaction(parseResult, entries, options, hmacKey, onProgress)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (abort: ImportAbortException) {
            abort.result
        } catch (_: Exception) {
            ImportServiceResult.Failure(ImportError.UNKNOWN)
        } finally {
            Arrays.fill(hmacKey, 0.toByte())
            session.clear()
        }
    }

    private fun emptySummary(parseResult: ParseResult): ImportResultSummary = ImportResultSummary(
        importedByType = emptyMap(),
        skippedDuplicates = 0,
        skippedByReason = parseResult.skippedCounts,
        totpAttached = 0,
        totpCreated = 0,
        foldersCreated = 0,
        foldersOverflowCount = 0,
        warningCounts = parseResult.warnings.associate { it.reason to it.count },
        missingBatchNotices = parseResult.missingBatchNotices,
    )

    private fun parseStreamWithDetection(
        streamOpener: () -> InputStream,
        formatOverride: ImportFormat?,
        options: ImportOptions,
    ): InternalParseStep {
        val resolvedFormat = formatOverride ?: when (val detected = ImportFormatDetector.detect(streamOpener)) {
            is FormatDetectionOutcome.Failure -> return InternalParseStep.Failed(detected.error)
            is FormatDetectionOutcome.Detected -> {
                if (detected.format == ImportFormat.GENERIC_CSV && detected.csvTable != null) {
                    return InternalParseStep.NeedsMapping(detected.csvTable)
                }
                detected.format
            }
        }

        if (resolvedFormat == ImportFormat.GENERIC_CSV) {
            return when (val csv = streamOpener().use { CsvParser.parseStream(it) }) {
                is CsvParseOutcome.Failure -> InternalParseStep.Failed(csv.error)
                is CsvParseOutcome.Success -> InternalParseStep.NeedsMapping(csv.table)
            }
        }

        val outcome = streamOpener().use { stream -> runParserForFormat(resolvedFormat, stream, options) }
        return when (outcome) {
            is ParserOutcome.Failure -> InternalParseStep.Failed(outcome.error)
            is ParserOutcome.Success -> InternalParseStep.Parsed(outcome.result, null)
        }
    }

    private fun runParserForFormat(
        format: ImportFormat,
        stream: InputStream,
        options: ImportOptions,
    ): ParserOutcome {
        return when (format) {
            ImportFormat.BITWARDEN_JSON -> bitwardenJsonParser.parse(stream)
            ImportFormat.BITWARDEN_CSV -> bitwardenCsvParser.parse(stream)
            ImportFormat.CHROME_CSV -> BrowserCsvParser.parseChrome(stream)
            ImportFormat.FIREFOX_CSV -> BrowserCsvParser.parseFirefox(stream)
            ImportFormat.KEEPASS_XML -> keePassXmlParser.parse(stream, options.includeRecycleBin)
            ImportFormat.KEEPASSXC_CSV -> keePassXcCsvParser.parse(stream, options.includeRecycleBin)
            ImportFormat.GOOGLE_MIGRATION -> GoogleMigrationParser.parseStream(stream)
            ImportFormat.GENERIC_CSV -> ParserOutcome.Failure(ImportError.UNSUPPORTED_FORMAT)
        }
    }

    private suspend fun handleStreamParseOutcome(
        step: InternalParseStep,
        formatOverride: ImportFormat?,
        options: ImportOptions,
        onProgress: (ImportProgress) -> Unit,
    ): ImportAnalyzeOutcome {
        return when (step) {
            is InternalParseStep.Failed -> ImportAnalyzeOutcome.Failure(step.error)
            is InternalParseStep.NeedsMapping -> buildMappingOutcome(step.csvTable)
            is InternalParseStep.Parsed -> {
                if (formatOverride == ImportFormat.GENERIC_CSV && step.csvTable != null) {
                    buildMappingOutcome(step.csvTable)
                } else {
                    buildAnalyzeReadyOutcome(step.result, step.csvTable, options, onProgress)
                }
            }
        }
    }

    private fun buildMappingOutcome(table: CsvTable): ImportAnalyzeOutcome.NeedsColumnMapping {
        val suggested = genericCsvMapper.suggestInitialMapping(table.normalizedHeaders)
        val samples = genericCsvMapper.buildMaskedSampleRows(table, suggested)
        return ImportAnalyzeOutcome.NeedsColumnMapping(table, suggested, samples)
    }

    private suspend fun buildAnalyzeReadyOutcome(
        parseResult: ParseResult,
        csvTable: CsvTable?,
        options: ImportOptions,
        onProgress: (ImportProgress) -> Unit,
    ): ImportAnalyzeOutcome {
        val hmacKey = ByteArray(HMAC_KEY_BYTES)
        SecureRandom().nextBytes(hmacKey)
        return try {
            val previewOutcome = withContext(defaultDispatcher) {
                computePreview(parseResult, options, hmacKey, onProgress)
            }
            when (previewOutcome) {
                is ImportServiceResult.Locked -> ImportAnalyzeOutcome.Locked
                is ImportServiceResult.Cancelled -> ImportAnalyzeOutcome.Cancelled
                is ImportServiceResult.Failure -> ImportAnalyzeOutcome.Failure(previewOutcome.error)
                is ImportServiceResult.Success -> ImportAnalyzeOutcome.Ready(
                    ImportSession(
                        format = parseResult.format,
                        parseResult = parseResult,
                        csvTable = csvTable,
                        preview = previewOutcome.data,
                    ),
                )
            }
        } finally {
            Arrays.fill(hmacKey, 0.toByte())
        }
    }

    private suspend fun computePreview(
        parseResult: ParseResult,
        options: ImportOptions,
        hmacKey: ByteArray,
        onProgress: (ImportProgress) -> Unit,
    ): ImportServiceResult<ImportPreview> {
        val scan = scanExistingVaultState(hmacKey, onProgress)
        if (scan is VaultScanOutcome.Locked) return ImportServiceResult.Locked
        if (scan !is VaultScanOutcome.Ready) return ImportServiceResult.Failure(ImportError.UNKNOWN)

        val preview = ImportPlanLogic.buildPreview(parseResult, options, hmacKey, scan.data)
        return ImportServiceResult.Success(preview)
    }

    private suspend fun commitInTransaction(
        parseResult: ParseResult,
        entries: List<ImportCandidate>,
        options: ImportOptions,
        hmacKey: ByteArray,
        onProgress: (ImportProgress) -> Unit,
    ): ImportServiceResult<ImportResultSummary> {
        return transactionRunner.inTransaction {
            val scan = scanExistingVaultState(hmacKey, onProgress)
            if (scan is VaultScanOutcome.Locked) abortWith(ImportServiceResult.Locked)
            if (scan !is VaultScanOutcome.Ready) abortWith(ImportServiceResult.Failure(ImportError.UNKNOWN))

            val state = WriteTransactionState(scan.data, options, hmacKey)
            val total = entries.size
            for ((index, candidate) in entries.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (index % ImportLimits.DUPE_CHECK_BATCH_SIZE == 0) {
                    ensureUnlockedOrAbort()
                    onProgress(ImportProgress(ImportStage.WRITING, index, total))
                }
                writeSingleCandidate(candidate, state)
            }

            onProgress(ImportProgress(ImportStage.WRITING, total, total))
            val warningCounts = parseResult.warnings.associate { it.reason to it.count }
            val skippedByReason = LinkedHashMap(parseResult.skippedCounts).apply {
                if (state.skippedDuplicates > 0) {
                    put(ImportSkipReason.DUPLICATE, state.skippedDuplicates)
                }
            }
            ImportServiceResult.Success(
                ImportResultSummary(
                    importedByType = state.importedByType,
                    skippedDuplicates = state.skippedDuplicates,
                    skippedByReason = skippedByReason,
                    totpAttached = state.totpAttached,
                    totpCreated = state.totpCreated,
                    foldersCreated = state.foldersCreated,
                    foldersOverflowCount = state.overflowFolderNames.size,
                    warningCounts = warningCounts,
                    missingBatchNotices = parseResult.missingBatchNotices,
                ),
            )
        }
    }

    private suspend fun writeSingleCandidate(
        candidate: ImportCandidate,
        state: WriteTransactionState,
    ) {
        val plan = ImportPlanLogic.classifyCandidate(
            candidate = candidate,
            options = state.options,
            hmacKey = state.hmacKey,
            seenDigests = state.seenDigests,
            seenTotpKeys = state.seenTotpKeys,
            loginIndex = state.snapshot.loginMatches,
            attachmentCounts = state.attachmentCounts,
        )
        if (plan.isDuplicate) {
            state.skippedDuplicates++
            return
        }

        val attachId = plan.attachTargetId
        if (attachId != null) {
            attachTotpToExistingEntry(attachId, candidate.payload as LoginPayload)
            state.attachmentCounts[attachId] = (state.attachmentCounts[attachId] ?: 0) + 1
            state.totpAttached++
            return
        }

        val folderId = resolveOrCreateFolderId(candidate.folderName, state)
        val createdId = unwrapVaultResult(
            vaultRepository.createEntry(
                type = candidate.type,
                title = candidate.title,
                payload = candidate.payload,
                folderId = folderId,
            ),
        )
        if (state.options.importFavorites && candidate.isFavorite) {
            unwrapVaultResult(vaultRepository.setFavorite(createdId, true))
        }
        if ((candidate.payload as? LoginPayload)?.totpSecret != null &&
            candidate.originFormat == ImportFormat.GOOGLE_MIGRATION
        ) {
            state.totpCreated++
        }
        state.importedByType[candidate.type] = (state.importedByType[candidate.type] ?: 0) + 1
    }

    private suspend fun resolveOrCreateFolderId(
        folderName: String?,
        state: WriteTransactionState,
    ): Long? {
        if (!state.options.createFolders || folderName == null) return null
        val key = folderName.lowercase(Locale.ROOT)
        state.folderMap[key]?.let { return it }
        if (key in state.overflowFolderNames) return null
        if (state.totalFolderCount >= FolderValidation.MAX_FOLDERS_PER_SCOPE) {
            state.overflowFolderNames.add(key)
            return null
        }
        val created = folderRepository.createFolder(
            scope = FolderScope.VAULT,
            name = folderName,
            iconKey = FolderIcons.DEFAULT_KEY,
            colorHex = FolderColors.DEFAULT_HEX,
        ).getOrNull()
        return if (created != null) {
            state.folderMap[key] = created.id
            state.totalFolderCount++
            state.foldersCreated++
            created.id
        } else {
            state.overflowFolderNames.add(key)
            null
        }
    }

    private suspend fun attachTotpToExistingEntry(
        entryId: Long,
        sourcePayload: LoginPayload,
    ) {
        val existing = unwrapVaultResult(vaultRepository.getEntry(entryId, markUsed = false))
        val existingPayload = existing.payload as? LoginPayload
            ?: abortWith(ImportServiceResult.Failure(ImportError.UNKNOWN))
        val updated = existing.copy(
            payload = existingPayload.copy(
                totpSecret = sourcePayload.totpSecret,
                totpConfig = sourcePayload.totpConfig,
                totpIssuer = sourcePayload.totpIssuer ?: existingPayload.totpIssuer,
            ),
        )
        unwrapVaultResult(vaultRepository.updateEntry(updated))
    }

    private fun ensureUnlockedOrAbort() {
        if (lockManager.state.value !is LockState.Unlocked) {
            abortWith(ImportServiceResult.Locked)
        }
    }

    private fun <T> unwrapVaultResult(result: VaultResult<T>): T = when (result) {
        is VaultResult.Success -> result.data
        is VaultResult.Locked -> abortWith(ImportServiceResult.Locked)
        is VaultResult.NotFound,
        is VaultResult.Failure,
        -> abortWith(ImportServiceResult.Failure(ImportError.UNKNOWN))
    }

    private fun abortWith(result: ImportServiceResult<Nothing>): Nothing {
        throw ImportAbortException(result)
    }

    private suspend fun scanExistingVaultState(
        hmacKey: ByteArray,
        onProgress: (ImportProgress) -> Unit,
    ): VaultScanOutcome {
        if (lockManager.state.value !is LockState.Unlocked) {
            return VaultScanOutcome.Locked
        }
        val summaries = when (val res = vaultRepository.observeSummaries().first()) {
            is VaultResult.Locked -> return VaultScanOutcome.Locked
            is VaultResult.NotFound,
            is VaultResult.Failure,
            -> return VaultScanOutcome.Failed
            is VaultResult.Success -> res.data
        }
        val existingFolders = folderRepository.observeFolders(FolderScope.VAULT).first()
        val acc = VaultScanAccumulator(summaries.size)
        var processed = 0
        for (chunk in summaries.chunked(ImportLimits.DUPE_CHECK_BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            if (lockManager.state.value !is LockState.Unlocked) return VaultScanOutcome.Locked
            onProgress(ImportProgress(ImportStage.CHECKING_DUPLICATES, processed, summaries.size))
            val chunkErr = scanEntryChunk(chunk, hmacKey, acc)
            if (chunkErr != null) return chunkErr
            processed += chunk.size
        }
        onProgress(ImportProgress(ImportStage.CHECKING_DUPLICATES, summaries.size, summaries.size))
        return VaultScanOutcome.Ready(
            VaultScanSnapshot(
                existingFolders = existingFolders,
                existingDigests = acc.digests,
                existingTotpDigests = acc.totpDigests,
                loginMatches = acc.loginMatches,
            ),
        )
    }

    private suspend fun scanEntryChunk(
        chunk: List<com.clipvault.app.features.vault.VaultEntrySummary>,
        hmacKey: ByteArray,
        acc: VaultScanAccumulator,
    ): VaultScanOutcome? {
        for (summary in chunk) {
            val got = vaultRepository.getEntry(summary.id, markUsed = false)
            if (got is VaultResult.Locked) return VaultScanOutcome.Locked
            if (got !is VaultResult.Success) return VaultScanOutcome.Failed
            val entry = got.data
            acc.digests.add(ImportPlanLogic.computeEntryDigest(hmacKey, entry.type, entry.title, entry.payload))
            (entry.payload as? LoginPayload)?.let { lp ->
                lp.totpSecret?.let { secret ->
                    acc.totpDigests.add(
                        ImportPlanLogic.computeTotpDigest(
                            hmacKey = hmacKey,
                            titleOrIssuer = lp.totpIssuer ?: entry.title,
                            username = lp.username.orEmpty(),
                            secret = secret,
                        ),
                    )
                }
                acc.loginMatches.add(
                    ExistingLoginMeta(
                        id = entry.id,
                        titleLower = entry.title.trim().lowercase(Locale.ROOT),
                        usernameLower = lp.username?.trim()?.lowercase(Locale.ROOT).orEmpty(),
                        hosts = lp.urls.mapNotNull { ImportNormalizer.extractHost(it) },
                        totpIssuerLower = lp.totpIssuer?.trim()?.lowercase(Locale.ROOT),
                        hasTotp = !lp.totpSecret.isNullOrBlank(),
                    ),
                )
            }
        }
        return null
    }

    private sealed interface InternalParseStep {
        data class Failed(val error: ImportError) : InternalParseStep
        data class NeedsMapping(val csvTable: CsvTable) : InternalParseStep
        data class Parsed(val result: ParseResult, val csvTable: CsvTable?) : InternalParseStep
    }

    private sealed interface VaultScanOutcome {
        data object Locked : VaultScanOutcome
        data object Failed : VaultScanOutcome
        data class Ready(val data: VaultScanSnapshot) : VaultScanOutcome
    }

    private class VaultScanAccumulator(initialCap: Int) {
        val digests = HashSet<String>(initialCap)
        val totpDigests = HashSet<String>()
        val loginMatches = mutableListOf<ExistingLoginMeta>()
    }

    private class WriteTransactionState(
        val snapshot: VaultScanSnapshot,
        val options: ImportOptions,
        val hmacKey: ByteArray,
    ) {
        val folderMap = LinkedHashMap<String, Long>().apply {
            for (folder in snapshot.existingFolders) {
                putIfAbsent(folder.name.trim().lowercase(Locale.ROOT), folder.id)
            }
        }
        var totalFolderCount = snapshot.existingFolders.size
        var foldersCreated = 0
        val overflowFolderNames = linkedSetOf<String>()
        val seenDigests = snapshot.existingDigests.toMutableSet()
        val seenTotpKeys = snapshot.existingTotpDigests.toMutableSet()
        val attachmentCounts = linkedMapOf<Long, Int>()
        val importedByType = linkedMapOf<VaultEntryType, Int>()
        var skippedDuplicates = 0
        var totpAttached = 0
        var totpCreated = 0
    }

    private class ImportAbortException(val result: ImportServiceResult<Nothing>) : RuntimeException()

    companion object {
        private const val HMAC_KEY_BYTES = 32
    }
}

internal class VaultScanSnapshot(
    val existingFolders: List<Folder>,
    val existingDigests: Set<String>,
    val existingTotpDigests: Set<String>,
    val loginMatches: List<ExistingLoginMeta>,
)

internal class ExistingLoginMeta(
    val id: Long,
    val titleLower: String,
    val usernameLower: String,
    val hosts: List<String>,
    val totpIssuerLower: String?,
    val hasTotp: Boolean,
)

internal class CandidatePlan(
    val isDuplicate: Boolean,
    val attachTargetId: Long? = null,
)

internal class FolderPlanSummary(
    val foldersToCreate: Map<String, Int>,
    val reusedCount: Int,
    val overflowCount: Int,
)

internal object ImportPlanLogic {

    fun filterImportableCandidates(
        entries: List<ImportCandidate>,
        options: ImportOptions,
    ): List<ImportCandidate> {
        if (options.importTotp) return entries
        return entries.mapNotNull { candidate ->
            val login = candidate.payload as? LoginPayload
            when {
                login != null && candidate.originFormat == ImportFormat.GOOGLE_MIGRATION -> null
                login != null && login.totpSecret != null -> candidate.copy(
                    payload = login.copy(totpSecret = null, totpConfig = null, totpIssuer = null),
                )
                else -> candidate
            }
        }
    }

    suspend fun buildPreview(
        parseResult: ParseResult,
        options: ImportOptions,
        hmacKey: ByteArray,
        snapshot: VaultScanSnapshot,
    ): ImportPreview {
        val filtered = filterImportableCandidates(parseResult.entries, options)
        val seenDigests = snapshot.existingDigests.toMutableSet()
        val seenTotpKeys = snapshot.existingTotpDigests.toMutableSet()
        val attachmentCounts = linkedMapOf<Long, Int>()

        var duplicateCount = 0
        var totpCount = 0
        var totpAttachCount = 0
        var totpCreateNewCount = 0
        val countsByType = linkedMapOf<VaultEntryType, Int>()
        val sampleEntries = mutableListOf<PreviewEntrySummary>()
        val folderEntryCounts = linkedMapOf<String, Int>()

        for (candidate in filtered) {
            currentCoroutineContext().ensureActive()
            val plan = classifyCandidate(
                candidate = candidate,
                options = options,
                hmacKey = hmacKey,
                seenDigests = seenDigests,
                seenTotpKeys = seenTotpKeys,
                loginIndex = snapshot.loginMatches,
                attachmentCounts = attachmentCounts,
            )
            when {
                plan.isDuplicate -> duplicateCount++
                plan.attachTargetId != null -> {
                    if ((candidate.payload as? LoginPayload)?.totpSecret != null) totpCount++
                    totpAttachCount++
                    attachmentCounts[plan.attachTargetId] = (attachmentCounts[plan.attachTargetId] ?: 0) + 1
                }
                else -> {
                    val hasTotp = (candidate.payload as? LoginPayload)?.totpSecret != null
                    if (hasTotp) totpCount++
                    if (hasTotp && candidate.originFormat == ImportFormat.GOOGLE_MIGRATION) {
                        totpCreateNewCount++
                    }
                    countsByType[candidate.type] = (countsByType[candidate.type] ?: 0) + 1
                    if (sampleEntries.size < ImportLimits.MAX_PREVIEW_TITLES) {
                        sampleEntries.add(PreviewEntrySummary(candidate.title, candidate.type))
                    }
                    candidate.folderName?.let { name ->
                        folderEntryCounts[name] = (folderEntryCounts[name] ?: 0) + 1
                    }
                }
            }
        }

        val folderPlan = computeFolderPlan(folderEntryCounts, snapshot.existingFolders, options.createFolders)
        return ImportPreview(
            format = parseResult.format,
            totalParsed = parseResult.entries.size,
            countsByType = countsByType,
            duplicateCount = duplicateCount,
            skippedCounts = parseResult.skippedCounts,
            warningCounts = parseResult.warnings.associate { it.reason to it.count },
            missingBatchNotices = parseResult.missingBatchNotices,
            foldersToCreate = folderPlan.foldersToCreate,
            existingFolderReusedCount = folderPlan.reusedCount,
            folderCapOverflowCount = folderPlan.overflowCount,
            totpCount = totpCount,
            totpAttachCount = totpAttachCount,
            totpCreateNewCount = totpCreateNewCount,
            sampleEntries = sampleEntries,
            totalImportableCount = countsByType.values.sum() + totpAttachCount,
        )
    }

    fun classifyCandidate(
        candidate: ImportCandidate,
        options: ImportOptions,
        hmacKey: ByteArray,
        seenDigests: MutableSet<String>,
        seenTotpKeys: MutableSet<String>,
        loginIndex: List<ExistingLoginMeta>,
        attachmentCounts: Map<Long, Int>,
    ): CandidatePlan {
        val digest = computeEntryDigest(hmacKey, candidate.type, candidate.title, candidate.payload)
        val login = candidate.payload as? LoginPayload

        if (candidate.originFormat == ImportFormat.GOOGLE_MIGRATION && login?.totpSecret != null) {
            return classifyMigrationCandidate(
                candidate = candidate,
                login = login,
                digest = digest,
                options = options,
                hmacKey = hmacKey,
                seenDigests = seenDigests,
                seenTotpKeys = seenTotpKeys,
                loginIndex = loginIndex,
                attachmentCounts = attachmentCounts,
            )
        }

        if (options.duplicatesPolicy == DuplicatesPolicy.SKIP && digest in seenDigests) {
            return CandidatePlan(isDuplicate = true)
        }
        seenDigests.add(digest)
        login?.totpSecret?.let { secret ->
            seenTotpKeys.add(
                computeTotpDigest(hmacKey, login.totpIssuer ?: candidate.title, login.username.orEmpty(), secret),
            )
        }
        return CandidatePlan(isDuplicate = false)
    }

    @Suppress("LongParameterList")
    private fun classifyMigrationCandidate(
        candidate: ImportCandidate,
        login: LoginPayload,
        digest: String,
        options: ImportOptions,
        hmacKey: ByteArray,
        seenDigests: MutableSet<String>,
        seenTotpKeys: MutableSet<String>,
        loginIndex: List<ExistingLoginMeta>,
        attachmentCounts: Map<Long, Int>,
    ): CandidatePlan {
        val totpSecret = login.totpSecret.orEmpty()
        val totpDigest = computeTotpDigest(
            hmacKey = hmacKey,
            titleOrIssuer = login.totpIssuer ?: candidate.title,
            username = login.username.orEmpty(),
            secret = totpSecret,
        )
        if (options.duplicatesPolicy == DuplicatesPolicy.SKIP && totpDigest in seenTotpKeys) {
            return CandidatePlan(isDuplicate = true)
        }
        seenTotpKeys.add(totpDigest)
        seenDigests.add(digest)

        val matchedId = if (options.alwaysCreateTotpEntries) {
            null
        } else {
            findSingleAttachableLoginId(candidate, login, loginIndex, attachmentCounts)
        }
        return CandidatePlan(isDuplicate = false, attachTargetId = matchedId)
    }

    private fun findSingleAttachableLoginId(
        candidate: ImportCandidate,
        payload: LoginPayload,
        loginIndex: List<ExistingLoginMeta>,
        attachmentCounts: Map<Long, Int>,
    ): Long? {
        val needle = (payload.totpIssuer ?: candidate.title).trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return null
        val candUser = payload.username?.trim()?.lowercase(Locale.ROOT).orEmpty()

        val matches = loginIndex.filter { meta ->
            val userOk = if (candUser.isNotEmpty()) {
                meta.usernameLower == candUser
            } else {
                meta.usernameLower.isEmpty()
            }
            userOk && serviceMatches(meta, needle)
        }

        if (matches.size != 1) return null
        val match = matches.first()
        val alreadyAttachedInBatch = (attachmentCounts[match.id] ?: 0) > 0
        return if (!match.hasTotp && !alreadyAttachedInBatch) match.id else null
    }

    private fun serviceMatches(meta: ExistingLoginMeta, needle: String): Boolean {
        if (meta.titleLower == needle || meta.totpIssuerLower == needle) return true
        return meta.hosts.any { host ->
            if (host == needle) return@any true
            val parts = host.split('.')
            parts.size >= 2 && parts.dropLast(1).any { it == needle }
        }
    }

    private fun computeFolderPlan(
        folderEntryCounts: Map<String, Int>,
        existingFolders: List<Folder>,
        createFolders: Boolean,
    ): FolderPlanSummary {
        if (!createFolders || folderEntryCounts.isEmpty()) {
            return FolderPlanSummary(emptyMap(), 0, 0)
        }
        val existingNamesLower = existingFolders.map { it.name.trim().lowercase(Locale.ROOT) }.toSet()
        var availableSlots = (FolderValidation.MAX_FOLDERS_PER_SCOPE - existingFolders.size).coerceAtLeast(0)
        val foldersToCreate = linkedMapOf<String, Int>()
        var reusedCount = 0
        var overflowCount = 0

        for ((name, count) in folderEntryCounts) {
            val lower = name.lowercase(Locale.ROOT)
            when {
                lower in existingNamesLower -> reusedCount++
                availableSlots > 0 -> {
                    foldersToCreate[name] = count
                    availableSlots--
                }
                else -> overflowCount++
            }
        }
        return FolderPlanSummary(foldersToCreate, reusedCount, overflowCount)
    }

    fun computeEntryDigest(
        hmacKey: ByteArray,
        type: VaultEntryType,
        title: String,
        payload: VaultPayload,
    ): String {
        val normTitle = title.trim().lowercase(Locale.ROOT)
        val canonical = when (payload) {
            is LoginPayload -> {
                val user = payload.username?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val firstHostOrUrl = payload.urls.firstOrNull()?.let {
                    ImportNormalizer.extractHost(it) ?: it.trim().lowercase(Locale.ROOT)
                }.orEmpty()
                val firstApp = payload.linkedApps.firstOrNull().orEmpty()
                "${type.name}\u0000$normTitle\u0000$user\u0000$firstHostOrUrl\u0000$firstApp\u0000" +
                    payload.password.orEmpty()
            }
            is SecureNotePayload -> "${type.name}\u0000$normTitle\u0000${payload.body}"
            is CardPayload -> {
                val holder = payload.cardholder?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val num = payload.number.orEmpty().filter { it.isDigit() }
                "${type.name}\u0000$normTitle\u0000$holder\u0000$num\u0000" +
                    "${payload.expiryMonth}\u0000${payload.expiryYear}"
            }
            is IdentityPayload -> {
                val idNum = payload.idNumber.orEmpty().trim()
                val fullName = payload.fullName.orEmpty().trim().lowercase(Locale.ROOT)
                val dob = payload.dateOfBirth.orEmpty().trim()
                "${type.name}\u0000$normTitle\u0000$idNum\u0000$fullName\u0000$dob"
            }
            is WifiPayload -> {
                "${type.name}\u0000$normTitle\u0000${payload.ssid}\u0000" +
                    "${payload.password.orEmpty()}\u0000${payload.security.name}"
            }
        }
        return hmacSha256Hex(hmacKey, canonical)
    }

    fun computeTotpDigest(
        hmacKey: ByteArray,
        titleOrIssuer: String,
        username: String,
        secret: String,
    ): String {
        val canonical = "TOTP\u0000${titleOrIssuer.trim().lowercase(Locale.ROOT)}\u0000" +
            "${username.trim().lowercase(Locale.ROOT)}\u0000${secret.trim()}"
        return hmacSha256Hex(hmacKey, canonical)
    }

    private fun hmacSha256Hex(key: ByteArray, text: String): String {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            val digest = mac.doFinal(bytes)
            try {
                digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
            } finally {
                Arrays.fill(digest, 0.toByte())
            }
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
    }
}

