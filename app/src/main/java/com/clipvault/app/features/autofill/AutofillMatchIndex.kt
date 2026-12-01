package com.clipvault.app.features.autofill

import android.content.Context
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.di.DefaultDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe, memory-only index mapping web hosts and application packages to vault entry IDs.
 * Holds ONLY hosts, base domains, packages, and entry IDs (no secrets, usernames, or titles).
 * Automatically invalidated on vault changes and wiped when the vault is locked.
 */
@Singleton
class AutofillMatchIndex @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private val mutex = Mutex()

    private val exactHostMap = HashMap<String, MutableSet<Long>>()
    private val baseDomainMap = HashMap<String, MutableSet<Long>>()
    private val packageMap = HashMap<String, MutableSet<Long>>()

    private var lastIndexedVersion = -1L
    private var isReady = false

    init {
        scope.launch {
            lockManager.state.collect { state ->
                if (state is LockState.Locked || state is LockState.SetupRequired) {
                    clear()
                }
            }
        }
        scope.launch {
            vaultRepository.changeVersion.collect { version ->
                mutex.withLock {
                    if (version != lastIndexedVersion) {
                        isReady = false
                    }
                }
            }
        }
    }

    /**
     * Clears all indexed entries from memory.
     */
    suspend fun clear() = mutex.withLock {
        exactHostMap.clear()
        baseDomainMap.clear()
        packageMap.clear()
        lastIndexedVersion = -1L
        isReady = false
    }

    /**
     * Ensures the index is built within a hard timeout budget (~3 s).
     * Returns true if ready, false if timed out or failed.
     */
    suspend fun ensureIndexReady(timeoutMillis: Long = 3000L): Boolean = withContext(defaultDispatcher) {
        val result = withTimeoutOrNull(timeoutMillis) {
            mutex.withLock {
                if (isReady && lastIndexedVersion == vaultRepository.changeVersion.value) {
                    return@withTimeoutOrNull true
                }
                buildIndexInternal()
            }
        }
        result ?: false
    }

    /**
     * Builds the index from decrypted LOGIN entries off the main thread.
     * Temporary decrypted data is garbage-collected immediately.
     */
    @Suppress(
        "TooGenericExceptionCaught",
        "CyclomaticComplexMethod",
        "NestedBlockDepth",
        "LoopWithTooManyJumpStatements",
    )
    private suspend fun buildIndexInternal(): Boolean {
        if (lockManager.state.value !is LockState.Unlocked) {
            return false
        }

        val summariesResult = vaultRepository.observeSummaries(type = VaultEntryType.LOGIN).first()
        val summaries = (summariesResult as? VaultResult.Success)?.data ?: return false

        exactHostMap.clear()
        baseDomainMap.clear()
        packageMap.clear()

        val psl = DomainMatcher.getOrLoadPsl(context)
        val currentVersion = vaultRepository.changeVersion.value

        // Process in batches of 50 to bound memory and peak decryption load
        val batchSize = 50
        for (i in summaries.indices step batchSize) {
            val batch = summaries.subList(i, minOf(i + batchSize, summaries.size))
            for (summary in batch) {
                try {
                    val entryResult = vaultRepository.getEntry(summary.id, markUsed = false)
                    val entry = (entryResult as? VaultResult.Success)?.data ?: continue
                    val payload = entry.payload as? LoginPayload ?: continue

                    // Index URLs
                    for (url in payload.urls) {
                        val (host, _) = DomainMatcher.parseEntryUrl(url) ?: continue
                        if (host != null) {
                            exactHostMap.getOrPut(host) { HashSet() }.add(entry.id)
                            val baseDomain = psl.getRegistrableDomain(host) ?: host
                            baseDomainMap.getOrPut(baseDomain) { HashSet() }.add(entry.id)
                        }
                    }

                    // Index linked apps
                    for (pkg in payload.linkedApps) {
                        val cleanPkg = pkg.trim()
                        if (cleanPkg.isNotEmpty()) {
                            packageMap.getOrPut(cleanPkg) { HashSet() }.add(entry.id)
                        }
                    }
                } catch (_: Exception) {
                    // Skip any unreadable entry
                }
            }
        }

        lastIndexedVersion = currentVersion
        isReady = true
        return true
    }

    /**
     * Queries matched candidate entry IDs for a request identity without decrypting passwords.
     */
    suspend fun findCandidateIds(
        identity: RequestIdentity,
        mode: MatchingMode,
    ): Set<Long> = mutex.withLock {
        if (!isReady) return emptySet()

        if (!identity.isWeb) {
            val pkg = identity.packageName.trim()
            return packageMap[pkg]?.toSet() ?: emptySet()
        }

        val host = DomainMatcher.normalizeHost(identity.webDomain) ?: return emptySet()
        val results = HashSet<Long>()

        exactHostMap[host]?.let { results.addAll(it) }

        if (mode == MatchingMode.BASE_DOMAIN) {
            val psl = DomainMatcher.getOrLoadPsl(context)
            val baseDomain = psl.getRegistrableDomain(host) ?: host
            baseDomainMap[baseDomain]?.let { results.addAll(it) }
        }

        results
    }
}

