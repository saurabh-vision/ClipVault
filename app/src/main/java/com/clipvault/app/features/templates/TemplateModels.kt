package com.clipvault.app.features.templates

import com.clipvault.app.data.local.entity.TemplateEntity

/**
 * Domain model representing a text template.
 */
data class Template(
    val id: Long = 0L,
    val title: String,
    val body: String,
    val isFavorite: Boolean = false,
    val useCount: Int = 0,
    val folderId: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long? = null,
)

enum class TemplateSortOrder {
    RECENT,
    MOST_USED,
    TITLE_AZ,
}

/**
 * Pure sorting helper: always keeps favorites pinned at the top, then applies [sortOrder].
 */
fun sortTemplates(
    templates: List<Template>,
    sortOrder: TemplateSortOrder,
): List<Template> {
    val baseComparator: Comparator<Template> = when (sortOrder) {
        TemplateSortOrder.RECENT -> compareByDescending<Template> { it.lastUsedAt ?: it.updatedAt }
            .thenByDescending { it.updatedAt }
        TemplateSortOrder.MOST_USED -> compareByDescending<Template> { it.useCount }
            .thenByDescending { it.lastUsedAt ?: it.updatedAt }
        TemplateSortOrder.TITLE_AZ -> compareBy<Template> { it.title.lowercase() }
            .thenByDescending { it.updatedAt }
    }
    return templates.sortedWith(
        compareByDescending<Template> { it.isFavorite }.then(baseComparator),
    )
}

fun TemplateEntity.toDomain(): Template = Template(
    id = id,
    title = title,
    body = body,
    isFavorite = isFavorite,
    useCount = useCount,
    folderId = folderId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastUsedAt = lastUsedAt,
)

fun Template.toEntity(): TemplateEntity = TemplateEntity(
    id = id,
    title = title,
    body = body,
    isFavorite = isFavorite,
    useCount = useCount,
    folderId = folderId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastUsedAt = lastUsedAt,
)

/**
 * Variable abstraction in templates.
 */
sealed interface TemplateVariable {
    val name: String
    val rawKey: String get() = name.trim().lowercase()
}

data class TextVariable(
    override val name: String,
    val defaultValue: String? = null,
) : TemplateVariable

data class ChoiceVariable(
    override val name: String,
    val options: List<String>,
) : TemplateVariable {
    val defaultOption: String get() = options.first()
}

enum class BuiltInVariable {
    DATE,
    TIME,
    YEAR,
    DAY,
    MONTH,
    CLIPBOARD,
    CURSOR;

    companion object {
        fun fromName(name: String): BuiltInVariable? = entries.firstOrNull {
            it.name.equals(name.trim(), ignoreCase = true)
        }
    }
}

/**
 * Parsed tokens of a template string.
 */
sealed interface TemplateToken {
    data class LiteralText(val text: String) : TemplateToken
    data class VariableToken(val variable: TemplateVariable) : TemplateToken
    data class BuiltInToken(val builtIn: BuiltInVariable) : TemplateToken
}

/**
 * Typed validation errors during parsing.
 */
sealed interface TemplateError {
    val message: String

    data class UnclosedBrace(val position: Int) : TemplateError {
        override val message: String = "Unclosed '{' at position $position"
    }

    data class EmptyVariableName(val position: Int) : TemplateError {
        override val message: String = "Empty variable name at position $position"
    }

    data class InvalidVariableName(val name: String, val reason: String) : TemplateError {
        override val message: String = "Invalid variable name '$name': $reason"
    }

    data class InvalidChoiceOptions(val name: String, val reason: String) : TemplateError {
        override val message: String = "Invalid choice variable '$name': $reason"
    }

    data class VariableCountExceeded(val count: Int, val max: Int) : TemplateError {
        override val message: String = "Template has $count distinct variables (maximum allowed is $max)"
    }

    data class BodyTooLong(val length: Int, val max: Int) : TemplateError {
        override val message: String = "Template body length is $length characters (maximum allowed is $max)"
    }

    data object BlankBody : TemplateError {
        override val message: String = "Template body cannot be blank"
    }
}

/**
 * Typed non-fatal warnings during parsing.
 */
sealed interface TemplateWarning {
    val message: String

    data class ConflictingDefinition(
        val variableName: String,
        val kept: String,
        val ignored: String,
    ) : TemplateWarning {
        override val message: String =
            "Conflicting definition for variable '$variableName': kept '$kept', ignored '$ignored'"
    }
}

/**
 * Immutable parsed template representation.
 */
data class ParsedTemplate(
    val rawBody: String,
    val tokens: List<TemplateToken>,
    val variables: List<TemplateVariable>,
    val builtIns: Set<BuiltInVariable>,
    val errors: List<TemplateError> = emptyList(),
    val warnings: List<TemplateWarning> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty()
    val hasTextVariables: Boolean get() = variables.any { it is TextVariable }
    val hasChoiceVariables: Boolean get() = variables.any { it is ChoiceVariable }
    val requiresInput: Boolean get() = hasTextVariables
}

/**
 * Context dependencies for rendering.
 */
data class RenderContext(
    val clock: java.time.Clock = java.time.Clock.systemDefaultZone(),
    val zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    val locale: java.util.Locale = java.util.Locale.getDefault(),
    val getClipboardText: () -> String? = { null },
)

/**
 * Result of rendering a template with provided values.
 */
data class RenderResult(
    val text: String,
    val cursorOffset: Int?,
    val missingRequired: List<String>,
)

