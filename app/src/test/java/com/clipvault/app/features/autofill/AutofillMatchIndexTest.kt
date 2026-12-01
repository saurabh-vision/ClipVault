package com.clipvault.app.features.autofill

import android.content.ContextWrapper
import com.clipvault.app.core.util.FakeTimeProvider
import com.clipvault.app.data.local.FakeSecurityPreferences
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.features.vault.FakeVaultRepository
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.FakeKeystoreProvider
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.PassphraseAttemptLimiter
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultKeyManager
import com.clipvault.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class AutofillMatchIndexTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val dummyContext = ContextWrapper(null)
    private lateinit var fakeRepository: FakeVaultRepository
    private lateinit var lockManager: LockManager
    private lateinit var index: AutofillMatchIndex

    @Before
    fun setUp() {
        val pslData = """
            // ICANN
            com
            co.uk
            // PRIVATE
            github.io
        """.trimIndent()
        val psl = PublicSuffixList.parse(ByteArrayInputStream(pslData.toByteArray(Charsets.UTF_8)))
        DomainMatcher.setPslForTesting(psl)

        fakeRepository = FakeVaultRepository()

        val tempDir = tempFolder.newFolder("autofill_index_test")
        val timeProvider = FakeTimeProvider()
        val fakeSecurityPreferences = FakeSecurityPreferences()
        val fakeKeystore = FakeKeystoreProvider()
        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val vaultKeyManager = VaultKeyManager(
            storageDir = tempDir,
            keystoreProvider = fakeKeystore,
            aesGcmCipher = cipher,
            keyDerivation = keyDeriv,
            attemptLimiter = PassphraseAttemptLimiter(tempDir, timeProvider),
            secureRandom = SecureRandom(),
        )

        lockManager = LockManager(
            vaultKeyManager = vaultKeyManager,
            securityPreferences = fakeSecurityPreferences,
            timeProvider = timeProvider,
            scope = testScope,
            ioDispatcher = testDispatcher,
        )

        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        lockManager.onUnlocked(VaultSession(dummyKey, cipher, keyDeriv))

        index = AutofillMatchIndex(
            context = dummyContext,
            vaultRepository = fakeRepository,
            lockManager = lockManager,
            defaultDispatcher = testDispatcher,
        )
    }

    @After
    fun tearDown() {
        DomainMatcher.setPslForTesting(null)
    }

    @Test
    fun indexBuild_indexesUrlsAndLinkedApps() {
        runTest(testDispatcher) {
        val id1 = (fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Example Service",
            payload = LoginPayload(
                username = "alice",
                password = "password123",
                urls = listOf("https://login.example.com/oauth"),
                linkedApps = listOf("com.example.app"),
            ),
        ) as com.clipvault.app.features.vault.VaultResult.Success).data

        fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Other Site",
            payload = LoginPayload(
                username = "bob",
                password = "password456",
                urls = listOf("https://other.com"),
                linkedApps = emptyList(),
            ),
        )

        val ready = index.ensureIndexReady()
        assertTrue(ready)

        // Web exact host match
        val webExactIdentity = RequestIdentity(
            packageName = "org.mozilla.firefox",
            webDomain = "login.example.com",
            webScheme = "https",
        )
        val exactMatches = index.findCandidateIds(webExactIdentity, MatchingMode.EXACT_HOST)
        assertEquals(setOf(id1), exactMatches)

        // Web base domain match
        val webSubdomainIdentity = RequestIdentity(
            packageName = "org.mozilla.firefox",
            webDomain = "auth.example.com",
            webScheme = "https",
        )
        val baseMatches = index.findCandidateIds(webSubdomainIdentity, MatchingMode.BASE_DOMAIN)
        assertEquals(setOf(id1), baseMatches)

        // Exact host mode does NOT match different subdomain
        val exactMismatch = index.findCandidateIds(webSubdomainIdentity, MatchingMode.EXACT_HOST)
        assertTrue(exactMismatch.isEmpty())

        // App package match
        val appIdentity = RequestIdentity(
            packageName = "com.example.app",
            webDomain = null,
            webScheme = null,
        )
        val appMatches = index.findCandidateIds(appIdentity, MatchingMode.BASE_DOMAIN)
        assertEquals(setOf(id1), appMatches)

        val unlinkedApp = RequestIdentity(
            packageName = "com.unlinked.app",
            webDomain = null,
            webScheme = null,
        )
        assertTrue(index.findCandidateIds(unlinkedApp, MatchingMode.BASE_DOMAIN).isEmpty())
    }
    }

    @Test
    fun lockManager_whenLocked_clearsIndex() {
        runTest(testDispatcher) {
        val id = (fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "Bank",
            payload = LoginPayload(
                username = "alice",
                password = "secret",
                urls = listOf("https://bank.example.com"),
                linkedApps = listOf("com.bank.app"),
            ),
        ) as com.clipvault.app.features.vault.VaultResult.Success).data

        assertTrue(index.ensureIndexReady())
        val appIdentity = RequestIdentity(
            packageName = "com.bank.app",
            webDomain = null,
            webScheme = null,
        )
        assertEquals(setOf(id), index.findCandidateIds(appIdentity, MatchingMode.BASE_DOMAIN))

        // Lock vault
        lockManager.lock()
        testScheduler.advanceUntilIdle()

        // Index should be cleared and queries return empty
        assertTrue(index.findCandidateIds(appIdentity, MatchingMode.BASE_DOMAIN).isEmpty())
    }
    }

    @Test
    fun changeVersion_invalidatesIndex() {
        runTest(testDispatcher) {
        assertTrue(index.ensureIndexReady())

        val id = (fakeRepository.createEntry(
            type = VaultEntryType.LOGIN,
            title = "New Entry",
            payload = LoginPayload(
                username = "charlie",
                password = "pass",
                urls = emptyList(),
                linkedApps = listOf("com.new.app"),
            ),
        ) as com.clipvault.app.features.vault.VaultResult.Success).data

        testScheduler.advanceUntilIdle()

        // Before re-building, findCandidateIds returns empty (isReady = false)
        val appIdentity = RequestIdentity("com.new.app", null, null)
        assertTrue(index.findCandidateIds(appIdentity, MatchingMode.BASE_DOMAIN).isEmpty())

        // Ensure index ready rebuilds with new version
        assertTrue(index.ensureIndexReady())
        assertEquals(setOf(id), index.findCandidateIds(appIdentity, MatchingMode.BASE_DOMAIN))
    }
    }

    @Test
    fun ensureIndexReady_whenLocked_returnsFalse() {
        runTest(testDispatcher) {
        lockManager.lock()
        testScheduler.advanceUntilIdle()
        val ready = index.ensureIndexReady()
        assertFalse(ready)
    }
    }
}
