package com.clipvault.app.ui.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.features.clips.ClipClassifier
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.clips.SaveResult
import com.clipvault.app.features.clips.SensitivityHint
import com.clipvault.app.di.ApplicationScope
import com.clipvault.app.di.IoDispatcher
import com.clipvault.app.features.share.ParsedShare
import com.clipvault.app.features.share.ShareIntentParser
import com.clipvault.app.features.stats.StatsCounterType
import com.clipvault.app.features.stats.StatsCounters
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Headless translucent activity handling incoming text from Android's system Share Sheet (ACTION_SEND)
 * and text selection toolbar (ACTION_PROCESS_TEXT).
 *
 * Privacy & Architectural Invariants:
 * 1. 100% Offline: Operates with zero network permissions.
 * 2. Silent & Headless: Never brings ClipVault's main task to the foreground (taskAffinity = "").
 * 3. Text Only: Reads plain text only from extras; strictly ignores URIs, streams, and files.
 * 4. Read-Only Process Text: Never returns a replacement text result; always finishes with RESULT_CANCELED
 *    so host app's text selection remains untouched.
 * 5. Coroutine Lifecycle Safety: Persistence runs in [appScope] so saves complete reliably even
 *    if the activity is immediately killed by the system.
 * 6. Explicit User Intent: Explicit shares override auto-capture pause/disabled rules. If sensitive content
 *    is detected, it is saved masked rather than dropped.
 */
@AndroidEntryPoint
class ShareReceiverActivity : ComponentActivity() {

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    @Inject
    lateinit var clipRepository: ClipRepository

    @Inject
    lateinit var classifier: ClipClassifier

    @Inject
    lateinit var capturePreferences: CapturePreferences

    @Inject
    lateinit var statsCounters: StatsCounters

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // For ACTION_PROCESS_TEXT: Strictly finish with RESULT_CANCELED so host app's selection is unmodified
        if (intent?.action == Intent.ACTION_PROCESS_TEXT) {
            setResult(Activity.RESULT_CANCELED)
        }

        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) {
            finishAndCleanUp()
            return
        }

        val parsed = ShareIntentParser.parse(intent)
        val appContext = applicationContext

        lifecycleScope.launch {
            val saveJob = appScope.async(ioDispatcher) {
                processAndPersistShare(parsed, appContext)
            }

            try {
                // Wait up to SAVE_TIMEOUT_MILLIS for persistence to complete before closing
                val completed = withTimeoutOrNull(SAVE_TIMEOUT_MILLIS) {
                    saveJob.await()
                }
                if (completed == null) {
                    showToast(appContext, appContext.getString(R.string.share_failed))
                }
            } catch (_: Exception) {
                showToast(appContext, appContext.getString(R.string.share_failed))
            } finally {
                finishAndCleanUp()
            }
        }
    }

    @Suppress("CyclomaticComplexMethod")
    private suspend fun processAndPersistShare(parsed: ParsedShare, appContext: Context) {
        val settings = capturePreferences.captureSettingsFlow.first()

        when (parsed) {
            is ParsedShare.Empty -> {
                if (settings.showShareConfirmation) {
                    showToast(appContext, appContext.getString(R.string.share_empty))
                }
            }
            is ParsedShare.Unsupported -> {
                if (settings.showShareConfirmation) {
                    showToast(appContext, appContext.getString(R.string.share_failed))
                }
            }
            is ParsedShare.Text -> {
                // Explicit share rule: deliberate user action overrides DONT_SAVE; save masked if sensitive
                val classification = classifier.classify(parsed.content)
                val isSensitive = classification.sensitivity != SensitivityHint.NONE

                val result = clipRepository.saveClip(
                    content = parsed.content,
                    source = parsed.origin,
                    sourcePackage = null,
                    isSensitive = if (isSensitive) true else null,
                    options = com.clipvault.app.features.clips.SaveOptions(
                        ruleContext = com.clipvault.app.features.rules.RuleContext(parsed.origin),
                    ),
                )

                when (result) {
                    is SaveResult.Created -> statsCounters.increment(StatsCounterType.SHARED)
                    is SaveResult.Merged -> statsCounters.increment(StatsCounterType.MERGED)
                    is SaveResult.Ignored -> Unit
                }

                if (settings.showShareConfirmation) {
                    val message = when (result) {
                        is SaveResult.Created -> appContext.getString(R.string.share_saved)
                        is SaveResult.Merged -> {
                            val count = clipRepository.getById(result.id)?.copyCount ?: 2
                            appContext.resources.getQuantityString(R.plurals.share_merged, count, count)
                        }
                        is SaveResult.Ignored -> appContext.getString(R.string.share_failed)
                    }
                    showToast(appContext, message)
                }
            }
        }
    }

    private suspend fun showToast(appContext: Context, message: String) {
        withContext(Dispatchers.Main) {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun finishAndCleanUp() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val SAVE_TIMEOUT_MILLIS = 2000L
    }
}

