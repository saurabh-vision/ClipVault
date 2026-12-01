package com.clipvault.app.features.rules

import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.clips.ClassificationResult
import com.clipvault.app.features.clips.SensitivityHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    @Test
    fun evaluate_allConditionTypesAndAllLogic() {
        val matchingRule = ClipRule(
            id = "r1",
            name = "Reset link filter",
            conditions = listOf(
                RuleCondition.TypeIs(setOf(ClipType.URL)),
                RuleCondition.SensitivityIs(setOf(SensitivityHint.POSSIBLE_SECRET)),
                RuleCondition.Contains("reset", ignoreCase = true),
                RuleCondition.StartsWith("https://", ignoreCase = true),
                RuleCondition.LengthAtLeast(15),
                RuleCondition.LengthAtMost(100),
            ),
            actions = listOf(
                RuleAction.MarkSensitive,
                RuleAction.ExpireAfter(120_000L),
            ),
        )
        val classification = ClassificationResult(
            type = ClipType.URL,
            sensitivity = SensitivityHint.POSSIBLE_SECRET,
        )

        val matched = RuleEngine.evaluate(
            rules = listOf(matchingRule),
            classification = classification,
            content = "HTTPS://example.com/RESET?token=1",
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertEquals(listOf("r1"), matched.matchedRuleIds)
        assertTrue(matched.markSensitive)
        assertEquals(120_000L, matched.expireAfterMillis)

        // Fails LengthAtLeast if too short even though all other conditions match
        val shortOutcome = RuleEngine.evaluate(
            rules = listOf(matchingRule),
            classification = classification,
            content = "https://r",
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertTrue(shortOutcome.matchedRuleIds.isEmpty())
        assertFalse(shortOutcome.markSensitive)
    }

    @Test
    fun evaluate_capsTextAnalysisAt10k_whileLengthUsesFullLength() {
        val textAtEnd = "x".repeat(RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH + 5) + "needle"
        val containsAfter10k = ClipRule(
            id = "after10k",
            name = "Contains after 10k",
            conditions = listOf(RuleCondition.Contains("needle")),
            actions = listOf(RuleAction.MarkSensitive),
        )
        val lengthOver10k = ClipRule(
            id = "len10k",
            name = "Full length check",
            conditions = listOf(RuleCondition.LengthAtLeast(RuleValidation.MAX_CONTENT_ANALYSIS_LENGTH + 5)),
            actions = listOf(RuleAction.MarkSensitive),
        )
        val classification = ClassificationResult(type = ClipType.TEXT)

        val missed = RuleEngine.evaluate(
            rules = listOf(containsAfter10k),
            classification = classification,
            content = textAtEnd,
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertTrue(missed.matchedRuleIds.isEmpty())

        val matchedLen = RuleEngine.evaluate(
            rules = listOf(lengthOver10k),
            classification = classification,
            content = textAtEnd,
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertEquals(listOf("len10k"), matchedLen.matchedRuleIds)
        assertTrue(matchedLen.markSensitive)
    }

    @Test
    fun evaluate_ignoresDisabledAndEmptyConditionRules() {
        val disabled = ClipRule(
            id = "disabled",
            name = "Disabled",
            enabled = false,
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TEXT))),
            actions = listOf(RuleAction.DontSave),
        )
        val emptyCond = ClipRule(
            id = "empty",
            name = "Empty conditions",
            enabled = true,
            conditions = emptyList(),
            actions = listOf(RuleAction.DontSave),
        )
        val outcome = RuleEngine.evaluate(
            rules = listOf(disabled, emptyCond),
            classification = ClassificationResult(type = ClipType.TEXT),
            content = "hello",
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertFalse(outcome.dontSave)
        assertTrue(outcome.matchedRuleIds.isEmpty())
    }

    @Test
    fun evaluate_dontSaveHaltsForKeyboard_overriddenForManualAndShare() {
        val rule1 = ClipRule(
            id = "r1",
            name = "DontSave",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
            actions = listOf(RuleAction.DontSave),
        )
        val rule2 = ClipRule(
            id = "r2",
            name = "Later rule",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.URL))),
            actions = listOf(RuleAction.MarkSensitive, RuleAction.MoveToFolder(7L)),
        )
        val classification = ClassificationResult(type = ClipType.URL)

        val keyboardOutcome = RuleEngine.evaluate(
            rules = listOf(rule1, rule2),
            classification = classification,
            content = "https://example.com",
            context = RuleContext(ClipSource.KEYBOARD),
        )
        assertTrue(keyboardOutcome.dontSave)
        assertFalse(keyboardOutcome.dontSaveOverridden)
        assertEquals(listOf("r1"), keyboardOutcome.matchedRuleIds)
        assertFalse(keyboardOutcome.markSensitive)
        assertNull(keyboardOutcome.folderId)

        listOf(ClipSource.SHARE, ClipSource.PROCESS_TEXT, ClipSource.MANUAL).forEach { source ->
            val explicitOutcome = RuleEngine.evaluate(
                rules = listOf(rule1, rule2),
                classification = classification,
                content = "https://example.com",
                context = RuleContext(source),
            )
            assertFalse(explicitOutcome.dontSave)
            assertTrue(explicitOutcome.dontSaveOverridden)
            assertEquals(listOf("r1", "r2"), explicitOutcome.matchedRuleIds)
            assertTrue(explicitOutcome.markSensitive)
            assertEquals(7L, explicitOutcome.folderId)
        }
    }

    @Test
    fun evaluate_firstWinsPerActionKind_andIgnoresMissingFolder() {
        val r1 = ClipRule(
            id = "r1",
            name = "First",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TEXT))),
            actions = listOf(
                RuleAction.MoveToFolder(99L), // missing folder
                RuleAction.ExpireAfter(60_000L),
            ),
        )
        val r2 = ClipRule(
            id = "r2",
            name = "Second",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.TEXT))),
            actions = listOf(
                RuleAction.MoveToFolder(5L),
                RuleAction.ExpireAfter(120_000L),
                RuleAction.MarkSensitive,
            ),
        )
        val outcome = RuleEngine.evaluate(
            rules = listOf(r1, r2),
            classification = ClassificationResult(type = ClipType.TEXT),
            content = "hello",
            context = RuleContext(ClipSource.KEYBOARD),
            validFolderIds = setOf(5L),
        )
        assertEquals(5L, outcome.folderId) // skips missing 99L, takes valid 5L
        assertEquals(60_000L, outcome.expireAfterMillis) // first ExpireAfter wins
        assertTrue(outcome.markSensitive)
    }

    @Test
    fun validateRule_enforcesAllBoundaries() {
        assertTrue(
            RuleValidation.validateRule(
                ClipRule(
                    name = "",
                    conditions = emptyList(),
                    actions = emptyList(),
                ),
                existingRuleCount = RuleValidation.MAX_RULES,
            ).containsAll(
                listOf(
                    RuleValidationError.MaxRulesReached,
                    RuleValidationError.BlankName,
                    RuleValidationError.NoConditions,
                    RuleValidationError.NoActions,
                ),
            ),
        )

        val tooComplex = ClipRule(
            name = "Valid\nName",
            conditions = listOf(
                RuleCondition.Contains(""),
                RuleCondition.StartsWith("x".repeat(RuleValidation.MAX_TEXT_LENGTH + 1)),
                RuleCondition.LengthAtLeast(0),
                RuleCondition.LengthAtMost(RuleValidation.MAX_LENGTH_BOUND + 1),
                RuleCondition.TypeIs(emptySet()),
                RuleCondition.SensitivityIs(setOf(SensitivityHint.NONE)),
            ),
            actions = listOf(
                RuleAction.ExpireAfter(1_000L),
                RuleAction.ExpireAfter(RuleValidation.MAX_EXPIRE_MILLIS + 1L),
                RuleAction.MarkSensitive,
                RuleAction.DontSave,
                RuleAction.MoveToFolder(1L),
            ),
        )
        val errors = RuleValidation.validateRule(tooComplex)
        assertTrue(RuleValidationError.ControlCharactersInName in errors)
        assertTrue(errors.any { it is RuleValidationError.TooManyConditions })
        assertTrue(RuleValidationError.EmptyConditionText in errors)
        assertTrue(errors.any { it is RuleValidationError.ConditionTextTooLong })
        assertTrue(errors.any { it is RuleValidationError.InvalidLengthBound })
        assertTrue(RuleValidationError.EmptyConditionTypeSet in errors)
        assertTrue(RuleValidationError.InvalidSensitivityNone in errors)
        assertTrue(errors.any { it is RuleValidationError.TooManyActions })
        assertTrue(RuleValidationError.DuplicateActionKind in errors)
        assertTrue(errors.any { it is RuleValidationError.InvalidExpireDuration })
    }

    @Test
    fun jsonSerializer_roundTripsToleratesFutureKeysAndRejectsOversizedOrCorrupt() {
        val rule = ClipRule(
            id = "rule-1",
            name = "Test",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.UPI, ClipType.IFSC))),
            actions = listOf(RuleAction.MarkSensitive, RuleAction.MoveToFolder(42L)),
        )
        val encoded = RulesJsonSerializer.encode(listOf(rule)).getOrThrow()
        val decoded = RulesJsonSerializer.decode(encoded)
        assertFalse(decoded.parseError)
        assertEquals(listOf(rule), decoded.rules)

        // Unknown fields tolerated
        val withUnknownField = encoded.replace("\"name\":\"Test\"", "\"name\":\"Test\",\"futureFlag\":true")
        val tolerant = RulesJsonSerializer.decode(withUnknownField)
        assertFalse(tolerant.parseError)
        assertEquals(1, tolerant.rules.size)

        // Unknown version or invalid JSON sets parseError = true
        assertTrue(RulesJsonSerializer.decode("{not-json").parseError)
        assertTrue(RulesJsonSerializer.decode("""{"version":99,"rules":[]}""").parseError)
        assertFalse(RulesJsonSerializer.decode(null).parseError)

        // > 64 KB limit triggers RulesStorageLimitException
        val hugeRules = (1..RuleValidation.MAX_RULES).map { idx ->
            ClipRule(
                id = "id-$idx-" + "a".repeat(2500),
                name = "Rule $idx",
                conditions = List(RuleValidation.MAX_CONDITIONS_PER_RULE) {
                    RuleCondition.Contains("c".repeat(100))
                },
                actions = listOf(RuleAction.MarkSensitive),
            )
        }
        val oversized = RulesJsonSerializer.encode(hugeRules)
        assertTrue(oversized.isFailure)
        assertTrue(oversized.exceptionOrNull() is RulesStorageLimitException)
    }

    @Test
    fun formatter_formatsRemainingAndSummaryCleanly() {
        assertEquals("Expired", RuleFormatter.formatRemainingExpiry(100L, 100L))
        assertEquals("Expires in <1m", RuleFormatter.formatRemainingExpiry(130_000L, 100_000L))
        assertEquals("Expires in 15m", RuleFormatter.formatRemainingExpiry(900_000L, 0L))
        assertEquals("Expires in 2h", RuleFormatter.formatRemainingExpiry(7_200_000L, 0L))
        assertEquals("Expires in 3d", RuleFormatter.formatRemainingExpiry(3L * 86_400_000L, 0L))

        val rule = ClipRule(
            name = "Finance",
            conditions = listOf(RuleCondition.TypeIs(setOf(ClipType.UPI))),
            actions = listOf(RuleAction.MoveToFolder(12L)),
        )
        assertTrue(RuleFormatter.summarizeRule(rule, mapOf(12L to "Finance")).contains("Move to Finance"))
        assertTrue(RuleFormatter.summarizeRule(rule, emptyMap()).contains("Missing folder"))
    }
}

