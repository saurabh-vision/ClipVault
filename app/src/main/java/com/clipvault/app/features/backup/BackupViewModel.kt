package com.clipvault.app.features.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.data.local.BackupPreferences
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.PassphraseQualityHelper
import com.clipvault.app.security.PassphraseStrengthResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.util.Arrays
import javax.inject.Inject

enum class RestoreStep {
    PICK_FILE,
    ENTER_PASSPHRASE,
    PREVIEW,
    RESTORING,
    COMPLETED,
}

data class BackupExportUiState(
    val options: BackupExportOptions = BackupExportOptions(),
    val isVaultUnlocked: Boolean = false,
    val activeClipCount: Int = 0,
    val vaultEntryCount: Int = 0,
    val passphrase: String = "",
    val confirmPassphrase: String = "",
    val isPassphraseVisible: Boolean = false,
    val isConfirmVisible: Boolean = false,
    val isAcknowledged: Boolean = false,
    val strengthResult: PassphraseStrengthResult? = null,
    val isExporting: Boolean = false,
    val progress: BackupProgress? = null,
    val exportMetadata: BackupMetadata? = null,
    val errorMessage: String? = null,
    val showCancelDialog: Boolean = false,
) {
    val canExport: Boolean
        get() = (options.includeClips || options.includeVault || options.includeTemplates) &&
            passphrase.length >= BackupConstants.MIN_PASSPHRASE_LENGTH &&
            passphrase == confirmPassphrase &&
            isAcknowledged &&
            (!options.includeVault || isVaultUnlocked) &&
            !isExporting
}

data class BackupRestoreUiState(
    val step: RestoreStep = RestoreStep.PICK_FILE,
    val selectedFileUri: Uri? = null,
    val selectedFileName: String? = null,
    val selectedFileSize: Long = 0L,
    val passphrase: String = "",
    val isPassphraseVisible: Boolean = false,
    val isDeriving: Boolean = false,
    val preview: BackupPreview? = null,
    val mode: RestoreMode = RestoreMode.MERGE,
    val parts: RestoreParts = RestoreParts(),
    val isVaultUnlocked: Boolean = false,
    val activeClipCount: Int = 0,
    val vaultEntryCount: Int = 0,
    val showReplaceConfirmDialog: Boolean = false,
    val replaceConfirmInput: String = "",
    val progress: BackupProgress? = null,
    val summary: RestoreSummary? = null,
    val errorMessage: String? = null,
    val showCancelDialog: Boolean = false,
) {
    val canRestore: Boolean
        get() = (parts.includeClips || parts.includeVault || parts.includeTemplates) &&
            (!parts.includeVault || isVaultUnlocked) &&
            preview != null &&
            step == RestoreStep.PREVIEW
}

/**
 * ViewModel orchestrating backup export, validation preview, and merge/replace restoration.
 */
@HiltViewModel
@Suppress("TooManyFunctions")
class BackupViewModel @Inject constructor(
    private val backupService: BackupService,
    private val lockManager: LockManager,
    private val clipDao: ClipDao,
    private val vaultRepository: VaultRepository,
) : ViewModel() {

    private val _exportUiState = MutableStateFlow(BackupExportUiState())
    val exportUiState: StateFlow<BackupExportUiState> = _exportUiState.asStateFlow()

    private val _restoreUiState = MutableStateFlow(BackupRestoreUiState())
    val restoreUiState: StateFlow<BackupRestoreUiState> = _restoreUiState.asStateFlow()

    private var activeJob: Job? = null

    init {
        observeLockAndCounts()
    }

    private fun observeLockAndCounts() {
        viewModelScope.launch {
            lockManager.state.collect { lockState ->
                val unlocked = lockState is LockState.Unlocked
                _exportUiState.update { it.copy(isVaultUnlocked = unlocked) }
                _restoreUiState.update { it.copy(isVaultUnlocked = unlocked) }
            }
        }

        viewModelScope.launch {
            clipDao.observeCounts().collect { counts ->
                _exportUiState.update { it.copy(activeClipCount = counts.activeCount) }
                _restoreUiState.update { it.copy(activeClipCount = counts.activeCount) }
            }
        }

        viewModelScope.launch {
            val summariesRes = vaultRepository.observeSummaries().first()
            val count = (summariesRes as? VaultResult.Success)?.data?.size ?: 0
            _exportUiState.update { it.copy(vaultEntryCount = count) }
            _restoreUiState.update { it.copy(vaultEntryCount = count) }
        }
    }

    // --- Export Actions ---

    fun onExportOptionsChanged(options: BackupExportOptions) {
        _exportUiState.update { it.copy(options = options) }
    }

    fun onExportPassphraseChanged(newPassphrase: String) {
        val strength = if (newPassphrase.isNotEmpty()) {
            PassphraseQualityHelper.evaluate(newPassphrase.toCharArray())
        } else {
            null
        }
        _exportUiState.update {
            it.copy(
                passphrase = newPassphrase,
                strengthResult = strength,
                errorMessage = null,
            )
        }
    }

    fun onExportConfirmPassphraseChanged(newConfirm: String) {
        _exportUiState.update { it.copy(confirmPassphrase = newConfirm, errorMessage = null) }
    }

    fun toggleExportPassphraseVisibility() {
        _exportUiState.update { it.copy(isPassphraseVisible = !it.isPassphraseVisible) }
    }

    fun toggleExportConfirmVisibility() {
        _exportUiState.update { it.copy(isConfirmVisible = !it.isConfirmVisible) }
    }

    fun onAcknowledgementChanged(acknowledged: Boolean) {
        _exportUiState.update { it.copy(isAcknowledged = acknowledged) }
    }

    fun applySuggestedPassphrase(suggested: String) {
        val strength = PassphraseQualityHelper.evaluate(suggested.toCharArray())
        _exportUiState.update {
            it.copy(
                passphrase = suggested,
                confirmPassphrase = suggested,
                strengthResult = strength,
                errorMessage = null,
            )
        }
    }

    fun startExport(
        outputStreamOpener: () -> OutputStream,
        verifyInputStreamOpener: () -> InputStream,
        onSuccess: () -> Unit = {},
    ) {
        val state = _exportUiState.value
        if (!state.canExport) return

        val passphraseChars = state.passphrase.toCharArray()

        _exportUiState.update {
            it.copy(isExporting = true, errorMessage = null, progress = null)
        }

        activeJob = viewModelScope.launch {
            try {
                val result = backupService.exportBackup(
                    outputStreamOpener = outputStreamOpener,
                    verifyInputStreamOpener = verifyInputStreamOpener,
                    passphrase = passphraseChars,
                    options = state.options,
                    onProgress = { prog ->
                        _exportUiState.update { it.copy(progress = prog) }
                    },
                )

                when (result) {
                    is BackupResult.Success -> {
                        _exportUiState.update {
                            it.copy(
                                isExporting = false,
                                exportMetadata = result.data,
                                passphrase = "",
                                confirmPassphrase = "",
                            )
                        }
                        onSuccess()
                    }
                    is BackupResult.Failure -> {
                        _exportUiState.update {
                            it.copy(
                                isExporting = false,
                                errorMessage = result.error.toUserMessage(),
                            )
                        }
                    }
                }
            } finally {
                Arrays.fill(passphraseChars, '\u0000')
            }
        }
    }

    // --- Restore Actions ---

    fun onFileSelected(uri: Uri?, fileName: String, fileSize: Long) {
        _restoreUiState.update {
            it.copy(
                selectedFileUri = uri,
                selectedFileName = fileName,
                selectedFileSize = fileSize,
                step = RestoreStep.ENTER_PASSPHRASE,
                errorMessage = null,
                passphrase = "",
            )
        }
    }

    fun onFilePicked(uri: Uri, context: Context) {
        var fileName = "backup.cvbak"
        var fileSize = 0L

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: fileName
                if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
            }
        }

        _restoreUiState.update {
            it.copy(
                selectedFileUri = uri,
                selectedFileName = fileName,
                selectedFileSize = fileSize,
                step = RestoreStep.ENTER_PASSPHRASE,
                errorMessage = null,
                passphrase = "",
            )
        }
    }

    fun onRestorePassphraseChanged(newPassphrase: String) {
        _restoreUiState.update { it.copy(passphrase = newPassphrase, errorMessage = null) }
    }

    fun toggleRestorePassphraseVisibility() {
        _restoreUiState.update { it.copy(isPassphraseVisible = !it.isPassphraseVisible) }
    }

    fun unlockAndPreview(inputStreamOpener: () -> InputStream) {
        val state = _restoreUiState.value
        if (state.passphrase.isEmpty()) return

        val passphraseChars = state.passphrase.toCharArray()
        _restoreUiState.update { it.copy(isDeriving = true, errorMessage = null) }

        activeJob = viewModelScope.launch {
            try {
                val previewRes = backupService.previewBackup(
                    inputStreamOpener = inputStreamOpener,
                    passphrase = passphraseChars,
                    fileSizeBytes = state.selectedFileSize,
                )

                when (previewRes) {
                    is BackupResult.Success -> {
                        _restoreUiState.update {
                            it.copy(
                                isDeriving = false,
                                preview = previewRes.data,
                                step = RestoreStep.PREVIEW,
                                parts = RestoreParts(
                                    includeClips = previewRes.data.clipCount > 0,
                                    includeVault = previewRes.data.vaultCount > 0 && it.isVaultUnlocked,
                                ),
                            )
                        }
                    }
                    is BackupResult.Failure -> {
                        _restoreUiState.update {
                            it.copy(
                                isDeriving = false,
                                errorMessage = previewRes.error.toUserMessage(),
                            )
                        }
                    }
                }
            } finally {
                // Passphrase remains in memory solely for preview -> restore handoff
            }
        }
    }

    fun onRestoreModeChanged(mode: RestoreMode) {
        _restoreUiState.update { it.copy(mode = mode) }
    }

    fun onRestorePartsChanged(parts: RestoreParts) {
        _restoreUiState.update { it.copy(parts = parts) }
    }

    fun requestStartRestore(inputStreamOpener: () -> InputStream) {
        val state = _restoreUiState.value
        if (state.mode == RestoreMode.REPLACE) {
            _restoreUiState.update { it.copy(showReplaceConfirmDialog = true, replaceConfirmInput = "") }
        } else {
            executeRestore(inputStreamOpener)
        }
    }

    fun onReplaceConfirmInputChanged(input: String) {
        _restoreUiState.update { it.copy(replaceConfirmInput = input) }
    }

    fun confirmReplaceAndRestore(inputStreamOpener: () -> InputStream) {
        _restoreUiState.update { it.copy(showReplaceConfirmDialog = false) }
        executeRestore(inputStreamOpener)
    }

    fun dismissReplaceDialog() {
        _restoreUiState.update { it.copy(showReplaceConfirmDialog = false, replaceConfirmInput = "") }
    }

    private fun executeRestore(inputStreamOpener: () -> InputStream) {
        val state = _restoreUiState.value
        val passphraseChars = state.passphrase.toCharArray()

        _restoreUiState.update { it.copy(step = RestoreStep.RESTORING, errorMessage = null) }

        activeJob = viewModelScope.launch {
            try {
                val restoreRes = backupService.restoreBackup(
                    inputStreamOpener = inputStreamOpener,
                    passphrase = passphraseChars,
                    mode = state.mode,
                    parts = state.parts,
                    onProgress = { prog ->
                        _restoreUiState.update { it.copy(progress = prog) }
                    },
                )

                when (restoreRes) {
                    is BackupResult.Success -> {
                        _restoreUiState.update {
                            it.copy(
                                step = RestoreStep.COMPLETED,
                                summary = restoreRes.data,
                                passphrase = "",
                            )
                        }
                    }
                    is BackupResult.Failure -> {
                        _restoreUiState.update {
                            it.copy(
                                step = RestoreStep.PREVIEW,
                                errorMessage = restoreRes.error.toUserMessage(),
                            )
                        }
                    }
                }
            } finally {
                Arrays.fill(passphraseChars, '\u0000')
            }
        }
    }

    // --- Cancellation Dialog & Handlers ---

    fun requestCancel() {
        if (_exportUiState.value.isExporting || _restoreUiState.value.step == RestoreStep.RESTORING) {
            _exportUiState.update { it.copy(showCancelDialog = true) }
            _restoreUiState.update { it.copy(showCancelDialog = true) }
        }
    }

    fun confirmCancel() {
        activeJob?.cancel(CancellationException("Cancelled by user"))
        activeJob = null
        _exportUiState.update {
            it.copy(
                isExporting = false,
                showCancelDialog = false,
                passphrase = "",
                confirmPassphrase = "",
            )
        }
        _restoreUiState.update {
            it.copy(
                step = RestoreStep.PICK_FILE,
                showCancelDialog = false,
                passphrase = "",
            )
        }
    }

    fun dismissCancelDialog() {
        _exportUiState.update { it.copy(showCancelDialog = false) }
        _restoreUiState.update { it.copy(showCancelDialog = false) }
    }

    fun resetRestoreFlow() {
        _restoreUiState.update {
            BackupRestoreUiState(
                isVaultUnlocked = _exportUiState.value.isVaultUnlocked,
                activeClipCount = _exportUiState.value.activeClipCount,
                vaultEntryCount = _exportUiState.value.vaultEntryCount,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        _exportUiState.update { it.copy(passphrase = "", confirmPassphrase = "") }
        _restoreUiState.update { it.copy(passphrase = "") }
    }
}

/**
 * Maps typed [BackupError] to safe, plain-language text without leaking secrets or contents.
 */
fun BackupError.toUserMessage(): String = when (this) {
    is BackupError.WrongPassphraseOrCorrupt -> "Wrong passphrase or the file is damaged."
    is BackupError.UnsupportedVersion -> "This backup format version is not supported."
    is BackupError.TooNew -> "This backup was created by a newer version of ClipVault. Please update the app."
    is BackupError.Malformed -> "The backup file is corrupt or invalid."
    is BackupError.TooLarge -> "The backup file exceeds safe size limits."
    is BackupError.VaultLocked -> "The vault locked during the operation. Operation cancelled."
    is BackupError.VaultNotSetUp -> "The vault is not set up on this device."
    is BackupError.IoError -> "An error occurred while reading or writing the file."
    is BackupError.DiskFull -> "Device storage is full."
    is BackupError.Cancelled -> "Operation cancelled."
    is BackupError.Unknown -> "An unexpected error occurred."
}

