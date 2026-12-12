package com.clipvault.app.features.scan

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.saurabhvision.clipvault.R

/**
 * Supported offline OCR language packs.
 */
enum class OcrLanguage(val code: String, @param:StringRes val labelRes: Int) {
    ENGLISH("eng", R.string.scan_lang_eng),
    HINDI("hin", R.string.scan_lang_hin),
    ENGLISH_AND_HINDI("eng+hin", R.string.scan_lang_both);

    companion object {
        fun fromCode(code: String): OcrLanguage = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

/**
 * Tesseract page segmentation mode (PSM).
 */
enum class PageSegMode(val value: Int, @param:StringRes val labelRes: Int) {
    AUTO(3, R.string.scan_ocr_psm_auto),
    SINGLE_BLOCK(6, R.string.scan_ocr_psm_single_block);
}

/**
 * Scan screen mode switch.
 */
enum class ScanMode {
    TEXT,
    QR,
}

/**
 * Camera permission state for the permission gateway.
 */
enum class CameraPermissionState {
    NOT_REQUESTED,
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
    NO_CAMERA,
}

/**
 * Structured OCR recognition result.
 */
data class OcrResult(
    val text: String,
    val meanConfidence: Int,
    val wordCount: Int,
    val languages: OcrLanguage,
    val durationMs: Long = 0L,
) {
    val isLowConfidence: Boolean get() = meanConfidence < LOW_CONFIDENCE_THRESHOLD

    companion object {
        const val LOW_CONFIDENCE_THRESHOLD = 60
    }
}

/**
 * Typed OCR execution errors.
 */
enum class OcrError {
    ENGINE_INIT_FAILED,
    TRAINED_DATA_MISSING,
    OUT_OF_MEMORY,
    TIMEOUT,
    CANCELLED,
    EMPTY_RESULT,
    UNKNOWN,
}

/**
 * Abstraction for camera feature detection and permission checks.
 */
interface PermissionGateway {
    fun hasCameraFeature(): Boolean
    fun hasCameraPermission(): Boolean
    fun shouldShowRationale(): Boolean
}

/**
 * Default Android implementation of [PermissionGateway].
 */
class DefaultPermissionGateway(
    private val context: Context,
    private val activityProvider: () -> Activity?,
) : PermissionGateway {
    override fun hasCameraFeature(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    override fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun shouldShowRationale(): Boolean {
        val activity = activityProvider() ?: return false
        return ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            android.Manifest.permission.CAMERA,
        )
    }
}

/**
 * State of the Scan screen.
 */
data class ScanUiState(
    val scanMode: ScanMode = ScanMode.TEXT,
    val permissionState: CameraPermissionState = CameraPermissionState.NOT_REQUESTED,
    val isTorchOn: Boolean = false,
    val hasTorch: Boolean = false,
    val isProcessing: Boolean = false,
    val ocrResult: OcrResult? = null,
    val editableOcrText: String = "",
    val selectedLanguage: OcrLanguage = OcrLanguage.ENGLISH,
    val pageSegMode: PageSegMode = PageSegMode.AUTO,
    val isJoinLinesEnabled: Boolean = false,
    val hasCapturedFrame: Boolean = false,
    val ocrError: OcrError? = null,
    val qrResult: QrContent? = null,
    val accumulatedMigrationUris: List<String> = emptyList(),
    val userMessage: String? = null,
    @param:StringRes val userMessageRes: Int? = null,
)

/**
 * UI events triggered from ScanScreen.
 */
sealed interface ScanUiEvent {
    data class ShowToast(val message: String) : ScanUiEvent
    data class NavigateToTextTools(val text: String) : ScanUiEvent
    data class NavigateToVaultEdit(val token: String, val entryType: com.clipvault.app.features.vault.VaultEntryType) :
        ScanUiEvent
    data class NavigateToAuthenticatorImport(val uris: List<String>) : ScanUiEvent
    data object RequestUnlock : ScanUiEvent
}

