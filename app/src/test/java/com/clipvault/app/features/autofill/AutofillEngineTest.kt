package com.clipvault.app.features.autofill

import com.clipvault.app.data.local.AutofillSettings
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.security.DefaultKeyDerivation
import com.clipvault.app.security.JcaAesGcmCipher
import com.clipvault.app.security.LockState
import com.clipvault.app.security.SecretBytes
import com.clipvault.app.security.VaultSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class AutofillEngineTest {

    private lateinit var psl: PublicSuffixList

    @Before
    fun setUp() {
        val pslData = """
            // ICANN
            com
            org
            // PRIVATE
            github.io
        """.trimIndent()
        psl = PublicSuffixList.parse(ByteArrayInputStream(pslData.toByteArray(Charsets.UTF_8)))
        DomainMatcher.setPslForTesting(psl)
    }

    private fun createField(role: FieldRole = FieldRole.PASSWORD): FieldNode {
        return FieldNode(
            autofillId = null,
            role = role,
        )
    }

    @Test
    fun computeFillDecision_ownAppReturnsNoResponse() {
        val identity = RequestIdentity(packageName = "com.clipvault.app")
        val form = ParsedForm(
            targetField = createField(FieldRole.PASSWORD),
            passwordField = createField(FieldRole.PASSWORD),
        )
        val decision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = AutofillSettings(),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, decision)
    }

    @Test
    fun computeFillDecision_nullFormReturnsNoResponse() {
        val identity = RequestIdentity(packageName = "com.example.app")
        val decision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = null,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = AutofillSettings(),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, decision)
    }

    @Test
    fun computeFillDecision_setupRequiredReturnsNoResponse() {
        val identity = RequestIdentity(packageName = "com.example.app")
        val form = ParsedForm(
            targetField = createField(FieldRole.PASSWORD),
        )
        val decision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.SetupRequired,
            settings = AutofillSettings(),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, decision)
    }

    @Test
    fun computeFillDecision_blocklistReturnsNoResponse() {
        val identity = RequestIdentity(
            packageName = "org.mozilla.firefox",
            webDomain = "blocked.example.com",
            webScheme = "https",
        )
        val form = ParsedForm(
            targetField = createField(FieldRole.PASSWORD),
            passwordField = createField(FieldRole.PASSWORD),
        )
        val settings = AutofillSettings(
            blocklist = setOf("blocked.example.com"),
        )
        val decision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = settings,
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, decision)
    }

    @Test
    fun computeFillDecision_newPasswordFormReturnsSaveOnly() {
        val identity = RequestIdentity(packageName = "com.example.app")
        val target = createField(FieldRole.NEW_PASSWORD)
        val form = ParsedForm(
            targetField = target,
            hasNewPassword = true,
        )
        val decision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = AutofillSettings(offerToSaveLogins = true),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.SaveOnly(offerSave = true), decision)
    }

    @Test
    fun computeFillDecision_lockedShowsUnlockPromptWhenEnabled() {
        val identity = RequestIdentity(packageName = "com.example.app")
        val target = createField(FieldRole.PASSWORD)
        val form = ParsedForm(
            targetField = target,
            passwordField = target,
        )
        val decisionEnabled = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = AutofillSettings(showUnlockPrompt = true),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.UnlockPrompt, decisionEnabled)

        val decisionDisabled = AutofillEngine.computeFillDecision(
            identity = identity,
            form = form,
            ownPackageName = "com.clipvault.app",
            lockState = LockState.Locked,
            settings = AutofillSettings(showUnlockPrompt = false),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, decisionDisabled)
    }

    @Test
    fun computeFillDecision_unlockedWithMatchesAndSearchFallback() {
        val identity = RequestIdentity(packageName = "com.example.app")
        val target = createField(FieldRole.PASSWORD)
        val formWithPassword = ParsedForm(
            targetField = target,
            passwordField = target,
        )

        val dummyMatches = (1..6).map { i ->
            AutofillMatchResult(
                entryId = i.toLong(),
                title = "Match $i",
                maskedUsername = "u***$i",
                quality = MatchQuality.EXACT_HOST,
            )
        }

        val cipher = JcaAesGcmCipher()
        val keyDeriv = DefaultKeyDerivation()
        val dummyKey = SecretBytes(ByteArray(32) { 0x42.toByte() })
        val unlockedState = LockState.Unlocked(VaultSession(dummyKey, cipher, keyDeriv))

        val fillDecision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = formWithPassword,
            ownPackageName = "com.clipvault.app",
            lockState = unlockedState,
            settings = AutofillSettings(),
            rankedMatches = dummyMatches,
        )

        assertTrue(fillDecision is AutofillDecision.FillEntries)
        val entriesDecision = fillDecision as AutofillDecision.FillEntries
        assertEquals(5, entriesDecision.entries.size) // Capped at 5
        assertTrue(entriesDecision.includeSearch)

        // 0 matches with password -> search-only
        val emptyDecision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = formWithPassword,
            ownPackageName = "com.clipvault.app",
            lockState = unlockedState,
            settings = AutofillSettings(),
            rankedMatches = emptyList(),
        )
        assertTrue(emptyDecision is AutofillDecision.FillEntries)
        assertTrue((emptyDecision as AutofillDecision.FillEntries).entries.isEmpty())
        assertTrue(emptyDecision.includeSearch)

        // 0 matches and username-only form (no password) -> NoResponse
        val usernameOnlyForm = ParsedForm(
            targetField = createField(FieldRole.USERNAME),
            usernameField = createField(FieldRole.USERNAME),
            passwordField = null,
        )
        val noResponseDecision = AutofillEngine.computeFillDecision(
            identity = identity,
            form = usernameOnlyForm,
            ownPackageName = "com.clipvault.app",
            lockState = unlockedState,
            settings = AutofillSettings(),
            rankedMatches = emptyList(),
        )
        assertEquals(AutofillDecision.NoResponse, noResponseDecision)
    }

    @Test
    fun maskUsername_redactsSensitiveParts() {
        assertEquals("al***@example.com", AutofillEngine.maskUsername("alice@example.com"))
        assertEquals("al***", AutofillEngine.maskUsername("alice"))
        assertEquals("b***", AutofillEngine.maskUsername("bob"))
        assertEquals("••••••••", AutofillEngine.maskUsername(""))
    }

    @Test
    fun saveHelper_resolvesSaveAsNew_update_andAlreadySaved() {
        val entry1 = VaultEntry(
            id = 1L,
            type = VaultEntryType.LOGIN,
            title = "Site 1",
            payload = LoginPayload(
                username = "alice",
                password = "existing_password",
                urls = listOf("https://example.com"),
                linkedApps = listOf("com.example.app"),
            ),
            createdAt = 1000L,
            updatedAt = 1000L,
        )

        val entries = listOf(entry1)

        // 1. Same identity, same username, same password -> AlreadySaved
        val alreadySavedPending = PendingSaveEntry(
            token = "token1",
            identity = RequestIdentity(packageName = "com.browser", webDomain = "example.com", webScheme = "https"),
            username = "alice",
            password = "existing_password",
            createdAt = 2000L,
        )
        val res1 = AutofillSaveHelper.resolveSaveTarget(alreadySavedPending, entries, psl)
        assertEquals(SaveTargetResolution.AlreadySaved, res1)

        // 2. Same identity, same username, different password -> CanUpdate
        val updatePending = PendingSaveEntry(
            token = "token2",
            identity = RequestIdentity(packageName = "com.browser", webDomain = "example.com", webScheme = "https"),
            username = "alice",
            password = "new_password_123",
            createdAt = 2000L,
        )
        val res2 = AutofillSaveHelper.resolveSaveTarget(updatePending, entries, psl)
        assertTrue(res2 is SaveTargetResolution.CanUpdate)
        assertEquals(1L, (res2 as SaveTargetResolution.CanUpdate).existingEntry.id)

        // 3. Different identity -> SaveAsNew
        val newPending = PendingSaveEntry(
            token = "token3",
            identity = RequestIdentity(packageName = "com.browser", webDomain = "other.org", webScheme = "https"),
            username = "alice",
            password = "pwd",
            createdAt = 2000L,
        )
        val res3 = AutofillSaveHelper.resolveSaveTarget(newPending, entries, psl)
        assertEquals(SaveTargetResolution.SaveAsNew, res3)

        // 4. Linked app identity matching
        val appUpdatePending = PendingSaveEntry(
            token = "token4",
            identity = RequestIdentity(packageName = "com.example.app"),
            username = "alice",
            password = "new_app_password",
            createdAt = 2000L,
        )
        val res4 = AutofillSaveHelper.resolveSaveTarget(appUpdatePending, entries, psl)
        assertTrue(res4 is SaveTargetResolution.CanUpdate)
        assertEquals(1L, (res4 as SaveTargetResolution.CanUpdate).existingEntry.id)
    }
}
