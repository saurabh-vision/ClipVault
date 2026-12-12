package com.clipvault.app.features.privacy

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.saurabhvision.clipvault.BuildConfig
import com.clipvault.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Categorization of declared Android app components.
 */
enum class ComponentType {
    ACTIVITY,
    SERVICE,
    RECEIVER,
    PROVIDER,
}

/**
 * Representation of a permission declared in the manifest and its granted state.
 */
data class RequestedPermission(
    val name: String,
    val isGranted: Boolean,
)

/**
 * Representation of an Android manifest component and its export boundary.
 */
data class DeclaredComponent(
    val type: ComponentType,
    val name: String,
    val exported: Boolean,
    val permission: String? = null,
)

/**
 * Pure data snapshot of the installed application's manifest, certificates, and build flags.
 * Decoupled from Android's [PackageManager] for deterministic JVM testability.
 */
data class PackageSnapshot(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val requestedPermissions: List<RequestedPermission>,
    val declaredComponents: List<DeclaredComponent>,
    val signingCertificateSha256: String,
    val hasMultipleSigners: Boolean,
    val isDebuggable: Boolean,
    val allowBackup: Boolean,
    val buildType: String,
    val flavor: String,
    val installerPackage: String?,
    val minSdk: Int,
    val targetSdk: Int,
    val sourceDir: String,
    val splitSourceDirs: List<String> = emptyList(),
    val installedApkSizeBytes: Long = 0L,
)

/**
 * Observable progress and completion states for streaming APK hashing.
 */
sealed interface ChecksumState {
    data object Idle : ChecksumState
    data class Hashing(val progress: Float) : ChecksumState
    data class Complete(val sha256: String, val sizeBytes: Long) : ChecksumState
    data class Failed(val error: String) : ChecksumState
}

/**
 * Contract for inspecting package metadata and streaming APK checksum calculation.
 */
interface PackageInspector {
    fun getSnapshot(): PackageSnapshot
    fun calculateApkChecksum(sourceDir: String): Flow<ChecksumState>
}

/**
 * Production implementation of [PackageInspector] querying [PackageManager] and reading the installed APK.
 */
@Singleton
class DefaultPackageInspector @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PackageInspector {

    private val packageManager: PackageManager = context.packageManager

    @Suppress("LongMethod", "ComplexMethod", "DEPRECATION")
    override fun getSnapshot(): PackageSnapshot {
        val pkgName = context.packageName

        // 1. Permissions
        val permissions = mutableListOf<RequestedPermission>()
        try {
            val flags = PackageManager.GET_PERMISSIONS
            val pkgInfo = packageManager.getPackageInfo(pkgName, flags)
            val req = pkgInfo.requestedPermissions
            val reqFlags = pkgInfo.requestedPermissionsFlags
            if (req != null) {
                for (i in req.indices) {
                    val isGranted = reqFlags != null && i < reqFlags.size &&
                        (reqFlags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    permissions.add(RequestedPermission(req[i], isGranted))
                }
            }
        } catch (_: Exception) {
            // Retain empty list on failure
        }

        // 2. Components
        val components = mutableListOf<DeclaredComponent>()
        try {
            val componentFlags = PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.MATCH_DISABLED_COMPONENTS
            val pkgInfo = packageManager.getPackageInfo(pkgName, componentFlags)

            pkgInfo.activities?.forEach {
                components.add(DeclaredComponent(ComponentType.ACTIVITY, it.name, it.exported, it.permission))
            }
            pkgInfo.services?.forEach {
                components.add(DeclaredComponent(ComponentType.SERVICE, it.name, it.exported, it.permission))
            }
            pkgInfo.receivers?.forEach {
                components.add(DeclaredComponent(ComponentType.RECEIVER, it.name, it.exported, it.permission))
            }
            pkgInfo.providers?.forEach {
                components.add(DeclaredComponent(ComponentType.PROVIDER, it.name, it.exported, null))
            }
        } catch (_: Exception) {
            // Retain empty list on failure
        }

        // 3. Signing Certificate SHA-256
        var certSha256 = ""
        var multipleSigners = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = packageManager.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = pkgInfo.signingInfo
                multipleSigners = signingInfo?.hasMultipleSigners() ?: false
                val certs = if (multipleSigners) {
                    signingInfo?.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                certs?.firstOrNull()?.let { certSha256 = computeSha256Hex(it.toByteArray()) }
            } else {
                val pkgInfo = packageManager.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
                pkgInfo.signatures?.firstOrNull()?.let { certSha256 = computeSha256Hex(it.toByteArray()) }
            }
        } catch (_: Exception) {
            certSha256 = "UNAVAILABLE"
        }

        // 4. Application Info Flags & Installer Source
        val appInfo = context.applicationInfo
        val isDebug = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val allowBackup = (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0

        val installer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                packageManager.getInstallSourceInfo(pkgName).installingPackageName
            } else {
                packageManager.getInstallerPackageName(pkgName)
            }
        } catch (_: Exception) {
            null
        }

        val baseFile = File(appInfo.sourceDir)
        val apkSize = if (baseFile.exists()) baseFile.length() else 0L

        val versionCode = try {
            val info = packageManager.getPackageInfo(pkgName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
        } catch (_: Exception) {
            1L
        }

        val versionName = try {
            packageManager.getPackageInfo(pkgName, 0).versionName ?: BuildConfig.VERSION_NAME
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME
        }

        val splitDirs = appInfo.splitSourceDirs?.toList() ?: emptyList()

        return PackageSnapshot(
            packageName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            requestedPermissions = permissions,
            declaredComponents = components,
            signingCertificateSha256 = certSha256,
            hasMultipleSigners = multipleSigners,
            isDebuggable = isDebug,
            allowBackup = allowBackup,
            buildType = BuildConfig.BUILD_TYPE,
            flavor = "",
            installerPackage = installer,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            sourceDir = appInfo.sourceDir,
            splitSourceDirs = splitDirs,
            installedApkSizeBytes = apkSize,
        )
    }

    @Suppress("TooGenericExceptionCaught")
    override fun calculateApkChecksum(sourceDir: String): Flow<ChecksumState> = flow {
        emit(ChecksumState.Hashing(0.0f))
        val file = File(sourceDir)
        if (!file.exists() || !file.canRead()) {
            emit(ChecksumState.Failed("APK file inaccessible"))
            return@flow
        }

        val totalLength = file.length()
        if (totalLength == 0L) {
            emit(ChecksumState.Failed("Empty APK file"))
            return@flow
        }

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE)
            var bytesReadTotal = 0L

            FileInputStream(file).use { input ->
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    currentCoroutineContext().ensureActive()
                    digest.update(buffer, 0, read)
                    bytesReadTotal += read

                    val progress = (bytesReadTotal.toFloat() / totalLength.toFloat()).coerceIn(0.0f, 1.0f)
                    emit(ChecksumState.Hashing(progress))
                }
            }

            val hashHex = digest.digest().joinToString("") { "%02x".format(it) }
            emit(ChecksumState.Complete(sha256 = hashHex, sizeBytes = totalLength))
        } catch (e: Exception) {
            emit(ChecksumState.Failed(e.message ?: "Hashing failed"))
        }
    }.flowOn(ioDispatcher)

    private fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
    }
}

