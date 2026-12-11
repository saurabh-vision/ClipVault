package com.clipvault.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.clipvault.app.data.local.entity.ClipType

/**
 * Domain-specific semantic colors for ClipVault items and indicators.
 */
@Immutable
data class ClipVaultColors(
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,
    val danger: Color,
    val onDanger: Color,
    val info: Color,
    val onInfo: Color,
    val otp: Color,
    val onOtp: Color,
    val url: Color,
    val onUrl: Color,
    val phone: Color,
    val onPhone: Color,
    val email: Color,
    val onEmail: Color,
    val upi: Color,
    val onUpi: Color,
    val text: Color,
    val onText: Color,
    val sensitive: Color,
    val onSensitive: Color,
)

/**
 * Maps a [ClipType] to its AA-contrast semantic accent (container/tint) and foreground pair.
 */
fun ClipVaultColors.accentFor(type: ClipType): Pair<Color, Color> = when (type) {
    ClipType.OTP -> otp to onOtp
    ClipType.URL -> url to onUrl
    ClipType.PHONE -> phone to onPhone
    ClipType.EMAIL -> email to onEmail
    ClipType.UPI, ClipType.IFSC -> upi to onUpi
    ClipType.TEXT, ClipType.TRACKING, ClipType.OTHER -> text to onText
}

val LightClipVaultColors = ClipVaultColors(
    success = Color(0xFF2E6B27),
    onSuccess = Color(0xFFFFFFFF),
    warning = Color(0xFF8C5000),
    onWarning = Color(0xFFFFFFFF),
    danger = Color(0xFFBA1A1A),
    onDanger = Color(0xFFFFFFFF),
    info = Color(0xFF0061A4),
    onInfo = Color(0xFFFFFFFF),
    otp = Color(0xFF006874),
    onOtp = Color(0xFFFFFFFF),
    url = Color(0xFF0061A4),
    onUrl = Color(0xFFFFFFFF),
    phone = Color(0xFF556500),
    onPhone = Color(0xFFFFFFFF),
    email = Color(0xFF725572),
    onEmail = Color(0xFFFFFFFF),
    upi = Color(0xFF535694),
    onUpi = Color(0xFFFFFFFF),
    text = Color(0xFF43474E),
    onText = Color(0xFFFFFFFF),
    sensitive = Color(0xFFBA1A1A),
    onSensitive = Color(0xFFFFFFFF),
)

val DarkClipVaultColors = ClipVaultColors(
    success = Color(0xFF95D78B),
    onSuccess = Color(0xFF003A03),
    warning = Color(0xFFFFB77B),
    onWarning = Color(0xFF4B2800),
    danger = Color(0xFFFFB4AB),
    onDanger = Color(0xFF690005),
    info = Color(0xFF9FCAFF),
    onInfo = Color(0xFF003258),
    otp = Color(0xFF80D5E5),
    onOtp = Color(0xFF00363D),
    url = Color(0xFF9FCAFF),
    onUrl = Color(0xFF003258),
    phone = Color(0xFFBFD262),
    onPhone = Color(0xFF2B3400),
    email = Color(0xFFDFBCDE),
    onEmail = Color(0xFF402842),
    upi = Color(0xFFBDC2FF),
    onUpi = Color(0xFF242762),
    text = Color(0xFFC3C6CF),
    onText = Color(0xFF2D3138),
    sensitive = Color(0xFFFFB4AB),
    onSensitive = Color(0xFF690005),
)

// ============================================================================
// Curated ColorSchemes for Static Accents
// ============================================================================

// 1. CLASSIC BLUE
val ClassicBlueLight = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF565F71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDAE2F9),
    onSecondaryContainer = Color(0xFF131C2B),
    tertiary = Color(0xFF705574),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFAD7FD),
    onTertiaryContainer = Color(0xFF28132E),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF191C1E),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF191C1E),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44474F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F4F7),
    surfaceContainer = Color(0xFFEDEEF2),
    surfaceContainerHigh = Color(0xFFE7E8EC),
    surfaceContainerHighest = Color(0xFFE1E2E6),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val ClassicBlueDark = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFBEC6DC),
    onSecondary = Color(0xFF283141),
    secondaryContainer = Color(0xFF3E4759),
    onSecondaryContainer = Color(0xFFDAE2F9),
    tertiary = Color(0xFFDDBCE0),
    onTertiary = Color(0xFF3F2844),
    tertiaryContainer = Color(0xFF573E5B),
    onTertiaryContainer = Color(0xFFFAD7FD),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF44474F),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// 2. TEAL
val TealLight = lightColorScheme(
    primary = Color(0xFF006A6A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF6FF7F6),
    onPrimaryContainer = Color(0xFF002020),
    secondary = Color(0xFF4A6363),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E7),
    onSecondaryContainer = Color(0xFF051F1F),
    tertiary = Color(0xFF4C607C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4E4FF),
    onTertiaryContainer = Color(0xFF051C35),
    background = Color(0xFFFAFDFB),
    onBackground = Color(0xFF191C1C),
    surface = Color(0xFFFAFDFB),
    onSurface = Color(0xFF191C1C),
    surfaceVariant = Color(0xFFDAE5E4),
    onSurfaceVariant = Color(0xFF3F4948),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F6F6),
    surfaceContainer = Color(0xFFEEEFEF),
    surfaceContainerHigh = Color(0xFFE8E9E9),
    surfaceContainerHighest = Color(0xFFE2E3E3),
    outline = Color(0xFF6F7978),
    outlineVariant = Color(0xFFBEC9C8),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val TealDark = darkColorScheme(
    primary = Color(0xFF4CDADA),
    onPrimary = Color(0xFF003737),
    primaryContainer = Color(0xFF004F4F),
    onPrimaryContainer = Color(0xFF6FF7F6),
    secondary = Color(0xFFB0CCCC),
    onSecondary = Color(0xFF1C3534),
    secondaryContainer = Color(0xFF334B4B),
    onSecondaryContainer = Color(0xFFCCE8E7),
    tertiary = Color(0xFFB4C8E8),
    onTertiary = Color(0xFF1D324B),
    tertiaryContainer = Color(0xFF344863),
    onTertiaryContainer = Color(0xFFD4E4FF),
    background = Color(0xFF0E1414),
    onBackground = Color(0xFFE0E3E3),
    surface = Color(0xFF0E1414),
    onSurface = Color(0xFFE0E3E3),
    surfaceVariant = Color(0xFF3F4948),
    onSurfaceVariant = Color(0xFFBEC9C8),
    surfaceContainerLowest = Color(0xFF090F0F),
    surfaceContainerLow = Color(0xFF171D1D),
    surfaceContainer = Color(0xFF1B2121),
    surfaceContainerHigh = Color(0xFF252B2B),
    surfaceContainerHighest = Color(0xFF303636),
    outline = Color(0xFF899392),
    outlineVariant = Color(0xFF3F4948),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// 3. PURPLE
val PurpleLight = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8E4),
    onTertiaryContainer = Color(0xFF31111D),
    background = Color(0xFFFEF7FF),
    onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF),
    onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF3EDF7),
    surfaceContainerHigh = Color(0xFFECE6F0),
    surfaceContainerHighest = Color(0xFFE6E0E9),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val PurpleDark = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// 4. ORANGE
val OrangeLight = lightColorScheme(
    primary = Color(0xFF984715),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBCF),
    onPrimaryContainer = Color(0xFF351000),
    secondary = Color(0xFF77574B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCF),
    onSecondaryContainer = Color(0xFF2C160D),
    tertiary = Color(0xFF6A5E2F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF4E2A7),
    onTertiaryContainer = Color(0xFF231B00),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231915),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231915),
    surfaceVariant = Color(0xFFF5DED6),
    onSurfaceVariant = Color(0xFF53433E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDF1EC),
    surfaceContainer = Color(0xFFF8EBE6),
    surfaceContainerHigh = Color(0xFFF2E5E1),
    surfaceContainerHighest = Color(0xFFECDFDB),
    outline = Color(0xFF85736D),
    outlineVariant = Color(0xFFD8C2BB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val OrangeDark = darkColorScheme(
    primary = Color(0xFFFFB68E),
    onPrimary = Color(0xFF552100),
    primaryContainer = Color(0xFF783300),
    onPrimaryContainer = Color(0xFFFFDBCF),
    secondary = Color(0xFFE7BEAF),
    onSecondary = Color(0xFF442A20),
    secondaryContainer = Color(0xFF5D4035),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFD7C68D),
    onTertiary = Color(0xFF3A3005),
    tertiaryContainer = Color(0xFF52461A),
    onTertiaryContainer = Color(0xFFF4E2A7),
    background = Color(0xFF1A110D),
    onBackground = Color(0xFFF1DFD9),
    surface = Color(0xFF1A110D),
    onSurface = Color(0xFFF1DFD9),
    surfaceVariant = Color(0xFF53433E),
    onSurfaceVariant = Color(0xFFD8C2BB),
    surfaceContainerLowest = Color(0xFF140C09),
    surfaceContainerLow = Color(0xFF231915),
    surfaceContainer = Color(0xFF271D19),
    surfaceContainerHigh = Color(0xFF322823),
    surfaceContainerHighest = Color(0xFF3D322E),
    outline = Color(0xFFA08C86),
    outlineVariant = Color(0xFF53433E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// 5. GREEN
val GreenLight = lightColorScheme(
    primary = Color(0xFF276A3C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFAAF2B6),
    onPrimaryContainer = Color(0xFF00210C),
    secondary = Color(0xFF516352),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD4E8D3),
    onSecondaryContainer = Color(0xFF0F1F12),
    tertiary = Color(0xFF39656D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBCEBF4),
    onTertiaryContainer = Color(0xFF001F25),
    background = Color(0xFFF7FBF4),
    onBackground = Color(0xFF181D18),
    surface = Color(0xFFF7FBF4),
    onSurface = Color(0xFF181D18),
    surfaceVariant = Color(0xFFDDE5DB),
    onSurfaceVariant = Color(0xFF414942),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5EE),
    surfaceContainer = Color(0xFFEBF0E9),
    surfaceContainerHigh = Color(0xFFE5EAE3),
    surfaceContainerHighest = Color(0xFFDFE4DD),
    outline = Color(0xFF727971),
    outlineVariant = Color(0xFFC1C9BF),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val GreenDark = darkColorScheme(
    primary = Color(0xFF8FD59A),
    onPrimary = Color(0xFF003917),
    primaryContainer = Color(0xFF085227),
    onPrimaryContainer = Color(0xFFAAF2B6),
    secondary = Color(0xFFB8CCB7),
    onSecondary = Color(0xFF243426),
    secondaryContainer = Color(0xFF3A4B3B),
    onSecondaryContainer = Color(0xFFD4E8D3),
    tertiary = Color(0xFFA1CED7),
    onTertiary = Color(0xFF00363E),
    tertiaryContainer = Color(0xFF1F4D55),
    onTertiaryContainer = Color(0xFFBCEBF4),
    background = Color(0xFF101511),
    onBackground = Color(0xFFDFE4DD),
    surface = Color(0xFF101511),
    onSurface = Color(0xFFDFE4DD),
    surfaceVariant = Color(0xFF414942),
    onSurfaceVariant = Color(0xFFC1C9BF),
    surfaceContainerLowest = Color(0xFF0B100C),
    surfaceContainerLow = Color(0xFF181D18),
    surfaceContainer = Color(0xFF1C211C),
    surfaceContainerHigh = Color(0xFF272C26),
    surfaceContainerHighest = Color(0xFF313731),
    outline = Color(0xFF8B938A),
    outlineVariant = Color(0xFF414942),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// 6. ROSE
val RoseLight = lightColorScheme(
    primary = Color(0xFF9B4062),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2),
    onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFF74565F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9E2),
    onSecondaryContainer = Color(0xFF2B151C),
    tertiary = Color(0xFF7C5635),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCBE),
    onTertiaryContainer = Color(0xFF2C1600),
    background = Color(0xFFFFF8F8),
    onBackground = Color(0xFF201A1B),
    surface = Color(0xFFFFF8F8),
    onSurface = Color(0xFF201A1B),
    surfaceVariant = Color(0xFFF2DDE1),
    onSurfaceVariant = Color(0xFF514347),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF1F2),
    surfaceContainer = Color(0xFFF5EBEB),
    surfaceContainerHigh = Color(0xFFEFE5E6),
    surfaceContainerHighest = Color(0xFFE9DFE0),
    outline = Color(0xFF837377),
    outlineVariant = Color(0xFFD5C2C6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val RoseDark = darkColorScheme(
    primary = Color(0xFFFFB0C8),
    onPrimary = Color(0xFF5F1133),
    primaryContainer = Color(0xFF7D294A),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFE3BDC6),
    onSecondary = Color(0xFF422931),
    secondaryContainer = Color(0xFF5A3F47),
    onSecondaryContainer = Color(0xFFFFD9E2),
    tertiary = Color(0xFFEFBD94),
    onTertiary = Color(0xFF46290B),
    tertiaryContainer = Color(0xFF603F1F),
    onTertiaryContainer = Color(0xFFFFDCBE),
    background = Color(0xFF191113),
    onBackground = Color(0xFFEFE0E1),
    surface = Color(0xFF191113),
    onSurface = Color(0xFFEFE0E1),
    surfaceVariant = Color(0xFF514347),
    onSurfaceVariant = Color(0xFFD5C2C6),
    surfaceContainerLowest = Color(0xFF130C0E),
    surfaceContainerLow = Color(0xFF211A1B),
    surfaceContainer = Color(0xFF251D1F),
    surfaceContainerHigh = Color(0xFF30282A),
    surfaceContainerHighest = Color(0xFF3B3334),
    outline = Color(0xFF9E8C90),
    outlineVariant = Color(0xFF514347),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/**
 * Returns the curated static [ColorScheme] for the specified [accent] and theme mode.
 */
fun getStaticColorScheme(accent: AccentSource, darkTheme: Boolean): ColorScheme {
    return when (accent) {
        AccentSource.DYNAMIC,
        AccentSource.CLASSIC_BLUE -> if (darkTheme) ClassicBlueDark else ClassicBlueLight
        AccentSource.TEAL -> if (darkTheme) TealDark else TealLight
        AccentSource.PURPLE -> if (darkTheme) PurpleDark else PurpleLight
        AccentSource.ORANGE -> if (darkTheme) OrangeDark else OrangeLight
        AccentSource.GREEN -> if (darkTheme) GreenDark else GreenLight
        AccentSource.ROSE -> if (darkTheme) RoseDark else RoseLight
    }
}

/**
 * Modifies the [ColorScheme] to pure AMOLED black (#000000) for surface and background,
 * adjusting container tones to maintain card and hierarchy contrast.
 */
fun ColorScheme.toAmoled(): ColorScheme {
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = Color(0xFF2A2A2A),
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0F0F0F),
        surfaceContainer = Color(0xFF161616),
        surfaceContainerHigh = Color(0xFF1F1F1F),
        surfaceContainerHighest = Color(0xFF2B2B2B),
    )
}

/**
 * Boosts contrast for borders, outlines, and surface text.
 */
fun ColorScheme.withHighContrast(darkTheme: Boolean): ColorScheme {
    return if (darkTheme) {
        copy(
            outline = Color(0xFFE0E0E0),
            outlineVariant = Color(0xFFB5B5B5),
            onSurface = Color.White,
            onBackground = Color.White,
        )
    } else {
        copy(
            outline = Color(0xFF202020),
            outlineVariant = Color(0xFF484848),
            onSurface = Color.Black,
            onBackground = Color.Black,
        )
    }
}
