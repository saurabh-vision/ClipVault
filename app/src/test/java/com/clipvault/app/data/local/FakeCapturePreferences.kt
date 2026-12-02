package com.clipvault.app.data.local

import com.clipvault.app.features.rules.ClipRule
import com.clipvault.app.features.rules.ExcludedApps
import com.clipvault.app.features.rules.OtpExpiry
import com.clipvault.app.features.rules.RuleValidation
import com.clipvault.app.features.rules.RulesJsonSerializer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeCapturePreferences(
    initialSettings: CaptureSettings = CaptureSettings(),
    initialRules: List<ClipRule> = emptyList(),
) : CapturePreferences {

    private val _settingsFlow = MutableStateFlow(initialSettings)
    override val captureSettingsFlow: Flow<CaptureSettings> = _settingsFlow.asStateFlow()

    private var rawRulesJson: String? = if (initialRules.isEmpty()) {
        null
    } else {
        RulesJsonSerializer.encode(initialRules).getOrNull()
    }

    private val _rulesStateFlow = MutableStateFlow(
        RulesPreferenceState(rules = initialRules, rulesParseError = false),
    )
    override val rulesStateFlow: Flow<RulesPreferenceState> = _rulesStateFlow.asStateFlow()

    override suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        _settingsFlow.update { it.copy(autoCaptureEnabled = enabled) }
    }

    override suspend fun setPauseCaptureUntil(untilMillis: Long?) {
        _settingsFlow.update { it.copy(pauseCaptureUntil = untilMillis) }
    }

    override suspend fun setSaveSystemSensitive(save: Boolean) {
        _settingsFlow.update { it.copy(saveSystemSensitive = save) }
    }

    override suspend fun setSkipIncognitoFields(skip: Boolean) {
        _settingsFlow.update { it.copy(skipIncognitoFields = skip) }
    }

    override suspend fun setSensitiveHandling(handling: SensitiveHandling) {
        _settingsFlow.update { it.copy(sensitiveHandling = handling) }
    }

    override suspend fun setShowSavedIndicator(show: Boolean) {
        _settingsFlow.update { it.copy(showSavedIndicator = show) }
    }

    override suspend fun setShowShareConfirmation(show: Boolean) {
        _settingsFlow.update { it.copy(showShareConfirmation = show) }
    }

    override suspend fun setExcludedPackages(packages: Set<String>): Result<Unit> {
        val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cleaned.size > ExcludedApps.MAX_EXCLUDED_PACKAGES) {
            return Result.failure(IllegalArgumentException("Maximum excluded apps limit reached"))
        }
        val invalid = cleaned.firstOrNull { !ExcludedApps.isValidPackageName(it) }
        if (invalid != null) {
            return Result.failure(IllegalArgumentException("Invalid package name: $invalid"))
        }
        _settingsFlow.update { it.copy(excludedPackages = cleaned) }
        return Result.success(Unit)
    }

    override suspend fun addExcludedPackage(packageName: String): Result<Unit> {
        val trimmed = packageName.trim()
        val current = ExcludedApps.sanitizeStoredPackages(_settingsFlow.value.excludedPackages)
        val error = ExcludedApps.validatePackageInput(trimmed, current)
        if (error != null) {
            return Result.failure(IllegalArgumentException(error.name))
        }
        _settingsFlow.update { it.copy(excludedPackages = current + trimmed) }
        return Result.success(Unit)
    }

    override suspend fun removeExcludedPackage(packageName: String) {
        val trimmed = packageName.trim()
        _settingsFlow.update { it.copy(excludedPackages = it.excludedPackages - trimmed) }
    }

    override suspend fun setHideClipsInExcludedApps(hide: Boolean) {
        _settingsFlow.update { it.copy(hideClipsInExcludedApps = hide) }
    }

    override suspend fun setOtpExpiry(expiry: OtpExpiry) {
        _settingsFlow.update { it.copy(otpExpiry = expiry) }
    }

    override suspend fun setOngoingNotificationEnabled(enabled: Boolean) {
        _settingsFlow.update { it.copy(ongoingNotificationEnabled = enabled) }
    }

    override suspend fun setRules(rules: List<ClipRule>): Result<Unit> {
        if (rules.size > RuleValidation.MAX_RULES) {
            return Result.failure(IllegalArgumentException("Maximum ${RuleValidation.MAX_RULES} rules allowed"))
        }
        val encodedResult = RulesJsonSerializer.encode(rules)
        val jsonStr = encodedResult.getOrElse { return Result.failure(it) }
        rawRulesJson = jsonStr
        _rulesStateFlow.value = RulesPreferenceState(rules = rules, rulesParseError = false)
        return Result.success(Unit)
    }

    override suspend fun resetRules() {
        rawRulesJson = null
        _rulesStateFlow.value = RulesPreferenceState(rules = emptyList(), rulesParseError = false)
    }

    override suspend fun readRawRulesJson(): String? = rawRulesJson

    fun writeRawRulesJsonForTest(raw: String) {
        rawRulesJson = raw
        val decoded = RulesJsonSerializer.decode(raw)
        _rulesStateFlow.value = RulesPreferenceState(
            rules = decoded.rules,
            rulesParseError = decoded.parseError,
        )
    }
}

