package com.clipvault.app.features.rules

import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.clips.ClassificationResult
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.features.folders.FolderRepository
import com.clipvault.app.features.folders.FolderScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure Kotlin, deterministic evaluation engine for clip rules.
 *
 * Semantics:
 * - Rules are evaluated top-to-bottom; disabled or empty-condition rules are skipped.
 * - All conditions within a rule must match (logical AND).
 * - Text conditions analyze at most the first [RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH] chars.
 * - [RuleAction.DontSave] sets [RuleOutcome.dontSave] and halts evaluation ONLY when
 *   [RuleContext.source] is [ClipSource.KEYBOARD]. For explicit/manual/share sources,
 *   [RuleAction.DontSave] is ignored and reported via [RuleOutcome.dontSaveOverridden].
 * - Other actions follow first-matching-rule-wins semantics per action kind.
 */
object RuleEngine {

    private class EvaluationAccumulator {
        var dontSave = false
        var dontSaveOverridden = false
        var expireAfterMillis: Long? = null
        var markSensitive = false
        var folderId: Long? = null
        val matchedRuleIds = mutableListOf<String>()

        fun apply(
            actions: List<RuleAction>,
            source: ClipSource,
            validFolderIds: Set<Long>?,
        ): Boolean {
            var stopEvaluation = false
            actions.forEach { action ->
                when (action) {
                    RuleAction.DontSave -> {
                        if (source == ClipSource.KEYBOARD) {
                            dontSave = true
                            stopEvaluation = true
                        } else {
                            dontSaveOverridden = true
                        }
                    }
                    is RuleAction.ExpireAfter -> {
                        val inRange = action.durationMillis in
                            RuleValidation.MIN_EXPIRE_MILLIS..RuleValidation.MAX_EXPIRE_MILLIS
                        if (expireAfterMillis == null && inRange) {
                            expireAfterMillis = action.durationMillis
                        }
                    }
                    RuleAction.MarkSensitive -> markSensitive = true
                    is RuleAction.MoveToFolder -> {
                        val folderValid = validFolderIds == null || action.folderId in validFolderIds
                        if (folderId == null && folderValid) {
                            folderId = action.folderId
                        }
                    }
                }
            }
            return stopEvaluation
        }

        fun toOutcome(): RuleOutcome = RuleOutcome(
            dontSave = dontSave,
            dontSaveOverridden = dontSaveOverridden,
            expireAfterMillis = expireAfterMillis,
            markSensitive = markSensitive,
            folderId = folderId,
            matchedRuleIds = matchedRuleIds,
        )
    }

    fun evaluate(
        rules: List<ClipRule>,
        classification: ClassificationResult,
        content: String,
        context: RuleContext,
        validFolderIds: Set<Long>? = null,
    ): RuleOutcome {
        val fullLength = content.length
        val analysisContent = if (fullLength > RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH) {
            content.substring(0, RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH)
        } else {
            content
        }

        val accumulator = EvaluationAccumulator()
        val matchingRules = rules.filter { rule ->
            rule.enabled &&
                rule.conditions.isNotEmpty() &&
                rule.actions.isNotEmpty() &&
                rule.conditions.all { matchesCondition(it, classification, analysisContent, fullLength) }
        }

        var index = 0
        var halted = false
        while (index < matchingRules.size && !halted) {
            val rule = matchingRules[index]
            accumulator.matchedRuleIds.add(rule.id)
            halted = accumulator.apply(rule.actions, context.source, validFolderIds)
            index++
        }

        return accumulator.toOutcome()
    }

    private fun matchesCondition(
        condition: RuleCondition,
        classification: ClassificationResult,
        analysisContent: String,
        fullLength: Int,
    ): Boolean = when (condition) {
        is RuleCondition.TypeIs -> classification.type in condition.types
        is RuleCondition.SensitivityIs -> {
            classification.sensitivity != SensitivityHint.NONE && classification.sensitivity in condition.hints
        }
        is RuleCondition.Contains -> {
            condition.text.isNotEmpty() && analysisContent.contains(condition.text, ignoreCase = condition.ignoreCase)
        }
        is RuleCondition.StartsWith -> {
            condition.text.isNotEmpty() && analysisContent.startsWith(condition.text, ignoreCase = condition.ignoreCase)
        }
        is RuleCondition.LengthAtLeast -> fullLength >= condition.minLength
        is RuleCondition.LengthAtMost -> fullLength <= condition.maxLength
    }
}

/**
 * Result produced by [RuleApplier] combining rule evaluation, built-in OTP expiry preference,
 * and effective sensitivity status.
 */
data class RuleApplicationResult(
    val outcome: RuleOutcome,
    val effectiveSensitive: Boolean,
    val effectiveExpireDurationMillis: Long?,
    val otpExpiry: OtpExpiry,
)

/**
 * Caches rules, OTP expiry preference, and valid CLIPS folder IDs in memory on change
 * without blocking the main thread, and applies them during clip ingestion.
 */
@Singleton
class RuleApplier @Inject constructor(
    private val capturePreferences: CapturePreferences,
    private val folderRepository: FolderRepository? = null,
    @param:ApplicationScope private val appScope: CoroutineScope? = null,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    internal data class CachedSnapshot(
        val rules: List<ClipRule> = emptyList(),
        val otpExpiry: OtpExpiry = OtpExpiry.MIN_10,
        val validClipFolderIds: Set<Long>? = null,
    )

    private val snapshotRef = AtomicReference<CachedSnapshot?>(null)

    private val folderIdsFlow = folderRepository?.observeFolders(FolderScope.CLIPS)
        ?.map { list -> list.map { it.id }.toSet() }
        ?: flowOf(null)

    init {
        appScope?.launch(ioDispatcher) {
            combine(
                capturePreferences.rulesStateFlow,
                capturePreferences.captureSettingsFlow,
                folderIdsFlow,
            ) { rulesState, captureSettings, folderIds ->
                CachedSnapshot(
                    rules = rulesState.rules,
                    otpExpiry = captureSettings.otpExpiry,
                    validClipFolderIds = folderIds,
                )
            }.collect { snapshot ->
                snapshotRef.set(snapshot)
            }
        }
    }

    suspend fun refresh() {
        val loaded = withContext(ioDispatcher) { readSnapshotNow() }
        snapshotRef.set(loaded)
    }

    suspend fun evaluate(
        classification: ClassificationResult,
        content: String,
        source: ClipSource,
        isSensitiveOverride: Boolean? = null,
    ): RuleApplicationResult {
        val snapshot = getSnapshot()
        val outcome = RuleEngine.evaluate(
            rules = snapshot.rules,
            classification = classification,
            content = content,
            context = RuleContext(source = source),
            validFolderIds = snapshot.validClipFolderIds,
        )

        val effectiveSensitive = outcome.markSensitive ||
            (isSensitiveOverride ?: (classification.sensitivity != SensitivityHint.NONE))

        val baselineOtpDuration: Long? = if (classification.expiresInMillis != null) {
            snapshot.otpExpiry.durationMillis
        } else {
            null
        }
        val effectiveExpireDuration = outcome.expireAfterMillis ?: baselineOtpDuration

        return RuleApplicationResult(
            outcome = outcome,
            effectiveSensitive = effectiveSensitive,
            effectiveExpireDurationMillis = effectiveExpireDuration,
            otpExpiry = snapshot.otpExpiry,
        )
    }

    suspend fun resolveOtpDurationMillis(defaultDurationMillis: Long?): Long? {
        if (defaultDurationMillis == null) return null
        val snapshot = getSnapshot()
        return snapshot.otpExpiry.durationMillis
    }

    private suspend fun getSnapshot(): CachedSnapshot {
        if (appScope == null) {
            return withContext(ioDispatcher) { readSnapshotNow() }
        }
        val current = snapshotRef.get()
        if (current != null) return current
        val loaded = withContext(ioDispatcher) { readSnapshotNow() }
        snapshotRef.compareAndSet(null, loaded)
        return snapshotRef.get() ?: loaded
    }

    private suspend fun readSnapshotNow(): CachedSnapshot {
        val rulesState = capturePreferences.rulesStateFlow.first()
        val settings = capturePreferences.captureSettingsFlow.first()
        val folderIds = folderIdsFlow.first()
        return CachedSnapshot(
            rules = rulesState.rules,
            otpExpiry = settings.otpExpiry,
            validClipFolderIds = folderIds,
        )
    }
}

