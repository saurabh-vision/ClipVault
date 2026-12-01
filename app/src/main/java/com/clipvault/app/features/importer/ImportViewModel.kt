package com.clipvault.app.features.importer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.ImportPreferences
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Non-secret metadata queried from a document URI before parsing.
 */
data class SelectedDocumentMeta(
    val displayName: String? = null,
    val sizeBytes: Long? = null,
    val supportsDelete: Boolean = false,
)

/**
 * Abstraction over Android SAF / ContentResolver document access so ViewModels remain JVM-testable.
 */
interface ImportDocumentClient {
    fun readMetadata(uriString: String): SelectedDocumentMeta
    fun openInputStream(uriString: String): InputStream
    fun deleteDocument(uriString: String): Boolean
}

@Singleton
class AndroidImportDocumentClient @Inject constructor(
    @ApplicationContext private val context: Context,
) : ImportDocumentClient {

    override fun readMetadata(uriString: String): SelectedDocumentMeta {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)
            return SelectedDocumentMeta(
                displayName = file?.name,
                sizeBytes = file?.takeIf { it.exists() }?.length(),
                supportsDelete = false,
            )
        }
        val resolver = context.contentResolver
        var displayName: String? = null
        var sizeBytes: Long? = null
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        var supportsDelete = false
        if (DocumentsContract.isDocumentUri(context, uri)) {
            runCatching {
                resolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                        if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) {
                            val flags = cursor.getInt(flagsIdx)
                            supportsDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                        }
                    }
                }
            }
        }
        return SelectedDocumentMeta(
            displayName = displayName,
            sizeBytes = sizeBytes,
            supportsDelete = supportsDelete,
        )
    }

    override fun openInputStream(uriString: String): InputStream {
        val uri = Uri.parse(uriString)
        return context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected document")
    }

    override fun deleteDocument(uriString: String): Boolean {
        return runCatching {
            val uri = Uri.parse(uriString)
            DocumentsContract.isDocumentUri(context, uri) &&
                DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
    }
}

enum class ImportBanner {
    CLIPBOARD_EMPTY,
    CLIPBOARD_PASTED,
    IMPORT_CANCELLED,
    PROCESS_DEATH_RESET,
    NO_COLUMNS_MAPPED,
}

enum class DeleteFileStatus {
    NONE,
    DELETED,
    UNSUPPORTED_OR_FAILED,
}

data class ImportUiState(
    val step: ImportStep = ImportStep.CHOOSE_SOURCE,
    val selectedSource: ImportSource? = null,
    val formatOverride: ImportFormat? = null,
    val selectedFileName: String? = null,
    val hasSelectedDocument: Boolean = false,
    val canDeleteOriginalFile: Boolean = false,
    val isAnalyzing: Boolean = false,
    val migrationTextInput: String = "",
    val showMigrationText: Boolean = false,
    val csvHeaders: List<String> = emptyList(),
    val csvMapping: GenericCsvMapping = GenericCsvMapping(),
    val maskedSampleRows: List<List<String>> = emptyList(),
    val options: ImportOptions = ImportOptions(),
    val preview: ImportPreview? = null,
    val progress: ImportProgress? = null,
    val isImporting: Boolean = false,
    val showCancelConfirmDialog: Boolean = false,
    val showDeleteFileConfirmDialog: Boolean = false,
    val deleteFileStatus: DeleteFileStatus = DeleteFileStatus.NONE,
    val resultSummary: ImportResultSummary? = null,
    val error: ImportError? = null,
    val isIoError: Boolean = false,
    val messageBanner: ImportBanner? = null,
) {
    override fun toString(): String =
        "ImportUiState(step=$step, source=$selectedSource, hasFile=$hasSelectedDocument, " +
            "migrationLen=${migrationTextInput.length}, isImporting=$isImporting)"
}

/**
 * Coordinates the 6-step offline import wizard while keeping all decrypted entries, file URIs,
 * CSV tables, and pasted migration payloads strictly in transient memory.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class ImportViewModel @Inject constructor(
    private val importService: ImportService,
    private val importPreferences: ImportPreferences,
    private val documentClient: ImportDocumentClient,
    private val clipboardHelper: ClipboardHelper,
    private val lockManager: LockManager,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    private var activeSession: ImportSession? = null
    private var activeCsvTable: CsvTable? = null
    private var activeDocumentUri: String? = null
    private var activeJob: Job? = null

    init {
        if (savedStateHandle.get<Boolean>(KEY_HAD_ACTIVE_SESSION) == true) {
            savedStateHandle[KEY_HAD_ACTIVE_SESSION] = false
            _uiState.update { it.copy(messageBanner = ImportBanner.PROCESS_DEATH_RESET) }
        }
        viewModelScope.launch {
            val defaults = importPreferences.defaults.first()
            _uiState.update { state ->
                state.copy(
                    options = state.options.copy(
                        duplicatesPolicy = defaults.duplicatesPolicy,
                        createFolders = defaults.createFolders,
                        includeRecycleBin = defaults.includeRecycleBin,
                    ),
                )
            }
        }
        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state !is LockState.Unlocked) {
                    wipeEphemeralState()
                }
            }
        }
    }

    fun selectSource(source: ImportSource) {
        activeSession?.clear()
        activeSession = null
        activeCsvTable = null
        activeDocumentUri = null
        val defaultOverride = if (source == ImportSource.GENERIC_CSV) ImportFormat.GENERIC_CSV else null
        _uiState.update {
            it.copy(
                step = ImportStep.PROVIDE_INPUT,
                selectedSource = source,
                formatOverride = defaultOverride,
                selectedFileName = null,
                hasSelectedDocument = false,
                canDeleteOriginalFile = false,
                migrationTextInput = "",
                showMigrationText = false,
                preview = null,
                error = null,
                isIoError = false,
                messageBanner = null,
            )
        }
    }

    fun onFormatOverrideChanged(format: ImportFormat?) {
        _uiState.update { it.copy(formatOverride = format, error = null, isIoError = false) }
        val docUri = activeDocumentUri
        if (docUri != null && _uiState.value.step != ImportStep.CHOOSE_SOURCE) {
            analyzeSelectedUri(docUri)
        }
    }

    fun onSafUriSelected(uri: Uri) {
        onDocumentUriStringSelected(uri.toString())
    }

    @VisibleForTesting
    fun onDocumentUriStringSelected(uriString: String) {
        activeDocumentUri = uriString
        savedStateHandle[KEY_HAD_ACTIVE_SESSION] = true
        analyzeSelectedUri(uriString)
    }

    fun onMigrationTextChanged(value: String) {
        _uiState.update { it.copy(migrationTextInput = value, error = null, messageBanner = null) }
    }

    fun toggleShowMigrationText() {
        _uiState.update { it.copy(showMigrationText = !it.showMigrationText) }
    }

    fun pasteMigrationFromClipboard() {
        val pasted = clipboardHelper.readPrimaryClipText()?.trim().orEmpty()
        if (pasted.isEmpty()) {
            _uiState.update { it.copy(messageBanner = ImportBanner.CLIPBOARD_EMPTY) }
            return
        }
        _uiState.update {
            it.copy(
                migrationTextInput = pasted,
                error = null,
                messageBanner = ImportBanner.CLIPBOARD_PASTED,
            )
        }
    }

    fun analyzeMigrationInput() {
        val raw = _uiState.value.migrationTextInput
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzing = true, error = null, messageBanner = null) }
            val outcome = importService.analyzeMigrationText(
                rawText = raw,
                options = _uiState.value.options,
                onProgress = { progress -> _uiState.update { it.copy(progress = progress) } },
            )
            // Always clear transient secret text field input after parsing attempt succeeds or starts preview
            when (outcome) {
                is ImportAnalyzeOutcome.Ready -> {
                    activeSession?.clear()
                    activeSession = outcome.session
                    activeCsvTable = null
                    savedStateHandle[KEY_HAD_ACTIVE_SESSION] = true
                    _uiState.update {
                        it.copy(
                            isAnalyzing = false,
                            progress = null,
                            migrationTextInput = "",
                            showMigrationText = false,
                            preview = outcome.session.preview,
                            step = ImportStep.PREVIEW,
                            error = null,
                        )
                    }
                }
                is ImportAnalyzeOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isAnalyzing = false,
                            progress = null,
                            error = outcome.error,
                            isIoError = outcome.isIoError,
                        )
                    }
                }
                is ImportAnalyzeOutcome.Locked -> wipeEphemeralState()
                is ImportAnalyzeOutcome.Cancelled, is ImportAnalyzeOutcome.NeedsColumnMapping -> {
                    _uiState.update { it.copy(isAnalyzing = false, progress = null) }
                }
            }
        }
    }

    fun updateColumnMapping(columnIndex: Int, target: GenericFieldTarget) {
        val table = activeCsvTable ?: return
        val currentMap = _uiState.value.csvMapping.columnToTarget.toMutableMap()
        if (target == GenericFieldTarget.IGNORE) {
            currentMap.remove(columnIndex)
        } else {
            currentMap[columnIndex] = target
        }
        val nextMapping = GenericCsvMapping(currentMap)
        val maskedSamples = importService.buildMaskedSamples(table, nextMapping)
        _uiState.update {
            it.copy(
                csvMapping = nextMapping,
                maskedSampleRows = maskedSamples,
                messageBanner = null,
            )
        }
    }

    fun confirmColumnMapping() {
        val table = activeCsvTable ?: return
        val mapping = _uiState.value.csvMapping
        val hasMappedContent = mapping.columnToTarget.values.any { target ->
            target in setOf(
                GenericFieldTarget.TITLE,
                GenericFieldTarget.USERNAME,
                GenericFieldTarget.PASSWORD,
                GenericFieldTarget.URL,
                GenericFieldTarget.NOTES,
                GenericFieldTarget.TOTP,
            )
        }
        if (!hasMappedContent) {
            _uiState.update { it.copy(messageBanner = ImportBanner.NO_COLUMNS_MAPPED) }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzing = true, error = null, messageBanner = null) }
            val outcome = importService.analyzeGenericCsv(
                table = table,
                mapping = mapping,
                options = _uiState.value.options,
                onProgress = { progress -> _uiState.update { it.copy(progress = progress) } },
            )
            applyAnalyzeOutcome(outcome)
        }
    }

    fun updateImportOptions(transform: (ImportOptions) -> ImportOptions) {
        val oldOptions = _uiState.value.options
        val newOptions = transform(oldOptions)
        if (newOptions == oldOptions) return

        _uiState.update { it.copy(options = newOptions) }
        viewModelScope.launch {
            if (newOptions.duplicatesPolicy != oldOptions.duplicatesPolicy) {
                importPreferences.setDuplicatesPolicy(newOptions.duplicatesPolicy)
            }
            if (newOptions.createFolders != oldOptions.createFolders) {
                importPreferences.setCreateFolders(newOptions.createFolders)
            }
            if (newOptions.includeRecycleBin != oldOptions.includeRecycleBin) {
                importPreferences.setIncludeRecycleBin(newOptions.includeRecycleBin)
            }
        }

        val docUri = activeDocumentUri
        if (newOptions.includeRecycleBin != oldOptions.includeRecycleBin && docUri != null) {
            analyzeSelectedUri(docUri)
            return
        }

        val session = activeSession ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val outcome = importService.rebuildPreview(
                session = session,
                options = newOptions,
                onProgress = { progress -> _uiState.update { it.copy(progress = progress) } },
            )
            applyAnalyzeOutcome(outcome)
        }
    }

    fun startImport() {
        val session = activeSession ?: return
        if (_uiState.value.isImporting) return

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    step = ImportStep.IMPORTING,
                    isImporting = true,
                    progress = ImportProgress(ImportStage.WRITING, 0, session.preview.totalImportableCount),
                    error = null,
                    messageBanner = null,
                )
            }
            try {
                val res = importService.executeImport(
                    session = session,
                    options = _uiState.value.options,
                    onProgress = { progress -> _uiState.update { st -> st.copy(progress = progress) } },
                )
                handleImportResult(res)
            } catch (_: CancellationException) {
                activeSession?.clear()
                activeSession = null
                activeCsvTable = null
                savedStateHandle[KEY_HAD_ACTIVE_SESSION] = false
                _uiState.update {
                    it.copy(
                        step = ImportStep.PROVIDE_INPUT,
                        isImporting = false,
                        progress = null,
                        preview = null,
                        showCancelConfirmDialog = false,
                        messageBanner = ImportBanner.IMPORT_CANCELLED,
                    )
                }
            }
        }
    }

    fun requestCancelImport() {
        if (_uiState.value.isImporting) {
            _uiState.update { it.copy(showCancelConfirmDialog = true) }
        } else if (_uiState.value.isAnalyzing) {
            activeJob?.cancel()
            _uiState.update {
                it.copy(
                    isAnalyzing = false,
                    progress = null,
                    messageBanner = ImportBanner.IMPORT_CANCELLED,
                )
            }
        }
    }

    fun dismissCancelImportDialog() {
        _uiState.update { it.copy(showCancelConfirmDialog = false) }
    }

    fun confirmCancelImport() {
        _uiState.update { it.copy(showCancelConfirmDialog = false) }
        activeJob?.cancel()
    }

    fun promptDeleteOriginalFile() {
        _uiState.update { it.copy(showDeleteFileConfirmDialog = true) }
    }

    fun dismissDeleteOriginalFileDialog() {
        _uiState.update { it.copy(showDeleteFileConfirmDialog = false) }
    }

    fun confirmDeleteOriginalFile() {
        val uri = activeDocumentUri ?: run {
            _uiState.update {
                it.copy(
                    showDeleteFileConfirmDialog = false,
                    deleteFileStatus = DeleteFileStatus.UNSUPPORTED_OR_FAILED,
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(showDeleteFileConfirmDialog = false) }
            val deleted = withContext(ioDispatcher) { documentClient.deleteDocument(uri) }
            if (deleted) {
                activeDocumentUri = null
            }
            val status = if (deleted) DeleteFileStatus.DELETED else DeleteFileStatus.UNSUPPORTED_OR_FAILED
            _uiState.update {
                it.copy(
                    canDeleteOriginalFile = !deleted && it.canDeleteOriginalFile,
                    deleteFileStatus = status,
                )
            }
        }
    }

    fun navigateBackStep(): Boolean {
        val current = _uiState.value
        return when (current.step) {
            ImportStep.IMPORTING -> {
                requestCancelImport()
                false
            }
            ImportStep.RESULT -> {
                wipeEphemeralState()
                true
            }
            ImportStep.PREVIEW -> {
                activeSession?.clear()
                activeSession = null
                val backToMapping = activeCsvTable != null
                _uiState.update {
                    it.copy(
                        step = if (backToMapping) ImportStep.MAP_COLUMNS else ImportStep.PROVIDE_INPUT,
                        preview = null,
                        error = null,
                    )
                }
                false
            }
            ImportStep.MAP_COLUMNS -> {
                activeCsvTable = null
                _uiState.update {
                    it.copy(
                        step = ImportStep.PROVIDE_INPUT,
                        csvHeaders = emptyList(),
                        csvMapping = GenericCsvMapping(),
                        maskedSampleRows = emptyList(),
                        error = null,
                    )
                }
                false
            }
            ImportStep.PROVIDE_INPUT -> {
                activeDocumentUri = null
                savedStateHandle[KEY_HAD_ACTIVE_SESSION] = false
                _uiState.update {
                    it.copy(
                        step = ImportStep.CHOOSE_SOURCE,
                        selectedSource = null,
                        formatOverride = null,
                        selectedFileName = null,
                        hasSelectedDocument = false,
                        canDeleteOriginalFile = false,
                        migrationTextInput = "",
                        showMigrationText = false,
                        error = null,
                        isIoError = false,
                        messageBanner = null,
                    )
                }
                false
            }
            ImportStep.CHOOSE_SOURCE -> {
                wipeEphemeralState()
                true
            }
        }
    }

    fun wipeEphemeralState() {
        activeJob?.cancel()
        activeJob = null
        activeSession?.clear()
        activeSession = null
        activeCsvTable = null
        activeDocumentUri = null
        savedStateHandle[KEY_HAD_ACTIVE_SESSION] = false
        val savedOptions = _uiState.value.options
        _uiState.value = ImportUiState(options = savedOptions)
    }

    fun dismissBanner() {
        _uiState.update { it.copy(messageBanner = null) }
    }

    override fun onCleared() {
        activeSession?.clear()
        activeSession = null
        activeCsvTable = null
        activeDocumentUri = null
        super.onCleared()
    }

    private fun analyzeSelectedUri(uriString: String) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzing = true,
                    error = null,
                    isIoError = false,
                    messageBanner = null,
                )
            }
            val meta = withContext(ioDispatcher) { documentClient.readMetadata(uriString) }
            val knownSize = meta.sizeBytes
            if (knownSize != null && knownSize > ImportLimits.MAX_FILE_BYTES) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        selectedFileName = meta.displayName,
                        hasSelectedDocument = true,
                        canDeleteOriginalFile = meta.supportsDelete,
                        error = ImportError.TOO_LARGE,
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    selectedFileName = meta.displayName,
                    hasSelectedDocument = true,
                    canDeleteOriginalFile = meta.supportsDelete,
                )
            }
            val outcome = importService.analyzeStream(
                streamOpener = { documentClient.openInputStream(uriString) },
                formatOverride = _uiState.value.formatOverride,
                options = _uiState.value.options,
                onProgress = { progress -> _uiState.update { st -> st.copy(progress = progress) } },
            )
            applyAnalyzeOutcome(outcome)
        }
    }

    private fun applyAnalyzeOutcome(outcome: ImportAnalyzeOutcome) {
        when (outcome) {
            is ImportAnalyzeOutcome.Ready -> {
                activeSession?.clear()
                activeSession = outcome.session
                savedStateHandle[KEY_HAD_ACTIVE_SESSION] = true
                _uiState.update {
                    it.copy(
                        step = ImportStep.PREVIEW,
                        isAnalyzing = false,
                        progress = null,
                        preview = outcome.session.preview,
                        error = null,
                        isIoError = false,
                    )
                }
            }
            is ImportAnalyzeOutcome.NeedsColumnMapping -> {
                activeSession?.clear()
                activeSession = null
                activeCsvTable = outcome.csvTable
                savedStateHandle[KEY_HAD_ACTIVE_SESSION] = true
                _uiState.update {
                    it.copy(
                        step = ImportStep.MAP_COLUMNS,
                        isAnalyzing = false,
                        progress = null,
                        csvHeaders = outcome.csvTable.rawHeaders,
                        csvMapping = outcome.suggestedMapping,
                        maskedSampleRows = outcome.maskedSampleRows,
                        error = null,
                        isIoError = false,
                    )
                }
            }
            is ImportAnalyzeOutcome.Failure -> {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        progress = null,
                        error = outcome.error,
                        isIoError = outcome.isIoError,
                    )
                }
            }
            is ImportAnalyzeOutcome.Locked -> wipeEphemeralState()
            is ImportAnalyzeOutcome.Cancelled -> {
                _uiState.update { it.copy(isAnalyzing = false, progress = null) }
            }
        }
    }

    private fun handleImportResult(result: ImportServiceResult<ImportResultSummary>) {
        activeSession?.clear()
        activeSession = null
        activeCsvTable = null
        savedStateHandle[KEY_HAD_ACTIVE_SESSION] = false
        when (result) {
            is ImportServiceResult.Success -> {
                _uiState.update {
                    it.copy(
                        step = ImportStep.RESULT,
                        isImporting = false,
                        progress = null,
                        preview = null,
                        resultSummary = result.data,
                        deleteFileStatus = DeleteFileStatus.NONE,
                        error = null,
                    )
                }
            }
            is ImportServiceResult.Locked -> wipeEphemeralState()
            is ImportServiceResult.Cancelled -> {
                _uiState.update {
                    it.copy(
                        step = ImportStep.PROVIDE_INPUT,
                        isImporting = false,
                        progress = null,
                        preview = null,
                        messageBanner = ImportBanner.IMPORT_CANCELLED,
                    )
                }
            }
            is ImportServiceResult.Failure -> {
                _uiState.update {
                    it.copy(
                        step = ImportStep.PROVIDE_INPUT,
                        isImporting = false,
                        progress = null,
                        preview = null,
                        error = result.error,
                        isIoError = result.isIoError,
                    )
                }
            }
        }
    }

    companion object {
        @VisibleForTesting
        const val KEY_HAD_ACTIVE_SESSION = "import_had_active_session"
    }
}
