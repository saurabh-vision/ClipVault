package com.clipvault.app.features.keyboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.clipvault.app.ui.components.BannerTone
import com.clipvault.app.ui.components.InfoBanner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.SystemTimeProvider
import com.clipvault.app.core.util.TimeProvider
import com.clipvault.app.features.totp.rememberTotpClockMillis
import com.clipvault.app.features.totp.totpSecondsRemaining
import com.clipvault.app.features.vault.LoginPayload
import com.clipvault.app.features.vault.VaultEntry
import com.clipvault.app.features.vault.VaultEntrySummary
import com.clipvault.app.features.vault.VaultEntryType
import com.clipvault.app.features.vault.WifiPayload
import com.clipvault.app.security.LockState

/**
 * Filter categories for vault items displayed on the keyboard.
 */
enum class KeyboardVaultFilter {
    ALL,
    FAVORITES,
    LOGINS,
    WIFI,
}

private const val MAX_VAULT_KEYBOARD_ITEMS = 30
private val IGNORED_PACKAGE_TOKENS = setOf(
    "com", "org", "net", "io", "android", "app", "apps", "mobile", "google",
)

/**
 * Heuristic checking if a vault entry's title matches relevant tokens in the target package name.
 */
fun matchesPackage(entry: VaultEntrySummary, packageName: String?): Boolean {
    if (packageName.isNullOrBlank()) return false
    val tokens = packageName.lowercase()
        .split(".", "_", "-")
        .filter { it.length >= 3 && !IGNORED_PACKAGE_TOKENS.contains(it) }

    if (tokens.isEmpty()) return false
    val titleLower = entry.title.lowercase()
    return tokens.any { token ->
        titleLower.contains(token) || (titleLower.length >= 3 && token.contains(titleLower))
    }
}

/**
 * Pure ranking function ordering vault summaries for keyboard paste.
 *
 * Ranking criteria:
 * 1. Only LOGIN and WIFI entries are exposed (Notes, Cards, Identities are excluded for safety).
 * 2. Uncorrupted entries only.
 * 3. Filtered by active [KeyboardVaultFilter] chip.
 * 4. Favorites first.
 * 5. Package matches second.
 * 6. Recently updated third.
 * 7. Alphabetical by title for stability.
 * 8. Truncated to [MAX_VAULT_KEYBOARD_ITEMS] (30 items).
 */
fun rankVaultEntries(
    entries: List<VaultEntrySummary>,
    packageName: String?,
    filter: KeyboardVaultFilter = KeyboardVaultFilter.ALL,
): List<VaultEntrySummary> {
    return entries
        .asSequence()
        .filter { !it.isCorrupted }
        .filter { it.type == VaultEntryType.LOGIN || it.type == VaultEntryType.WIFI }
        .filter {
            when (filter) {
                KeyboardVaultFilter.ALL -> true
                KeyboardVaultFilter.FAVORITES -> it.isFavorite
                KeyboardVaultFilter.LOGINS -> it.type == VaultEntryType.LOGIN
                KeyboardVaultFilter.WIFI -> it.type == VaultEntryType.WIFI
            }
        }
        .sortedWith { a, b ->
            when {
                a.isFavorite != b.isFavorite -> if (a.isFavorite) -1 else 1
                matchesPackage(a, packageName) != matchesPackage(b, packageName) -> {
                    if (matchesPackage(a, packageName)) -1 else 1
                }
                a.updatedAt != b.updatedAt -> b.updatedAt.compareTo(a.updatedAt)
                else -> a.title.compareTo(b.title, ignoreCase = true)
            }
        }
        .take(MAX_VAULT_KEYBOARD_ITEMS)
        .toList()
}

/**
 * Root Composable rendering the keyboard Vault tab.
 */
@Composable
fun VaultTabContent(
    uiState: KeyboardUiState,
    onFilterSelected: (KeyboardVaultFilter) -> Unit,
    onEntryTapped: (Long) -> Unit,
    onActionClicked: (String, Long) -> Unit,
    onOpenApp: () -> Unit,
    modifier: Modifier = Modifier,
    onTotpClicked: (Long) -> Unit = {},
    timeProvider: TimeProvider = SystemTimeProvider(),
) {
    when (uiState.vaultLockState) {
        is LockState.SetupRequired -> {
            VaultKeyboardPlaceholder(
                title = stringResource(R.string.keyboard_vault_setup_required_title),
                description = stringResource(R.string.keyboard_vault_msg_setup_required),
                icon = Icons.Default.Security,
                actionLabel = stringResource(R.string.keyboard_vault_open_app),
                onAction = onOpenApp,
                modifier = modifier,
            )
        }
        is LockState.Locked -> {
            VaultKeyboardPlaceholder(
                title = stringResource(R.string.keyboard_vault_locked_title),
                description = stringResource(R.string.keyboard_vault_msg_locked),
                icon = Icons.Default.Lock,
                actionLabel = stringResource(R.string.keyboard_vault_open_app),
                onAction = onOpenApp,
                modifier = modifier,
            )
        }
        is LockState.Unlocked -> {
            when {
                uiState.isExcludedAppHidden -> {
                    VaultKeyboardPlaceholder(
                        title = stringResource(R.string.keyboard_vault_locked_title),
                        description = stringResource(R.string.keyboard_vault_unverified_context),
                        icon = Icons.Default.Security,
                        actionLabel = stringResource(R.string.keyboard_vault_open_app),
                        onAction = onOpenApp,
                        modifier = modifier,
                    )
                }
                uiState.inputContext.sourcePackage.isNullOrBlank() -> {
                    Column(
                        modifier = modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        InfoBanner(
                            message = stringResource(R.string.keyboard_vault_blank_package_banner),
                            tone = BannerTone.WARNING,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onOpenApp,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.keyboard_vault_open_clipvault_app))
                        }
                    }
                }
                else -> {
                    VaultUnlockedContent(
                        uiState = uiState,
                        onFilterSelected = onFilterSelected,
                        onEntryTapped = onEntryTapped,
                        onActionClicked = onActionClicked,
                        onTotpClicked = onTotpClicked,
                        timeProvider = timeProvider,
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultUnlockedContent(
    uiState: KeyboardUiState,
    onFilterSelected: (KeyboardVaultFilter) -> Unit,
    onEntryTapped: (Long) -> Unit,
    onActionClicked: (String, Long) -> Unit,
    onTotpClicked: (Long) -> Unit,
    timeProvider: TimeProvider,
    modifier: Modifier = Modifier,
) {
    val nowMillis by rememberTotpClockMillis(
        timeProvider = timeProvider,
        enabled = uiState.hasExpandedTotp && uiState.isKeyboardVisible,
    )
    val totpRemainingSeconds = if (uiState.hasExpandedTotp) {
        totpSecondsRemaining(nowMillis, uiState.expandedTotpPeriodSeconds)
    } else {
        null
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        // Horizontal filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val chips = listOf(
                Pair(KeyboardVaultFilter.ALL, stringResource(R.string.keyboard_vault_chip_all)),
                Pair(KeyboardVaultFilter.FAVORITES, stringResource(R.string.keyboard_vault_chip_favorites)),
                Pair(KeyboardVaultFilter.LOGINS, stringResource(R.string.keyboard_vault_chip_logins)),
                Pair(KeyboardVaultFilter.WIFI, stringResource(R.string.keyboard_vault_chip_wifi)),
            )

            chips.forEach { (chipFilter, label) ->
                FilterChip(
                    selected = uiState.vaultFilter == chipFilter,
                    onClick = { onFilterSelected(chipFilter) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (uiState.vaultSummaries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.keyboard_vault_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = uiState.vaultSummaries,
                    key = { it.id },
                ) { summary ->
                    val isExpanded = uiState.expandedEntryId == summary.id
                    VaultEntryCard(
                        summary = summary,
                        isExpanded = isExpanded,
                        decryptedEntry = if (isExpanded) uiState.decryptedActionEntry else null,
                        isDecrypting = isExpanded && uiState.isDecryptingEntry,
                        hasExpandedTotp = isExpanded && uiState.hasExpandedTotp,
                        totpRemainingSeconds = totpRemainingSeconds,
                        onEntryClick = { onEntryTapped(summary.id) },
                        onActionClick = { textToCommit -> onActionClicked(textToCommit, summary.id) },
                        onTotpClick = { onTotpClicked(summary.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultEntryCard(
    summary: VaultEntrySummary,
    isExpanded: Boolean,
    decryptedEntry: VaultEntry?,
    isDecrypting: Boolean,
    hasExpandedTotp: Boolean,
    totpRemainingSeconds: Int?,
    onEntryClick: () -> Unit,
    onActionClick: (String) -> Unit,
    onTotpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onEntryClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when (summary.type) {
                        VaultEntryType.LOGIN -> Icons.Default.Key
                        VaultEntryType.WIFI -> Icons.Default.Wifi
                        else -> Icons.Default.Lock
                    },
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!summary.subtitle.isNullOrBlank()) {
                        Text(
                            text = summary.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (summary.isFavorite) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = stringResource(R.string.vault_action_favorite),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                VaultActionRow(
                    summary = summary,
                    decryptedEntry = decryptedEntry,
                    isDecrypting = isDecrypting,
                    hasExpandedTotp = hasExpandedTotp,
                    totpRemainingSeconds = totpRemainingSeconds,
                    onActionClick = onActionClick,
                    onTotpClick = onTotpClick,
                )
            }
        }
    }
}

@Composable
private fun VaultActionRow(
    summary: VaultEntrySummary,
    decryptedEntry: VaultEntry?,
    isDecrypting: Boolean,
    hasExpandedTotp: Boolean,
    totpRemainingSeconds: Int?,
    onActionClick: (String) -> Unit,
    onTotpClick: () -> Unit,
) {
    if (isDecrypting) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    } else if (decryptedEntry != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (summary.type) {
                VaultEntryType.LOGIN -> {
                    val payload = decryptedEntry.payload as? LoginPayload
                    val username = payload?.username
                    val password = payload?.password

                    Button(
                        onClick = { if (!username.isNullOrEmpty()) onActionClick(username) },
                        enabled = !username.isNullOrEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .semantics {
                                contentDescription = "Paste username"
                            },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.keyboard_vault_action_username),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Button(
                        onClick = { if (!password.isNullOrEmpty()) onActionClick(password) },
                        enabled = !password.isNullOrEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .semantics {
                                contentDescription = "Paste password"
                            },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.keyboard_vault_action_password),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasExpandedTotp && totpRemainingSeconds != null) {
                        val cdCode = stringResource(R.string.keyboard_vault_code_cd, totpRemainingSeconds)
                        OutlinedButton(
                            onClick = onTotpClick,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .semantics {
                                    contentDescription = cdCode
                                },
                        ) {
                            Text(
                                text = stringResource(R.string.keyboard_vault_code_button, totpRemainingSeconds),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                VaultEntryType.WIFI -> {
                    val payload = decryptedEntry.payload as? WifiPayload
                    val password = payload?.password

                    Button(
                        onClick = { if (!password.isNullOrEmpty()) onActionClick(password) },
                        enabled = !password.isNullOrEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "Paste Wi-Fi password"
                            },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.keyboard_vault_action_password),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}
