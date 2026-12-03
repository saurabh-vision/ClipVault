package com.clipvault.app.features.settings

import java.util.Locale

/**
 * Storage metrics and file size info for local Room database storage.
 */
data class StorageInfo(
    val totalClips: Int = 0,
    val activeClips: Int = 0,
    val trashClips: Int = 0,
    val dbSizeBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val tessdataBytes: Long = 0L,
    val formattedSize: String = "0 B",
)

/**
 * Pure Kotlin byte size formatter safe for JVM unit tests and Android runtimes.
 */
fun formatByteSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

/**
 * Option descriptor for single-choice dialogs.
 */
data class RadioDialogOption<T>(
    val value: T,
    val title: String,
    val enabled: Boolean = true,
)

