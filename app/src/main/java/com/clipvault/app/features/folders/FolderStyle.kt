package com.clipvault.app.features.folders

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Curated registry of ~24 stable Material icons for folder categorization.
 */
object FolderIcons {
    const val DEFAULT_KEY: String = "folder"

    val ALL_KEYS: List<String> = listOf(
        "folder",
        "work",
        "home",
        "code",
        "wallet",
        "shopping",
        "travel",
        "school",
        "health",
        "favorite",
        "star",
        "bookmark",
        "lock",
        "key",
        "mail",
        "phone",
        "link",
        "note",
        "calendar",
        "people",
        "music",
        "photo",
        "game",
        "other",
    )

    private val KEY_MAP: Map<String, ImageVector> = mapOf(
        "folder" to Icons.Default.Folder,
        "work" to Icons.Default.Work,
        "home" to Icons.Default.Home,
        "code" to Icons.Default.Code,
        "wallet" to Icons.Default.AccountBalanceWallet,
        "shopping" to Icons.Default.ShoppingCart,
        "travel" to Icons.Default.Flight,
        "school" to Icons.Default.School,
        "health" to Icons.Default.LocalHospital,
        "favorite" to Icons.Default.Favorite,
        "star" to Icons.Default.Star,
        "bookmark" to Icons.Default.Bookmark,
        "lock" to Icons.Default.Lock,
        "key" to Icons.Default.VpnKey,
        "mail" to Icons.Default.Email,
        "phone" to Icons.Default.Phone,
        "link" to Icons.Default.Link,
        "note" to Icons.Default.Description,
        "calendar" to Icons.Default.CalendarToday,
        "people" to Icons.Default.People,
        "music" to Icons.Default.MusicNote,
        "photo" to Icons.Default.Image,
        "game" to Icons.Default.SportsEsports,
        "other" to Icons.AutoMirrored.Filled.Label,
    )

    fun isValid(key: String): Boolean = key in KEY_MAP

    fun resolveIcon(key: String?): ImageVector {
        if (key == null) return Icons.Default.Folder
        return KEY_MAP[key.lowercase(Locale.ROOT)] ?: Icons.Default.Folder
    }

    fun getIcon(key: String?): ImageVector = resolveIcon(key)
}

/**
 * Visual styling resolved for a folder according to WCAG contrast guidelines and active theme roles.
 */
data class ResolvedFolderStyle(
    val accentColor: Color,
    val containerColor: Color,
    val onContainerColor: Color,
    val isContrastCompliant: Boolean,
)

/**
 * 18 preset Material 3 colors, hex normalization, and WCAG 2.1 relative luminance and contrast math.
 */
object FolderColors {
    const val DEFAULT_HEX: String = "#1E88E5" // Material Blue

    const val WCAG_MIN_CONTRAST_RATIO: Double = 4.5

    val PRESET_HEX_LIST: List<String> = listOf(
        "#E53935", // Red
        "#F4511E", // Coral / Deep Orange
        "#FB8C00", // Orange
        "#FFB300", // Amber
        "#FDD835", // Yellow
        "#7CB342", // Lime
        "#43A047", // Green
        "#00897B", // Teal
        "#00ACC1", // Cyan
        "#039BE5", // Sky / Light Blue
        "#1E88E5", // Blue
        "#3949AB", // Indigo
        "#5E35B1", // Violet / Deep Purple
        "#8E24AA", // Purple
        "#D81B60", // Pink
        "#E91E63", // Rose
        "#6D4C41", // Brown
        "#546E7A", // Slate / Blue Grey
    )

    private val HEX_CHARS = "0123456789ABCDEFabcdef".toSet()

    /**
     * Parses and normalizes hex input into uppercase "#RRGGBB" format.
     * Supports "#RGB", "#RRGGBB", "RGB", and "RRGGBB".
     * Rejects alpha forms (4 or 8 hex chars) and invalid non-hex characters.
     */
    fun parseAndNormalizeHex(input: String?): String? {
        if (input.isNullOrBlank()) return null
        val clean = input.trim().removePrefix("#")
        if (clean.length != 3 && clean.length != 6) return null
        if (!clean.all { it in HEX_CHARS }) return null

        val r: String
        val g: String
        val b: String
        if (clean.length == 3) {
            r = "${clean[0]}${clean[0]}"
            g = "${clean[1]}${clean[1]}"
            b = "${clean[2]}${clean[2]}"
        } else {
            r = clean.substring(0, 2)
            g = clean.substring(2, 4)
            b = clean.substring(4, 6)
        }

        return "#${r.uppercase(Locale.ROOT)}${g.uppercase(Locale.ROOT)}${b.uppercase(Locale.ROOT)}"
    }

    fun isValid(hex: String?): Boolean = parseAndNormalizeHex(hex) != null

    /**
     * Computes WCAG 2.1 relative luminance for RGB components in 0..255 range.
     */
    fun calculateLuminance(r: Int, g: Int, b: Int): Double {
        fun channelLuminance(c: Int): Double {
            val norm = c.coerceIn(0, 255) / 255.0
            return if (norm <= 0.04045) {
                norm / 12.92
            } else {
                ((norm + 0.055) / 1.055).pow(2.4)
            }
        }
        val rl = channelLuminance(r)
        val gl = channelLuminance(g)
        val bl = channelLuminance(b)
        return 0.2126 * rl + 0.7152 * gl + 0.0722 * bl
    }

    /**
     * Calculates the WCAG contrast ratio between two relative luminance values.
     * Returns a value between 1.0 and 21.0.
     */
    fun calculateContrastRatio(l1: Double, l2: Double): Double {
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Resolves whether light or dark foreground text achieves the target >= 4.5:1 contrast against
     * the given background RGB. Returns true for white text, false for dark text.
     */
    fun isLightTextPreferred(r: Int, g: Int, b: Int): Boolean {
        val bgLuminance = calculateLuminance(r, g, b)
        val whiteContrast = calculateContrastRatio(1.0, bgLuminance)
        val darkContrast = calculateContrastRatio(bgLuminance, 0.015) // dark surface luminance ~0.015
        return whiteContrast >= darkContrast
    }

    /**
     * Converts a normalized "#RRGGBB" hex string into a Compose [Color].
     */
    fun hexToComposeColor(hex: String, fallback: Color = Color(0xFF1E88E5)): Color {
        val norm = parseAndNormalizeHex(hex) ?: return fallback
        val clean = norm.removePrefix("#")
        val r = clean.substring(0, 2).toInt(16)
        val g = clean.substring(2, 4).toInt(16)
        val b = clean.substring(4, 6).toInt(16)
        return Color(r, g, b, 255)
    }

    fun resolveColor(hex: String?, fallback: Color = Color(0xFF1E88E5)): Color =
        hexToComposeColor(hex ?: DEFAULT_HEX, fallback)

    fun parseColor(hex: String, fallback: Color = Color(0xFF1E88E5)): Color =
        resolveColor(hex, fallback)

    fun relativeLuminance(hex: String): Double {
        val norm = parseAndNormalizeHex(hex) ?: DEFAULT_HEX
        val clean = norm.removePrefix("#")
        val r = clean.substring(0, 2).toInt(16)
        val g = clean.substring(2, 4).toInt(16)
        val b = clean.substring(4, 6).toInt(16)
        return calculateLuminance(r, g, b)
    }

    /**
     * Resolves accessible container and content colors for a folder in the current theme.
     */
    @Composable
    @ReadOnlyComposable
    fun resolveFolderStyle(
        colorHex: String?,
        isDarkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    ): ResolvedFolderStyle {
        val accent = hexToComposeColor(colorHex ?: DEFAULT_HEX)
        val surface = MaterialTheme.colorScheme.surface

        // Tonal container blend: softer container so folder tags do not overwhelm list rows
        val alpha = if (isDarkTheme) 0.22f else 0.14f
        val container = accent.copy(alpha = alpha).compositeOver(surface)

        // Resolve text/icon content color by calculating actual container RGB luminance
        val cr = (container.red * 255).toInt()
        val cg = (container.green * 255).toInt()
        val cb = (container.blue * 255).toInt()
        val containerLum = calculateLuminance(cr, cg, cb)

        val darkTextLum = 0.015
        val whiteTextLum = 1.0

        val darkRatio = calculateContrastRatio(containerLum, darkTextLum)
        val whiteRatio = calculateContrastRatio(whiteTextLum, containerLum)

        val onContainer: Color
        val compliant: Boolean

        if (darkRatio >= WCAG_MIN_CONTRAST_RATIO) {
            onContainer = MaterialTheme.colorScheme.onSurface
            compliant = true
        } else if (whiteRatio >= WCAG_MIN_CONTRAST_RATIO) {
            onContainer = Color.White
            compliant = true
        } else {
            // Edge-case adjustment: pick the higher contrast
            if (darkRatio >= whiteRatio) {
                onContainer = Color.Black
                compliant = darkRatio >= WCAG_MIN_CONTRAST_RATIO
            } else {
                onContainer = Color.White
                compliant = whiteRatio >= WCAG_MIN_CONTRAST_RATIO
            }
        }

        return ResolvedFolderStyle(
            accentColor = accent,
            containerColor = container,
            onContainerColor = onContainer,
            isContrastCompliant = compliant,
        )
    }
}

/**
 * Top-level convenience resolver for folder visual styling.
 */
@Composable
@ReadOnlyComposable
fun resolveFolderStyle(
    colorHex: String?,
    isDarkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
): ResolvedFolderStyle = FolderColors.resolveFolderStyle(colorHex, isDarkTheme)

