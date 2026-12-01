package com.clipvault.app.data.local.entity

import androidx.room.Entity
import androidx.room.Fts4

/**
 * Room FTS4 virtual table for full-text search indexing over [ClipEntity.content].
 *
 * Architecture & Design Decisions:
 * 1. External Content Table: Configured with `contentEntity = ClipEntity::class`.
 *    The index uses the existing `clips` table as its backing store, avoiding content
 *    duplication on disk while Room automatically manages synchronization triggers.
 * 2. Tokenizer: "unicode61" provides full multilingual tokenization support,
 *    including Devanagari/Hindi, accented characters, and standard Unicode case-folding.
 * 3. FTS4 vs FTS5: FTS4 is chosen over FTS5 because SQLCipher on Android (to be integrated
 *    in Prompt 17) provides rock-solid, zero-configuration FTS4 + unicode61 support across
 *    all target ABIs, whereas FTS5 requires custom SQLite compilation flags that can fail
 *    on older Android NDK builds.
 */
@Entity(tableName = "clips_fts")
@Fts4(contentEntity = ClipEntity::class, tokenizer = "unicode61")
data class ClipFtsEntity(
    val content: String,
)

