package com.clipvault.app.ui.theme

import android.os.Build

/**
 * Display mode options for ClipVault.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/**
 * Color accent sources supported by the ClipVault theme engine.
 */
enum class AccentSource(val displayName: String) {
    DYNAMIC("Dynamic"),
    CLASSIC_BLUE("Classic Blue"),
    TEAL("Teal"),
    PURPLE("Purple"),
    ORANGE("Orange"),
    GREEN("Green"),
    ROSE("Rose"),
}

/**
 * User-configurable theme preferences.
 *
 * @property mode Selected theme mode (system, light, or dark).
 * @property accent Selected color accent.
 * @property amoledBlack Whether pure black (#000000) should be used for dark surfaces.
 * @property highContrast Whether to increase outline and text contrast.
 */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentSource = defaultAccentSource(),
    val amoledBlack: Boolean = false,
    val highContrast: Boolean = false,
)

/**
 * Returns the default accent source based on platform capabilities.
 */
fun defaultAccentSource(sdkInt: Int = Build.VERSION.SDK_INT): AccentSource {
    return if (sdkInt >= Build.VERSION_CODES.S) {
        AccentSource.DYNAMIC
    } else {
        AccentSource.CLASSIC_BLUE
    }
}

/**
 * Resolves the effective accent, falling back to [AccentSource.CLASSIC_BLUE]
 * if [AccentSource.DYNAMIC] is requested on platforms older than Android 12 (API 31).
 */
fun resolveEffectiveAccent(
    requested: AccentSource,
    sdkInt: Int = Build.VERSION.SDK_INT,
): AccentSource {
    return if (requested == AccentSource.DYNAMIC && sdkInt < Build.VERSION_CODES.S) {
        AccentSource.CLASSIC_BLUE
    } else {
        requested
    }
}

