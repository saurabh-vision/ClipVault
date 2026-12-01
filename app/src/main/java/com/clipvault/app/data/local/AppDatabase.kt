package com.clipvault.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.clipvault.app.data.local.converter.Converters
import com.clipvault.app.data.local.dao.ClipDao
import com.clipvault.app.data.local.dao.FolderDao
import com.clipvault.app.data.local.dao.TemplateDao
import com.clipvault.app.data.local.dao.VaultDao
import com.clipvault.app.data.local.entity.ClipEntity
import com.clipvault.app.data.local.entity.ClipFtsEntity
import com.clipvault.app.data.local.entity.FolderEntity
import com.clipvault.app.data.local.entity.TemplateEntity
import com.clipvault.app.data.local.entity.VaultEntryEntity

/**
 * Main Room database for ClipVault.
 *
 * NOTE: fallbackToDestructiveMigration() is strictly forbidden. Clipboard history and vault
 * contents are critical user data that must never be wiped silently. Every database schema
 * alteration must be accompanied by an explicit migration in [ALL_MIGRATIONS].
 */
@Database(
    entities = [
        ClipEntity::class,
        ClipFtsEntity::class,
        VaultEntryEntity::class,
        TemplateEntity::class,
        FolderEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun clipDao(): ClipDao

    abstract fun vaultDao(): VaultDao

    abstract fun templateDao(): TemplateDao

    abstract fun folderDao(): FolderDao

    companion object {
        const val DATABASE_NAME: String = "clipvault.db"
    }
}
