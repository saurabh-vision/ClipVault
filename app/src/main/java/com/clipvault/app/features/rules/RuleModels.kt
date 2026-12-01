package com.clipvault.app.features.rules

import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.SensitivityHint
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.UUID

private const val MILLIS_PER_MINUTE = 60_000L

/**
 * Built-in default expiry presets for OTP clips.
 */
enum class OtpExpiry(val durationMillis: Long?) {
    MIN_5(5 * MILLIS_PER_MINUTE),
    MIN_10(10 * MILLIS_PER_MINUTE),
    MIN_30(30 * MILLIS_PER_MINUTE),
    MIN_60(60 * MILLIS_PER_MINUTE),
    NEVER(null),
}

/**
 * Condition evaluated against classified clipboard content.
 * No regex is supported; text matching uses bounded literal string operations.
 */
sealed interface RuleCondition {
    data class TypeIs(val types: Set<ClipType>) : RuleCondition
    data class SensitivityIs(val hints: Set<SensitivityHint>) : RuleCondition
    data class Contains(val text: String, val ignoreCase: Boolean = true) : RuleCondition
    data class StartsWith(val text: String, val ignoreCase: Boolean = true) : RuleCondition
    data class LengthAtLeast(val minLength: Int) : RuleCondition
    data class LengthAtMost(val maxLength: Int) : RuleCondition
}

/**
 * Action applied when all conditions in a [ClipRule] match.
 */
sealed interface RuleAction {
    data object DontSave : RuleAction
    data class ExpireAfter(val durationMillis: Long) : RuleAction
    data object MarkSensitive : RuleAction
    data class MoveToFolder(val folderId: Long) : RuleAction
}

/**
 * User-configured automatic rule evaluated on captured or added clips.
 */
data class ClipRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val conditions: List<RuleCondition>,
    val actions: List<RuleAction>,
)

/**
 * Execution context describing where a clip save originated.
 */
data class RuleContext(
    val source: ClipSource,
)

/**
 * Result of evaluating an ordered list of [ClipRule]s against a clip.
 */
data class RuleOutcome(
    val dontSave: Boolean = false,
    val dontSaveOverridden: Boolean = false,
    val expireAfterMillis: Long? = null,
    val markSensitive: Boolean = false,
    val folderId: Long? = null,
    val matchedRuleIds: List<String> = emptyList(),
)

/**
 * Typed validation errors for rules and rule editing forms.
 */
sealed interface RuleValidationError {
    data object BlankName : RuleValidationError
    data class NameTooLong(val actualLength: Int) : RuleValidationError
    data object ControlCharactersInName : RuleValidationError
    data object NoConditions : RuleValidationError
    data class TooManyConditions(val count: Int) : RuleValidationError
    data object NoActions : RuleValidationError
    data class TooManyActions(val count: Int) : RuleValidationError
    data object EmptyConditionTypeSet : RuleValidationError
    data object EmptySensitivitySet : RuleValidationError
    data object InvalidSensitivityNone : RuleValidationError
    data object EmptyConditionText : RuleValidationError
    data class ConditionTextTooLong(val actualLength: Int) : RuleValidationError
    data class InvalidLengthBound(val value: Int) : RuleValidationError
    data class InvalidExpireDuration(val durationMillis: Long) : RuleValidationError
    data object DuplicateActionKind : RuleValidationError
    data object MaxRulesReached : RuleValidationError
}

/**
 * Validation limits and pure validation helpers for [ClipRule].
 */
object RuleValidation {
    const val MAX_RULES = 20
    const val MAX_CONDITIONS_PER_RULE = 5
    const val MAX_ACTIONS_PER_RULE = 4
    const val MAX_NAME_LENGTH = 40
    const val MIN_TEXT_LENGTH = 1
    const val MAX_TEXT_LENGTH = 100
    const val MIN_LENGTH_BOUND = 1
    const val MAX_LENGTH_BOUND = 100_000
    const val MIN_EXPIRE_MILLIS = 60_000L
    const val MAX_EXPIRE_MILLIS = 30L * 24L * 60L * 60L * 1000L
    const val MAX_CONTENT_ANALYSIS_LENGTH = 10_000

    fun validateName(name: String): RuleValidationError? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> RuleValidationError.BlankName
            trimmed.length > MAX_NAME_LENGTH -> RuleValidationError.NameTooLong(trimmed.length)
            name.any { it.isISOControl() } -> RuleValidationError.ControlCharactersInName
            else -> null
        }
    }

    fun validateRule(
        rule: ClipRule,
        existingRuleCount: Int? = null,
    ): List<RuleValidationError> {
        val errors = mutableListOf<RuleValidationError>()
        if (existingRuleCount != null && existingRuleCount >= MAX_RULES) {
            errors.add(RuleValidationError.MaxRulesReached)
        }
        validateName(rule.name)?.let { errors.add(it) }
        validateConditions(rule.conditions, errors)
        validateActions(rule.actions, errors)
        return errors.distinct()
    }

    private fun validateConditions(
        conditions: List<RuleCondition>,
        errors: MutableList<RuleValidationError>,
    ) {
        if (conditions.isEmpty()) {
            errors.add(RuleValidationError.NoConditions)
        } else if (conditions.size > MAX_CONDITIONS_PER_RULE) {
            errors.add(RuleValidationError.TooManyConditions(conditions.size))
        }
        conditions.forEach { validateCondition(it, errors) }
    }

    private fun validateActions(
        actions: List<RuleAction>,
        errors: MutableList<RuleValidationError>,
    ) {
        if (actions.isEmpty()) {
            errors.add(RuleValidationError.NoActions)
        } else if (actions.size > MAX_ACTIONS_PER_RULE) {
            errors.add(RuleValidationError.TooManyActions(actions.size))
        }
        val seenKinds = mutableSetOf<String>()
        actions.forEach { action ->
            if (!seenKinds.add(actionKindKey(action))) {
                errors.add(RuleValidationError.DuplicateActionKind)
            }
            validateAction(action, errors)
        }
    }

    private fun actionKindKey(action: RuleAction): String = when (action) {
        RuleAction.DontSave -> "dont_save"
        is RuleAction.ExpireAfter -> "expire_after"
        RuleAction.MarkSensitive -> "mark_sensitive"
        is RuleAction.MoveToFolder -> "move_to_folder"
    }

    private fun validateCondition(
        condition: RuleCondition,
        errors: MutableList<RuleValidationError>,
    ) {
        when (condition) {
            is RuleCondition.TypeIs -> {
                if (condition.types.isEmpty()) errors.add(RuleValidationError.EmptyConditionTypeSet)
            }
            is RuleCondition.SensitivityIs -> {
                if (condition.hints.isEmpty()) errors.add(RuleValidationError.EmptySensitivitySet)
                if (SensitivityHint.NONE in condition.hints) {
                    errors.add(RuleValidationError.InvalidSensitivityNone)
                }
            }
            is RuleCondition.Contains -> validateTextCondition(condition.text, errors)
            is RuleCondition.StartsWith -> validateTextCondition(condition.text, errors)
            is RuleCondition.LengthAtLeast -> {
                if (condition.minLength !in MIN_LENGTH_BOUND..MAX_LENGTH_BOUND) {
                    errors.add(RuleValidationError.InvalidLengthBound(condition.minLength))
                }
            }
            is RuleCondition.LengthAtMost -> {
                if (condition.maxLength !in MIN_LENGTH_BOUND..MAX_LENGTH_BOUND) {
                    errors.add(RuleValidationError.InvalidLengthBound(condition.maxLength))
                }
            }
        }
    }

    private fun validateTextCondition(
        text: String,
        errors: MutableList<RuleValidationError>,
    ) {
        if (text.length < MIN_TEXT_LENGTH) {
            errors.add(RuleValidationError.EmptyConditionText)
        } else if (text.length > MAX_TEXT_LENGTH) {
            errors.add(RuleValidationError.ConditionTextTooLong(text.length))
        }
    }

    private fun validateAction(
        action: RuleAction,
        errors: MutableList<RuleValidationError>,
    ) {
        when (action) {
            is RuleAction.ExpireAfter -> {
                if (action.durationMillis !in MIN_EXPIRE_MILLIS..MAX_EXPIRE_MILLIS) {
                    errors.add(RuleValidationError.InvalidExpireDuration(action.durationMillis))
                }
            }
            RuleAction.DontSave,
            RuleAction.MarkSensitive,
            is RuleAction.MoveToFolder,
            -> Unit
        }
    }
}

/**
 * Pure formatters for expiry chips and human-readable rule summaries.
 */
object RuleFormatter {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MILLIS_PER_HOUR = 3_600_000L
    private const val MILLIS_PER_DAY = 86_400_000L

    fun formatRemainingExpiry(expiresAt: Long, nowMillis: Long): String {
        val remaining = expiresAt - nowMillis
        if (remaining <= 0L) return "Expired"
        if (remaining < MILLIS_PER_MINUTE) return "Expires in <1m"
        val minutes = remaining / MILLIS_PER_MINUTE
        if (minutes < 60L) return "Expires in ${minutes}m"
        val hours = remaining / MILLIS_PER_HOUR
        if (hours < 24L) return "Expires in ${hours}h"
        val days = remaining / MILLIS_PER_DAY
        return "Expires in ${days}d"
    }

    fun formatDuration(durationMillis: Long): String {
        return when {
            durationMillis >= MILLIS_PER_DAY && durationMillis % MILLIS_PER_DAY == 0L -> {
                val days = durationMillis / MILLIS_PER_DAY
                if (days == 1L) "1 day" else "$days days"
            }
            durationMillis >= MILLIS_PER_HOUR && durationMillis % MILLIS_PER_HOUR == 0L -> {
                val hours = durationMillis / MILLIS_PER_HOUR
                if (hours == 1L) "1 hour" else "$hours hours"
            }
            else -> {
                val mins = (durationMillis / MILLIS_PER_MINUTE).coerceAtLeast(1L)
                "$mins min"
            }
        }
    }

    fun summarizeRule(rule: ClipRule, folderNames: Map<Long, String> = emptyMap()): String {
        val condSummary = if (rule.conditions.isEmpty()) {
            "No conditions"
        } else {
            rule.conditions.joinToString(" & ") { cond ->
                when (cond) {
                    is RuleCondition.TypeIs -> "Type: ${cond.types.joinToString("/") { it.name }}"
                    is RuleCondition.SensitivityIs -> "Sensitivity: ${cond.hints.joinToString("/") { formatHint(it) }}"
                    is RuleCondition.Contains -> "Contains \"${cond.text}\""
                    is RuleCondition.StartsWith -> "Starts with \"${cond.text}\""
                    is RuleCondition.LengthAtLeast -> "Length \u2265 ${cond.minLength}"
                    is RuleCondition.LengthAtMost -> "Length \u2264 ${cond.maxLength}"
                }
            }
        }
        val actSummary = if (rule.actions.isEmpty()) {
            "No actions"
        } else {
            rule.actions.joinToString(", ") { act ->
                when (act) {
                    RuleAction.DontSave -> "Don't save"
                    is RuleAction.ExpireAfter -> "Expire after ${formatDuration(act.durationMillis)}"
                    RuleAction.MarkSensitive -> "Mark sensitive"
                    is RuleAction.MoveToFolder -> {
                        val name = folderNames[act.folderId] ?: "Missing folder"
                        "Move to $name"
                    }
                }
            }
        }
        return "$condSummary \u2192 $actSummary"
    }

    fun formatHint(hint: SensitivityHint): String = when (hint) {
        SensitivityHint.NONE -> "None"
        SensitivityHint.POSSIBLE_CARD -> "Payment card"
        SensitivityHint.POSSIBLE_AADHAAR -> "Aadhaar"
        SensitivityHint.POSSIBLE_PAN -> "PAN"
        SensitivityHint.POSSIBLE_SECRET -> "Secret/token"
    }
}

/**
 * State returned when decoding persisted clip rules JSON.
 */
data class DecodedRulesState(
    val rules: List<ClipRule> = emptyList(),
    val parseError: Boolean = false,
)

/**
 * Exception raised if serialized rules exceed the ~64 KB DataStore limit.
 */
class RulesStorageLimitException(actualBytes: Int) :
    IllegalArgumentException("Serialized rules size ($actualBytes bytes) exceeds 64 KB limit")

/**
 * Tolerant, versioned JSON serializer for [ClipRule] lists stored in DataStore.
 */
object RulesJsonSerializer {
    const val CURRENT_VERSION = 1
    const val MAX_BYTES = 64 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @Serializable
    internal data class EnvelopeDto(
        val version: Int = CURRENT_VERSION,
        val rules: List<RuleDto> = emptyList(),
    )

    @Serializable
    internal data class RuleDto(
        val id: String,
        val name: String,
        val enabled: Boolean = true,
        val conditions: List<ConditionDto> = emptyList(),
        val actions: List<ActionDto> = emptyList(),
    )

    @Serializable
    internal data class ConditionDto(
        val kind: String,
        val types: List<String> = emptyList(),
        val hints: List<String> = emptyList(),
        val text: String? = null,
        val ignoreCase: Boolean = true,
        val length: Int? = null,
    )

    @Serializable
    internal data class ActionDto(
        val kind: String,
        val durationMillis: Long? = null,
        val folderId: Long? = null,
    )

    fun encode(rules: List<ClipRule>): Result<String> {
        val dto = EnvelopeDto(
            version = CURRENT_VERSION,
            rules = rules.take(RuleValidation.MAX_RULES).map { it.toDto() },
        )
        val encoded = json.encodeToString(EnvelopeDto.serializer(), dto)
        val byteLen = encoded.toByteArray(Charsets.UTF_8).size
        if (byteLen > MAX_BYTES) {
            return Result.failure(RulesStorageLimitException(byteLen))
        }
        return Result.success(encoded)
    }

    @Suppress("TooGenericExceptionCaught")
    fun decode(rawJson: String?): DecodedRulesState {
        if (rawJson.isNullOrBlank()) return DecodedRulesState(rules = emptyList(), parseError = false)
        return try {
            val element = json.parseToJsonElement(rawJson)
            if (element !is JsonObject || !element.jsonObject.containsKey("rules")) {
                return DecodedRulesState(rules = emptyList(), parseError = true)
            }
            val envelope = json.decodeFromString(EnvelopeDto.serializer(), rawJson)
            if (envelope.version !in 1..CURRENT_VERSION) {
                return DecodedRulesState(rules = emptyList(), parseError = true)
            }
            val parsedRules = envelope.rules.take(RuleValidation.MAX_RULES).map { dto ->
                dto.toDomain() ?: return DecodedRulesState(rules = emptyList(), parseError = true)
            }
            DecodedRulesState(rules = parsedRules, parseError = false)
        } catch (_: Exception) {
            DecodedRulesState(rules = emptyList(), parseError = true)
        }
    }

    private fun ClipRule.toDto(): RuleDto = RuleDto(
        id = id,
        name = name,
        enabled = enabled,
        conditions = conditions.map { cond ->
            when (cond) {
                is RuleCondition.TypeIs -> ConditionDto(
                    kind = "type_is",
                    types = cond.types.map { it.name },
                )
                is RuleCondition.SensitivityIs -> ConditionDto(
                    kind = "sensitivity_is",
                    hints = cond.hints.map { it.name },
                )
                is RuleCondition.Contains -> ConditionDto(
                    kind = "contains",
                    text = cond.text,
                    ignoreCase = cond.ignoreCase,
                )
                is RuleCondition.StartsWith -> ConditionDto(
                    kind = "starts_with",
                    text = cond.text,
                    ignoreCase = cond.ignoreCase,
                )
                is RuleCondition.LengthAtLeast -> ConditionDto(
                    kind = "length_at_least",
                    length = cond.minLength,
                )
                is RuleCondition.LengthAtMost -> ConditionDto(
                    kind = "length_at_most",
                    length = cond.maxLength,
                )
            }
        },
        actions = actions.map { action ->
            when (action) {
                RuleAction.DontSave -> ActionDto(kind = "dont_save")
                is RuleAction.ExpireAfter -> ActionDto(
                    kind = "expire_after",
                    durationMillis = action.durationMillis,
                )
                RuleAction.MarkSensitive -> ActionDto(kind = "mark_sensitive")
                is RuleAction.MoveToFolder -> ActionDto(
                    kind = "move_to_folder",
                    folderId = action.folderId,
                )
            }
        },
    )

    private fun RuleDto.toDomain(): ClipRule? {
        if (id.isBlank()) return null
        val mappedConditions = conditions.map { dto -> dto.toDomain() ?: return null }
        val mappedActions = actions.map { dto -> dto.toDomain() ?: return null }
        return ClipRule(
            id = id,
            name = name,
            enabled = enabled,
            conditions = mappedConditions,
            actions = mappedActions,
        )
    }

    private fun ConditionDto.toDomain(): RuleCondition? = when (kind) {
        "type_is" -> {
            val mapped = types.mapNotNull { raw -> runCatching { ClipType.valueOf(raw) }.getOrNull() }.toSet()
            if (mapped.isEmpty()) null else RuleCondition.TypeIs(mapped)
        }
        "sensitivity_is" -> {
            val mapped = hints.mapNotNull { raw ->
                runCatching { SensitivityHint.valueOf(raw) }.getOrNull()
            }.filter { it != SensitivityHint.NONE }.toSet()
            if (mapped.isEmpty()) null else RuleCondition.SensitivityIs(mapped)
        }
        "contains" -> text?.takeIf { it.isNotEmpty() }?.let { RuleCondition.Contains(it, ignoreCase) }
        "starts_with" -> text?.takeIf { it.isNotEmpty() }?.let { RuleCondition.StartsWith(it, ignoreCase) }
        "length_at_least" -> length?.takeIf { it > 0 }?.let { RuleCondition.LengthAtLeast(it) }
        "length_at_most" -> length?.takeIf { it > 0 }?.let { RuleCondition.LengthAtMost(it) }
        else -> null
    }

    private fun ActionDto.toDomain(): RuleAction? = when (kind) {
        "dont_save" -> RuleAction.DontSave
        "expire_after" -> durationMillis?.takeIf {
            it in RuleValidation.MIN_EXPIRE_MILLIS..RuleValidation.MAX_EXPIRE_MILLIS
        }?.let { RuleAction.ExpireAfter(it) }
        "mark_sensitive" -> RuleAction.MarkSensitive
        "move_to_folder" -> folderId?.let { RuleAction.MoveToFolder(it) }
        else -> null
    }
}
