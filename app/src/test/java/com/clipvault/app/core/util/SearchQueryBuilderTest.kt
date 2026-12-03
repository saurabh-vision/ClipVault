package com.clipvault.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SearchQueryBuilderTest {

    @Test
    fun buildFtsQuery_normalWords_addsQuotesAndAsterisk() {
        val query = "clipboard manager"
        val fts = SearchQueryBuilder.buildFtsQuery(query)
        assertEquals("\"clipboard\"* \"manager\"*", fts)
    }

    @Test
    fun buildFtsQuery_stripsFtsSpecialCharacters() {
        val query = "clip* -vault: (safe)^ \"token\""
        val fts = SearchQueryBuilder.buildFtsQuery(query)
        assertEquals("\"clip\"* \"vault\"* \"safe\"* \"token\"*", fts)
    }

    @Test
    fun buildFtsQuery_ignoresFtsOperators() {
        val query = "kotlin AND android OR compose NOT ios NEAR rust"
        val terms = SearchQueryBuilder.extractSearchTerms(query)
        assertEquals(listOf("kotlin", "android", "compose", "ios", "rust"), terms)
    }

    @Test
    fun buildFtsQuery_capsAtMaxTermsAndLength() {
        val longTerm = "a".repeat(100)
        val termsQuery = (1..15).joinToString(" ") { "word$it" } + " $longTerm"
        val terms = SearchQueryBuilder.extractSearchTerms(termsQuery)

        assertEquals(SearchQueryBuilder.MAX_SEARCH_TERMS, terms.size)
        assertTrue(terms.all { it.length <= SearchQueryBuilder.MAX_TERM_LENGTH })
    }

    @Test
    fun buildFtsQuery_emptyOrWhitespaceOrDisallowedOnly_returnsNull() {
        assertNull(SearchQueryBuilder.buildFtsQuery(""))
        assertNull(SearchQueryBuilder.buildFtsQuery("   "))
        assertNull(SearchQueryBuilder.buildFtsQuery("*** --- ::: ()"))
        assertNull(SearchQueryBuilder.buildFtsQuery("AND OR NOT"))
    }

    @Test
    fun buildLikePattern_escapesWildcards() {
        val pattern = SearchQueryBuilder.buildLikePattern("100%_guaranteed\\secure")
        assertEquals("%100\\%\\_guaranteed\\\\secure%", pattern)
    }

    @Test
    fun buildLikePattern_emptyOrWhitespace_returnsNull() {
        assertNull(SearchQueryBuilder.buildLikePattern(""))
        assertNull(SearchQueryBuilder.buildLikePattern("   "))
    }

    @Test
    fun buildFtsQuery_danglingSpecialChars_sanitizesSafely() {
        assertEquals("\"a\"*", SearchQueryBuilder.buildFtsQuery("\"a*("))
        assertNull(SearchQueryBuilder.buildFtsQuery("***()"))
    }

    @Test
    fun fuzz_randomInput_neverThrows() {
        val random = Random(42)
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*()_+-=[]{}|;':\",./<>?~` \t\n\r"

        repeat(500) {
            val length = random.nextInt(1, 100)
            val randomString = (1..length).map { chars[random.nextInt(chars.length)] }.joinToString("")

            // Must execute without throwing any exception
            val ftsResult = SearchQueryBuilder.buildFtsQuery(randomString)
            val likeResult = SearchQueryBuilder.buildLikePattern(randomString)

            if (ftsResult != null) {
                // Ensure no unescaped rogue quotes or dangling operators
                assertTrue(ftsResult.startsWith("\""))
                assertTrue(ftsResult.endsWith("*"))
            }
            if (likeResult != null) {
                assertTrue(likeResult.startsWith("%"))
                assertTrue(likeResult.endsWith("%"))
            }
        }
    }
}

