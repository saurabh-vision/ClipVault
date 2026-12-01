package com.clipvault.app.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeDatabaseProvider(
    initialState: DatabaseState = DatabaseState.Opening,
) : DatabaseProvider {

    val mutableState = MutableStateFlow(initialState)
    override val state: StateFlow<DatabaseState> = mutableState.asStateFlow()

    override suspend fun getDatabase(): AppDatabase = throw UnsupportedOperationException("In-memory test provider")

    override suspend fun resetDatabase(): Boolean = true

    override fun retry() {
        // No-op for test fake
    }
}
