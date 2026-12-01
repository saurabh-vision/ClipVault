package com.clipvault.app.features.clips

import com.clipvault.app.core.util.ContentHasher
import com.clipvault.app.data.local.ClearDelay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

class FakeSecureClipboardClearer : SecureClipboardClearer {
    var lastScheduledHash: String? = null
    var lastScheduledDelay: ClearDelay? = null
    var scheduleCount: Int = 0
    var cancelCount: Int = 0
    var checkCatchUpCount: Int = 0

    override val clearEvents: Flow<ClearEvent> = emptyFlow()

    override fun scheduleClear(writtenTextHash: String, delay: ClearDelay?) {
        scheduleCount++
        lastScheduledHash = writtenTextHash
        lastScheduledDelay = delay
    }

    override fun scheduleClear(secretText: String) {
        val hash = ContentHasher.sha256Hex(ContentHasher.normalize(secretText))
        scheduleClear(hash, null)
    }

    override fun cancel() {
        cancelCount++
    }

    override fun checkCatchUp() {
        checkCatchUpCount++
    }
}
