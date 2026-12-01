package com.clipvault.app.core.util

/**
 * Pure Kotlin utility for sanitizing and constructing robust SQLite FTS4 match queries
 * and LIKE fallback search expressions.
 */
object SearchQueryBuilder {

    const val MAX_SEARCH_TERMS: Int = 8
    const val MAX_TERM_LENGTH: Int = 50
    const val MIN_LIKE_FALLBACK_QUERY_LENGTH: Int = 3

    private val FTS_DISALLOWED_CHARS = Regex("[*\"\\-:()^]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val FTS_OPERATORS = setOf("AND", "OR", "NOT", "NEAR")

    /**
     * Sanitizes and builds a safe, prefix-matching FTS4 query string.
     *
     * Example: "clip board" -> "\"clip\"* \"board\"*"
     *
     * @return Sanitized FTS4 query, or null if input contains no searchable terms.
     */
    fun buildFtsQuery(query: String?): String? {
        if (query.isNullOrBlank()) return null

        val terms = extractSearchTerms(query)
        if (terms.isEmpty()) return null

        return terms.joinToString(separator = " ") { term ->
            "\"$term\"*"
        }
    }

    /**
     * Extracts clean, distinct search terms from user input for highlighting and filtering.
     */
    fun extractSearchTerms(query: String?): List<String> {
        if (query.isNullOrBlank()) return emptyList()

        return query
            .split(WHITESPACE_REGEX)
            .map { it.replace(FTS_DISALLOWED_CHARS, "").trim() }
            .filter { token ->
                token.isNotEmpty() && !FTS_OPERATORS.contains(token.uppercase())
            }
            .map { it.take(MAX_TERM_LENGTH) }
            .distinct()
            .take(MAX_SEARCH_TERMS)
    }

    /**
     * Builds an escaped LIKE search pattern using '\' as the explicit escape character.
     *
     * @return "%escaped%" or null if input is blank.
     */
    fun buildLikePattern(query: String?): String? {
        if (query.isNullOrBlank()) return null
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null

        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

        return "%$escaped%"
    }
}

