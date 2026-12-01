package com.clipvault.app.features.keyboard

/**
 * In-memory test implementation of [ClipboardSource] allowing simulation of clipboard changes.
 */
class FakeClipboardSource(
    var clipToReturn: CapturedClip? = null,
) : ClipboardSource {

    var registerCallCount = 0
        private set

    var unregisterCallCount = 0
        private set

    private var registeredListener: (() -> Unit)? = null

    override fun registerListener(listener: () -> Unit) {
        registerCallCount++
        registeredListener = listener
    }

    override fun unregisterListener() {
        unregisterCallCount++
        registeredListener = null
    }

    override fun readCurrentClip(): CapturedClip? = clipToReturn

    fun fireClipboardChanged(newClip: CapturedClip?) {
        clipToReturn = newClip
        registeredListener?.invoke()
    }
}

