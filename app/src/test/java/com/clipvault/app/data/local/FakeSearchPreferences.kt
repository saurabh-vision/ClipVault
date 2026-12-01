package com.clipvault.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory test double for [SearchPreferences].
 */
class FakeSearchPreferences(
    initialRemember: Boolean = true,
    initialSearches: List<String> = emptyList(),
) : SearchPreferences {

    private val _rememberFlow = MutableStateFlow(initialRemember)
    override val rememberRecentSearchesFlow: Flow<Boolean> = _rememberFlow.asStateFlow()

    private val _recentSearchesFlow = MutableStateFlow(initialSearches)
    override val recentSearchesFlow: Flow<List<String>> = _recentSearchesFlow.asStateFlow()

    override suspend fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank() || !_rememberFlow.value) return

        _recentSearchesFlow.update { current ->
            (listOf(trimmed) + current).distinct().take(MAX_RECENT_SEARCHES)
        }
    }

    override suspend fun removeSearchQuery(query: String) {
        _recentSearchesFlow.update { current ->
            current.filter { it != query }
        }
    }

    override suspend fun clearRecentSearches() {
        _recentSearchesFlow.value = emptyList()
    }

    override suspend fun setRememberRecentSearches(remember: Boolean) {
        _rememberFlow.value = remember
        if (!remember) {
            _recentSearchesFlow.value = emptyList()
        }
    }

    companion object {
        const val MAX_RECENT_SEARCHES = 8
    }
}

