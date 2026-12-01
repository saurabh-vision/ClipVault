package com.clipvault.app.data.local

import com.clipvault.app.features.health.HealthSettings
import com.clipvault.app.features.health.IssueType
import com.clipvault.app.features.health.OldPasswordThreshold
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeHealthPreferences(
    initialSettings: HealthSettings = HealthSettings(),
    initialIgnored: Set<String> = emptySet(),
) : HealthPreferences {

    private val _settingsFlow = MutableStateFlow(initialSettings)
    override val settingsFlow: Flow<HealthSettings> = _settingsFlow.asStateFlow()

    private val _ignoredIssuesFlow = MutableStateFlow(initialIgnored)
    override val ignoredIssuesFlow: Flow<Set<String>> = _ignoredIssuesFlow.asStateFlow()
    val ignoredIssues: Set<String> get() = _ignoredIssuesFlow.value

    val clearPasswordIgnoresCalls = mutableListOf<Long>()

    override suspend fun ignore(entryId: Long, type: IssueType) {
        val key = "$entryId:${type.name}"
        _ignoredIssuesFlow.update { it + key }
    }

    override suspend fun unignore(entryId: Long, type: IssueType) {
        val key = "$entryId:${type.name}"
        _ignoredIssuesFlow.update { it - key }
    }

    override suspend fun clearAllIgnored() {
        _ignoredIssuesFlow.value = emptySet()
    }

    override suspend fun pruneMissing(existingIds: Set<Long>) {
        _ignoredIssuesFlow.update { current ->
            current.filter { key ->
                val id = key.substringBefore(":").toLongOrNull()
                id != null && id in existingIds
            }.toSet()
        }
    }

    override suspend fun clearPasswordIgnores(entryId: Long) {
        clearPasswordIgnoresCalls.add(entryId)
        val passwordTypes = setOf("WEAK", "COMMON", "REUSED", "OLD")
        _ignoredIssuesFlow.update { current ->
            current.filterNot { key ->
                val parts = key.split(":")
                parts.size >= 2 && parts[0].toLongOrNull() == entryId && parts[1] in passwordTypes
            }.toSet()
        }
    }

    override suspend fun setOldPasswordThreshold(threshold: OldPasswordThreshold) {
        _settingsFlow.update { it.copy(oldPasswordThreshold = threshold) }
    }

    override suspend fun setSuggestTotp(enabled: Boolean) {
        _settingsFlow.update { it.copy(suggestTotp = enabled) }
    }
}

