package com.clipvault.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.clipvault.app.features.folders.Folder
import com.clipvault.app.features.folders.FolderScope

/**
 * Database entity for user-defined organizational folders.
 *
 * Scopes isolate folders between clipboard clips, text templates, and encrypted vault entries.
 * The unique index on (scope, name COLLATE NOCASE) prevents duplicate folder names per scope at the SQLite engine level.
 */
@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["scope", "sortOrder"], name = "index_folders_scope_sortOrder"),
        Index(value = ["scope", "name"], unique = true, name = "index_folders_scope_name"),
    ],
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val scope: FolderScope,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val name: String,
    val iconKey: String,
    val colorHex: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toDomain(): Folder = Folder(
        id = id,
        scope = scope,
        name = name,
        iconKey = iconKey,
        colorHex = colorHex,
        sortOrder = sortOrder,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        fun fromDomain(folder: Folder): FolderEntity = FolderEntity(
            id = folder.id,
            scope = folder.scope,
            name = folder.name,
            iconKey = folder.iconKey,
            colorHex = folder.colorHex,
            sortOrder = folder.sortOrder,
            createdAt = folder.createdAt,
            updatedAt = folder.updatedAt,
        )
    }
}

