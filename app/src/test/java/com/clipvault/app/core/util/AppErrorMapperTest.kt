package com.clipvault.app.core.util

import android.content.ActivityNotFoundException
import com.saurabhvision.clipvault.R
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.util.zip.ZipException
import javax.crypto.AEADBadTagException

class AppErrorMapperTest {

    @Test
    fun classify_mapsCommonFailuresToPlainCategories() {
        assertEquals(AppErrorCategory.NO_PERMISSION, AppErrorMapper.classify(SecurityException("denied")))
        assertEquals(AppErrorCategory.NO_APP_TO_HANDLE, AppErrorMapper.classify(ActivityNotFoundException()))
        assertEquals(AppErrorCategory.WRONG_PASSWORD, AppErrorMapper.classify(AEADBadTagException()))
        assertEquals(AppErrorCategory.FILE_CORRUPT, AppErrorMapper.classify(ZipException()))
        assertEquals(AppErrorCategory.FILE_CORRUPT, AppErrorMapper.classify(EOFException()))
        assertEquals(AppErrorCategory.STORAGE_FULL, AppErrorMapper.classify(IOException("ENOSPC: no space left")))
        assertEquals(AppErrorCategory.UNKNOWN, AppErrorMapper.classify(IllegalStateException("internal")))
        assertEquals(AppErrorCategory.UNKNOWN, AppErrorMapper.classify(null))
    }

    @Test
    fun messageResId_returnsValidStringResourceForEveryCategory() {
        for (category in AppErrorCategory.entries) {
            val resId = AppErrorMapper.messageResId(category)
            assertEquals(true, resId != 0)
        }
        assertEquals(R.string.error_keystore_invalidated, AppErrorMapper.messageResId(AppErrorCategory.KEYSTORE_INVALIDATED))
    }
}
