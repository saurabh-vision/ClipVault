package com.clipvault.app.debug

import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType

/**
 * Debug-only benchmarking helper for seeding high volume dummy clips (e.g. 5,000 items).
 * Completely excluded from release builds.
 */
object DebugClipSeeder {

    suspend fun seedDummyClips(clipDao: ClipDao, count: Int = 5_000) {
        val now = System.currentTimeMillis()
        for (i in 1..count) {
            val entity = ClipEntity(
                content = "Debug benchmark item #$i - Sample copied clip payload for scroll verification",
                contentHash = "debug_hash_$i",
                type = when (i % 6) {
                    0 -> ClipType.OTP
                    1 -> ClipType.URL
                    2 -> ClipType.PHONE
                    3 -> ClipType.EMAIL
                    4 -> ClipType.UPI
                    else -> ClipType.TEXT
                },
                source = ClipSource.MANUAL,
                isPinned = i <= 5,
                isFavorite = i % 10 == 0,
                isSensitive = i % 20 == 0,
                copyCount = (i % 5) + 1,
                createdAt = now - (i * 60_000L),
                updatedAt = now - (i * 60_000L),
            )
            clipDao.insert(entity)
        }
    }
}

