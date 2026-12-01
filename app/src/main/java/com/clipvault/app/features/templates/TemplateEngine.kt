package com.clipvault.app.features.templates

import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Pure Kotlin parsing and rendering engine for ClipVault templates.
 *
 * Invariants:
 * 1. Safe parsing: Never throws exceptions on any malformed input string (fuzz-safe).
 * 2. Bounds: Maximum 20 distinct variables, maximum 20,000 characters body length,
 *    and variable names between 1 and 40 characters.
 * 3. Choice syntax: {Label:Opt1|Opt2|...} supports 2 to 12 options. First option is default.
 * 4. Escaping: {{ expands to a literal {, and }} expands to a literal }.
 * 5. Case-insensitivity: Variable names and built-ins are compared case-insensitively.
 * 6. Non-recursive rendering: Replacement values are appended literally without re-scanning.
 */
object TemplateEngine {

    const val MAX_VARIABLES: Int = 20
    const val MAX_BODY_LENGTH: Int = 20_000
    const val MAX_TITLE_LENGTH: Int = 100
    const val MIN_CHOICE_OPTIONS: Int = 2
    const val MAX_CHOICE_OPTIONS: Int = 12
    const val MAX_VARIABLE_NAME_LENGTH: Int = 40

    private val VARIABLE_NAME_REGEX = Regex("^[a-zA-Z0-9_ ]{1,40}$")

    /**
     * Parses a raw template body into tokens, variables, built-ins, errors, and warnings.
     */
    @Suppress("NestedBlockDepth")
    fun parse(body: String): ParsedTemplate {
        if (body.isBlank()) {
            return ParsedTemplate(
                rawBody = body,
                tokens = emptyList(),
                variables = emptyList(),
                builtIns = emptySet(),
                errors = listOf(TemplateError.BlankBody),
            )
        }

        val errors = mutableListOf<TemplateError>()
        val warnings = mutableListOf<TemplateWarning>()

        if (body.length > MAX_BODY_LENGTH) {
            errors.add(TemplateError.BodyTooLong(body.length, MAX_BODY_LENGTH))
        }

        val rawTokens = mutableListOf<TemplateToken>()
        val builtIns = mutableSetOf<BuiltInVariable>()
        val distinctVariables = mutableMapOf<String, TemplateVariable>()

        val literalBuilder = StringBuilder()
        var i = 0
        val len = body.length

        while (i < len) {
            val c = body[i]
            when {
                c == '{' -> {
                    if (i + 1 < len && body[i + 1] == '{') {
                        literalBuilder.append('{')
                        i += 2
                    } else {
                        // Flush literal before parsing variable
                        if (literalBuilder.isNotEmpty()) {
                            rawTokens.add(TemplateToken.LiteralText(literalBuilder.toString()))
                            literalBuilder.setLength(0)
                        }

                        val closeIdx = body.indexOf('}', i + 1)
                        if (closeIdx == -1) {
                            errors.add(TemplateError.UnclosedBrace(i))
                            literalBuilder.append('{')
                            i++
                        } else {
                            val innerText = body.substring(i + 1, closeIdx)
                            i = closeIdx + 1
                            processInner(
                                inner = innerText,
                                position = i,
                                rawTokens = rawTokens,
                                builtIns = builtIns,
                                distinctVariables = distinctVariables,
                                errors = errors,
                                warnings = warnings,
                            )
                        }
                    }
                }

                c == '}' -> {
                    if (i + 1 < len && body[i + 1] == '}') {
                        literalBuilder.append('}')
                        i += 2
                    } else {
                        literalBuilder.append('}')
                        i++
                    }
                }

                else -> {
                    literalBuilder.append(c)
                    i++
                }
            }
        }

        if (literalBuilder.isNotEmpty()) {
            rawTokens.add(TemplateToken.LiteralText(literalBuilder.toString()))
        }

        return ParsedTemplate(
            rawBody = body,
            tokens = rawTokens,
            variables = distinctVariables.values.toList(),
            builtIns = builtIns,
            errors = errors,
            warnings = warnings,
        )
    }

    private fun processInner(
        inner: String,
        position: Int,
        rawTokens: MutableList<TemplateToken>,
        builtIns: MutableSet<BuiltInVariable>,
        distinctVariables: MutableMap<String, TemplateVariable>,
        errors: MutableList<TemplateError>,
        warnings: MutableList<TemplateWarning>,
    ) {
        val trimmed = inner.trim()
        if (trimmed.isEmpty()) {
            errors.add(TemplateError.EmptyVariableName(position))
            return
        }

        // Check for built-ins first (case-insensitive)
        val builtIn = BuiltInVariable.fromName(trimmed)
        if (builtIn != null) {
            builtIns.add(builtIn)
            rawTokens.add(TemplateToken.BuiltInToken(builtIn))
            return
        }

        // Check for choice variable {Label:Opt1|Opt2|...}
        val colonIdx = inner.indexOf(':')
        val variable: TemplateVariable = if (colonIdx != -1) {
            val name = inner.substring(0, colonIdx).trim()
            val optionsPart = inner.substring(colonIdx + 1)
            val options = optionsPart.split('|').map { it.trim() }

            if (!isValidVariableName(name)) {
                errors.add(
                    TemplateError.InvalidVariableName(
                        name = name,
                        reason = "Must be 1-$MAX_VARIABLE_NAME_LENGTH letters, digits, spaces or underscores",
                    ),
                )
                return
            }

            if (options.size < MIN_CHOICE_OPTIONS || options.size > MAX_CHOICE_OPTIONS) {
                errors.add(
                    TemplateError.InvalidChoiceOptions(
                        name = name,
                        reason = "Choice must have between $MIN_CHOICE_OPTIONS and $MAX_CHOICE_OPTIONS options",
                    ),
                )
                return
            }

            if (options.any { it.isEmpty() }) {
                errors.add(
                    TemplateError.InvalidChoiceOptions(
                        name = name,
                        reason = "Choice options cannot be empty",
                    ),
                )
                return
            }

            ChoiceVariable(name = name, options = options)
        } else {
            // Standard or defaulted text variable
            val eqIdx = inner.indexOf('=')
            val (name, defaultValue) = if (eqIdx != -1) {
                inner.substring(0, eqIdx).trim() to inner.substring(eqIdx + 1).trim()
            } else {
                trimmed to null
            }

            if (!isValidVariableName(name)) {
                errors.add(
                    TemplateError.InvalidVariableName(
                        name = name,
                        reason = "Must be 1-$MAX_VARIABLE_NAME_LENGTH letters, digits, spaces or underscores",
                    ),
                )
                return
            }

            TextVariable(name = name, defaultValue = defaultValue)
        }

        val key = variable.rawKey
        val existing = distinctVariables[key]
        if (existing != null) {
            checkConflictingDefinitions(existing, variable, warnings)
            rawTokens.add(TemplateToken.VariableToken(existing))
        } else {
            if (distinctVariables.size >= MAX_VARIABLES) {
                errors.add(TemplateError.VariableCountExceeded(distinctVariables.size + 1, MAX_VARIABLES))
            } else {
                distinctVariables[key] = variable
                rawTokens.add(TemplateToken.VariableToken(variable))
            }
        }
    }

    private fun isValidVariableName(name: String): Boolean {
        if (name.isEmpty() || name.length > MAX_VARIABLE_NAME_LENGTH) return false
        return VARIABLE_NAME_REGEX.matches(name)
    }

    private fun checkConflictingDefinitions(
        existing: TemplateVariable,
        incoming: TemplateVariable,
        warnings: MutableList<TemplateWarning>,
    ) {
        when {
            existing is TextVariable && incoming is TextVariable -> {
                if (existing.defaultValue != incoming.defaultValue) {
                    warnings.add(
                        TemplateWarning.ConflictingDefinition(
                            variableName = incoming.name,
                            kept = "default='${existing.defaultValue ?: ""}'",
                            ignored = "default='${incoming.defaultValue ?: ""}'",
                        ),
                    )
                }
            }
            existing is ChoiceVariable && incoming is ChoiceVariable -> {
                if (existing.options != incoming.options) {
                    warnings.add(
                        TemplateWarning.ConflictingDefinition(
                            variableName = incoming.name,
                            kept = existing.options.joinToString("|"),
                            ignored = incoming.options.joinToString("|"),
                        ),
                    )
                }
            }
            else -> {
                warnings.add(
                    TemplateWarning.ConflictingDefinition(
                        variableName = incoming.name,
                        kept = existing.javaClass.simpleName,
                        ignored = incoming.javaClass.simpleName,
                    ),
                )
            }
        }
    }

    /**
     * Renders a parsed template with provided variable values and rendering context.
     */
    @Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
    fun render(
        parsed: ParsedTemplate,
        values: Map<String, String> = emptyMap(),
        context: RenderContext = RenderContext(),
    ): RenderResult {
        val normalizedValues = values.entries.associate { (k, v) ->
            k.trim().lowercase() to v
        }

        val instant = context.clock.instant()
        val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(context.locale)
            .withZone(context.zoneId)
        val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(context.locale)
            .withZone(context.zoneId)
        val yearFormatter = DateTimeFormatter.ofPattern("yyyy")
            .withLocale(context.locale)
            .withZone(context.zoneId)

        val output = StringBuilder()
        var cursorOffset: Int? = null
        val missingRequired = mutableListOf<String>()

        for (token in parsed.tokens) {
            when (token) {
                is TemplateToken.LiteralText -> {
                    output.append(token.text)
                }

                is TemplateToken.BuiltInToken -> {
                    when (token.builtIn) {
                        BuiltInVariable.DATE -> output.append(dateFormatter.format(instant))
                        BuiltInVariable.TIME -> output.append(timeFormatter.format(instant))
                        BuiltInVariable.YEAR -> output.append(yearFormatter.format(instant))
                        BuiltInVariable.CLIPBOARD -> {
                            val clip = context.getClipboardText().orEmpty()
                            output.append(clip)
                        }
                        BuiltInVariable.CURSOR -> {
                            if (cursorOffset == null) {
                                cursorOffset = output.length
                            }
                            // Do not output any character for CURSOR marker
                        }
                    }
                }

                is TemplateToken.VariableToken -> {
                    val variable = token.variable
                    val providedValue = normalizedValues[variable.rawKey]

                    if (providedValue != null) {
                        output.append(providedValue)
                    } else {
                        when (variable) {
                            is TextVariable -> {
                                if (variable.defaultValue != null) {
                                    output.append(variable.defaultValue)
                                } else {
                                    missingRequired.add(variable.name)
                                }
                            }
                            is ChoiceVariable -> {
                                output.append(variable.defaultOption)
                            }
                        }
                    }
                }
            }
        }

        return RenderResult(
            text = output.toString(),
            cursorOffset = cursorOffset,
            missingRequired = missingRequired.distinct(),
        )
    }
}

