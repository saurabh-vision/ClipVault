package com.clipvault.app.features.settings

import android.content.Context
import android.content.Intent
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.app.core.util.AppErrorMapper
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.data.local.AppDatabase
import com.clipvault.app.data.local.BackupMetadata
import com.clipvault.app.data.local.AutoLockTimeout
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.CaptureSettings
import com.clipvault.app.data.local.ClearDelay
import com.clipvault.app.data.local.HealthPreferences
import com.clipvault.app.data.local.HistoryRetention
import com.clipvault.app.data.local.KeyHeight
import com.clipvault.app.data.local.KeyboardMode
import com.clipvault.app.data.local.KeyboardPreferences
import com.clipvault.app.data.local.KeyboardSettings
import com.clipvault.app.data.local.OnboardingPreferences
import com.clipvault.app.data.local.RetentionPreferences
import com.clipvault.app.data.local.RetentionSettings
import com.clipvault.app.data.local.SecurityPreferences
import com.clipvault.app.data.local.SecuritySettings
import com.clipvault.app.data.local.SensitiveHandling
import com.clipvault.app.data.local.ToolsPreferences
import com.clipvault.app.data.local.ToolsSettings
import com.clipvault.app.data.local.TrashRetention
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.clips.MaintenanceResult
import com.clipvault.app.features.stats.StatsCounterType
import com.clipvault.app.features.stats.StatsCounters
import com.clipvault.app.features.health.HealthSettings
import com.clipvault.app.features.health.OldPasswordThreshold
import com.clipvault.app.features.keyboard.KeyboardStatusChecker
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.security.BiometricAuthenticator
import com.clipvault.app.security.BiometricAvailability
import com.clipvault.app.security.BiometricResult
import com.clipvault.app.security.CryptoError
import com.clipvault.app.security.CryptoResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.map
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Preview model for user confirmation before shortening history retention.
 */
data class HistoryChangePreview(
    val retention: HistoryRetention,
    val affectedCount: Int,
)

/**
 * System status of the ClipVault InputMethodService.
 */
enum class KeyboardStatus {
    NOT_ENABLED,
    ENABLED_NOT_SELECTED,
    ACTIVE,
}

/**
 * ViewModel managing settings preferences, retention configurations, and storage calculations.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class SettingsViewModel @Inject constructor(
    private val retentionPreferences: RetentionPreferences,
    private val keyboardPreferences: KeyboardPreferences,
    private val keyboardStatusChecker: KeyboardStatusChecker,
    private val clipRepository: ClipRepository,
    private val timeProvider: TimeProvider,
    private val capturePreferences: CapturePreferences,
    private val securityPreferences: SecurityPreferences,
    private val lockManager: LockManager,
    private val vaultKeyManager: VaultKeyManager,
    private val biometricAuthenticator: BiometricAuthenticator,
    private val healthPreferences: HealthPreferences,
    private val backupPreferences: com.clipvault.app.data.local.BackupPreferences,
    private val vaultDao: com.clipvault.app.data.local.dao.VaultDao,
    private val toolsPreferences: ToolsPreferences,
    private val autofillPreferences: com.clipvault.app.data.local.AutofillPreferences? = null,
    private val statsCounters: StatsCounters? = null,
    private val scanPreferences: com.clipvault.app.data.local.ScanPreferences? = null,
    private val templatePreferences: com.clipvault.app.data.local.TemplatePreferences? = null,
    private val clearAllDataUseCase: ClearAllDataUseCase? = null,
    private val onboardingPreferences: OnboardingPreferences? = null,
    private val settingsResetUseCase: SettingsResetUseCase? = null,
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    val autofillSettings: StateFlow<com.clipvault.app.data.local.AutofillSettings> = autofillPreferences?.settingsFlow
        ?.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = com.clipvault.app.data.local.AutofillSettings(),
        ) ?: MutableStateFlow(com.clipvault.app.data.local.AutofillSettings()).asStateFlow()

    private val _isAutofillActive = MutableStateFlow(false)
    val isAutofillActive: StateFlow<Boolean> = _isAutofillActive.asStateFlow()

    fun refreshAutofillStatus(ctx: Context) {
        val afm = ctx.getSystemService(android.view.autofill.AutofillManager::class.java)
        val active = afm != null && afm.isAutofillSupported && afm.hasEnabledAutofillServices()
        _isAutofillActive.value = active
    }

    fun setAutofillMatchingMode(mode: com.clipvault.app.data.local.MatchingMode) {
        viewModelScope.launch {
            autofillPreferences?.setMatchingMode(mode)
        }
    }

    fun setAutofillAllowNonHttps(allow: Boolean) {
        viewModelScope.launch {
            autofillPreferences?.setAllowOnNonHttps(allow)
        }
    }

    fun setAutofillOfferToSave(offer: Boolean) {
        viewModelScope.launch {
            autofillPreferences?.setOfferToSaveLogins(offer)
        }
    }

    fun setAutofillShowUnlockPrompt(show: Boolean) {
        viewModelScope.launch {
            autofillPreferences?.setShowUnlockPrompt(show)
        }
    }

    val lastBackupMetadata: StateFlow<BackupMetadata?> = backupPreferences.lastBackupInfoFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = null,
        )

    val shouldShowBackupBanner: StateFlow<Boolean> = combine(
        clipRepository.observeCounts(),
        vaultDao.observeSummaries(),
        backupPreferences.lastBackupInfoFlow,
    ) { clipCounts, vaultSummaries, backupMeta ->
        com.clipvault.app.data.local.BackupPreferences.shouldShowBackupBanner(
            activeClipCount = clipCounts.activeCount,
            vaultEntryCount = vaultSummaries.size,
            lastBackupTimestamp = backupMeta?.timestamp,
            nowMillis = timeProvider.nowMillis(),
        )
    }.flowOn(ioDispatcher).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = false,
    )

    val healthSettings: StateFlow<HealthSettings> = healthPreferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = HealthSettings(),
        )

    fun setOldPasswordThreshold(threshold: OldPasswordThreshold) {
        viewModelScope.launch {
            healthPreferences.setOldPasswordThreshold(threshold)
        }
    }

    fun setSuggestTotp(enabled: Boolean) {
        viewModelScope.launch {
            healthPreferences.setSuggestTotp(enabled)
        }
    }

    fun clearAllIgnoredIssues() {
        viewModelScope.launch {
            healthPreferences.clearAllIgnored()
        }
    }

    val securitySettings: StateFlow<SecuritySettings> = securityPreferences.securitySettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = SecuritySettings(),
        )

    val lockState: StateFlow<LockState> = lockManager.state

    val isBiometricAvailable: Boolean
        get() = biometricAuthenticator.canAuthenticate() == BiometricAvailability.AVAILABLE

    private val _isBiometricEnabled = MutableStateFlow(vaultKeyManager.isBiometricEnabled())
    val isBiometricEnabled: StateFlow<Boolean> = _isBiometricEnabled.asStateFlow()

    fun refreshBiometricStatus() {
        _isBiometricEnabled.value = vaultKeyManager.isBiometricEnabled()
    }

    val retentionSettings: StateFlow<RetentionSettings> = retentionPreferences.retentionSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = RetentionSettings(),
        )

    val keyboardSettings: StateFlow<KeyboardSettings> = keyboardPreferences.keyboardSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = KeyboardSettings(),
        )

    val captureSettings: StateFlow<CaptureSettings> = capturePreferences.captureSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = CaptureSettings(),
        )

    val toolsSettings: StateFlow<ToolsSettings> = toolsPreferences.toolsSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = ToolsSettings(),
        )

    val rulesCount: StateFlow<Int> = capturePreferences.rulesStateFlow
        .map { it.rules.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = 0,
        )

    private val _keyboardStatus = MutableStateFlow(KeyboardStatus.NOT_ENABLED)
    val keyboardStatus: StateFlow<KeyboardStatus> = _keyboardStatus.asStateFlow()

    private val _historyPreview = MutableStateFlow<HistoryChangePreview?>(null)
    val historyPreview: StateFlow<HistoryChangePreview?> = _historyPreview.asStateFlow()

    private val _cleanupResult = MutableSharedFlow<MaintenanceResult>()
    val cleanupResult: SharedFlow<MaintenanceResult> = _cleanupResult.asSharedFlow()

    private val storageRefreshTrigger = MutableStateFlow(0L)

    val storageInfo: StateFlow<StorageInfo> = combine(
        clipRepository.observeCounts(),
        storageRefreshTrigger,
    ) { counts, _ ->
        val sizeBytes = calculateDbSizeBytes()
        val cacheBytes = calculateDirSizeBytes(context.cacheDir)
        val tessdataBytes = calculateDirSizeBytes(File(context.filesDir, "tessdata"))
        StorageInfo(
            totalClips = counts.activeCount + counts.trashCount,
            activeClips = counts.activeCount,
            trashClips = counts.trashCount,
            dbSizeBytes = sizeBytes,
            cacheBytes = cacheBytes,
            tessdataBytes = tessdataBytes,
            formattedSize = formatByteSize(sizeBytes),
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = StorageInfo(),
        )

    init {
        refreshKeyboardStatus()
    }

    fun refreshKeyboardStatus() {
        val isEnabled = keyboardStatusChecker.isEnabled()
        val isSelected = keyboardStatusChecker.isSelected()
        _keyboardStatus.value = when {
            !isEnabled -> KeyboardStatus.NOT_ENABLED
            !isSelected -> KeyboardStatus.ENABLED_NOT_SELECTED
            else -> KeyboardStatus.ACTIVE
        }
    }

    fun setKeyboardMode(mode: KeyboardMode) {
        viewModelScope.launch {
            keyboardPreferences.setKeyboardMode(mode)
        }
    }

    fun setKeyboardHaptics(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setHapticsEnabled(enabled)
        }
    }

    fun setKeyboardSound(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setSoundEnabled(enabled)
        }
    }

    fun setKeyPreviewsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setKeyPreviewsEnabled(enabled)
        }
    }

    fun setAutoCapitalizeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setAutoCapitalizeEnabled(enabled)
        }
    }

    fun setNumberRowEnabled(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setNumberRowEnabled(enabled)
        }
    }

    fun setDoubleSpacePeriodEnabled(enabled: Boolean) {
        viewModelScope.launch {
            keyboardPreferences.setDoubleSpacePeriodEnabled(enabled)
        }
    }

    fun setKeyHeight(height: KeyHeight) {
        viewModelScope.launch {
            keyboardPreferences.setKeyHeight(height)
        }
    }

    fun createKeyboardSettingsIntent(): Intent {
        return keyboardStatusChecker.createInputMethodSettingsIntent()
    }

    fun showKeyboardPicker() {
        keyboardStatusChecker.showInputMethodPicker()
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            capturePreferences.setAutoCaptureEnabled(enabled)
        }
    }

    fun pauseCaptureFor(durationMillis: Long) {
        val until = timeProvider.nowMillis() + durationMillis
        viewModelScope.launch {
            capturePreferences.setPauseCaptureUntil(until)
        }
    }

    fun pauseCaptureIndefinitely() {
        viewModelScope.launch {
            capturePreferences.setPauseCaptureUntil(Long.MAX_VALUE)
        }
    }

    fun resumeCapture() {
        viewModelScope.launch {
            capturePreferences.setPauseCaptureUntil(null)
        }
    }

    fun setSaveSystemSensitive(save: Boolean) {
        viewModelScope.launch {
            capturePreferences.setSaveSystemSensitive(save)
        }
    }

    fun setSkipIncognitoFields(skip: Boolean) {
        viewModelScope.launch {
            capturePreferences.setSkipIncognitoFields(skip)
        }
    }

    fun setSensitiveHandling(handling: SensitiveHandling) {
        viewModelScope.launch {
            capturePreferences.setSensitiveHandling(handling)
        }
    }

    fun setShowSavedIndicator(show: Boolean) {
        viewModelScope.launch {
            capturePreferences.setShowSavedIndicator(show)
        }
    }

    fun setShowShareConfirmation(show: Boolean) {
        viewModelScope.launch {
            capturePreferences.setShowShareConfirmation(show)
        }
    }

    fun setOtpExpiry(expiry: OtpExpiry) {
        viewModelScope.launch {
            capturePreferences.setOtpExpiry(expiry)
        }
    }

    fun setOngoingNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            capturePreferences.setOngoingNotificationEnabled(enabled)
        }
    }

    fun setHideClipsInExcludedApps(hide: Boolean) {
        viewModelScope.launch {
            capturePreferences.setHideClipsInExcludedApps(hide)
        }
    }

    fun setTrashRetention(retention: TrashRetention) {
        viewModelScope.launch {
            retentionPreferences.setTrashRetention(retention)
            triggerStorageRefresh()
        }
    }

    fun requestHistoryRetentionChange(retention: HistoryRetention) {
        if (retention == HistoryRetention.FOREVER || retention.days == null) {
            confirmHistoryRetentionChange(retention)
            return
        }

        viewModelScope.launch(ioDispatcher) {
            val now = timeProvider.nowMillis()
            val cutoff = now - (retention.days.toLong() * MILLIS_PER_DAY)
            val affected = clipRepository.countOldActiveForHistoryRetention(cutoff)
            if (affected > 0) {
                _historyPreview.value = HistoryChangePreview(retention, affected)
            } else {
                confirmHistoryRetentionChange(retention)
            }
        }
    }

    fun confirmHistoryRetentionChange(retention: HistoryRetention) {
        viewModelScope.launch {
            _historyPreview.value = null
            retentionPreferences.setHistoryRetention(retention)
            val result = clipRepository.runMaintenance()
            if (result.expiredDeleted > 0) {
                statsCounters?.increment(StatsCounterType.EXPIRED_DELETED, result.expiredDeleted)
            }
            triggerStorageRefresh()
        }
    }

    fun dismissHistoryPreview() {
        _historyPreview.value = null
    }

    fun setAutoDeleteExpired(enabled: Boolean) {
        viewModelScope.launch {
            retentionPreferences.setAutoDeleteExpired(enabled)
            triggerStorageRefresh()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            clipRepository.emptyTrash()
            triggerStorageRefresh()
        }
    }

    fun runCleanupNow() {
        viewModelScope.launch {
            val result = clipRepository.runMaintenance()
            if (result.expiredDeleted > 0) {
                statsCounters?.increment(StatsCounterType.EXPIRED_DELETED, result.expiredDeleted)
            }
            _cleanupResult.emit(result)
            triggerStorageRefresh()
        }
    }

    fun triggerStorageRefresh() {
        storageRefreshTrigger.value = timeProvider.nowMillis()
    }

    fun clearCacheOnly() {
        viewModelScope.launch(ioDispatcher) {
            runCatching {
                context.cacheDir?.listFiles()?.forEach { child ->
                    child.deleteRecursively()
                }
            }
            triggerStorageRefresh()
        }
    }

    fun clearRememberedTemplateValues() {
        viewModelScope.launch {
            templatePreferences?.clearAllSavedValues()
        }
    }

    private fun calculateDirSizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        return try {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    private fun calculateDbSizeBytes(): Long {
        return try {
            val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            val walFile = File("${dbFile.path}-wal")
            val shmFile = File("${dbFile.path}-shm")
            listOf(dbFile, walFile, shmFile)
                .filter { it.exists() }
                .sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        viewModelScope.launch {
            securityPreferences.setAutoLockTimeout(timeout)
        }
    }

    fun setLockOnScreenOff(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setLockOnScreenOff(enabled)
        }
    }

    fun setBlockScreenshotsGlobally(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setBlockScreenshotsGlobally(enabled)
        }
    }

    fun setClearDelay(delay: ClearDelay) {
        viewModelScope.launch {
            securityPreferences.setClearDelay(delay)
        }
    }

    fun setClearOnLock(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setClearOnLock(enabled)
        }
    }

    fun setApplyToSensitiveClips(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setApplyToSensitiveClips(enabled)
        }
    }

    fun setHideCodesUntilTapped(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setHideCodesUntilTapped(enabled)
        }
    }

    fun setGroupCodeDigits(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setGroupCodeDigits(enabled)
        }
    }

    fun setShowTimeWarning(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setShowTimeWarning(enabled)
        }
    }

    fun lockVaultNow() {
        lockManager.lock()
    }

    fun setShowActionButton(show: Boolean) {
        viewModelScope.launch {
            toolsPreferences.setShowActionButton(show)
        }
    }

    fun setStripTrackingOnOpen(strip: Boolean) {
        viewModelScope.launch {
            toolsPreferences.setStripTrackingOnOpen(strip)
        }
    }

    fun setWarnLookalikeLinks(warn: Boolean) {
        viewModelScope.launch {
            toolsPreferences.setWarnLookalikeLinks(warn)
        }
    }

    suspend fun changePassphrase(
        currentPassphrase: CharArray,
        newPassphrase: CharArray,
    ): CryptoResult<Unit> {
        val result = vaultKeyManager.changePassphrase(
            oldPassphrase = currentPassphrase,
            newPassphrase = newPassphrase,
        )
        refreshBiometricStatus()
        return result
    }

    suspend fun disableBiometricUnlock(): CryptoResult<Unit> {
        val result = vaultKeyManager.disableBiometricUnlock()
        refreshBiometricStatus()
        return result
    }

    suspend fun enableBiometricUnlock(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
    ): CryptoResult<Unit> {
        val currentLockState = lockManager.state.value
        if (currentLockState !is LockState.Unlocked) {
            return CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Unlock vault first to configure biometric unlock")
        }

        val cipherResult = vaultKeyManager.prepareBiometricEncryptCipher()
        if (cipherResult.isFailure) return cipherResult.map { }
        val cipher = (cipherResult as CryptoResult.Success).data

        val bioResult = biometricAuthenticator.authenticateForEncrypt(
            activity = activity,
            cipher = cipher,
            title = title,
            subtitle = subtitle,
            negativeButtonText = negativeButtonText,
        )

        return when (bioResult) {
            is BiometricResult.Success -> {
                val wrapResult = vaultKeyManager.enableBiometricUnlock(
                    currentLockState.session,
                    bioResult.authenticatedCipher,
                )
                refreshBiometricStatus()
                wrapResult
            }
            is BiometricResult.Cancelled, is BiometricResult.UserFallback -> {
                CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Biometric authentication cancelled")
            }
            is BiometricResult.Lockout -> {
                CryptoResult.Failure(CryptoError.AUTH_REQUIRED, "Biometric locked out")
            }
            is BiometricResult.KeyInvalidated, is BiometricResult.Error -> {
                CryptoResult.Failure(CryptoError.UNKNOWN, "Biometric authentication failed")
            }
        }
    }

    val scanSettings: StateFlow<com.clipvault.app.data.local.ScanSettings> = scanPreferences?.scanSettingsFlow
        ?.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = com.clipvault.app.data.local.ScanSettings(),
        ) ?: MutableStateFlow(com.clipvault.app.data.local.ScanSettings()).asStateFlow()

    fun setOcrLanguage(language: String) {
        viewModelScope.launch { scanPreferences?.setOcrLanguage(language) }
    }

    fun setEnhanceContrast(enhance: Boolean) {
        viewModelScope.launch { scanPreferences?.setEnhanceContrast(enhance) }
    }

    fun setCopyOcrResultAutomatically(autoCopy: Boolean) {
        viewModelScope.launch { scanPreferences?.setCopyOcrResultAutomatically(autoCopy) }
    }

    fun setWidgetClipCount(count: Int) {
        viewModelScope.launch { scanPreferences?.setWidgetClipCount(count) }
    }

    fun setWidgetIncludeFavorites(include: Boolean) {
        viewModelScope.launch { scanPreferences?.setWidgetIncludeFavorites(include) }
    }

    fun setWidgetShowText(show: Boolean) {
        viewModelScope.launch { scanPreferences?.setWidgetShowText(show) }
    }

    private val _isClearingAllData = MutableStateFlow(false)
    val isClearingAllData: StateFlow<Boolean> = _isClearingAllData.asStateFlow()

    private val _clearAllDataEvents = MutableSharedFlow<ClearAllDataEvent>(extraBufferCapacity = 1)
    val clearAllDataEvents: SharedFlow<ClearAllDataEvent> = _clearAllDataEvents.asSharedFlow()

    val isTileConfirmed: StateFlow<Boolean> = onboardingPreferences?.onboardingStateFlow
        ?.map { it.tileConfirmed }
        ?.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
            initialValue = false,
        ) ?: MutableStateFlow(false).asStateFlow()

    private val _resetEvents = MutableSharedFlow<SettingsCategory>(extraBufferCapacity = 1)
    val resetEvents: SharedFlow<SettingsCategory> = _resetEvents.asSharedFlow()

    private var lastUndoAction: (suspend () -> Unit)? = null

    fun resetCategory(category: SettingsCategory) {
        val resetter = settingsResetUseCase ?: return
        viewModelScope.launch {
            when (category) {
                SettingsCategory.KEYBOARD_CAPTURE -> {
                    val snap = resetter.resetKeyboardAndCapture()
                    lastUndoAction = { resetter.restoreKeyboardAndCapture(snap) }
                    _resetEvents.emit(category)
                }
                SettingsCategory.LOOK_LANGUAGE -> {
                    val snap = resetter.resetLookAndLanguage()
                    lastUndoAction = { resetter.restoreLookAndLanguage(snap) }
                    _resetEvents.emit(category)
                }
                SettingsCategory.PRIVACY_SECURITY -> {
                    val snap = resetter.resetPrivacyAndSecurity()
                    lastUndoAction = { resetter.restorePrivacyAndSecurity(snap) }
                    _resetEvents.emit(category)
                }
                SettingsCategory.DATA_STORAGE -> {
                    val snap = resetter.resetDataAndStorage()
                    lastUndoAction = { resetter.restoreDataAndStorage(snap) }
                    _resetEvents.emit(category)
                }
                SettingsCategory.BACKUP_RESTORE, SettingsCategory.HELP_ABOUT -> Unit
            }
        }
    }

    fun undoLastReset() {
        val undo = lastUndoAction ?: return
        lastUndoAction = null
        viewModelScope.launch { undo() }
    }

    fun clearClipboardHistory() {
        viewModelScope.launch(ioDispatcher) {
            val activeIds = clipRepository.observeActive().first().map { it.id }
            if (activeIds.isNotEmpty()) {
                clipRepository.moveToTrash(activeIds)
            }
        }
    }

    fun clearAllData() {
        val useCase = clearAllDataUseCase ?: return
        if (_isClearingAllData.value) return
        viewModelScope.launch {
            _isClearingAllData.value = true
            try {
                when (val result = useCase.execute()) {
                    is ClearAllDataResult.Success -> _clearAllDataEvents.emit(ClearAllDataEvent.Success)
                    is ClearAllDataResult.PartialFailure -> {
                        val msgRes = AppErrorMapper.messageResId(AppErrorMapper.classify(result.error))
                        _clearAllDataEvents.emit(ClearAllDataEvent.Failure(msgRes))
                    }
                }
            } finally {
                _isClearingAllData.value = false
            }
        }
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
    }
}

sealed interface ClearAllDataEvent {
    data object Success : ClearAllDataEvent
    data class Failure(val messageResId: Int) : ClearAllDataEvent
}

