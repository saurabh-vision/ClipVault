package com.clipvault.app.features.autofill

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.service.autofill.Dataset
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutofillPreferences
import com.clipvault.app.data.local.MatchingMode
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.features.vault.VaultUnlockScreen
import com.clipvault.app.features.vault.VaultUnlockViewModel
import com.clipvault.app.ui.theme.ClipVaultTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Authentication and interactive chooser activity for Autofill datasets and save confirmation.
 * Runs with FLAG_SECURE, translucent style, and zero secret logging.
 */
@Suppress("TooManyFunctions", "LoopWithTooManyJumpStatements")
@AndroidEntryPoint
class AutofillAuthActivity : FragmentActivity() {

    @Inject lateinit var vaultRepository: VaultRepository
    @Inject lateinit var lockManager: LockManager
    @Inject lateinit var matchIndex: AutofillMatchIndex
    @Inject lateinit var autofillPreferences: AutofillPreferences

    private val unlockViewModel: VaultUnlockViewModel by viewModels()

    private var mode = AutofillAuthMode.UNLOCK_AND_FILL
    private var requestPackage: String = ""
    private var requestWebDomain: String? = null
    private var requestWebScheme: String? = null
    private var targetFieldId: AutofillId? = null
    private var usernameFieldId: AutofillId? = null
    private var passwordFieldId: AutofillId? = null
    private var entryId: Long? = null
    private var saveToken: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        parseIntentExtras()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    setResult(RESULT_CANCELED)
                    finish()
                }
            },
        )

        setContent {
            ClipVaultTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                ) {
                    AutofillAuthHost()
                }
            }
        }
    }

    private fun parseIntentExtras() {
        intent?.getStringExtra(AutofillEngine.EXTRA_AUTH_MODE)?.let {
            mode = runCatching { AutofillAuthMode.valueOf(it) }.getOrDefault(AutofillAuthMode.UNLOCK_AND_FILL)
        }
        requestPackage = intent?.getStringExtra(AutofillEngine.EXTRA_REQUEST_PACKAGE).orEmpty()
        requestWebDomain = intent?.getStringExtra(AutofillEngine.EXTRA_REQUEST_WEB_DOMAIN)
        requestWebScheme = intent?.getStringExtra(AutofillEngine.EXTRA_REQUEST_WEB_SCHEME)

        targetFieldId = getAutofillIdExtra(AutofillEngine.EXTRA_TARGET_FIELD_ID)
        usernameFieldId = getAutofillIdExtra(AutofillEngine.EXTRA_USERNAME_FIELD_ID)
        passwordFieldId = getAutofillIdExtra(AutofillEngine.EXTRA_PASSWORD_FIELD_ID)

        if (intent?.hasExtra(AutofillEngine.EXTRA_ENTRY_ID) == true) {
            entryId = intent?.getLongExtra(AutofillEngine.EXTRA_ENTRY_ID, -1L)?.takeIf { it > 0 }
        }
        saveToken = intent?.getStringExtra(AutofillEngine.EXTRA_SAVE_TOKEN)
    }

    @Suppress("DEPRECATION")
    private fun getAutofillIdExtra(key: String): AutofillId? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(key, AutofillId::class.java)
        } else {
            intent?.getParcelableExtra(key)
        }

    @Composable
    private fun AutofillAuthHost() {
        val lockState by lockManager.state.collectAsStateWithLifecycle()

        if (lockState !is LockState.Unlocked) {
            VaultUnlockScreen(viewModel = unlockViewModel)
            return
        }

        // Unlocked state handling
        when (mode) {
            AutofillAuthMode.FILL_ENTRY -> {
                val targetEntryId = entryId
                LaunchedEffect(targetEntryId) {
                    if (targetEntryId != null) {
                        decryptAndFill(targetEntryId)
                    } else {
                        cancelAndFinish()
                    }
                }
            }
            AutofillAuthMode.UNLOCK_AND_FILL -> {
                UnlockAndFillFlow()
            }
            AutofillAuthMode.SEARCH -> {
                SearchFlow()
            }
            AutofillAuthMode.SAVE_CONFIRM -> {
                SaveConfirmFlow()
            }
        }
    }

    @Composable
    private fun UnlockAndFillFlow() {
        var chooserMatches by remember { mutableStateOf<List<AutofillMatchResult>?>(null) }
        var showSearch by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            val identity = RequestIdentity(requestPackage, requestWebDomain, requestWebScheme)
            val settings = autofillPreferences.settingsFlow.first()
            val psl = DomainMatcher.getOrLoadPsl(this@AutofillAuthActivity)

            val ready = matchIndex.ensureIndexReady(2500L)
            val candidateIds = if (ready) matchIndex.findCandidateIds(identity, settings.matchingMode) else emptySet()

            val matchedResults = mutableListOf<AutofillMatchResult>()
            for (id in candidateIds) {
                val entryResult = vaultRepository.getEntry(id, markUsed = false)
                val entry = (entryResult as? VaultResult.Success)?.data ?: continue
                val payload = entry.payload as? LoginPayload ?: continue

                val quality = DomainMatcher.matchesIdentity(
                    identity = identity,
                    payload = payload,
                    psl = psl,
                    mode = settings.matchingMode,
                    allowOnNonHttps = settings.allowOnNonHttps,
                ) ?: continue

                matchedResults.add(
                    AutofillMatchResult(
                        entryId = entry.id,
                        title = entry.title,
                        maskedUsername = AutofillEngine.maskUsername(payload.username.orEmpty()),
                        quality = quality,
                        isFavorite = entry.isFavorite,
                        lastUsedAt = entry.lastUsedAt ?: 0L,
                    ),
                )
            }

            val ranked = DomainMatcher.rankMatches(matchedResults)
            when (ranked.size) {
                1 -> decryptAndFill(ranked.first().entryId)
                0 -> showSearch = true
                else -> chooserMatches = ranked
            }
        }

        if (showSearch) {
            SearchFlow()
        } else {
            chooserMatches?.let { matches ->
                AutofillChooserDialog(
                    matches = matches,
                    onSelectMatch = { id -> lifecycleScope.launch { decryptAndFill(id) } },
                    onSearchClick = { showSearch = true },
                    onCancel = { cancelAndFinish() },
                )
            }
        }
    }

    @Composable
    private fun SearchFlow() {
        var query by remember { mutableStateOf("") }
        var allSummaries by remember { mutableStateOf<List<VaultEntrySummary>>(emptyList()) }
        var pendingMismatchEntry by remember { mutableStateOf<VaultEntry?>(null) }
        var pendingMismatchSavedIdentity by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            val summariesResult = vaultRepository.observeSummaries(type = VaultEntryType.LOGIN).first()
            allSummaries = (summariesResult as? VaultResult.Success)?.data ?: emptyList()
        }

        val filteredSummaries = remember(allSummaries, query) {
            if (query.isBlank()) {
                allSummaries
            } else {
                allSummaries.filter { it.title.contains(query, ignoreCase = true) }
            }
        }

        AutofillSearchScreen(
            query = query,
            results = filteredSummaries,
            onQueryChange = { query = it },
            onSelectEntry = { id ->
                lifecycleScope.launch {
                    val entryResult = vaultRepository.getEntry(id, markUsed = false)
                    val entry = (entryResult as? VaultResult.Success)?.data ?: return@launch
                    val payload = entry.payload as? LoginPayload ?: return@launch
                    val identity = RequestIdentity(requestPackage, requestWebDomain, requestWebScheme)
                    val psl = DomainMatcher.getOrLoadPsl(this@AutofillAuthActivity)
                    val settings = autofillPreferences.settingsFlow.first()

                    val matchQuality = DomainMatcher.matchesIdentity(
                        identity, payload, psl, settings.matchingMode, settings.allowOnNonHttps,
                    )
                    if (matchQuality == null) {
                        val savedId = if (payload.urls.isNotEmpty()) {
                            payload.urls.first()
                        } else if (payload.linkedApps.isNotEmpty()) {
                            payload.linkedApps.first()
                        } else {
                            entry.title
                        }
                        pendingMismatchSavedIdentity = savedId
                        pendingMismatchEntry = entry
                    } else {
                        decryptAndFill(entry.id)
                    }
                }
            },
            onBack = { cancelAndFinish() },
        )

        pendingMismatchEntry?.let { entry ->
            val identity = RequestIdentity(requestPackage, requestWebDomain, requestWebScheme)
            PhishingWarningDialog(
                savedIdentity = pendingMismatchSavedIdentity,
                currentIdentity = identity.displayHostOrApp,
                isApp = !identity.isWeb,
                onConfirmFill = { linkApp ->
                    lifecycleScope.launch {
                        if (linkApp && !identity.isWeb && identity.packageName.isNotBlank()) {
                            val payload = entry.payload as? LoginPayload
                            if (payload != null && !payload.linkedApps.contains(identity.packageName)) {
                                val updated = entry.copy(
                                    payload = payload.copy(linkedApps = payload.linkedApps + identity.packageName),
                                )
                                vaultRepository.updateEntry(updated)
                            }
                        }
                        decryptAndFill(entry.id)
                    }
                },
                onDismiss = { pendingMismatchEntry = null },
            )
        }
    }

    @Composable
    private fun SaveConfirmFlow() {
        val token = saveToken ?: run {
            LaunchedEffect(Unit) { cancelAndFinish() }
            return
        }

        var saveState by remember { mutableStateOf<AutofillScreenState.SaveConfirm?>(null) }

        LaunchedEffect(token) {
            val pending = PendingSaveHolder.peek(token) ?: run {
                cancelAndFinish()
                return@LaunchedEffect
            }
            val identity = pending.identity
            val defaultTitle = identity.webDomain?.let { DomainMatcher.normalizeHost(it) } ?: identity.packageName

            val summariesResult = vaultRepository.observeSummaries(type = VaultEntryType.LOGIN).first()
            val summaries = (summariesResult as? VaultResult.Success)?.data ?: emptyList()

            var candidateToUpdate: VaultEntry? = null
            var alreadySaved = false

            for (summary in summaries) {
                val entryResult = vaultRepository.getEntry(summary.id, markUsed = false)
                val entry = (entryResult as? VaultResult.Success)?.data ?: continue
                val payload = entry.payload as? LoginPayload ?: continue

                val isSameIdentity = if (identity.isWeb) {
                    val psl = DomainMatcher.getOrLoadPsl(this@AutofillAuthActivity)
                    DomainMatcher.matchesIdentity(identity, payload, psl, MatchingMode.BASE_DOMAIN, true) != null
                } else {
                    payload.linkedApps.contains(identity.packageName)
                }

                if (isSameIdentity && payload.username.equals(pending.username, ignoreCase = true)) {
                    if (payload.password == pending.password) {
                        alreadySaved = true
                        break
                    } else {
                        candidateToUpdate = entry
                    }
                }
            }

            saveState = AutofillScreenState.SaveConfirm(
                title = defaultTitle,
                username = pending.username.orEmpty(),
                password = pending.password.orEmpty(),
                existingTitle = candidateToUpdate?.title,
                isUpdateSelected = candidateToUpdate != null,
                isAlreadySaved = alreadySaved,
            )
        }

        saveState?.let { state ->
            val identity = RequestIdentity(requestPackage, requestWebDomain, requestWebScheme)
            AutofillSaveConfirmDialog(
                state = state,
                onTitleChange = { saveState = state.copy(title = it) },
                onUsernameChange = { saveState = state.copy(username = it) },
                onPasswordChange = { saveState = state.copy(password = it) },
                onToggleUpdateChoice = { saveState = state.copy(isUpdateSelected = it) },
                onSaveClick = {
                    lifecycleScope.launch {
                        PendingSaveHolder.retrieveAndWipe(token)
                        saveOrUpdateCredential(state, identity)
                        finish()
                    }
                },
                onNotNowClick = {
                    PendingSaveHolder.retrieveAndWipe(token)
                    finish()
                },
                onNeverAskClick = {
                    lifecycleScope.launch {
                        PendingSaveHolder.retrieveAndWipe(token)
                        val item = identity.webDomain ?: identity.packageName
                        autofillPreferences.addToBlocklist(item)
                        finish()
                    }
                },
                isApp = !identity.isWeb,
            )
        }
    }

    private suspend fun saveOrUpdateCredential(
        state: AutofillScreenState.SaveConfirm,
        identity: RequestIdentity,
    ) {
        val now = System.currentTimeMillis()
        val urls = if (identity.isWeb && !identity.webDomain.isNullOrBlank()) {
            val scheme = identity.webScheme ?: "https"
            listOf("$scheme://${identity.webDomain}")
        } else {
            emptyList()
        }
        val linkedApps = if (!identity.isWeb && identity.packageName.isNotBlank()) {
            listOf(identity.packageName)
        } else {
            emptyList()
        }

        val newPayload = LoginPayload(
            username = state.username.takeIf { it.isNotBlank() },
            password = state.password.takeIf { it.isNotBlank() },
            urls = urls,
            linkedApps = linkedApps,
            passwordChangedAt = now,
        )

        vaultRepository.createEntry(
            title = state.title.ifBlank { identity.displayHostOrApp },
            type = VaultEntryType.LOGIN,
            payload = newPayload,
        )
    }

    private suspend fun decryptAndFill(id: Long) {
        val entryResult = vaultRepository.getEntry(id, markUsed = true)
        val entry = (entryResult as? VaultResult.Success)?.data
        if (entry == null) {
            Toast.makeText(this, R.string.autofill_entry_not_found, Toast.LENGTH_SHORT).show()
            cancelAndFinish()
            return
        }

        val payload = entry.payload as? LoginPayload
        if (payload == null) {
            cancelAndFinish()
            return
        }

        val datasetBuilder = Dataset.Builder()
        var hasValue = false

        usernameFieldId?.let { uId ->
            payload.username?.let { user ->
                datasetBuilder.setValue(uId, AutofillValue.forText(user))
                hasValue = true
            }
        }

        passwordFieldId?.let { pId ->
            payload.password?.let { pwd ->
                datasetBuilder.setValue(pId, AutofillValue.forText(pwd))
                hasValue = true
            }
        }

        if (!hasValue && targetFieldId != null) {
            payload.password?.let { pwd ->
                datasetBuilder.setValue(targetFieldId!!, AutofillValue.forText(pwd))
                hasValue = true
            } ?: payload.username?.let { user ->
                datasetBuilder.setValue(targetFieldId!!, AutofillValue.forText(user))
                hasValue = true
            }
        }

        if (hasValue) {
            val replyIntent = Intent().apply {
                putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, datasetBuilder.build())
            }
            setResult(RESULT_OK, replyIntent)
        } else {
            setResult(RESULT_CANCELED)
        }
        finish()
    }

    private fun cancelAndFinish() {
        setResult(RESULT_CANCELED)
        finish()
    }
}

