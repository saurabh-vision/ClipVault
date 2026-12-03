package com.clipvault.app.features.templates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class TemplateEngineTest {

    private val fixedInstant = Instant.parse("2026-11-08T15:30:00Z")
    private val fixedZone = ZoneId.of("UTC")
    private val fixedClock = Clock.fixed(fixedInstant, fixedZone)
    private val testContext = RenderContext(
        clock = fixedClock,
        zoneId = fixedZone,
        locale = Locale.US,
        getClipboardText = { "Copied from Clipboard!" },
    )

    @Test
    fun parse_literalTextOnly_producesLiteralToken() {
        val parsed = TemplateEngine.parse("Hello World")
        assertTrue(parsed.isValid)
        assertEquals(1, parsed.tokens.size)
        assertEquals("Hello World", (parsed.tokens[0] as TemplateToken.LiteralText).text)
    }

    @Test
    fun parse_escapedBraces_convertsToLiterals() {
        val parsed = TemplateEngine.parse("Look: {{This is not a variable}} and this: }}")
        assertTrue(parsed.isValid)
        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Look: {This is not a variable} and this: }", rendered.text)
    }

    @Test
    fun parse_builtInVariables_caseInsensitive() {
        val parsed = TemplateEngine.parse("Date: {date}, Time: {TIME}, Year: {Year}, Clip: {CLIPBOARD}")
        assertTrue(parsed.isValid)
        assertEquals(4, parsed.builtIns.size)
        assertTrue(parsed.builtIns.contains(BuiltInVariable.DATE))
        assertTrue(parsed.builtIns.contains(BuiltInVariable.TIME))
        assertTrue(parsed.builtIns.contains(BuiltInVariable.YEAR))
        assertTrue(parsed.builtIns.contains(BuiltInVariable.CLIPBOARD))

        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertTrue(rendered.text.contains("2026"))
        assertTrue(rendered.text.contains("Copied from Clipboard!"))
    }

    @Test
    fun render_cursorMarker_positionsCursorAndOmitsMarker() {
        val parsed = TemplateEngine.parse("Hello {Cursor}world")
        assertTrue(parsed.isValid)
        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Hello world", rendered.text)
        assertEquals(6, rendered.cursorOffset)
    }

    @Test
    fun render_multipleCursors_onlyFirstSetsOffset() {
        val parsed = TemplateEngine.parse("{Cursor}First and {Cursor}second")
        assertTrue(parsed.isValid)
        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("First and second", rendered.text)
        assertEquals(0, rendered.cursorOffset)
    }

    @Test
    fun parse_textVariableWithDefault_usesDefaultIfNotProvided() {
        val parsed = TemplateEngine.parse("Hi {Name=Friend}, how are you?")
        assertTrue(parsed.isValid)
        assertEquals(1, parsed.variables.size)
        val variable = parsed.variables[0] as TextVariable
        assertEquals("Name", variable.name)
        assertEquals("Friend", variable.defaultValue)

        val renderedWithDefault = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Hi Friend, how are you?", renderedWithDefault.text)

        val renderedWithValue = TemplateEngine.render(
            parsed,
            values = mapOf("name" to "Alice"),
            context = testContext,
        )
        assertEquals("Hi Alice, how are you?", renderedWithValue.text)
    }

    @Test
    fun parse_choiceVariable_firstIsDefault() {
        val parsed = TemplateEngine.parse("Status: {Status:Available|Busy|Away}")
        assertTrue(parsed.isValid)
        val variable = parsed.variables[0] as ChoiceVariable
        assertEquals("Status", variable.name)
        assertEquals(listOf("Available", "Busy", "Away"), variable.options)
        assertEquals("Available", variable.defaultOption)

        val renderedDefault = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Status: Available", renderedDefault.text)

        val renderedCustom = TemplateEngine.render(
            parsed,
            values = mapOf("status" to "Busy"),
            context = testContext,
        )
        assertEquals("Status: Busy", renderedCustom.text)
    }

    @Test
    fun parse_conflictingDefinitions_emitsWarningAndKeepsFirst() {
        val parsed = TemplateEngine.parse("First: {City=Paris}, Second: {City=London}")
        assertTrue(parsed.isValid)
        assertEquals(1, parsed.variables.size)
        assertEquals(1, parsed.warnings.size)
        val warning = parsed.warnings[0] as TemplateWarning.ConflictingDefinition
        assertEquals("City", warning.variableName)

        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("First: Paris, Second: Paris", rendered.text)
    }

    @Test
    fun parse_fuzzingAndUnclosedBraces_neverThrows() {
        val inputs = listOf(
            "",
            "   ",
            "{",
            "}",
            "{{{",
            "}}}",
            "{unclosed",
            "{=emptyname}",
            "{:no_name|opt}",
            "{bad name!@#$%^}",
            "{choice:single}",
            "{choice:1|2|3|4|5|6|7|8|9|10|11|12|13}",
            "{{}}",
            "{} {}",
            "{   }",
            "A".repeat(25_000),
        )

        for (input in inputs) {
            val result = TemplateEngine.parse(input)
            assertNotNull(result)
            val rendered = TemplateEngine.render(result, context = testContext)
            assertNotNull(rendered.text)
        }
    }

    @Test
    fun parse_maxVariablesExceeded_emitsError() {
        val vars = (1..25).joinToString(" ") { "{Var$it}" }
        val parsed = TemplateEngine.parse(vars)
        assertFalse(parsed.isValid)
        assertTrue(parsed.errors.any { it is TemplateError.VariableCountExceeded })
    }

    @Test
    fun render_nonRecursiveExpansion_valuesAppendedLiterally() {
        val parsed = TemplateEngine.parse("Hello {Name}")
        val rendered = TemplateEngine.render(
            parsed,
            values = mapOf("Name" to "{Date} and {Time}"),
            context = testContext,
        )
        assertEquals("Hello {Date} and {Time}", rendered.text)
    }

    @Test
    fun render_missingRequired_trackedInResult() {
        val parsed = TemplateEngine.parse("Hello {FirstName} {LastName}")
        val rendered = TemplateEngine.render(
            parsed,
            values = mapOf("firstname" to "Bob"),
            context = testContext,
        )
        assertEquals("Hello Bob ", rendered.text)
        assertEquals(listOf("LastName"), rendered.missingRequired)
    }

    @Test
    fun parseAndRender_pipeDefaultSyntax_usesDefaultWhenOmitted() {
        val parsed = TemplateEngine.parse("Hi {Name|Customer}, welcome!")
        assertTrue(parsed.isValid)
        assertEquals("Hi Customer, welcome!", TemplateEngine.render(parsed, context = testContext).text)
        assertEquals(
            "Hi Asha, welcome!",
            TemplateEngine.render(parsed, values = mapOf("name" to "Asha"), context = testContext).text,
        )
    }

    @Test
    fun render_dayAndMonthBuiltIns_formattedWithFixedClockAndLocale() {
        val parsed = TemplateEngine.parse("{Day}, {Month} {Year}")
        assertTrue(parsed.isValid)
        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Sunday, November 2026", rendered.text)
    }

    @Test
    fun parse_unclosedAndMalformedBraces_stayAsPlainText() {
        val parsed = TemplateEngine.parse("Keep {unclosed and {} and {bad!name}")
        assertTrue(parsed.isValid)
        val rendered = TemplateEngine.render(parsed, context = testContext)
        assertEquals("Keep {unclosed and {} and {bad!name}", rendered.text)
    }

    @Test
    fun sortTemplates_pinsFavoritesAndAppliesSortOrder() {
        val fav = Template(
            id = 1,
            title = "Zebra",
            body = "b",
            isFavorite = true,
            useCount = 1,
            createdAt = 1L,
            updatedAt = 10L,
            lastUsedAt = 10L,
        )
        val mostUsed = Template(
            id = 2,
            title = "Beta",
            body = "b",
            isFavorite = false,
            useCount = 20,
            createdAt = 1L,
            updatedAt = 20L,
            lastUsedAt = 20L,
        )
        val recent = Template(
            id = 3,
            title = "Alpha",
            body = "b",
            isFavorite = false,
            useCount = 2,
            createdAt = 1L,
            updatedAt = 30L,
            lastUsedAt = 50L,
        )
        val list = listOf(mostUsed, recent, fav)

        assertEquals(listOf(1L, 3L, 2L), sortTemplates(list, TemplateSortOrder.RECENT).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), sortTemplates(list, TemplateSortOrder.MOST_USED).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), sortTemplates(list, TemplateSortOrder.TITLE_AZ).map { it.id })
    }
}

