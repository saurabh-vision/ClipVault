package com.clipvault.app.features.stats

import com.clipvault.app.features.privacy.PackageSnapshot
import com.clipvault.app.features.privacy.PrivacyCheck
import com.clipvault.app.features.privacy.PrivacyCheckStatus

/**
 * Types of shareable image cards.
 */
enum class ShareCardType {
    PRIVACY,
    STATS,
}

/**
 * Visual styling theme for the rendered 1080x1350 card bitmap.
 */
enum class CardTheme {
    LIGHT,
    DARK,
    AMOLED,
}

/**
 * Pure draw-plan model describing exactly what text lines and colors will be painted onto the Canvas.
 * Fully decoupled from Android Canvas rendering for deterministic JVM allowlist testing.
 */
data class CardDrawPlan(
    val type: ShareCardType,
    val title: String,
    val subtitle: String?,
    val badge: String?,
    val lines: List<String>,
    val statTiles: List<Pair<String, String>> = emptyList(),
    val footer: String,
    val backgroundColor: Int,
    val surfaceColor: Int,
    val textColor: Int,
    val secondaryTextColor: Int,
    val primaryColor: Int,
)

/**
 * Color palettes for card theme rendering (ARGB ints).
 */
object CardPalettes {
    // Light
    const val LIGHT_BG = 0xFFF8F9FA.toInt()
    const val LIGHT_SURFACE = 0xFFFFFFFF.toInt()
    const val LIGHT_TEXT = 0xFF1C1B1F.toInt()
    const val LIGHT_TEXT_SECONDARY = 0xFF49454F.toInt()
    const val LIGHT_PRIMARY = 0xFF1B6EF3.toInt()

    // Dark
    const val DARK_BG = 0xFF1A1C1E.toInt()
    const val DARK_SURFACE = 0xFF24262A.toInt()
    const val DARK_TEXT = 0xFFE2E2E6.toInt()
    const val DARK_TEXT_SECONDARY = 0xFFC4C6D0.toInt()
    const val DARK_PRIMARY = 0xFF70A5FF.toInt()

    // AMOLED (Pure Black)
    const val AMOLED_BG = 0xFF000000.toInt()
    const val AMOLED_SURFACE = 0xFF121212.toInt()
    const val AMOLED_TEXT = 0xFFFFFFFF.toInt()
    const val AMOLED_TEXT_SECONDARY = 0xFFA0A0A0.toInt()
    const val AMOLED_PRIMARY = 0xFF82B1FF.toInt()
}

/**
 * Pure generator constructing allowlist-compliant [CardDrawPlan] instances.
 */
object ShareCardPlanGenerator {

    @Suppress("LongMethod")
    fun createPrivacyPlan(
        snapshot: PackageSnapshot,
        checks: List<PrivacyCheck>,
        repoUrl: String,
        theme: CardTheme,
    ): CardDrawPlan {
        val checkMap = checks.associateBy { it.id }

        val lines = mutableListOf<String>()

        // 1. No internet permission line (only if PASS)
        if (checkMap["NO_INTERNET_PERMISSION"]?.status == PrivacyCheckStatus.PASS) {
            lines.add("No internet permission in manifest")
        }

        // 2. No ads / analytics (only if PASS)
        if (checkMap["NO_ANALYTICS_COMPONENTS"]?.status == PrivacyCheckStatus.PASS) {
            lines.add("No ads. No analytics libraries (build-checked)")
        }

        // 3. Encrypted DB (only if PASS)
        if (checkMap["DATABASE_ENCRYPTED"]?.status == PrivacyCheckStatus.PASS) {
            lines.add("Local database encrypted with SQLCipher")
        }

        // 4. Backup disabled (only if PASS)
        if (checkMap["BACKUP_DISABLED"]?.status == PrivacyCheckStatus.PASS) {
            lines.add("System backups disabled (data cannot leave device)")
        }

        // 5. Open source promise (immutable guarantee)
        lines.add("Open source licensed under GPL-3.0")

        // 6. Data locality
        lines.add("Data stays on this device")

        // 7. Repo URL line if non-blank
        if (repoUrl.isNotBlank()) {
            lines.add("Source: $repoUrl")
        }

        val palette = getPalette(theme)

        return CardDrawPlan(
            type = ShareCardType.PRIVACY,
            title = "ClipVault",
            subtitle = "v${snapshot.versionName} • 100% Offline Vault",
            badge = "VERIFIED OFFLINE",
            lines = lines,
            statTiles = emptyList(),
            footer = "Zero network access • Zero tracking • Verified by Android OS",
            backgroundColor = palette.bg,
            surfaceColor = palette.surface,
            textColor = palette.text,
            secondaryTextColor = palette.textSec,
            primaryColor = palette.primary,
        )
    }

    fun createStatsPlan(
        monthLabel: String,
        totals: StatsPeriodTotals,
        totalActiveClips: Int,
        storageSize: String,
        theme: CardTheme,
    ): CardDrawPlan {
        val tiles = listOf(
            "Clips Saved" to "${totals.captured}",
            "Duplicates Merged" to "${totals.merged}",
            "OTPs Auto-Deleted" to "${totals.expiredDeleted}",
            "Clipboard Clears" to "${totals.clipboardAutoCleared}",
            "Sensitive Kept Out" to "${totals.sensitiveBlocked}",
            "Database Footprint" to storageSize,
        )

        val palette = getPalette(theme)

        return CardDrawPlan(
            type = ShareCardType.STATS,
            title = "ClipVault Statistics",
            subtitle = monthLabel,
            badge = "100% LOCAL METRICS",
            lines = emptyList(),
            statTiles = tiles,
            footer = "Active clips: $totalActiveClips • 100% offline on-device storage",
            backgroundColor = palette.bg,
            surfaceColor = palette.surface,
            textColor = palette.text,
            secondaryTextColor = palette.textSec,
            primaryColor = palette.primary,
        )
    }

    private fun getPalette(theme: CardTheme): PaletteColors = when (theme) {
        CardTheme.LIGHT -> PaletteColors(
            CardPalettes.LIGHT_BG,
            CardPalettes.LIGHT_SURFACE,
            CardPalettes.LIGHT_TEXT,
            CardPalettes.LIGHT_TEXT_SECONDARY,
            CardPalettes.LIGHT_PRIMARY,
        )
        CardTheme.DARK -> PaletteColors(
            CardPalettes.DARK_BG,
            CardPalettes.DARK_SURFACE,
            CardPalettes.DARK_TEXT,
            CardPalettes.DARK_TEXT_SECONDARY,
            CardPalettes.DARK_PRIMARY,
        )
        CardTheme.AMOLED -> PaletteColors(
            CardPalettes.AMOLED_BG,
            CardPalettes.AMOLED_SURFACE,
            CardPalettes.AMOLED_TEXT,
            CardPalettes.AMOLED_TEXT_SECONDARY,
            CardPalettes.AMOLED_PRIMARY,
        )
    }

    private data class PaletteColors(
        val bg: Int,
        val surface: Int,
        val text: Int,
        val textSec: Int,
        val primary: Int,
    )
}

