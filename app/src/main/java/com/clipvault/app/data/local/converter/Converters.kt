package com.clipvault.app.data.local.converter

import androidx.room.TypeConverter
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.data.local.entity.ClipType
import com.clipvault.app.features.folders.FolderScope
import com.clipvault.app.features.vault.VaultEntryType

/**
 * Room type converters for domain enums, persisting them as string names.
 * Unknown or corrupted database values fall back to safe defaults to prevent crashes.
 */
class Converters {
    @TypeConverter
    fun fromClipType(type: ClipType): String = type.name

    @TypeConverter
    fun toClipType(value: String?): ClipType {
        if (value.isNullOrBlank()) return ClipType.TEXT
        return runCatching { ClipType.valueOf(value) }
            .getOrDefault(ClipType.TEXT)
    }

    @TypeConverter
    fun fromClipSource(source: ClipSource): String = source.name

    @TypeConverter
    fun toClipSource(value: String?): ClipSource {
        if (value.isNullOrBlank()) return ClipSource.MANUAL
        return runCatching { ClipSource.valueOf(value) }
            .getOrDefault(ClipSource.MANUAL)
    }

    @TypeConverter
    fun fromVaultEntryType(type: VaultEntryType): String = type.name

    @TypeConverter
    fun toVaultEntryType(value: String?): VaultEntryType {
        if (value.isNullOrBlank()) return VaultEntryType.SECURE_NOTE
        return runCatching { VaultEntryType.valueOf(value) }
            .getOrDefault(VaultEntryType.SECURE_NOTE)
    }

    @TypeConverter
    fun fromFolderScope(scope: FolderScope): String = scope.name

    @TypeConverter
    fun toFolderScope(value: String?): FolderScope {
        if (value.isNullOrBlank()) return FolderScope.CLIPS
        return runCatching { FolderScope.valueOf(value) }
            .getOrDefault(FolderScope.CLIPS)
    }
}

