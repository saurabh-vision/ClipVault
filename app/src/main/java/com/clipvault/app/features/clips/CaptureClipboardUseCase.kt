package com.clipvault.app.features.clips

import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.data.local.CapturePreferences
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.keyboard.ClipboardSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reason why a foreground clipboard capture attempt did not persist a clip.
 */
enum class CaptureSkipReason {
    EMPTY,
    SENSITIVE,
    OWN_WRITE,
    STORAGE_UNAVAILABLE,
    IGNORED,
}

/**
 * Result of a foreground or on-demand clipboard capture attempt.
 */
sealed interface CaptureOutcome {
    data class Saved(val clipId: Long, val isDuplicate: Boolean) : CaptureOutcome
    data class Skipped(val reason: CaptureSkipReason) : CaptureOutcome
}

/**
 * Single-responsibility use case that reads the current system clipboard,
 * applies empty/sensitive/own-write filtering, and saves via [ClipRepository].
 *
 * Classification (OTP/URL/phone/email), length capping, and deduplication
 * are handled by [ClipRepository.saveClip].
 */
@Singleton
class CaptureClipboardUseCase @Inject constructor(
    private val clipboardSource: ClipboardSource,
    private val clipRepository: ClipRepository,
    private val capturePreferences: CapturePreferences,
    private val clipboardHelper: ClipboardHelper,
    private val databaseProvider: DatabaseProvider? = null,
) {
    suspend fun capture(source: ClipSource = ClipSource.MANUAL): CaptureOutcome {
        if (databaseProvider != null && databaseProvider.state.value !is DatabaseState.Ready) {
            return CaptureOutcome.Skipped(CaptureSkipReason.STORAGE_UNAVAILABLE)
        }

        val clip = clipboardSource.readCurrentClip()
            ?: return CaptureOutcome.Skipped(CaptureSkipReason.EMPTY)

        if (clip.text.isBlank()) {
            return CaptureOutcome.Skipped(CaptureSkipReason.EMPTY)
        }

        val normalizedHash = ContentHasher.sha256Hex(ContentHasher.normalize(clip.text))
        if (clipboardHelper.isLastWrittenHash(normalizedHash)) {
            return CaptureOutcome.Skipped(CaptureSkipReason.OWN_WRITE)
        }

        val settings = capturePreferences.captureSettingsFlow.first()
        if (clip.isSensitiveFlag && !settings.saveSystemSensitive) {
            return CaptureOutcome.Skipped(CaptureSkipReason.SENSITIVE)
        }

        val isSystemSensitive = if (clip.isSensitiveFlag && settings.saveSystemSensitive) true else null
        return when (
            val result = clipRepository.saveClip(
                content = clip.text,
                source = source,
                isSensitive = isSystemSensitive,
            )
        ) {
            is SaveResult.Created -> CaptureOutcome.Saved(result.id, isDuplicate = false)
            is SaveResult.Merged -> CaptureOutcome.Saved(result.id, isDuplicate = true)
            is SaveResult.Ignored -> CaptureOutcome.Skipped(CaptureSkipReason.IGNORED)
        }
    }
}
