package com.clipvault.app.features.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.features.generator.GeneratorMode
import com.clipvault.app.features.generator.GeneratorSheet
import com.clipvault.app.di.DefaultDispatcher
import com.clipvault.app.security.BiometricAuthenticator
import com.clipvault.app.security.BiometricAvailability
import com.clipvault.app.security.BiometricResult
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.KeyDerivation
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.PassphraseQualityHelper
import com.clipvault.app.security.PassphraseStrength
import com.clipvault.app.security.PassphraseStrengthResult
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import com.clipvault.app.ui.components.WindowSecurityEffect
import com.clipvault.app.ui.components.findActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays
import javax.inject.Inject

enum class VaultSetupStep {
    EXPLAIN,
    CREATE_PASSPHRASE,
    BIOMETRIC_OFFER,
}

data class VaultSetupUiState(
    val currentStep: VaultSetupStep = VaultSetupStep.EXPLAIN,
    val isAcknowledged: Boolean = false,
    val passphrase: String = "",
    val confirmPassphrase: String = "",
    val isPassphraseVisible: Boolean = false,
    val isConfirmVisible: Boolean = false,
    val strengthResult: PassphraseStrengthResult? = null,
    val isDeriving: Boolean = false,
    val errorMessage: String? = null,
    val biometricAvailability: BiometricAvailability = BiometricAvailability.UNAVAILABLE,
)

@HiltViewModel
@Suppress("TooManyFunctions")
class VaultSetupViewModel @Inject constructor(
    private val vaultKeyManager: VaultKeyManager,
    private val biometricAuthenticator: BiometricAuthenticator,
    private val lockManager: LockManager,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultSetupUiState())
    val uiState: StateFlow<VaultSetupUiState> = _uiState.asStateFlow()

    private var activeSession: VaultSession? = null

    fun setAcknowledged(acknowledged: Boolean) {
        _uiState.update { it.copy(isAcknowledged = acknowledged) }
    }

    fun proceedToCreatePassphrase() {
        if (_uiState.value.isAcknowledged) {
            _uiState.update { it.copy(currentStep = VaultSetupStep.CREATE_PASSPHRASE) }
        }
    }

    fun onPassphraseChanged(text: String) {
        val chars = text.toCharArray()
        val strength = PassphraseQualityHelper.evaluate(chars)
        Arrays.fill(chars, '\u0000')

        _uiState.update {
            it.copy(
                passphrase = text,
                strengthResult = strength,
                errorMessage = null,
            )
        }
    }

    fun onConfirmPassphraseChanged(text: String) {
        _uiState.update {
            it.copy(
                confirmPassphrase = text,
                errorMessage = null,
            )
        }
    }

    fun applySuggestedPassphrase(suggested: String) {
        val chars = suggested.toCharArray()
        val strength = PassphraseQualityHelper.evaluate(chars)
        Arrays.fill(chars, '\u0000')

        _uiState.update {
            it.copy(
                passphrase = suggested,
                confirmPassphrase = suggested,
                strengthResult = strength,
                isPassphraseVisible = true,
                isConfirmVisible = true,
                errorMessage = null,
            )
        }
    }

    fun togglePassphraseVisibility() {
        _uiState.update { it.copy(isPassphraseVisible = !it.isPassphraseVisible) }
    }

    fun toggleConfirmVisibility() {
        _uiState.update { it.copy(isConfirmVisible = !it.isConfirmVisible) }
    }

    fun createVault(iterations: Int = KeyDerivation.DEFAULT_PBKDF2_ITERATIONS) {
        val state = _uiState.value
        if (state.passphrase != state.confirmPassphrase) {
            _uiState.update { it.copy(errorMessage = "Passphrases do not match") }
            return
        }

        val strength = state.strengthResult
        if (strength == null || !strength.isAcceptable) {
            _uiState.update {
                it.copy(errorMessage = strength?.rejectionReason ?: "Passphrase does not meet requirements")
            }
            return
        }

        _uiState.update { it.copy(isDeriving = true, errorMessage = null) }

        viewModelScope.launch {
            val passChars = state.passphrase.toCharArray()
            val creationResult = withContext(defaultDispatcher) {
                vaultKeyManager.createVault(passChars, pbkdf2Iterations = iterations)
            }

            if (creationResult.isFailure) {
                Arrays.fill(passChars, '\u0000')
                _uiState.update {
                    it.copy(
                        isDeriving = false,
                        errorMessage = (creationResult as CryptoResult.Failure).message,
                    )
                }
                return@launch
            }

            val unlockResult = withContext(defaultDispatcher) {
                vaultKeyManager.unlockWithPassphrase(passChars)
            }
            Arrays.fill(passChars, '\u0000')

            if (unlockResult.isFailure) {
                _uiState.update {
                    it.copy(
                        isDeriving = false,
                        errorMessage = (unlockResult as CryptoResult.Failure).message,
                    )
                }
                return@launch
            }

            val session = (unlockResult as CryptoResult.Success).data
            activeSession = session

            _uiState.update {
                it.copy(
                    passphrase = "",
                    confirmPassphrase = "",
                    isDeriving = false,
                )
            }

            val availability = biometricAuthenticator.canAuthenticate()
            if (availability == BiometricAvailability.AVAILABLE) {
                _uiState.update {
                    it.copy(
                        currentStep = VaultSetupStep.BIOMETRIC_OFFER,
                        biometricAvailability = availability,
                    )
                }
            } else {
                lockManager.onUnlocked(session)
            }
        }
    }

    fun enableBiometric(
        activity: FragmentActivity?,
        title: String,
        subtitle: String?,
        negativeButtonText: String,
    ) {
        val session = activeSession ?: return
        viewModelScope.launch {
            val cipherResult = vaultKeyManager.prepareBiometricEncryptCipher()
            if (cipherResult.isFailure) {
                _uiState.update {
                    it.copy(errorMessage = (cipherResult as CryptoResult.Failure).message)
                }
                return@launch
            }

            val cipher = (cipherResult as CryptoResult.Success).data
            val bioResult = biometricAuthenticator.authenticateForEncrypt(
                activity = activity,
                cipher = cipher,
                title = title,
                subtitle = subtitle,
                negativeButtonText = negativeButtonText,
            )

            when (bioResult) {
                is BiometricResult.Success -> {
                    vaultKeyManager.enableBiometricUnlock(session, bioResult.authenticatedCipher)
                    lockManager.onUnlocked(session)
                }
                is BiometricResult.Cancelled, is BiometricResult.UserFallback -> {
                    // User dismissed; can retry or skip
                }
                is BiometricResult.Lockout -> {
                    _uiState.update { it.copy(errorMessage = "Biometric locked out. Please skip for now.") }
                }
                is BiometricResult.KeyInvalidated, is BiometricResult.Error -> {
                    _uiState.update { it.copy(errorMessage = "Biometric setup failed. You can enable it in Settings.") }
                }
            }
        }
    }

    fun skipBiometric() {
        val session = activeSession ?: return
        lockManager.onUnlocked(session)
    }

    override fun onCleared() {
        super.onCleared()
        if (lockManager.state.value !is LockState.Unlocked) {
            activeSession?.lock()
            activeSession = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultSetupScreen(
    viewModel: VaultSetupViewModel,
    modifier: Modifier = Modifier,
) {
    WindowSecurityEffect()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSuggestSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_setup_title)) },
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
            when (state.currentStep) {
                VaultSetupStep.EXPLAIN -> {
                    Spacer(modifier = Modifier.height(16.dp))
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.vault_setup_step_explain_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.vault_setup_step_explain_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = state.isAcknowledged,
                            onCheckedChange = viewModel::setAcknowledged,
                        )
                        Text(
                            text = stringResource(R.string.vault_setup_ack_text),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Button(
                        onClick = viewModel::proceedToCreatePassphrase,
                        enabled = state.isAcknowledged,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.vault_setup_continue))
                    }
                }

                VaultSetupStep.CREATE_PASSPHRASE -> {
                    Spacer(modifier = Modifier.height(16.dp))
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.vault_setup_create_passphrase_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { showSuggestSheet = true },
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.vault_setup_suggest_passphrase))
                        }
                    }

                    OutlinedTextField(
                        value = state.passphrase,
                        onValueChange = viewModel::onPassphraseChanged,
                        label = { Text(stringResource(R.string.vault_setup_passphrase_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = if (state.isPassphraseVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        trailingIcon = {
                            IconButton(onClick = viewModel::togglePassphraseVisibility) {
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

                    state.strengthResult?.let { strength ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val progress = when (strength.strength) {
                                PassphraseStrength.VERY_WEAK -> 0.2f
                                PassphraseStrength.WEAK -> 0.4f
                                PassphraseStrength.FAIR -> 0.6f
                                PassphraseStrength.GOOD -> 0.8f
                                PassphraseStrength.STRONG -> 1.0f
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            )
                            val labelRes = when (strength.strength) {
                                PassphraseStrength.VERY_WEAK -> R.string.vault_setup_strength_very_weak
                                PassphraseStrength.WEAK -> R.string.vault_setup_strength_weak
                                PassphraseStrength.FAIR -> R.string.vault_setup_strength_fair
                                PassphraseStrength.GOOD -> R.string.vault_setup_strength_good
                                PassphraseStrength.STRONG -> R.string.vault_setup_strength_strong
                            }
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.confirmPassphrase,
                        onValueChange = viewModel::onConfirmPassphraseChanged,
                        label = { Text(stringResource(R.string.vault_setup_confirm_passphrase_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = if (state.isConfirmVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        trailingIcon = {
                            IconButton(onClick = viewModel::toggleConfirmVisibility) {
                                Icon(
                                    imageVector = if (state.isConfirmVisible) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = null,
                                )
                            }
                        },
                    )

                    AnimatedVisibility(visible = state.errorMessage != null) {
                        Text(
                            text = state.errorMessage ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    if (state.passphrase.isNotEmpty() && state.passphrase == state.confirmPassphrase) {
                        Text(
                            text = stringResource(R.string.vault_setup_passphrase_write_down_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (state.isDeriving) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text(
                                text = stringResource(R.string.vault_setup_deriving),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        Button(
                            onClick = { viewModel.createVault() },
                            enabled = state.strengthResult?.isAcceptable == true &&
                                state.passphrase.isNotEmpty() &&
                                state.confirmPassphrase.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.vault_setup_create_button))
                        }
                    }
                }

                VaultSetupStep.BIOMETRIC_OFFER -> {
                    Spacer(modifier = Modifier.height(16.dp))
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.vault_setup_biometric_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.vault_setup_biometric_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    AnimatedVisibility(visible = state.errorMessage != null) {
                        Text(
                            text = state.errorMessage ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    val promptTitle = stringResource(R.string.vault_unlock_biometric_prompt_title)
                    val promptSubtitle = stringResource(R.string.vault_unlock_biometric_prompt_subtitle)
                    val negativeBtn = stringResource(R.string.action_cancel)

                    Button(
                        onClick = {
                            val activity = context.findActivity() as? FragmentActivity
                            if (activity != null) {
                                viewModel.enableBiometric(
                                    activity = activity,
                                    title = promptTitle,
                                    subtitle = promptSubtitle,
                                    negativeButtonText = negativeBtn,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.vault_setup_biometric_enable_button))
                    }

                    OutlinedButton(
                        onClick = viewModel::skipBiometric,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.vault_setup_biometric_skip_button))
                    }
                }
            }
        }
    }

    if (showSuggestSheet) {
        GeneratorSheet(
            onDismissRequest = { showSuggestSheet = false },
            onSecretSelected = { suggested ->
                viewModel.applySuggestedPassphrase(suggested)
                showSuggestSheet = false
            },
            initialMode = GeneratorMode.PASSPHRASE,
            initialWordCount = 6,
        )
    }
}

