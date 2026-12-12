package com.clipvault.app.features.quickaccess

import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.CaptureClipboardUseCase
import com.clipvault.app.features.clips.CaptureOutcome
import com.clipvault.app.features.clips.CaptureSkipReason
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Transparent foreground activity invoked by Quick Settings tile or optional ongoing notification
 * to read and save the current clipboard on Android 10+ (which restricts background reads).
 */
@AndroidEntryPoint
class CaptureActivity : FragmentActivity() {

    @Inject
    lateinit var captureClipboardUseCase: CaptureClipboardUseCase

    private var hasHandledFocus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableTransitionAnimation()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || hasHandledFocus) return
        hasHandledFocus = true

        lifecycleScope.launch {
            val messageRes = when (val outcome = captureClipboardUseCase.capture(ClipSource.MANUAL)) {
                is CaptureOutcome.Saved -> R.string.capture_saved
                is CaptureOutcome.Skipped -> when (outcome.reason) {
                    CaptureSkipReason.SENSITIVE -> R.string.capture_sensitive_skipped
                    CaptureSkipReason.STORAGE_UNAVAILABLE -> R.string.storage_error_title
                    else -> R.string.capture_nothing_to_save
                }
            }
            Toast.makeText(applicationContext, getString(messageRes), Toast.LENGTH_SHORT).show()
            delay(FINISH_DELAY_MS)
            finish()
            disableTransitionAnimation()
        }
    }

    @Suppress("DEPRECATION")
    private fun disableTransitionAnimation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val FINISH_DELAY_MS = 280L
    }
}
