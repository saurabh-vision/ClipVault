package com.clipvault.app.features.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillContext
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.AutofillPreferences
import com.clipvault.app.data.local.AutofillSettings
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import com.clipvault.app.features.vault.LoginPayload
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
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Core engine handling [FillRequest] and [SaveRequest] dispatched from [ClipAutofillService].
 */
@Suppress("TooManyFunctions", "LoopWithTooManyJumpStatements")
@Singleton
class AutofillEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val vaultRepository: VaultRepository,
    private val lockManager: LockManager,
    private val autofillPreferences: AutofillPreferences,
    private val matchIndex: AutofillMatchIndex,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private val requestCodeGenerator = AtomicInteger(1000)

    fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        scope.launch {
            try {
                handleFillRequest(request, cancellationSignal, callback)
            } catch (_: Throwable) {
                // Fail closed on any unexpected exception: never crash the host application
                callback.onSuccess(null)
            }
        }
    }

    fun onSaveRequest(
        request: SaveRequest,
        callback: SaveCallback,
    ) {
        scope.launch {
            try {
                handleSaveRequest(request, callback)
            } catch (_: Throwable) {
                callback.onSuccess()
            }
        }
    }

    @Suppress("ComplexMethod", "ReturnCount", "LoopWithTooManyJumpStatements")
    private suspend fun handleFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) = withContext(defaultDispatcher) {
        if (cancellationSignal.isCanceled) return@withContext

        val lockState = lockManager.state.value
        if (lockState is LockState.SetupRequired) {
            callback.onSuccess(null)
            return@withContext
        }

        val settings = autofillPreferences.settingsFlow.first()
        val fillContexts = request.fillContexts
        val latestContext = fillContexts.lastOrNull()
        val structure = latestContext?.structure

        val focusedId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            latestContext?.focusedId
        } else {
            null
        }
        val (identity, form) = StructureParser.parseStructure(structure, focusedId)

        if (identity.packageName == context.packageName || form == null) {
            callback.onSuccess(null)
            return@withContext
        }

        // Target blocklist check
        val isBlocked = settings.blocklist.any { blocked ->
            blocked.equals(identity.packageName, ignoreCase = true) ||
                (identity.webDomain != null && blocked.equals(identity.webDomain, ignoreCase = true))
        }
        if (isBlocked) {
            callback.onSuccess(null)
            return@withContext
        }

        val targetId = form.targetField.autofillId ?: run {
            callback.onSuccess(null)
            return@withContext
        }

        val responseBuilder = FillResponse.Builder()

        // Attach SaveInfo when appropriate (API 28+)
        attachSaveInfoIfNeeded(responseBuilder, form, settings.offerToSaveLogins)

        if (form.hasNewPassword) {
            // Sign-up forms get SaveInfo but no fill datasets
            callback.onSuccess(responseBuilder.build())
            return@withContext
        }

        if (cancellationSignal.isCanceled) return@withContext

        if (lockState is LockState.Locked) {
            if (settings.showUnlockPrompt) {
                val unlockDataset = buildUnlockDataset(targetId, form, identity)
                responseBuilder.addDataset(unlockDataset)
                callback.onSuccess(responseBuilder.build())
            } else {
                callback.onSuccess(null)
            }
            return@withContext
        }

        // Vault is Unlocked: find matching credentials
        val psl = DomainMatcher.getOrLoadPsl(context)
        val indexReady = matchIndex.ensureIndexReady(2500L)
        val candidateIds = if (indexReady) {
            matchIndex.findCandidateIds(identity, settings.matchingMode)
        } else {
            emptySet()
        }

        val matchedResults = mutableListOf<AutofillMatchResult>()
        for (id in candidateIds) {
            if (cancellationSignal.isCanceled) return@withContext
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
                    maskedUsername = maskUsername(payload.username.orEmpty()),
                    quality = quality,
                    isFavorite = entry.isFavorite,
                    lastUsedAt = entry.lastUsedAt ?: 0L,
                ),
            )
        }

        val rankedMatches = DomainMatcher.rankMatches(matchedResults)
        var datasetCount = 0

        for (match in rankedMatches) {
            val dataset = buildEntryDataset(match, targetId, form, identity)
            responseBuilder.addDataset(dataset)
            datasetCount++
        }

        // Add "Search vault..." action if password field exists
        if (form.passwordField != null) {
            val searchDataset = buildSearchDataset(targetId, form, identity)
            responseBuilder.addDataset(searchDataset)
            datasetCount++
        }

        if (datasetCount == 0) {
            callback.onSuccess(null)
        } else {
            callback.onSuccess(responseBuilder.build())
        }
    }

    private fun attachSaveInfoIfNeeded(
        builder: FillResponse.Builder,
        form: ParsedForm,
        offerToSave: Boolean,
    ) {
        if (!offerToSave) return
        val pwdId = form.passwordField?.autofillId ?: form.allFields
            .firstOrNull { it.role == FieldRole.NEW_PASSWORD }?.autofillId ?: return

        val requiredIds = mutableListOf(pwdId)
        val optionalIds = mutableListOf<AutofillId>()
        form.usernameField?.autofillId?.let { optionalIds.add(it) }

        val saveFlags = SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE
        val saveType = SaveInfo.SAVE_DATA_TYPE_PASSWORD

        val saveInfoBuilder = SaveInfo.Builder(saveType, requiredIds.toTypedArray())
            .setFlags(saveFlags)

        if (optionalIds.isNotEmpty()) {
            saveInfoBuilder.setOptionalIds(optionalIds.toTypedArray())
        }

        builder.setSaveInfo(saveInfoBuilder.build())
    }

    private fun buildUnlockDataset(
        targetId: AutofillId,
        form: ParsedForm,
        identity: RequestIdentity,
    ): Dataset {
        val title = context.getString(R.string.autofill_unlock_dataset_title)
        val subtitle = context.getString(R.string.autofill_unlock_dataset_subtitle)
        val presentation = buildActionPresentation(title, subtitle)

        val intent = createAuthIntent(
            mode = AutofillAuthMode.UNLOCK_AND_FILL,
            form = form,
            identity = identity,
            entryId = null,
        )

        return Dataset.Builder(presentation)
            .setValue(targetId, null)
            .setAuthentication(intent.intentSender)
            .build()
    }

    private fun buildEntryDataset(
        match: AutofillMatchResult,
        targetId: AutofillId,
        form: ParsedForm,
        identity: RequestIdentity,
    ): Dataset {
        val presentation = buildItemPresentation(match.title, match.maskedUsername)

        val intent = createAuthIntent(
            mode = AutofillAuthMode.FILL_ENTRY,
            form = form,
            identity = identity,
            entryId = match.entryId,
        )

        return Dataset.Builder(presentation)
            .setValue(targetId, null)
            .setAuthentication(intent.intentSender)
            .build()
    }

    private fun buildSearchDataset(
        targetId: AutofillId,
        form: ParsedForm,
        identity: RequestIdentity,
    ): Dataset {
        val title = context.getString(R.string.autofill_search_dataset_title)
        val subtitle = context.getString(R.string.autofill_search_dataset_subtitle)
        val presentation = buildActionPresentation(title, subtitle)

        val intent = createAuthIntent(
            mode = AutofillAuthMode.SEARCH,
            form = form,
            identity = identity,
            entryId = null,
        )

        return Dataset.Builder(presentation)
            .setValue(targetId, null)
            .setAuthentication(intent.intentSender)
            .build()
    }

    private fun createAuthIntent(
        mode: AutofillAuthMode,
        form: ParsedForm,
        identity: RequestIdentity,
        entryId: Long?,
    ): PendingIntent {
        val intent = Intent(context, AutofillAuthActivity::class.java).apply {
            putExtra(EXTRA_AUTH_MODE, mode.name)
            putExtra(EXTRA_REQUEST_PACKAGE, identity.packageName)
            putExtra(EXTRA_REQUEST_WEB_DOMAIN, identity.webDomain)
            putExtra(EXTRA_REQUEST_WEB_SCHEME, identity.webScheme)
            putExtra(EXTRA_TARGET_FIELD_ID, form.targetField.autofillId)
            putExtra(EXTRA_USERNAME_FIELD_ID, form.usernameField?.autofillId)
            putExtra(EXTRA_PASSWORD_FIELD_ID, form.passwordField?.autofillId)
            if (entryId != null) {
                putExtra(EXTRA_ENTRY_ID, entryId)
            }
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT
        } else {
            PendingIntent.FLAG_CANCEL_CURRENT
        }

        return PendingIntent.getActivity(
            context,
            requestCodeGenerator.incrementAndGet(),
            intent,
            flags,
        )
    }

    private fun buildItemPresentation(title: String, subtitle: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.autofill_dataset_item)
        views.setTextViewText(R.id.autofill_item_title, title)
        views.setTextViewText(R.id.autofill_item_subtitle, subtitle)
        return views
    }

    private fun buildActionPresentation(title: String, subtitle: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.autofill_dataset_action)
        views.setTextViewText(R.id.autofill_action_title, title)
        views.setTextViewText(R.id.autofill_action_subtitle, subtitle)
        return views
    }

    @Suppress("ReturnCount")
    private suspend fun handleSaveRequest(
        request: SaveRequest,
        callback: SaveCallback,
    ) = withContext(defaultDispatcher) {
        val fillContexts = request.fillContexts
        val latest = fillContexts.lastOrNull()
        val structure = latest?.structure

        val (identity, form) = StructureParser.parseStructure(structure, null)
        if (form == null) {
            callback.onSuccess()
            return@withContext
        }

        val username = form.usernameField?.textValue?.takeIf { it.isNotBlank() }
        val password = form.passwordField?.textValue?.takeIf { it.isNotBlank() }
            ?: form.allFields.firstOrNull { it.role == FieldRole.NEW_PASSWORD }?.textValue?.takeIf { it.isNotBlank() }

        if (password.isNullOrBlank()) {
            callback.onSuccess()
            return@withContext
        }

        val token = PendingSaveHolder.store(identity, username, password)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val intent = Intent(context, AutofillAuthActivity::class.java).apply {
                putExtra(EXTRA_AUTH_MODE, AutofillAuthMode.SAVE_CONFIRM.name)
                putExtra(EXTRA_SAVE_TOKEN, token)
                putExtra(EXTRA_REQUEST_PACKAGE, identity.packageName)
                putExtra(EXTRA_REQUEST_WEB_DOMAIN, identity.webDomain)
                putExtra(EXTRA_REQUEST_WEB_SCHEME, identity.webScheme)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT
            } else {
                PendingIntent.FLAG_CANCEL_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                requestCodeGenerator.incrementAndGet(),
                intent,
                flags,
            )
            callback.onSuccess(pendingIntent.intentSender)
        } else {
            callback.onSuccess()
        }
    }

    companion object {
        const val EXTRA_AUTH_MODE = "extra_auth_mode"
        const val EXTRA_REQUEST_PACKAGE = "extra_request_package"
        const val EXTRA_REQUEST_WEB_DOMAIN = "extra_request_web_domain"
        const val EXTRA_REQUEST_WEB_SCHEME = "extra_request_web_scheme"
        const val EXTRA_TARGET_FIELD_ID = "extra_target_field_id"
        const val EXTRA_USERNAME_FIELD_ID = "extra_username_field_id"
        const val EXTRA_PASSWORD_FIELD_ID = "extra_password_field_id"
        const val EXTRA_ENTRY_ID = "extra_entry_id"
        const val EXTRA_SAVE_TOKEN = "extra_save_token"

        fun maskUsername(username: String): String {
            if (username.isBlank()) return "••••••••"
            return if (username.contains('@')) {
                val name = username.substringBefore('@')
                val domain = username.substringAfter('@')
                val maskedName = if (name.length <= 2) name.first() + "***" else name.take(2) + "***"
                "$maskedName@$domain"
            } else {
                if (username.length <= 3) username.first() + "***" else username.take(2) + "***"
            }
        }

        @Suppress("ReturnCount")
        fun computeFillDecision(
            identity: RequestIdentity,
            form: ParsedForm?,
            ownPackageName: String,
            lockState: LockState,
            settings: AutofillSettings,
            rankedMatches: List<AutofillMatchResult>,
        ): AutofillDecision {
            if (identity.packageName == ownPackageName || form == null) {
                return AutofillDecision.NoResponse
            }
            if (lockState is LockState.SetupRequired) {
                return AutofillDecision.NoResponse
            }
            val isBlocked = settings.blocklist.any { blocked ->
                blocked.equals(identity.packageName, ignoreCase = true) ||
                    (identity.webDomain != null && blocked.equals(identity.webDomain, ignoreCase = true))
            }
            if (isBlocked) {
                return AutofillDecision.NoResponse
            }
            if (form.hasNewPassword) {
                return AutofillDecision.SaveOnly(offerSave = settings.offerToSaveLogins)
            }
            if (lockState is LockState.Locked) {
                return if (settings.showUnlockPrompt) {
                    AutofillDecision.UnlockPrompt
                } else {
                    AutofillDecision.NoResponse
                }
            }
            val hasPassword = form.passwordField != null
            if (rankedMatches.isEmpty()) {
                return if (hasPassword) {
                    AutofillDecision.FillEntries(emptyList(), includeSearch = true)
                } else {
                    AutofillDecision.NoResponse
                }
            }
            return AutofillDecision.FillEntries(
                entries = rankedMatches.take(5),
                includeSearch = hasPassword,
            )
        }
    }
}

