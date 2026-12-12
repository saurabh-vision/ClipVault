package com.clipvault.app.features.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.di.DefaultDispatcher
import com.clipvault.app.security.BiometricAuthenticator
import com.clipvault.app.security.BiometricAvailability
import com.clipvault.app.security.BiometricResult
import com.clipvault.app.security.CryptoError
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.ui.components.ClipVaultTopBar
import com.clipvault.app.ui.components.PlaceholderScreen
import com.clipvault.app.ui.components.WindowSecurityEffect
import com.clipvault.app.ui.components.findActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays
import javax.inject.Inject

data class VaultUnlockUiState(
    val passphrase: String = "",
    val isPassphraseVisible: Boolean = false,
    val isUnlocking: Boolean = false,
    val errorMessage: String? = null,
    val isBiometricEnabled: Boolean = false,
    val isBiometricAvailable: Boolean = false,
    val remainingThrottleSeconds: Long = 0L,
    val hasAutoPromptedBiometric: Boolean = false,
)

@HiltViewModel
@Suppress("TooManyFunctions")
class VaultUnlockViewModel @Inject constructor(
    private val vaultKeyManager: VaultKeyManager,
    private val biometricAuthenticator: BiometricAuthenticator,
    private val lockManager: LockManager,
    private val attemptLimiter: PassphraseAttemptLimiter,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUnlockUiState())
    val uiState: StateFlow<VaultUnlockUiState> = _uiState.asStateFlow()

    private var throttleCountdownJob: Job? = null

    init {
        val bioEnabled = vaultKeyManager.isBiometricEnabled()
        val bioAvailable = biometricAuthenticator.canAuthenticate() == BiometricAvailability.AVAILABLE
        _uiState.update {
            it.copy(
                isBiometricEnabled = bioEnabled,
                isBiometricAvailable = bioAvailable,
            )
        }
        checkThrottleState()
    }

    private fun checkThrottleState() {
        if (attemptLimiter.isThrottled()) {
            startThrottleCountdown()
        }
    }

    private fun startThrottleCountdown() {
        throttleCountdownJob?.cancel()
        throttleCountdownJob = viewModelScope.launch {
            while (attemptLimiter.isThrottled()) {
                val remainingMs = attemptLimiter.getRemainingThrottleMillis()
                val seconds = (remainingMs + 999) / 1000
                _uiState.update { it.copy(remainingThrottleSeconds = seconds) }
                delay(1000L)
            }
            _uiState.update { it.copy(remainingThrottleSeconds = 0L, errorMessage = null) }
        }
    }

    fun onPassphraseChanged(text: String) {
        _uiState.update {
            it.copy(
                passphrase = text,
                errorMessage = null,
            )
        }
    }

    fun togglePassphraseVisibility() {
        _uiState.update { it.copy(isPassphraseVisible = !it.isPassphraseVisible) }
    }

    fun unlockWithPassphrase() {
        val state = _uiState.value
        if (state.remainingThrottleSeconds > 0L) return
        if (state.passphrase.isEmpty()) return

        _uiState.update { it.copy(isUnlocking = true, errorMessage = null) }

        viewModelScope.launch {
            val chars = state.passphrase.toCharArray()
            val result = withContext(defaultDispatcher) {
                vaultKeyManager.unlockWithPassphrase(chars)
            }
            Arrays.fill(chars, '\u0000')

            when (result) {
                is CryptoResult.Success -> {
                    _uiState.update { it.copy(passphrase = "", isUnlocking = false) }
                    lockManager.onUnlocked(result.data)
                }
                is CryptoResult.Failure -> {
                    checkThrottleState()
                    _uiState.update {
                        it.copy(
                            isUnlocking = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    fun onScreenStarted(
        activity: FragmentActivity?,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ) {
        val state = _uiState.value
        if (!state.hasAutoPromptedBiometric && state.isBiometricEnabled && state.isBiometricAvailable) {
            _uiState.update { it.copy(hasAutoPromptedBiometric = true) }
            triggerBiometricPrompt(activity, title, subtitle, negativeButtonText)
        }
    }

    fun triggerBiometricPrompt(
        activity: FragmentActivity?,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ) {
        viewModelScope.launch {
            val cipherResult = vaultKeyManager.prepareBiometricDecryptCipher()
            if (cipherResult.isFailure) {
                val failure = cipherResult as CryptoResult.Failure
                val msg = if (failure.error == CryptoError.KEY_INVALIDATED) {
                    "Biometric credentials changed. Unlock with passphrase to re-enable biometric unlock."
                } else {
                    failure.message
                }
                _uiState.update { it.copy(errorMessage = msg) }
                return@launch
            }

            val cipher = (cipherResult as CryptoResult.Success).data
            val bioResult = biometricAuthenticator.authenticateForDecrypt(
                activity = activity,
                cipher = cipher,
                title = title,
                subtitle = subtitle,
                negativeButtonText = negativeButtonText,
            )

            when (bioResult) {
                is BiometricResult.Success -> {
                    val unlockResult = vaultKeyManager.unlockWithKeystore(bioResult.authenticatedCipher)
                    if (unlockResult.isSuccess) {
                        lockManager.onUnlocked((unlockResult as CryptoResult.Success).data)
                    } else {
                        _uiState.update {
                            it.copy(errorMessage = (unlockResult as CryptoResult.Failure).message)
                        }
                    }
                }
                is BiometricResult.KeyInvalidated -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = "Biometric credentials changed. " +
                                "Unlock with passphrase to re-enable biometric unlock.",
                        )
                    }
                }
                is BiometricResult.Lockout -> {
                    _uiState.update {
                        it.copy(
                            errorMessage = "Biometric locked out due to too many attempts. " +
                                "Please unlock with your passphrase.",
                        )
                    }
                }
                is BiometricResult.Cancelled, is BiometricResult.UserFallback -> {
                    // Stay on passphrase input
                }
                is BiometricResult.Error -> {
                    _uiState.update {
                        it.copy(errorMessage = "Biometric authentication failed.")
                    }
                }
            }
        }
    }

    fun cancel() {
        throttleCountdownJob?.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        cancel()
    }
}

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val lockManager: LockManager,
    securityPreferences: SecurityPreferences,
) : ViewModel() {

    val lockState: StateFlow<LockState> = lockManager.state

    val securitySettings: StateFlow<SecuritySettings> = securityPreferences.securitySettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SecuritySettings(),
        )

    fun lock() {
        lockManager.lock()
    }

    fun setVaultScreenVisible(visible: Boolean) {
        lockManager.setVaultScreenVisible(visible)
    }

    fun onUserInteraction() {
        lockManager.onUserInteraction()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultUnlockScreen(
    viewModel: VaultUnlockViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val bioPromptTitle = stringResource(R.string.vault_unlock_biometric_prompt_title)
    val bioPromptSubtitle = stringResource(R.string.vault_unlock_biometric_prompt_subtitle)
    val bioNegativeText = stringResource(R.string.action_cancel)

    LaunchedEffect(Unit) {
        val activity = context.findActivity() as? FragmentActivity
        if (activity != null) {
            viewModel.onScreenStarted(
                activity = activity,
                title = bioPromptTitle,
                subtitle = bioPromptSubtitle,
                negativeButtonText = bioNegativeText,
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_unlock_title)) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary,
            )

            Text(
                text = stringResource(R.string.vault_unlock_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = stringResource(R.string.vault_unlock_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(8.dp))

            val isThrottled = state.remainingThrottleSeconds > 0L
            val isInputEnabled = !isThrottled && !state.isUnlocking

            OutlinedTextField(
                value = state.passphrase,
                onValueChange = viewModel::onPassphraseChanged,
                label = { Text(stringResource(R.string.vault_unlock_passphrase_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = isInputEnabled,
                visualTransformation = if (state.isPassphraseVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (isInputEnabled && state.passphrase.isNotEmpty()) {
                            viewModel.unlockWithPassphrase()
                        }
                    },
                ),
                trailingIcon = {
                    IconButton(
                        onClick = viewModel::togglePassphraseVisibility,
                        enabled = isInputEnabled,
                    ) {
                        Icon(
                            imageVector = if (state.isPassphraseVisible) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = null,
                        )
                    }
                },
            )

            AnimatedVisibility(visible = isThrottled) {
                Text(
                    text = stringResource(
                        R.string.vault_unlock_throttled_message,
                        state.remainingThrottleSeconds,
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            AnimatedVisibility(visible = !isThrottled && state.errorMessage != null) {
                Text(
                    text = state.errorMessage ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (state.isUnlocking) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text(
                        text = stringResource(R.string.storage_preparing_title),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                Button(
                    onClick = viewModel::unlockWithPassphrase,
                    enabled = isInputEnabled && state.passphrase.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.vault_unlock_button))
                }

                if (state.isBiometricEnabled && state.isBiometricAvailable) {
                    OutlinedButton(
                        onClick = {
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity != null) {
                                viewModel.triggerBiometricPrompt(
                                    activity = activity,
                                    title = bioPromptTitle,
                                    subtitle = bioPromptSubtitle,
                                    negativeButtonText = bioNegativeText,
                                )
                            }
                        },
                        enabled = !isThrottled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier
                                .size(20.dp)
                                .padding(end = 6.dp),
                        )
                        Text(stringResource(R.string.vault_unlock_biometric_button))
                    }
                }
            }
        }
    }
}

/**
 * Encrypted vault root route orchestrating setup, unlock, and list presentation.
 */
@Composable
fun VaultRoute(
    modifier: Modifier = Modifier,
    onNavigateToDetail: (Long) -> Unit = {},
    onNavigateToCreate: (VaultEntryType) -> Unit = {},
    onNavigateToTrash: () -> Unit = {},
    onNavigateToHealth: () -> Unit = {},
    onNavigateToAuthenticator: () -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val securitySettings by viewModel.securitySettings.collectAsStateWithLifecycle()

    WindowSecurityEffect(
        isSecure = true,
        blockGlobally = securitySettings.blockScreenshotsGlobally,
    )

    DisposableEffect(Unit) {
        viewModel.setVaultScreenVisible(true)
        onDispose {
            viewModel.setVaultScreenVisible(false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        viewModel.onUserInteraction()
                    }
                }
            },
    ) {
        when (lockState) {
            is LockState.SetupRequired -> {
                val setupViewModel: VaultSetupViewModel = hiltViewModel()
                VaultSetupScreen(viewModel = setupViewModel)
            }
            is LockState.Locked -> {
                val unlockViewModel: VaultUnlockViewModel = hiltViewModel()
                VaultUnlockScreen(viewModel = unlockViewModel)
            }
            is LockState.Unlocked -> {
                val listViewModel: VaultListViewModel = hiltViewModel()
                val listUiState by listViewModel.uiState.collectAsStateWithLifecycle()

                VaultListScreen(
                    uiState = listUiState,
                    onFilterChange = listViewModel::setFilter,
                    onSearchQueryChange = listViewModel::setSearchQuery,
                    onSearchActiveChange = listViewModel::setSearchActive,
                    onToggleFavorite = listViewModel::toggleFavorite,
                    onMoveToTrash = listViewModel::moveToTrash,
                    onNavigateToDetail = onNavigateToDetail,
                    onNavigateToCreate = onNavigateToCreate,
                    onNavigateToTrash = onNavigateToTrash,
                    onNavigateToHealth = onNavigateToHealth,
                    onNavigateToAuthenticator = onNavigateToAuthenticator,
                    onNavigateToImport = onNavigateToImport,
                    onLockNow = viewModel::lock,
                    onConfirmDeleteCorrupted = listViewModel::confirmDeleteCorrupted,
                    onDismissCorruptedDialog = listViewModel::dismissCorruptedDialog,
                    onDeleteCorruptedPermanently = listViewModel::deleteCorruptedPermanently,
                    onClearUserMessage = listViewModel::clearUserMessage,
                    onSelectFolderId = listViewModel::onSelectFolderId,
                    onMoveToFolder = listViewModel::moveEntryToFolder,
                )
            }
        }
    }
}

/**
 * Encrypted vault placeholder screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ClipVaultTopBar(title = stringResource(R.string.title_vault))
        },
    ) { innerPadding ->
        PlaceholderScreen(
            title = stringResource(R.string.title_vault),
            description = stringResource(R.string.desc_vault),
            icon = Icons.Default.Lock,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

