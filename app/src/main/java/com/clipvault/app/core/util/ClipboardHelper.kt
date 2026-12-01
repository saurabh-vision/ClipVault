package com.clipvault.app.core.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for copying text to and clearing from the Android system clipboard.
 *
 * Implements Android 13+ sensitive content masking extras and maintains
 * an in-memory hash registry to prevent self-capture feedback loops when
 * clipboard listening services are active.
 */
interface ClipboardHelper {
    /**
     * Copies [text] to the system clipboard.
     *
     * @param text String content to place on the clipboard.
     * @param isSensitive Whether the content contains secrets or sensitive data.
     * @return true if the in-app UI should display a "Copied" snackbar (Android 12 and below).
     */
    fun copy(text: String, isSensitive: Boolean): Boolean

    /**
     * Clears the system primary clip.
     * On API 28+: uses [ClipboardManager.clearPrimaryClip].
     * On API 26-27: sets an empty plain text clip.
     * Marks the empty hash as an internal write so capture services ignore it.
     */
    fun clear(): Boolean

    /**
     * Attempts to read the primary clip plain text.
     * Returns null if clipboard is empty, non-text, or restricted by background policies.
     */
    fun readPrimaryClipText(): String?

    /**
     * Checks if [hash] matches the most recent clip written by ClipVault.
     */
    fun isLastWrittenHash(hash: String): Boolean

    /**
     * Marks [hash] as an internal ClipVault write.
     */
    fun markWrittenHash(hash: String)

    /**
     * Returns the most recent hash written by ClipVault.
     */
    fun getLastWrittenHash(): String?
}

/**
 * Production implementation backed by Android's [ClipboardManager].
 */
@Singleton
class DefaultClipboardHelper @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ClipboardHelper {

    private val lastWrittenHashRef = AtomicReference<String?>(null)

    override fun copy(text: String, isSensitive: Boolean): Boolean {
        val hash = ContentHasher.sha256Hex(ContentHasher.normalize(text))
        markWrittenHash(hash)

        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false

        val clipData = ClipData.newPlainText(CLIP_LABEL, text)

        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clipData.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }

        clipboardManager.setPrimaryClip(clipData)

        // Android 13+ (API 33+) provides system-level clipboard confirmation overlay.
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    }

    override fun clear(): Boolean {
        val emptyHash = ContentHasher.sha256Hex(ContentHasher.normalize(""))
        markWrittenHash(emptyHash)

        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                clipboardManager.clearPrimaryClip()
            } else {
                clipboardManager.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, ""))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun readPrimaryClipText(): String? {
        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return null

        return try {
            val primaryClip = clipboardManager.primaryClip ?: return null
            if (primaryClip.itemCount > 0) {
                primaryClip.getItemAt(0)?.text?.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun isLastWrittenHash(hash: String): Boolean {
        return lastWrittenHashRef.get() == hash
    }

    override fun markWrittenHash(hash: String) {
        lastWrittenHashRef.set(hash)
    }

    override fun getLastWrittenHash(): String? {
        return lastWrittenHashRef.get()
    }

    companion object {
        const val CLIP_LABEL: String = "ClipVault"
    }
}
