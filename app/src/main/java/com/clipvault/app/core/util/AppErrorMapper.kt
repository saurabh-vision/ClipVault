package com.clipvault.app.core.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.widget.Toast
import com.saurabhvision.clipvault.R
import java.io.EOFException
import java.io.IOException
import java.util.zip.ZipException
import javax.crypto.AEADBadTagException

/**
 * Plain-language error categories for user-facing failure messages.
 * Never exposes raw exception messages, file paths, or secrets.
 */
enum class AppErrorCategory {
    NO_PERMISSION,
    NO_APP_TO_HANDLE,
    STORAGE_FULL,
    FILE_CORRUPT,
    WRONG_PASSWORD,
    KEYSTORE_INVALIDATED,
    CAMERA_UNAVAILABLE,
    UNKNOWN,
}

object AppErrorMapper {

    fun classify(throwable: Throwable?): AppErrorCategory {
        if (throwable == null) return AppErrorCategory.UNKNOWN
        return when {
            throwable is SecurityException -> AppErrorCategory.NO_PERMISSION
            throwable is ActivityNotFoundException -> AppErrorCategory.NO_APP_TO_HANDLE
            throwable is KeyPermanentlyInvalidatedException ||
                throwable.javaClass.simpleName == "KeyPermanentlyInvalidatedException" ->
                AppErrorCategory.KEYSTORE_INVALIDATED
            throwable is AEADBadTagException -> AppErrorCategory.WRONG_PASSWORD
            throwable is ZipException || throwable is EOFException -> AppErrorCategory.FILE_CORRUPT
            throwable is IOException && isDiskFullMessage(throwable.message) -> AppErrorCategory.STORAGE_FULL
            throwable is IOException -> AppErrorCategory.FILE_CORRUPT
            else -> AppErrorCategory.UNKNOWN
        }
    }

    fun messageResId(category: AppErrorCategory): Int = when (category) {
        AppErrorCategory.NO_PERMISSION -> R.string.error_no_permission
        AppErrorCategory.NO_APP_TO_HANDLE -> R.string.error_no_app_to_handle
        AppErrorCategory.STORAGE_FULL -> R.string.error_storage_full
        AppErrorCategory.FILE_CORRUPT -> R.string.error_file_corrupt
        AppErrorCategory.WRONG_PASSWORD -> R.string.error_wrong_password
        AppErrorCategory.KEYSTORE_INVALIDATED -> R.string.error_keystore_invalidated
        AppErrorCategory.CAMERA_UNAVAILABLE -> R.string.error_camera_unavailable
        AppErrorCategory.UNKNOWN -> R.string.error_unknown
    }

    private fun isDiskFullMessage(message: String?): Boolean {
        if (message == null) return false
        val lower = message.lowercase()
        return lower.contains("enospc") ||
            lower.contains("no space") ||
            lower.contains("disk full")
    }
}

/**
 * Launches [intent] safely, catching [ActivityNotFoundException] and [SecurityException]
 * and surfacing a plain-language [Toast] via [AppErrorMapper].
 */
fun Context.launchSafely(intent: Intent): Boolean {
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, AppErrorMapper.messageResId(AppErrorMapper.classify(e)), Toast.LENGTH_SHORT).show()
        false
    } catch (e: SecurityException) {
        Toast.makeText(this, AppErrorMapper.messageResId(AppErrorMapper.classify(e)), Toast.LENGTH_SHORT).show()
        false
    }
}
