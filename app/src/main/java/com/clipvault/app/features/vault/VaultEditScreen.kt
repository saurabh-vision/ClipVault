package com.clipvault.app.features.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.HealthPreferences
import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.GeneratorSheet
import com.clipvault.app.features.totp.Base32Codec
import com.clipvault.app.features.totp.OtpAuthResult
import com.clipvault.app.features.totp.OtpAuthUri
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpCodeSnapshot
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpConstants
import com.clipvault.app.features.totp.TotpEditSection
import com.clipvault.app.features.totp.TotpEditValidationError
import com.clipvault.app.features.totp.TotpEngine
import com.clipvault.app.features.totp.TotpError
import com.clipvault.app.features.totp.TotpResult
import com.clipvault.app.features.totp.validateSecretByteLength
import com.clipvault.app.features.totp.validateTotpConfig
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.ui.components.WindowSecurityEffect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultEditUiState(
    val entryId: Long? = null,
    val formState: VaultFormState = VaultFormState(),
    val initialFormState: VaultFormState = VaultFormState(),
    val hasAttemptedSave: Boolean = false,
    val isSaving: Boolean = false,
    val isLoading: Boolean = false,
    val userMessage: String? = null,
    @param:StringRes val userMessageRes: Int? = null,
    val showDiscardDialog: Boolean = false,
    val isLocked: Boolean = false,
    val totpValidationError: TotpEditValidationError? = null,
    val totpShortSecretWarning: Boolean = false,
    val totpImportedFromLink: Boolean = false,
    val totpSuggestedTitle: String? = null,
    val totpPreviewSnapshot: TotpCodeSnapshot? = null,
) {
    val isDirty: Boolean
        get() = formState != initialFormState

    val titleError: String?
        get() {
            if (!hasAttemptedSave) return null
            val trimmed = formState.title.trim()
            return when {
                trimmed.isEmpty() -> "Title is required"
                trimmed.length > VaultValidation.MAX_TITLE_LENGTH -> "Title cannot exceed 200 characters"
                else -> null
            }
        }

    val luhnWarning: Boolean
        get() = formState.type == VaultEntryType.CARD &&
            formState.cardNumber.filter { it.isDigit() }.length >= 12 &&
            !VaultValidation.checkLuhn(formState.cardNumber)
}

@Suppress("TooManyFunctions", "LongParameterList")
@HiltViewModel
class VaultEditViewModel @Inject constructor(
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val healthPreferences: HealthPreferences,
    savedStateHandle: SavedStateHandle,
    private val clipboardHelper: ClipboardHelper? = null,
    private val totpEngine: TotpEngine = TotpEngine(SystemTimeProvider()),
    private val packageSource: com.clipvault.app.features.rules.PackageSource? = null,
) : ViewModel() {

    val timeProvider: TimeProvider
        get() = totpEngine.timeProvider

    private val entryId: Long? = savedStateHandle.get<Long>("id")?.takeIf { it > 0L }
    private val initialType: VaultEntryType? = savedStateHandle.get<String>("type")?.let {
        try {
            VaultEntryType.valueOf(it)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private val _installedApps = MutableStateFlow<List<com.clipvault.app.features.rules.InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<com.clipvault.app.features.rules.InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _uiState = MutableStateFlow(
        VaultEditUiState(
            entryId = entryId,
            formState = VaultFormState(type = initialType ?: VaultEntryType.LOGIN),
            initialFormState = VaultFormState(type = initialType ?: VaultEntryType.LOGIN),
            isLoading = entryId != null,
        ),
    )
    val uiState: StateFlow<VaultEditUiState> = _uiState.asStateFlow()

    init {
        if (entryId != null) {
            loadExistingEntry(entryId)
        }

        viewModelScope.launch {
            _installedApps.value = packageSource?.getInstalledLauncherApps() ?: emptyList()
        }

        viewModelScope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    discardDraftAndClear()
                    _uiState.update { it.copy(isLocked = true) }
                }
            }
        }
    }

    fun applyHandoffToken(token: String) {
        val payload = com.clipvault.app.features.scan.ScanHandoffHolder.consume(token) ?: return
        when (payload) {
            is com.clipvault.app.features.scan.ScanHandoffPayload.LoginDraft -> {
                _uiState.update { current ->
                    val updatedForm = current.formState.copy(
                        type = VaultEntryType.LOGIN,
                        title = payload.title.orEmpty(),
                        username = payload.account.orEmpty(),
                        totpSecret = payload.secret,
                        totpIssuer = payload.issuer.orEmpty(),
                        totpAlgorithm = payload.config.algorithm,
                        totpDigits = payload.config.digits,
                        totpPeriodText = payload.config.periodSeconds.toString(),
                    )
                    current.copy(
                        formState = updatedForm,
                        initialFormState = updatedForm,
                    )
                }
            }
            is com.clipvault.app.features.scan.ScanHandoffPayload.WifiDraft -> {
                _uiState.update { current ->
                    val sec = try {
                        com.clipvault.app.features.vault.WifiSecurity.valueOf(payload.security)
                    } catch (_: Exception) {
                        com.clipvault.app.features.vault.WifiSecurity.WPA_WPA2
                    }
                    val updatedForm = current.formState.copy(
                        type = VaultEntryType.WIFI,
                        title = payload.ssid,
                        wifiSsid = payload.ssid,
                        wifiPassword = payload.password.orEmpty(),
                        wifiSecurity = sec,
                    )
                    current.copy(
                        formState = updatedForm,
                        initialFormState = updatedForm,
                    )
                }
            }
            is com.clipvault.app.features.scan.ScanHandoffPayload.MigrationDraft -> {}
        }
    }

    fun loadExistingEntry(id: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            when (val result = vaultRepository.getEntry(id, markUsed = false)) {
                is VaultResult.Success -> {
                    val form = VaultFormState.fromEntry(result.data)
                    val eval = evaluateTotpForm(form, totpEngine, timeProvider.nowMillis())
                    _uiState.update {
                        it.copy(
                            entryId = id,
                            formState = form,
                            initialFormState = form,
                            isLoading = false,
                            totpValidationError = eval.error,
                            totpShortSecretWarning = eval.shortWarning,
                            totpPreviewSnapshot = eval.preview,
                        )
                    }
                }
                is VaultResult.Locked -> {
                    discardDraftAndClear()
                    _uiState.update { it.copy(isLocked = true, isLoading = false) }
                }
                is VaultResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            userMessage = result.error.toUserMessage(),
                        )
                    }
                }
                else -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun updateForm(transform: (VaultFormState) -> VaultFormState) {
        _uiState.update { state ->
            val updatedForm = transform(state.formState)
            val eval = evaluateTotpForm(updatedForm, totpEngine, timeProvider.nowMillis())
            state.copy(
                formState = updatedForm,
                totpValidationError = if (updatedForm.totpSecret.isNotBlank() &&
                    isOtpAuthLikeInput(updatedForm.totpSecret) &&
                    state.totpValidationError is TotpEditValidationError.UriParse
                ) {
                    state.totpValidationError
                } else {
                    eval.error
                },
                totpShortSecretWarning = eval.shortWarning,
                totpPreviewSnapshot = eval.preview,
            )
        }
    }

    fun onTotpInputChanged(rawInput: String) {
        val trimmed = rawInput.trim()
        if (isOtpAuthLikeInput(trimmed)) {
            when (val parsed = OtpAuthUri.parse(trimmed)) {
                is OtpAuthResult.Success -> {
                    val v = parsed.value
                    _uiState.update { state ->
                        val updatedForm = state.formState.copy(
                            totpSecret = v.normalizedSecret,
                            totpAlgorithm = v.config.algorithm,
                            totpDigits = v.config.digits,
                            totpPeriodText = v.config.periodSeconds.toString(),
                            totpIssuer = v.issuer ?: "",
                        )
                        val candidateTitle = v.issuer?.takeIf { it.isNotBlank() }
                            ?: v.accountName.takeIf { it.isNotBlank() }
                        val preview = totpEngine.generatePreview(
                            v.normalizedSecret,
                            v.config,
                            timeProvider.nowMillis(),
                        ).getOrNull()
                        state.copy(
                            formState = updatedForm,
                            totpValidationError = null,
                            totpShortSecretWarning = v.isShortSecretWarning,
                            totpImportedFromLink = true,
                            totpSuggestedTitle = if (updatedForm.title.isBlank()) candidateTitle else null,
                            totpPreviewSnapshot = preview,
                        )
                    }
                }
                is OtpAuthResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            formState = state.formState.copy(totpSecret = rawInput),
                            totpValidationError = TotpEditValidationError.UriParse(parsed.error),
                            totpShortSecretWarning = false,
                            totpImportedFromLink = false,
                            totpSuggestedTitle = null,
                            totpPreviewSnapshot = null,
                        )
                    }
                }
            }
            return
        }

        _uiState.update { state ->
            val updatedForm = state.formState.copy(totpSecret = rawInput)
            val eval = evaluateTotpForm(updatedForm, totpEngine, timeProvider.nowMillis())
            state.copy(
                formState = updatedForm,
                totpValidationError = eval.error,
                totpShortSecretWarning = eval.shortWarning,
                totpImportedFromLink = false,
                totpSuggestedTitle = null,
                totpPreviewSnapshot = eval.preview,
            )
        }
    }

    fun onPasteTotpFromClipboard() {
        val pasted = clipboardHelper?.readPrimaryClipText()?.takeIf { it.isNotBlank() }
        if (pasted == null) {
            _uiState.update { it.copy(userMessageRes = R.string.totp_paste_empty) }
            return
        }
        onTotpInputChanged(pasted)
    }

    fun onApplySuggestedTitle(suggested: String) {
        _uiState.update { state ->
            if (state.formState.title.isBlank()) {
                state.copy(
                    formState = state.formState.copy(title = suggested),
                    totpSuggestedTitle = null,
                )
            } else {
                state.copy(totpSuggestedTitle = null)
            }
        }
    }

    fun onTotpAlgorithmChanged(algorithm: TotpAlgorithm) {
        updateForm { it.copy(totpAlgorithm = algorithm) }
    }

    fun onTotpDigitsChanged(digits: Int) {
        updateForm { it.copy(totpDigits = digits) }
    }

    fun onTotpPeriodChanged(periodText: String) {
        updateForm { it.copy(totpPeriodText = periodText) }
    }

    fun onResetTotpDefaults() {
        updateForm {
            it.copy(
                totpAlgorithm = TotpAlgorithm.SHA1,
                totpDigits = TotpConstants.DEFAULT_DIGITS,
                totpPeriodText = TotpConstants.DEFAULT_PERIOD_SECONDS.toString(),
            )
        }
    }

    fun onRemoveAuthenticator() {
        _uiState.update { state ->
            state.copy(
                formState = state.formState.copy(
                    totpSecret = "",
                    totpAlgorithm = TotpAlgorithm.SHA1,
                    totpDigits = TotpConstants.DEFAULT_DIGITS,
                    totpPeriodText = TotpConstants.DEFAULT_PERIOD_SECONDS.toString(),
                    totpIssuer = "",
                ),
                totpValidationError = null,
                totpShortSecretWarning = false,
                totpImportedFromLink = false,
                totpSuggestedTitle = null,
                totpPreviewSnapshot = null,
            )
        }
    }

    fun onBackRequested(): Boolean {
        return if (_uiState.value.isDirty) {
            _uiState.update { it.copy(showDiscardDialog = true) }
            true
        } else {
            false
        }
    }

    fun dismissDiscardDialog() {
        _uiState.update { it.copy(showDiscardDialog = false) }
    }

    fun confirmDiscard() {
        discardDraftAndClear()
        _uiState.update { it.copy(showDiscardDialog = false) }
    }

    fun save(onSuccess: (Long) -> Unit, onLocked: () -> Unit) {
        val state = _uiState.value
        _uiState.update { it.copy(hasAttemptedSave = true) }

        if (state.formState.title.trim().isEmpty()) {
            return
        }

        if (state.formState.type == VaultEntryType.LOGIN && state.formState.totpSecret.isNotBlank()) {
            val totpEval = evaluateTotpForm(state.formState, totpEngine, timeProvider.nowMillis())
            val effectiveError = state.totpValidationError ?: totpEval.error
            if (effectiveError != null) {
                _uiState.update { it.copy(totpValidationError = effectiveError) }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val now = System.currentTimeMillis()
            val initial = _uiState.value.initialFormState
            val form = _uiState.value.formState
            val isEdit = entryId != null

            val passwordChanged = isPasswordChanged(form, initial, isEdit)
            val passwordChangedAt = computePasswordChangedAt(form, isEdit, passwordChanged, now)
            val payload = form.toPayload(passwordChangedAt = passwordChangedAt)
            val result = performSave(entryId, form, payload, now)

            handleSaveResult(result, passwordChanged, onSuccess, onLocked)
        }
    }

    private fun isPasswordChanged(form: VaultFormState, initial: VaultFormState, isEdit: Boolean): Boolean {
        if (!isEdit) return false
        return when (form.type) {
            VaultEntryType.LOGIN -> form.password != initial.password
            VaultEntryType.WIFI -> form.wifiPassword != initial.wifiPassword
            else -> false
        }
    }

    private fun computePasswordChangedAt(
        form: VaultFormState,
        isEdit: Boolean,
        passwordChanged: Boolean,
        now: Long,
    ): Long? {
        if (!isEdit) {
            return when (form.type) {
                VaultEntryType.LOGIN -> if (form.password.isNotBlank()) now else null
                VaultEntryType.WIFI -> if (form.wifiPassword.isNotBlank()) now else null
                else -> null
            }
        }
        return if (passwordChanged) now else form.existingPasswordChangedAt
    }

    private suspend fun performSave(
        entryId: Long?,
        form: VaultFormState,
        payload: VaultPayload,
        now: Long,
    ): VaultResult<Long> {
        return if (entryId != null) {
            val existing = vaultRepository.getEntry(entryId)
            if (existing is VaultResult.Success) {
                val updated = existing.data.copy(
                    title = form.title.trim(),
                    payload = payload,
                    updatedAt = now,
                )
                vaultRepository.updateEntry(updated).mapData { entryId }
            } else {
                existing.mapData { entryId }
            }
        } else {
            vaultRepository.createEntry(
                type = form.type,
                title = form.title.trim(),
                payload = payload,
            )
        }
    }

    private suspend fun handleSaveResult(
        result: VaultResult<Long>,
        passwordChanged: Boolean,
        onSuccess: (Long) -> Unit,
        onLocked: () -> Unit,
    ) {
        when (result) {
            is VaultResult.Success -> {
                if (passwordChanged && entryId != null) {
                    healthPreferences.clearPasswordIgnores(entryId)
                }
                _uiState.update { it.copy(isSaving = false) }
                onSuccess(result.data)
            }
            is VaultResult.Locked -> {
                discardDraftAndClear()
                _uiState.update { it.copy(isSaving = false, isLocked = true) }
                onLocked()
            }
            is VaultResult.Failure -> {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        userMessage = result.error.toUserMessage(),
                    )
                }
            }
            else -> {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null, userMessageRes = null) }
    }

    private fun discardDraftAndClear() {
        _uiState.update {
            it.copy(
                formState = VaultFormState(),
                initialFormState = VaultFormState(),
                totpValidationError = null,
                totpShortSecretWarning = false,
                totpImportedFromLink = false,
                totpSuggestedTitle = null,
                totpPreviewSnapshot = null,
                userMessage = null,
                userMessageRes = null,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        discardDraftAndClear()
    }
}

private data class TotpFormEvaluation(
    val error: TotpEditValidationError? = null,
    val shortWarning: Boolean = false,
    val preview: TotpCodeSnapshot? = null,
)

private fun isOtpAuthLikeInput(trimmed: String): Boolean =
    trimmed.startsWith("otpauth://", ignoreCase = true) ||
        trimmed.startsWith("otpauth-migration://", ignoreCase = true)

private fun evaluateTotpForm(
    form: VaultFormState,
    totpEngine: TotpEngine,
    nowMillis: Long,
): TotpFormEvaluation {
    if (form.type != VaultEntryType.LOGIN || form.totpSecret.isBlank()) {
        return TotpFormEvaluation()
    }
    if (isOtpAuthLikeInput(form.totpSecret.trim())) {
        val err = when (val parsed = OtpAuthUri.parse(form.totpSecret)) {
            is OtpAuthResult.Failure -> TotpEditValidationError.UriParse(parsed.error)
            is OtpAuthResult.Success -> null
        }
        return TotpFormEvaluation(error = err)
    }
    val period = form.totpPeriodText.toIntOrNull()
    if (period == null || period !in TotpConstants.MIN_PERIOD_SECONDS..TotpConstants.MAX_PERIOD_SECONDS) {
        return TotpFormEvaluation(error = TotpEditValidationError.InvalidPeriod)
    }
    val config = TotpConfig(
        algorithm = form.totpAlgorithm,
        digits = form.totpDigits,
        periodSeconds = period,
    )
    validateTotpConfig(config)?.let { cfgErr ->
        return TotpFormEvaluation(error = TotpEditValidationError.KeyInvalid(cfgErr))
    }
    return when (val decoded = Base32Codec.decode(form.totpSecret)) {
        is TotpResult.Failure -> TotpFormEvaluation(
            error = TotpEditValidationError.KeyInvalid(decoded.error),
        )
        is TotpResult.Success -> decoded.value.use { bytes ->
            val lenErr = validateSecretByteLength(bytes.size)
            if (lenErr != null) {
                TotpFormEvaluation(error = TotpEditValidationError.KeyInvalid(lenErr))
            } else {
                val preview = totpEngine.generatePreview(form.totpSecret, config, nowMillis).getOrNull()
                TotpFormEvaluation(
                    shortWarning = bytes.size < TotpConstants.RECOMMENDED_SECRET_BYTES,
                    preview = preview,
                )
            }
        }
    }
}

private fun <T, R> VaultResult<T>.mapData(transform: (T) -> R): VaultResult<R> = when (this) {
    is VaultResult.Success -> VaultResult.Success(transform(data))
    is VaultResult.Locked -> VaultResult.Locked
    is VaultResult.NotFound -> VaultResult.NotFound
    is VaultResult.Failure -> VaultResult.Failure(error)
}

private fun VaultError.toUserMessage(): String = when (this) {
    is VaultError.Corrupted -> "Entry is corrupted"
    is VaultError.UnsupportedPayloadVersion -> "Unsupported entry version"
    is VaultError.ValidationFailed -> reason
    is VaultError.StorageError -> cause?.message ?: "Database error"
    is VaultError.CryptoFailure -> message
}

data class TotpEditCallbacks(
    val onSecretInputChange: (String) -> Unit = {},
    val onPasteFromClipboard: () -> Unit = {},
    val onApplySuggestedTitle: (String) -> Unit = {},
    val onAlgorithmChange: (TotpAlgorithm) -> Unit = {},
    val onDigitsChange: (Int) -> Unit = {},
    val onPeriodTextChange: (String) -> Unit = {},
    val onResetDefaults: () -> Unit = {},
    val onConfirmRemove: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
fun VaultEditScreen(
    uiState: VaultEditUiState,
    onUpdateForm: ((VaultFormState) -> VaultFormState) -> Unit,
    onSaveClick: () -> Unit,
    onBackClick: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onDismissDiscard: () -> Unit,
    onClearUserMessage: () -> Unit,
    modifier: Modifier = Modifier,
    installedApps: List<com.clipvault.app.features.rules.InstalledAppInfo> = emptyList(),
    totpCallbacks: TotpEditCallbacks = TotpEditCallbacks(),
    timeProvider: TimeProvider = SystemTimeProvider(),
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler {
        onBackClick()
    }

    LaunchedEffect(uiState.userMessage, uiState.userMessageRes) {
        val msg = uiState.userMessage ?: uiState.userMessageRes?.let { context.getString(it) }
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearUserMessage()
        }
    }

    if (uiState.showDiscardDialog) {
        DiscardChangesDialog(
            onConfirmDiscard = onConfirmDiscard,
            onDismiss = onDismissDiscard,
        )
    }

    val isEditing = uiState.entryId != null
    val titleText = stringResource(if (isEditing) R.string.vault_edit_title else R.string.vault_add_title)
    var activeGeneratorField by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    TextButton(
                        onClick = onSaveClick,
                        enabled = !uiState.isSaving && uiState.formState.title.isNotBlank(),
                    ) {
                        if (uiState.isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = stringResource(R.string.vault_action_save),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
            }
        } else {
            val form = uiState.formState
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LabeledTextField(
                    value = form.title,
                    onValueChange = { newTitle -> onUpdateForm { it.copy(title = newTitle) } },
                    label = stringResource(R.string.vault_field_title),
                    isError = uiState.titleError != null,
                    supportingText = uiState.titleError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )

                when (form.type) {
                    VaultEntryType.LOGIN -> {
                        LabeledTextField(
                            value = form.username,
                            onValueChange = { newUsername -> onUpdateForm { it.copy(username = newUsername) } },
                            label = stringResource(R.string.vault_field_username),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        SecretTextField(
                            value = form.password,
                            onValueChange = { newPassword -> onUpdateForm { it.copy(password = newPassword) } },
                            label = stringResource(R.string.vault_field_password),
                            showGenerateButton = true,
                            onGenerateClick = { activeGeneratorField = "login_password" },
                        )
                        UrlListEditor(
                            urls = form.urls,
                            onUrlsChange = { newUrls -> onUpdateForm { it.copy(urls = newUrls) } },
                        )
                        LinkedAppsEditor(
                            linkedApps = form.linkedApps,
                            onLinkedAppsChange = { newApps -> onUpdateForm { it.copy(linkedApps = newApps) } },
                            installedApps = installedApps,
                        )
                        TotpEditSection(
                            secretText = form.totpSecret,
                            issuer = form.totpIssuer,
                            algorithm = form.totpAlgorithm,
                            digits = form.totpDigits,
                            periodText = form.totpPeriodText,
                            importedFromLink = uiState.totpImportedFromLink,
                            suggestedTitle = uiState.totpSuggestedTitle,
                            currentTitleBlank = form.title.isBlank(),
                            shortSecretWarning = uiState.totpShortSecretWarning,
                            validationError = uiState.totpValidationError,
                            hasExistingAuthenticator = uiState.initialFormState.totpSecret.isNotBlank(),
                            previewSnapshot = uiState.totpPreviewSnapshot,
                            onSecretInputChange = totpCallbacks.onSecretInputChange,
                            onPasteFromClipboard = totpCallbacks.onPasteFromClipboard,
                            onApplySuggestedTitle = totpCallbacks.onApplySuggestedTitle,
                            onAlgorithmChange = totpCallbacks.onAlgorithmChange,
                            onDigitsChange = totpCallbacks.onDigitsChange,
                            onPeriodTextChange = totpCallbacks.onPeriodTextChange,
                            onResetDefaults = totpCallbacks.onResetDefaults,
                            onConfirmRemove = totpCallbacks.onConfirmRemove,
                            timeProvider = timeProvider,
                        )
                        MultilineField(
                            value = form.notes,
                            onValueChange = { newNotes -> onUpdateForm { it.copy(notes = newNotes) } },
                            label = stringResource(R.string.vault_field_notes),
                        )
                        CustomFieldsEditor(
                            fields = form.customFields,
                            onFieldsChange = { newFields -> onUpdateForm { it.copy(customFields = newFields) } },
                        )
                    }

                    VaultEntryType.SECURE_NOTE -> {
                        MultilineField(
                            value = form.noteBody,
                            onValueChange = { newBody -> onUpdateForm { it.copy(noteBody = newBody) } },
                            label = stringResource(R.string.vault_field_note_body),
                            minLines = 8,
                        )
                    }

                    VaultEntryType.CARD -> {
                        LabeledTextField(
                            value = form.cardholder,
                            onValueChange = { newCardholder -> onUpdateForm { it.copy(cardholder = newCardholder) } },
                            label = stringResource(R.string.vault_field_cardholder),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        LabeledTextField(
                            value = form.cardNumber,
                            onValueChange = { newNumber -> onUpdateForm { it.copy(cardNumber = newNumber) } },
                            label = stringResource(R.string.vault_field_card_number),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            supportingText = if (uiState.luhnWarning) {
                                stringResource(R.string.vault_validation_luhn_warning)
                            } else {
                                null
                            },
                            isError = false,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val months = (1..12).toList()
                            DropdownField(
                                selectedValue = form.expiryMonth,
                                options = months,
                                label = stringResource(R.string.vault_field_card_expiry_month),
                                onValueChange = { month -> onUpdateForm { it.copy(expiryMonth = month) } },
                                itemLabel = { it.toString().padStart(2, '0') },
                                modifier = Modifier.weight(1f),
                            )
                            val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                            val years = (currentYear..(currentYear + 20)).toList()
                            DropdownField(
                                selectedValue = form.expiryYear,
                                options = years,
                                label = stringResource(R.string.vault_field_card_expiry_year),
                                onValueChange = { year -> onUpdateForm { it.copy(expiryYear = year) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SecretTextField(
                                value = form.cvv,
                                onValueChange = { newCvv -> onUpdateForm { it.copy(cvv = newCvv) } },
                                label = stringResource(R.string.vault_field_card_cvv),
                                modifier = Modifier.weight(1f),
                            )
                            SecretTextField(
                                value = form.pin,
                                onValueChange = { newPin -> onUpdateForm { it.copy(pin = newPin) } },
                                label = stringResource(R.string.vault_field_card_pin),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        MultilineField(
                            value = form.notes,
                            onValueChange = { newNotes -> onUpdateForm { it.copy(notes = newNotes) } },
                            label = stringResource(R.string.vault_field_notes),
                        )
                    }

                    VaultEntryType.WIFI -> {
                        LabeledTextField(
                            value = form.wifiSsid,
                            onValueChange = { newSsid -> onUpdateForm { it.copy(wifiSsid = newSsid) } },
                            label = stringResource(R.string.vault_field_wifi_ssid),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        SecretTextField(
                            value = form.wifiPassword,
                            onValueChange = { newPassword -> onUpdateForm { it.copy(wifiPassword = newPassword) } },
                            label = stringResource(R.string.vault_field_wifi_password),
                            showGenerateButton = true,
                            onGenerateClick = { activeGeneratorField = "wifi_password" },
                        )
                        DropdownField(
                            selectedValue = form.wifiSecurity,
                            options = WifiSecurity.entries,
                            label = stringResource(R.string.vault_field_wifi_security),
                            onValueChange = { sec -> onUpdateForm { it.copy(wifiSecurity = sec) } },
                            itemLabel = { it.name.replace("_", "/") },
                        )
                        MultilineField(
                            value = form.notes,
                            onValueChange = { newNotes -> onUpdateForm { it.copy(notes = newNotes) } },
                            label = stringResource(R.string.vault_field_notes),
                        )
                    }

                    VaultEntryType.IDENTITY -> {
                        LabeledTextField(
                            value = form.identityLabel,
                            onValueChange = { newLabel -> onUpdateForm { it.copy(identityLabel = newLabel) } },
                            label = stringResource(R.string.vault_field_identity_label),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        LabeledTextField(
                            value = form.identityFullName,
                            onValueChange = { newName -> onUpdateForm { it.copy(identityFullName = newName) } },
                            label = stringResource(R.string.vault_field_identity_fullname),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        SecretTextField(
                            value = form.identityIdNumber,
                            onValueChange = { newId -> onUpdateForm { it.copy(identityIdNumber = newId) } },
                            label = stringResource(R.string.vault_field_identity_id_number),
                        )
                        LabeledTextField(
                            value = form.identityDob,
                            onValueChange = { newDob -> onUpdateForm { it.copy(identityDob = newDob) } },
                            label = stringResource(R.string.vault_field_identity_dob),
                            placeholder = "YYYY-MM-DD",
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        )
                        MultilineField(
                            value = form.notes,
                            onValueChange = { newNotes -> onUpdateForm { it.copy(notes = newNotes) } },
                            label = stringResource(R.string.vault_field_notes),
                        )
                        CustomFieldsEditor(
                            fields = form.customFields,
                            onFieldsChange = { newFields -> onUpdateForm { it.copy(customFields = newFields) } },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (activeGeneratorField != null) {
        GeneratorSheet(
            onDismissRequest = { activeGeneratorField = null },
            onSecretSelected = { generatedSecret ->
                when (activeGeneratorField) {
                    "login_password" -> onUpdateForm { it.copy(password = generatedSecret) }
                    "wifi_password" -> onUpdateForm { it.copy(wifiPassword = generatedSecret) }
                }
                activeGeneratorField = null
            },
            initialMode = GeneratorMode.PASSWORD,
        )
    }
}

@Composable
fun VaultEntryEditRoute(
    id: Long?,
    type: VaultEntryType?,
    onBackClick: () -> Unit,
    onSaveSuccess: (Long) -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    handoffToken: String? = null,
    viewModel: VaultEditViewModel = hiltViewModel(),
    vaultViewModel: VaultViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val lockState by vaultViewModel.lockState.collectAsStateWithLifecycle()
    val securitySettings by vaultViewModel.securitySettings.collectAsStateWithLifecycle()

    LaunchedEffect(handoffToken) {
        if (handoffToken != null) {
            viewModel.applyHandoffToken(handoffToken)
        }
    }

    WindowSecurityEffect(
        isSecure = true,
        blockGlobally = securitySettings.blockScreenshotsGlobally,
    )

    DisposableEffect(Unit) {
        vaultViewModel.setVaultScreenVisible(true)
        onDispose {
            vaultViewModel.setVaultScreenVisible(false)
        }
    }

    LaunchedEffect(lockState) {
        if (lockState is LockState.Locked || lockState is LockState.SetupRequired) {
            viewModel.confirmDiscard()
            onLocked()
        }
    }

    LaunchedEffect(id, type) {
        if (id != null) {
            viewModel.loadExistingEntry(id)
        } else if (type != null) {
            viewModel.updateForm { it.copy(type = type) }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        vaultViewModel.onUserInteraction()
                    }
                }
            },
    ) {
        VaultEditScreen(
            uiState = uiState,
            installedApps = installedApps,
            onUpdateForm = viewModel::updateForm,
            onSaveClick = {
                viewModel.save(
                    onSuccess = onSaveSuccess,
                    onLocked = onLocked,
                )
            },
            onBackClick = {
                if (!viewModel.onBackRequested()) {
                    onBackClick()
                }
            },
            onConfirmDiscard = {
                viewModel.confirmDiscard()
                onBackClick()
            },
            onDismissDiscard = viewModel::dismissDiscardDialog,
            onClearUserMessage = viewModel::clearUserMessage,
            totpCallbacks = TotpEditCallbacks(
                onSecretInputChange = viewModel::onTotpInputChanged,
                onPasteFromClipboard = viewModel::onPasteTotpFromClipboard,
                onApplySuggestedTitle = viewModel::onApplySuggestedTitle,
                onAlgorithmChange = viewModel::onTotpAlgorithmChanged,
                onDigitsChange = viewModel::onTotpDigitsChanged,
                onPeriodTextChange = viewModel::onTotpPeriodChanged,
                onResetDefaults = viewModel::onResetTotpDefaults,
                onConfirmRemove = viewModel::onRemoveAuthenticator,
            ),
            timeProvider = viewModel.timeProvider,
        )
    }
}

