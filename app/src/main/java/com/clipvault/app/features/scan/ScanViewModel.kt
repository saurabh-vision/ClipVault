package com.clipvault.app.features.scan

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.ScanPreferences
import com.clipvault.app.data.local.ScanSettings
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.features.clips.SaveResult
import com.clipvault.app.features.totp.ParsedOtpAuth
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.VaultRepository
import com.clipvault.app.features.vault.VaultResult
import com.clipvault.app.security.LockManager
import com.clipvault.app.security.LockState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * ViewModel managing offline camera and image scanning for OCR text and QR codes.
 *
 * Enforces:
 * - Bitmaps stored exclusively in ViewModel memory; recycled on discard/clear.
 * - Zero images or decoded frames persisted to disk, cache, or logs.
 * - Single-slot handoff for vault entry prefill without intent or bundle exposure.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList")
class ScanViewModel @Inject constructor(
    application: Application,
    private val ocrEngine: OcrEngine,
    private val clipRepository: ClipRepository,
    private val clipboardHelper: ClipboardHelper,
    private val scanPreferences: ScanPreferences,
    private val lockManager: LockManager,
    private val vaultRepository: VaultRepository,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private val _uiEvents = Channel<ScanUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<ScanUiEvent> = _uiEvents.receiveAsFlow()

    private var currentBitmap: Bitmap? = null
    private var rawOcrText: String = ""
    private var scanSettings = ScanSettings()
    private var ocrJob: Job? = null

    var permissionGateway: PermissionGateway = DefaultPermissionGateway(application) { null }

    init {
        viewModelScope.launch {
            scanPreferences.scanSettingsFlow.collect { settings ->
                scanSettings = settings
                _uiState.update { current ->
                    current.copy(selectedLanguage = OcrLanguage.fromCode(settings.ocrLanguage))
                }
            }
        }
        checkPermissionState()
    }

    fun checkPermissionState() {
        val hasFeature = permissionGateway.hasCameraFeature()
        val hasPermission = permissionGateway.hasCameraPermission()
        val shouldShowRationale = permissionGateway.shouldShowRationale()

        val newState = when {
            !hasFeature -> CameraPermissionState.NO_CAMERA
            hasPermission -> CameraPermissionState.GRANTED
            shouldShowRationale -> CameraPermissionState.DENIED
            _uiState.value.permissionState == CameraPermissionState.DENIED ->
                CameraPermissionState.PERMANENTLY_DENIED
            else -> CameraPermissionState.NOT_REQUESTED
        }
        _uiState.update { it.copy(permissionState = newState) }
    }

    fun onPermissionResult(isGranted: Boolean) {
        val newState = if (isGranted) {
            CameraPermissionState.GRANTED
        } else if (permissionGateway.shouldShowRationale()) {
            CameraPermissionState.DENIED
        } else {
            CameraPermissionState.PERMANENTLY_DENIED
        }
        _uiState.update { it.copy(permissionState = newState) }
    }

    fun setScanMode(mode: ScanMode) {
        if (_uiState.value.scanMode != mode) {
            _uiState.update {
                it.copy(
                    scanMode = mode,
                    ocrResult = null,
                    qrResult = null,
                    ocrError = null,
                    hasCapturedFrame = false,
                )
            }
            recycleCurrentBitmap()
        }
    }

    fun toggleTorch() {
        _uiState.update { it.copy(isTorchOn = !it.isTorchOn) }
    }

    fun setHasTorch(hasTorch: Boolean) {
        _uiState.update { it.copy(hasTorch = hasTorch) }
    }

    fun setLanguage(language: OcrLanguage) {
        _uiState.update { it.copy(selectedLanguage = language) }
        viewModelScope.launch {
            scanPreferences.setOcrLanguage(language.code)
            reRunOcrOnCurrentBitmap()
        }
    }

    fun setPageSegMode(psm: PageSegMode) {
        _uiState.update { it.copy(pageSegMode = psm) }
        viewModelScope.launch {
            reRunOcrOnCurrentBitmap()
        }
    }

    fun toggleJoinLines() {
        val newJoinState = !_uiState.value.isJoinLinesEnabled
        val newText = if (newJoinState) {
            TesseractOcrEngine.joinLinesIntoParagraphs(rawOcrText)
        } else {
            rawOcrText
        }
        _uiState.update {
            it.copy(
                isJoinLinesEnabled = newJoinState,
                editableOcrText = newText,
            )
        }
    }

    fun updateEditableText(text: String) {
        _uiState.update { it.copy(editableOcrText = text) }
    }

    fun onFrameCaptured(bitmap: Bitmap) {
        recycleCurrentBitmap()
        currentBitmap = bitmap
        _uiState.update { it.copy(hasCapturedFrame = true, isProcessing = true) }
        runOcr(bitmap)
    }

    fun onQrDetected(raw: String) {
        val content = QrClassifier.classify(raw)
        if (content is QrContent.OtpAuthMigration) {
            val list = (_uiState.value.accumulatedMigrationUris + content.rawUri).take(MAX_MIGRATION_URIS)
            _uiState.update {
                it.copy(
                    qrResult = content,
                    accumulatedMigrationUris = list,
                )
            }
        } else {
            _uiState.update { it.copy(qrResult = content) }
        }
    }

    fun onPickImageResult(uri: Uri?) {
        if (uri == null) return
        ocrJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, ocrError = null) }
            val bitmap = withContext(Dispatchers.IO) {
                decodeUriSafely(uri)
            }

            if (bitmap == null) {
                _uiState.update {
                    if (it.scanMode == ScanMode.TEXT) {
                        it.copy(
                            hasCapturedFrame = true,
                            ocrError = OcrError.ENGINE_INIT_FAILED,
                            isProcessing = false,
                        )
                    } else {
                        it.copy(
                            qrResult = QrContent.Unsupported("", "Could not read the selected image."),
                            isProcessing = false,
                        )
                    }
                }
                return@launch
            }

            recycleCurrentBitmap()
            currentBitmap = bitmap

            if (_uiState.value.scanMode == ScanMode.TEXT) {
                _uiState.update { it.copy(hasCapturedFrame = true) }
                runOcr(bitmap)
            } else {
                val decodedQr = withContext(Dispatchers.Default) {
                    QrDecoder.decodeBitmap(bitmap, tryHarder = true)
                }
                if (decodedQr != null) {
                    onQrDetected(decodedQr)
                } else {
                    _uiState.update {
                        it.copy(
                            qrResult = QrContent.Unsupported("", "No QR code could be read from this image."),
                        )
                    }
                }
                _uiState.update { it.copy(isProcessing = false) }
            }
        }
    }

    private fun decodeUriSafely(uri: Uri): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        return try {
            val orientation = resolver.openInputStream(uri)?.use { stream ->
                ImagePrep.readExifOrientation(stream)
            } ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
            val degrees = ImagePrep.exifOrientationToDegrees(orientation)

            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            resolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
            }
            val sampleSize = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                ImagePrep.computeSampleSize(bounds.outWidth, bounds.outHeight, ImagePrep.MAX_LONGER_SIDE)
            } else {
                1
            }

            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotated = ImagePrep.rotateBitmap(decoded, degrees)
            ImagePrep.downscaleIfNecessary(rotated)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun runOcr(bitmap: Bitmap) {
        ocrJob?.cancel()
        ocrJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, ocrError = null) }
            try {
                val prepared = withContext(Dispatchers.Default) {
                    ImagePrep.prepareForOcr(bitmap, scanSettings.enhanceContrast)
                }

                var outcome = ocrEngine.recognize(
                    bitmap = prepared,
                    languages = _uiState.value.selectedLanguage,
                    pageSegMode = _uiState.value.pageSegMode,
                )

                val err = (outcome.exceptionOrNull() as? OcrExecutionException)?.error
                if (err == OcrError.OUT_OF_MEMORY) {
                    val smaller = withContext(Dispatchers.Default) {
                        ImagePrep.downscaleIfNecessary(prepared, maxSide = ImagePrep.MAX_LONGER_SIDE / 2)
                    }
                    outcome = ocrEngine.recognize(
                        bitmap = smaller,
                        languages = _uiState.value.selectedLanguage,
                        pageSegMode = _uiState.value.pageSegMode,
                    )
                }

                outcome.fold(
                    onSuccess = { result ->
                        rawOcrText = result.text
                        val textToDisplay = if (_uiState.value.isJoinLinesEnabled) {
                            TesseractOcrEngine.joinLinesIntoParagraphs(result.text)
                        } else {
                            result.text
                        }
                        _uiState.update {
                            it.copy(
                                ocrResult = result,
                                editableOcrText = textToDisplay,
                                isProcessing = false,
                            )
                        }
                        if (scanSettings.copyOcrResultAutomatically) {
                            clipboardHelper.copy(result.text, false)
                        }
                    },
                    onFailure = { error ->
                        val ocrError = (error as? OcrExecutionException)?.error ?: OcrError.UNKNOWN
                        _uiState.update {
                            it.copy(
                                ocrError = ocrError,
                                isProcessing = false,
                            )
                        }
                    },
                )
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isProcessing = false) }
            }
        }
    }

    fun cancelOcr() {
        ocrJob?.cancel()
        ocrJob = null
        scanAgain()
    }

    fun retryOcr() {
        val bitmap = currentBitmap ?: return
        runOcr(bitmap)
    }

    private suspend fun reRunOcrOnCurrentBitmap() {
        val bitmap = currentBitmap ?: return
        runOcr(bitmap)
    }

    fun saveOcrAsClip() {
        val text = _uiState.value.editableOcrText.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            val result = clipRepository.saveClip(
                content = text,
                source = ClipSource.OCR,
                sourcePackage = null,
            )
            val messageRes = when (result) {
                is SaveResult.Created -> R.string.quick_panel_copied
                is SaveResult.Merged -> R.string.stats_tile_merged
                is SaveResult.Ignored -> R.string.scan_ocr_error_empty
            }
            _uiEvents.send(ScanUiEvent.ShowToast(getApplication<Application>().getString(messageRes)))
        }
    }

    fun saveQrPlainTextAsClip(text: String) {
        viewModelScope.launch {
            clipRepository.saveClip(
                content = text,
                source = ClipSource.MANUAL,
                sourcePackage = null,
            )
            _uiEvents.send(ScanUiEvent.ShowToast("Saved as clip"))
        }
    }

    fun copyToClipboard(text: String, isSensitive: Boolean = false) {
        clipboardHelper.copy(text, isSensitive)
        viewModelScope.launch {
            _uiEvents.send(ScanUiEvent.ShowToast("Copied to clipboard"))
        }
    }

    fun triggerTextTools(text: String) {
        viewModelScope.launch {
            _uiEvents.send(ScanUiEvent.NavigateToTextTools(text))
        }
    }

    fun createTotpLogin(totp: ParsedOtpAuth) {
        if (lockManager.state.value !is LockState.Unlocked) {
            viewModelScope.launch { _uiEvents.send(ScanUiEvent.RequestUnlock) }
            return
        }

        val draft = ScanHandoffPayload.LoginDraft(
            secret = totp.normalizedSecret,
            issuer = totp.issuer,
            account = totp.accountName,
            config = totp.config,
            title = totp.issuer ?: totp.accountName ?: "Scanned Login",
        )
        val token = ScanHandoffHolder.store(draft)
        viewModelScope.launch {
            _uiEvents.send(ScanUiEvent.NavigateToVaultEdit(token, VaultEntryType.LOGIN))
        }
    }

    fun createWifiEntry(wifi: QrContent.Wifi) {
        if (lockManager.state.value !is LockState.Unlocked) {
            viewModelScope.launch { _uiEvents.send(ScanUiEvent.RequestUnlock) }
            return
        }

        val draft = ScanHandoffPayload.WifiDraft(
            ssid = wifi.ssid,
            password = wifi.password,
            security = wifi.security.name,
            hidden = wifi.hidden,
        )
        val token = ScanHandoffHolder.store(draft)
        viewModelScope.launch {
            _uiEvents.send(ScanUiEvent.NavigateToVaultEdit(token, VaultEntryType.WIFI))
        }
    }

    suspend fun loadEligibleLoginsWithoutTotp(): List<VaultEntrySummary> {
        return when (val result = vaultRepository.search("")) {
            is VaultResult.Success -> {
                result.data.filter { it.type == VaultEntryType.LOGIN }
            }
            else -> emptyList()
        }
    }

    fun addTotpToExistingLogin(summary: VaultEntrySummary, totp: ParsedOtpAuth) {
        viewModelScope.launch {
            when (val entryResult = vaultRepository.getEntry(summary.id)) {
                is VaultResult.Success -> {
                    val entry = entryResult.data
                    val login = entry.payload as? LoginPayload ?: return@launch
                    val updated = login.copy(
                        totpSecret = totp.normalizedSecret,
                        totpConfig = totp.config,
                        totpIssuer = totp.issuer,
                    )
                    vaultRepository.updateEntry(entry.copy(payload = updated))
                    _uiEvents.send(ScanUiEvent.ShowToast("TOTP secret linked to ${summary.title}"))
                    scanAgain()
                }
                else -> {
                    _uiEvents.send(ScanUiEvent.ShowToast("Could not open entry"))
                }
            }
        }
    }

    fun completeMigrationImport() {
        val uris = _uiState.value.accumulatedMigrationUris
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiEvents.send(ScanUiEvent.NavigateToAuthenticatorImport(uris))
        }
    }

    fun scanAgain() {
        recycleCurrentBitmap()
        _uiState.update {
            it.copy(
                ocrResult = null,
                editableOcrText = "",
                hasCapturedFrame = false,
                ocrError = null,
                qrResult = null,
            )
        }
    }

    private fun recycleCurrentBitmap() {
        currentBitmap?.let {
            if (!it.isRecycled) {
                it.recycle()
            }
        }
        currentBitmap = null
        rawOcrText = ""
    }

    override fun onCleared() {
        super.onCleared()
        recycleCurrentBitmap()
        ocrEngine.release()
        _uiState.update { it.copy(accumulatedMigrationUris = emptyList()) }
    }

    companion object {
        const val MAX_MIGRATION_URIS = 20
    }
}
