package com.clipvault.app.data.local

import com.clipvault.app.data.local.dao.FakeVaultDao

class FakeTransactionRunner(
    private val fakeVaultDao: FakeVaultDao? = null,
    private val fakeClipDao: FakeClipDao? = null,
) : TransactionRunner {
    override suspend fun <R> inTransaction(block: suspend () -> R): R {
        val vaultSnapshot = fakeVaultDao?.snapshot()
        val clipSnapshot = fakeClipDao?.snapshot()
        return try {
            block()
        } catch (e: Throwable) {
            if (vaultSnapshot != null) {
                fakeVaultDao.restoreSnapshot(vaultSnapshot)
            }
            if (clipSnapshot != null) {
                fakeClipDao.restoreSnapshot(clipSnapshot)
            }
            throw e
        }
    }
}

