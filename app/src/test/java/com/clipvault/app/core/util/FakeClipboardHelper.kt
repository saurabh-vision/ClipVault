package com.clipvault.app.core.util

/**
 * Fake implementation of [ClipboardHelper] for deterministic testing.
 */
class FakeClipboardHelper(
    var simulatedApiLevel: Int = 34,
) : ClipboardHelper {

    var lastCopiedText: String? = null
    var lastCopiedSensitive: Boolean = false
    var currentClipText: String? = null
    var clearCallCount: Int = 0
    var simulateBackgroundRestriction: Boolean = false
    private var lastWrittenHash: String? = null

    override fun copy(text: String, isSensitive: Boolean): Boolean {
        lastCopiedText = text
        lastCopiedSensitive = isSensitive
        currentClipText = text
        val hash = ContentHasher.sha256Hex(ContentHasher.normalize(text))
        markWrittenHash(hash)
        return simulatedApiLevel < API_TIRAMISU
    }

    override fun clear(): Boolean {
        clearCallCount++
        currentClipText = null
        val emptyHash = ContentHasher.sha256Hex(ContentHasher.normalize(""))
        markWrittenHash(emptyHash)
        return true
    }

    override fun readPrimaryClipText(): String? {
        if (simulateBackgroundRestriction) return null
        return currentClipText
    }

    override fun isLastWrittenHash(hash: String): Boolean = lastWrittenHash == hash

    override fun markWrittenHash(hash: String) {
        lastWrittenHash = hash
    }

    override fun getLastWrittenHash(): String? = lastWrittenHash

    private companion object {
        const val API_TIRAMISU = 33
    }
}
