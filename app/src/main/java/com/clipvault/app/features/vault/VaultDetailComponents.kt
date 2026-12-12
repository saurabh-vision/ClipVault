package com.clipvault.app.features.vault

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R

@Composable
fun DetailFieldRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isSecret: Boolean = false,
    isRevealed: Boolean = false,
    onToggleReveal: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    supportingText: String? = null,
    extraAction: @Composable (() -> Unit)? = null,
) {
    if (value.isBlank() && supportingText == null) return

    val hiddenSemanticText = stringResource(R.string.vault_accessibility_hidden_field)
    val displayValue = if (isSecret && !isRevealed) "••••••••" else value

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = displayValue,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = if (isSecret && !isRevealed) {
                        Modifier.clearAndSetSemantics {
                            contentDescription = "$label: $hiddenSemanticText"
                        }
                    } else {
                        Modifier.semantics {
                            contentDescription = "$label: $value"
                        }
                    },
                )
                if (supportingText != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (extraAction != null) {
                extraAction()
            }

            if (isSecret && onToggleReveal != null) {
                IconButton(
                    onClick = onToggleReveal,
                    modifier = Modifier.size(48.dp),
                ) {
                    val icon = if (isRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility
                    val cd = if (isRevealed) {
                        stringResource(R.string.vault_action_hide, label)
                    } else {
                        stringResource(R.string.vault_action_reveal, label)
                    }
                    Icon(imageVector = icon, contentDescription = cd)
                }
            }

            if (onCopy != null) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.vault_action_copy, label),
                    )
                }
            }
        }
    }
}

@Composable
fun CardDetailContent(
    payload: CardPayload,
    revealedFields: Set<String>,
    onToggleReveal: (String) -> Unit,
    onCopy: (text: String, isSensitive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!payload.cardholder.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_cardholder),
                value = payload.cardholder,
                onCopy = { onCopy(payload.cardholder, false) },
            )
        }

        if (!payload.number.isNullOrBlank()) {
            val fieldKey = "card_number"
            val isRevealed = revealedFields.contains(fieldKey)
            val digitsOnly = payload.number.filter { it.isDigit() }
            val formatted = digitsOnly.chunked(4).joinToString(" ")
            val last4 = if (digitsOnly.length >= 4) digitsOnly.takeLast(4) else digitsOnly
            val masked = "•••• •••• •••• $last4"

            DetailFieldRow(
                label = stringResource(R.string.vault_field_card_number),
                value = if (isRevealed) formatted else masked,
                isSecret = false,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(digitsOnly, true) },
                extraAction = null,
            )
        }

        if (payload.expiryMonth != null && payload.expiryYear != null) {
            val expiryText = "${payload.expiryMonth.toString().padStart(2, '0')} / ${payload.expiryYear}"
            DetailFieldRow(
                label = stringResource(R.string.vault_field_card_expiry),
                value = expiryText,
                onCopy = { onCopy(expiryText, false) },
            )
        }

        if (!payload.cvv.isNullOrBlank()) {
            val fieldKey = "cvv"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_card_cvv),
                value = payload.cvv,
                isSecret = true,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.cvv, true) },
            )
        }

        if (!payload.pin.isNullOrBlank()) {
            val fieldKey = "pin"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_card_pin),
                value = payload.pin,
                isSecret = true,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.pin, true) },
            )
        }

        if (!payload.notes.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_notes),
                value = payload.notes,
                onCopy = { onCopy(payload.notes, false) },
            )
        }
    }
}

@Composable
fun IdentityDetailContent(
    payload: IdentityPayload,
    revealedFields: Set<String>,
    onToggleReveal: (String) -> Unit,
    onCopy: (text: String, isSensitive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!payload.label.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_identity_label),
                value = payload.label,
                onCopy = { onCopy(payload.label, false) },
            )
        }

        if (!payload.fullName.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_identity_fullname),
                value = payload.fullName,
                onCopy = { onCopy(payload.fullName, false) },
            )
        }

        if (!payload.idNumber.isNullOrBlank()) {
            val fieldKey = "id_number"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_identity_id_number),
                value = payload.idNumber,
                isSecret = true,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.idNumber, true) },
            )
        }

        if (!payload.dateOfBirth.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_identity_dob),
                value = payload.dateOfBirth,
                onCopy = { onCopy(payload.dateOfBirth, false) },
            )
        }

        if (!payload.notes.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_notes),
                value = payload.notes,
                onCopy = { onCopy(payload.notes, false) },
            )
        }

        payload.customFields.forEachIndexed { index, field ->
            val fieldKey = "identity_custom_$index"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = field.label,
                value = field.value,
                isSecret = field.isHidden,
                isRevealed = isRevealed,
                onToggleReveal = if (field.isHidden) {
                    { onToggleReveal(fieldKey) }
                } else null,
                onCopy = { onCopy(field.value, field.isHidden) },
            )
        }
    }
}

@Composable
fun LoginDetailContent(
    payload: LoginPayload,
    revealedFields: Set<String>,
    onToggleReveal: (String) -> Unit,
    onCopy: (text: String, isSensitive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    totpContent: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!payload.username.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_username),
                value = payload.username,
                onCopy = { onCopy(payload.username, false) },
            )
        }

        if (!payload.password.isNullOrBlank()) {
            val fieldKey = "password"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_password),
                value = payload.password,
                isSecret = true,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.password, true) },
            )
        }

        payload.urls.forEachIndexed { _, url ->
            if (url.isNotBlank()) {
                val isWebUrl = url.startsWith("http://", ignoreCase = true) ||
                    url.startsWith("https://", ignoreCase = true)

                DetailFieldRow(
                    label = stringResource(R.string.vault_field_url),
                    value = url,
                    onCopy = { onCopy(url, false) },
                    extraAction = if (isWebUrl) {
                        {
                            IconButton(
                                onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                        context.startActivity(intent)
                                    } catch (_: ActivityNotFoundException) {
                                        // Ignore if no browser installed
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInBrowser,
                                    contentDescription = stringResource(R.string.vault_action_open_url),
                                )
                            }
                        }
                    } else null,
                )
            }
        }

        if (payload.linkedApps.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.vault_linked_apps_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                payload.linkedApps.forEach { pkg ->
                    DetailFieldRow(
                        label = stringResource(R.string.vault_linked_apps_title),
                        value = pkg,
                        onCopy = { onCopy(pkg, false) },
                    )
                }
            }
        }

        if (totpContent != null) {
            totpContent()
        } else if (!payload.totpSecret.isNullOrBlank()) {
            val fieldKey = "totp"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_totp_secret),
                value = payload.totpSecret,
                isSecret = true,
                isRevealed = isRevealed,
                supportingText = payload.totpIssuer,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.totpSecret, true) },
            )
        }

        if (!payload.notes.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_notes),
                value = payload.notes,
                onCopy = { onCopy(payload.notes, false) },
            )
        }

        payload.customFields.forEachIndexed { index, field ->
            val fieldKey = "custom_$index"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = field.label,
                value = field.value,
                isSecret = field.isHidden,
                isRevealed = isRevealed,
                onToggleReveal = if (field.isHidden) {
                    { onToggleReveal(fieldKey) }
                } else null,
                onCopy = { onCopy(field.value, field.isHidden) },
            )
        }
    }
}

@Composable
fun SecureNoteDetailContent(
    payload: SecureNotePayload,
    onCopy: (text: String, isSensitive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.vault_field_note_body),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )

                IconButton(
                    onClick = { onCopy(payload.body, true) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.vault_action_copy, "Note content"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SelectionContainer {
                Text(
                    text = payload.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun WifiDetailContent(
    payload: WifiPayload,
    revealedFields: Set<String>,
    onToggleReveal: (String) -> Unit,
    onCopy: (text: String, isSensitive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DetailFieldRow(
            label = stringResource(R.string.vault_field_wifi_ssid),
            value = payload.ssid,
            onCopy = { onCopy(payload.ssid, false) },
        )

        if (!payload.password.isNullOrBlank()) {
            val fieldKey = "wifi_password"
            val isRevealed = revealedFields.contains(fieldKey)
            DetailFieldRow(
                label = stringResource(R.string.vault_field_wifi_password),
                value = payload.password,
                isSecret = true,
                isRevealed = isRevealed,
                onToggleReveal = { onToggleReveal(fieldKey) },
                onCopy = { onCopy(payload.password, true) },
            )
        }

        DetailFieldRow(
            label = stringResource(R.string.vault_field_wifi_security),
            value = payload.security.name.replace("_", "/"),
            onCopy = null,
        )

        if (!payload.notes.isNullOrBlank()) {
            DetailFieldRow(
                label = stringResource(R.string.vault_field_notes),
                value = payload.notes,
                onCopy = { onCopy(payload.notes, false) },
            )
        }
    }
}

