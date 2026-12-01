package com.clipvault.app.features.stats

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

/**
 * File I/O helper for temporary share card cache and SAF document export.
 */
object ShareCardFileHelper {

    private const val SHARE_DIR = "share"
    private const val ONE_HOUR_MILLIS = 3600_000L

    /**
     * Writes [bitmap] to a temporary PNG inside the internal app cache directory and returns
     * a secure, content-sharable [Uri] generated via [FileProvider].
     */
    suspend fun writeToShareCache(context: Context, bitmap: Bitmap): Uri = withContext(Dispatchers.IO) {
        val shareDir = File(context.cacheDir, SHARE_DIR)
        if (!shareDir.exists()) {
            shareDir.mkdirs()
        }

        // Clean up stale cards older than 1 hour first
        cleanupOldShareCards(context)

        val file = File(shareDir, "clipvault-card-${UUID.randomUUID()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        FileProvider.getUriForFile(
            context,
            "${context.packageName}.shareprovider",
            file,
        )
    }

    /**
     * Saves [bitmap] into a destination SAF [outputStream] (e.g. from ACTION_CREATE_DOCUMENT).
     */
    suspend fun saveToStream(bitmap: Bitmap, outputStream: OutputStream) = withContext(Dispatchers.IO) {
        outputStream.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    /**
     * Purges cached card files older than 1 hour.
     */
    fun cleanupOldShareCards(context: Context) {
        val shareDir = File(context.cacheDir, SHARE_DIR)
        cleanupDirectory(shareDir)
    }

    /**
     * Purges files inside [dir] older than [maxAgeMillis]. Safe pure I/O helper.
     */
    fun cleanupDirectory(dir: File, maxAgeMillis: Long = ONE_HOUR_MILLIS) {
        try {
            if (!dir.exists()) return

            val now = System.currentTimeMillis()
            dir.listFiles()?.forEach { file ->
                if (now - file.lastModified() > maxAgeMillis) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
            // Best effort cleanup; never crash
        }
    }
}

