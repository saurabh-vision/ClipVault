package com.clipvault.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from version 1 to 2 introducing FTS4 full-text search indexing on [ClipEntity.content].
 *
 * Steps:
 * 1. Creates `clips_fts` virtual table using FTS4 with tokenizer "unicode61" and external content from `clips`.
 * 2. Creates the 4 synchronization triggers matching Room's exact schema expectation.
 * 3. Populates the FTS index for all existing records via `INSERT INTO clips_fts(clips_fts) VALUES('rebuild')`.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. Create FTS4 virtual table
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS `clips_fts`
            USING FTS4(`content` TEXT NOT NULL, tokenize=unicode61, content=`clips`)
            """.trimIndent(),
        )

        // 2. Create sync triggers
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_clips_fts_BEFORE_UPDATE
            BEFORE UPDATE ON `clips` BEGIN DELETE FROM `clips_fts` WHERE `docid`=OLD.`rowid`; END
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_clips_fts_BEFORE_DELETE
            BEFORE DELETE ON `clips` BEGIN DELETE FROM `clips_fts` WHERE `docid`=OLD.`rowid`; END
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_clips_fts_AFTER_UPDATE
            AFTER UPDATE ON `clips`
            BEGIN INSERT INTO `clips_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_clips_fts_AFTER_INSERT
            AFTER INSERT ON `clips`
            BEGIN INSERT INTO `clips_fts`(`docid`, `content`) VALUES (NEW.`rowid`, NEW.`content`); END
            """.trimIndent(),
        )

        // 3. Rebuild index from existing clips table
        db.execSQL("INSERT INTO clips_fts(clips_fts) VALUES('rebuild')")
    }
}

/**
 * Migration from version 2 to 3 introducing the encrypted vault entries table [VaultEntryEntity].
 *
 * Steps:
 * 1. Creates `vault_entries` table.
 * 2. Creates the 5 indices on `type`, `(isFavorite, updatedAt)`, `deletedAt`, `folderId`, and `title`.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `vault_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `type` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `subtitle` TEXT,
                `payloadBlob` BLOB NOT NULL,
                `payloadVersion` INTEGER NOT NULL,
                `folderId` INTEGER,
                `isFavorite` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `lastUsedAt` INTEGER,
                `deletedAt` INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_entries_type` ON `vault_entries` (`type`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_vault_entries_isFavorite_updatedAt` " +
                "ON `vault_entries` (`isFavorite`, `updatedAt`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_entries_deletedAt` ON `vault_entries` (`deletedAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_entries_folderId` ON `vault_entries` (`folderId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_entries_title` ON `vault_entries` (`title`)")
    }
}

/**
 * Migration from version 3 to 4 introducing the text templates table [TemplateEntity].
 *
 * Steps:
 * 1. Creates `templates` table.
 * 2. Creates the 4 indices on `updatedAt`, `(isFavorite, updatedAt)`, `folderId`, and `title`.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `templates` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `body` TEXT NOT NULL,
                `isFavorite` INTEGER NOT NULL,
                `useCount` INTEGER NOT NULL DEFAULT 0,
                `folderId` INTEGER,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `lastUsedAt` INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_templates_updatedAt` ON `templates` (`updatedAt`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_templates_isFavorite_updatedAt` " +
                "ON `templates` (`isFavorite`, `updatedAt`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_templates_folderId` ON `templates` (`folderId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_templates_title` ON `templates` (`title`)")
    }
}

/**
 * Migration from version 4 to 5 introducing the organizational folders table [FolderEntity].
 *
 * Steps:
 * 1. Creates `folders` table.
 * 2. Creates the non-unique index on `(scope, sortOrder)`.
 * 3. Creates the unique index on `(scope, name COLLATE NOCASE)`.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `folders` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scope` TEXT NOT NULL,
                `name` TEXT NOT NULL COLLATE NOCASE,
                `iconKey` TEXT NOT NULL,
                `colorHex` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_folders_scope_sortOrder` " +
                "ON `folders` (`scope`, `sortOrder`)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_folders_scope_name` " +
                "ON `folders` (`scope`, `name`)",
        )
    }
}

/**
 * Registry of all schema migrations for [AppDatabase].
 *
 * NOTE: Destructive migrations are strictly forbidden in ClipVault to prevent data loss.
 * Every schema modification must have an explicit [Migration] defined here and tested in MigrationTest.
 */
val ALL_MIGRATIONS: Array<Migration> = arrayOf(
    MIGRATION_1_2,
    MIGRATION_2_3,
    MIGRATION_3_4,
    MIGRATION_4_5,
)
