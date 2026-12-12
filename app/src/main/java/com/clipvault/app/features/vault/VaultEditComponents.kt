package com.clipvault.app.features.vault

import com.clipvault.app.features.totp.Base32Codec
import com.clipvault.app.features.totp.TotpAlgorithm
import com.clipvault.app.features.totp.TotpConfig
import com.clipvault.app.features.totp.TotpConstants
import com.clipvault.app.features.totp.TotpResult
import com.clipvault.app.features.totp.validateSecretByteLength
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.text.font.FontWeight
import com.clipvault.app.features.rules.InstalledAppInfo
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R

/**
 * Pure in-memory form representation for creating and editing vault entries.
 */
data class VaultFormState(
    val type: VaultEntryType = VaultEntryType.LOGIN,
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val urls: List<String> = emptyList(),
    val linkedApps: List<String> = emptyList(),
    val totpSecret: String = "",
    val totpAlgorithm: TotpAlgorithm = TotpAlgorithm.SHA1,
    val totpDigits: Int = TotpConstants.DEFAULT_DIGITS,
    val totpPeriodText: String = TotpConstants.DEFAULT_PERIOD_SECONDS.toString(),
    val totpIssuer: String = "",
    val noteBody: String = "",
    val cardholder: String = "",
    val cardNumber: String = "",
    val expiryMonth: Int? = null,
    val expiryYear: Int? = null,
    val cvv: String = "",
    val pin: String = "",
    val wifiSsid: String = "",
    val wifiPassword: String = "",
    val wifiSecurity: WifiSecurity = WifiSecurity.WPA_WPA2,
    val identityLabel: String = "",
    val identityFullName: String = "",
    val identityIdNumber: String = "",
    val identityDob: String = "",
    val notes: String = "",
    val customFields: List<CustomField> = emptyList(),
    val existingPasswordChangedAt: Long? = null,
) {
    fun toPayload(passwordChangedAt: Long? = existingPasswordChangedAt): VaultPayload = when (type) {
        VaultEntryType.LOGIN -> {
            val normalizedTotp = normalizeTotpSecretOrBlank(totpSecret)
            val parsedPeriod = totpPeriodText.toIntOrNull()
                ?.coerceIn(TotpConstants.MIN_PERIOD_SECONDS, TotpConstants.MAX_PERIOD_SECONDS)
                ?: TotpConstants.DEFAULT_PERIOD_SECONDS
            LoginPayload(
                username = username.ifBlank { null },
                password = password.ifBlank { null },
                urls = urls.filter { it.isNotBlank() },
                linkedApps = linkedApps.filter { it.isNotBlank() },
                notes = notes.ifBlank { null },
                totpSecret = normalizedTotp,
                totpConfig = if (normalizedTotp != null) {
                    TotpConfig(
                        algorithm = totpAlgorithm,
                        digits = totpDigits.coerceIn(TotpConstants.MIN_DIGITS, TotpConstants.MAX_DIGITS),
                        periodSeconds = parsedPeriod,
                    )
                } else {
                    null
                },
                totpIssuer = if (normalizedTotp != null) totpIssuer.trim().ifBlank { null } else null,
                customFields = customFields.filter { it.label.isNotBlank() || it.value.isNotBlank() },
                passwordChangedAt = passwordChangedAt,
            )
        }
        VaultEntryType.SECURE_NOTE -> SecureNotePayload(
            body = noteBody,
        )
        VaultEntryType.CARD -> CardPayload(
            cardholder = cardholder.ifBlank { null },
            number = cardNumber.ifBlank { null },
            expiryMonth = expiryMonth,
            expiryYear = expiryYear,
            cvv = cvv.ifBlank { null },
            pin = pin.ifBlank { null },
            notes = notes.ifBlank { null },
        )
        VaultEntryType.WIFI -> WifiPayload(
            ssid = wifiSsid,
            password = wifiPassword.ifBlank { null },
            security = wifiSecurity,
            notes = notes.ifBlank { null },
            passwordChangedAt = passwordChangedAt,
        )
        VaultEntryType.IDENTITY -> IdentityPayload(
            label = identityLabel.ifBlank { null },
            idNumber = identityIdNumber.ifBlank { null },
            fullName = identityFullName.ifBlank { null },
            dateOfBirth = identityDob.ifBlank { null },
            notes = notes.ifBlank { null },
            customFields = customFields.filter { it.label.isNotBlank() || it.value.isNotBlank() },
        )
    }

    companion object {
        fun fromEntry(entry: VaultEntry): VaultFormState = when (val p = entry.payload) {
            is LoginPayload -> fromLogin(entry, p)
            is SecureNotePayload -> fromSecureNote(entry, p)
            is CardPayload -> fromCard(entry, p)
            is WifiPayload -> fromWifi(entry, p)
            is IdentityPayload -> fromIdentity(entry, p)
        }

        private fun fromLogin(entry: VaultEntry, p: LoginPayload) = VaultFormState(
            type = entry.type,
            title = entry.title,
            username = p.username ?: "",
            password = p.password ?: "",
            urls = p.urls,
            linkedApps = p.linkedApps,
            notes = p.notes ?: "",
            totpSecret = p.totpSecret ?: "",
            totpAlgorithm = p.totpConfig?.algorithm ?: TotpAlgorithm.SHA1,
            totpDigits = p.totpConfig?.digits ?: TotpConstants.DEFAULT_DIGITS,
            totpPeriodText = (p.totpConfig?.periodSeconds ?: TotpConstants.DEFAULT_PERIOD_SECONDS).toString(),
            totpIssuer = p.totpIssuer ?: "",
            customFields = p.customFields,
            existingPasswordChangedAt = p.passwordChangedAt,
        )

        private fun normalizeTotpSecretOrBlank(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val decoded = (Base32Codec.decode(trimmed) as? TotpResult.Success)?.value ?: return trimmed
            return decoded.use { bytes ->
                if (validateSecretByteLength(bytes.size) == null) {
                    bytes.useDirect { Base32Codec.encode(it, pad = false) }
                } else {
                    trimmed
                }
            }
        }

        private fun fromSecureNote(entry: VaultEntry, p: SecureNotePayload) = VaultFormState(
            type = entry.type,
            title = entry.title,
            noteBody = p.body,
        )

        private fun fromCard(entry: VaultEntry, p: CardPayload) = VaultFormState(
            type = entry.type,
            title = entry.title,
            cardholder = p.cardholder ?: "",
            cardNumber = p.number ?: "",
            expiryMonth = p.expiryMonth,
            expiryYear = p.expiryYear,
            cvv = p.cvv ?: "",
            pin = p.pin ?: "",
            notes = p.notes ?: "",
        )

        private fun fromWifi(entry: VaultEntry, p: WifiPayload) = VaultFormState(
            type = entry.type,
            title = entry.title,
            wifiSsid = p.ssid,
            wifiPassword = p.password ?: "",
            wifiSecurity = p.security,
            notes = p.notes ?: "",
            existingPasswordChangedAt = p.passwordChangedAt,
        )

        private fun fromIdentity(entry: VaultEntry, p: IdentityPayload) = VaultFormState(
            type = entry.type,
            title = entry.title,
            identityLabel = p.label ?: "",
            identityFullName = p.fullName ?: "",
            identityIdNumber = p.idNumber ?: "",
            identityDob = p.dateOfBirth ?: "",
            notes = p.notes ?: "",
            customFields = p.customFields,
        )
    }
}

@Composable
fun DiscardChangesDialog(
    onConfirmDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vault_discard_dialog_title)) },
        text = { Text(stringResource(R.string.vault_discard_dialog_message)) },
        confirmButton = {
            TextButton(onClick = onConfirmDiscard) {
                Text(stringResource(R.string.vault_action_discard))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.vault_action_keep_editing))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownField(
    selectedValue: T?,
    options: List<T>,
    label: String,
    onValueChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemLabel: (T) -> String = { it.toString() },
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selectedValue?.let(itemLabel) ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth(),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(itemLabel(option)) },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
fun LabeledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        singleLine = singleLine,
        maxLines = maxLines,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingIcon,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun MultilineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    minLines: Int = 4,
    maxLines: Int = 12,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = false,
        minLines = minLines,
        maxLines = maxLines,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp),
    )
}

@Composable
fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    showGenerateButton: Boolean = false,
    onGenerateClick: (() -> Unit)? = null,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var isRevealed by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (isRevealed) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isRevealed) KeyboardType.Text else KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showGenerateButton) {
                    IconButton(
                        onClick = { onGenerateClick?.invoke() },
                        enabled = enabled && onGenerateClick != null,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = stringResource(R.string.vault_action_generate),
                        )
                    }
                }
                IconButton(
                    onClick = { isRevealed = !isRevealed },
                    modifier = Modifier.size(48.dp),
                ) {
                    val icon = if (isRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility
                    val cd = if (isRevealed) {
                        stringResource(R.string.vault_action_hide, label)
                    } else {
                        stringResource(R.string.vault_action_reveal, label)
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = cd,
                    )
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun UrlListEditor(
    urls: List<String>,
    onUrlsChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.vault_field_urls),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        urls.forEachIndexed { index, url ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { newUrl ->
                        val updated = urls.toMutableList()
                        updated[index] = newUrl
                        onUrlsChange(updated)
                    },
                    label = { Text("${stringResource(R.string.vault_field_url)} ${index + 1}") },
                    placeholder = { Text(stringResource(R.string.vault_field_url_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.weight(1f),
                )

                IconButton(
                    onClick = {
                        val updated = urls.toMutableList()
                        updated.removeAt(index)
                        onUrlsChange(updated)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.vault_action_remove_url),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        OutlinedButton(
            onClick = { onUrlsChange(urls + "") },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = null)
            Text(
                text = stringResource(R.string.vault_action_add_url),
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
fun CustomFieldsEditor(
    fields: List<CustomField>,
    onFieldsChange: (List<CustomField>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.vault_field_custom_fields),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        fields.forEachIndexed { index, field ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = field.label,
                    onValueChange = { newLabel ->
                        val updated = fields.toMutableList()
                        updated[index] = field.copy(label = newLabel)
                        onFieldsChange(updated)
                    },
                    label = { Text(stringResource(R.string.vault_field_custom_label)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )

                OutlinedTextField(
                    value = field.value,
                    onValueChange = { newValue ->
                        val updated = fields.toMutableList()
                        updated[index] = field.copy(value = newValue)
                        onFieldsChange(updated)
                    },
                    label = { Text(stringResource(R.string.vault_field_custom_value)) },
                    singleLine = true,
                    visualTransformation = if (field.isHidden) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = if (field.isHidden) {
                        KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                    } else {
                        KeyboardOptions.Default
                    },
                    modifier = Modifier.weight(1.2f),
                )

                IconButton(
                    onClick = {
                        val updated = fields.toMutableList()
                        updated[index] = field.copy(isHidden = !field.isHidden)
                        onFieldsChange(updated)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    val icon = if (field.isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(R.string.vault_field_custom_hidden),
                        tint = if (field.isHidden) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                IconButton(
                    onClick = {
                        val updated = fields.toMutableList()
                        updated.removeAt(index)
                        onFieldsChange(updated)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.vault_action_remove_field),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        OutlinedButton(
            onClick = {
                onFieldsChange(fields + CustomField(label = "", value = "", isHidden = false))
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = null)
            Text(
                text = stringResource(R.string.vault_action_add_field),
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
fun LinkedAppsEditor(
    linkedApps: List<String>,
    onLinkedAppsChange: (List<String>) -> Unit,
    installedApps: List<com.clipvault.app.features.rules.InstalledAppInfo>,
    modifier: Modifier = Modifier,
) {
    var showAppPicker by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var manualPackageText by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }
    var pickerSearchQuery by remember { mutableStateOf("") }

    val installedMap = remember(installedApps) {
        installedApps.associateBy { it.packageName }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.vault_linked_apps_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.vault_linked_apps_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (linkedApps.isEmpty()) {
            Text(
                text = stringResource(R.string.vault_linked_apps_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        } else {
            linkedApps.forEachIndexed { index, pkg ->
                val appInfo = installedMap[pkg]
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (appInfo != null) {
                                Text(
                                    text = appInfo.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                val updated = linkedApps.toMutableList()
                                updated.removeAt(index)
                                onLinkedAppsChange(updated)
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.vault_linked_apps_remove),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        if (linkedApps.size < VaultValidation.MAX_LINKED_APPS) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.vault_linked_apps_add_app))
                }
                OutlinedButton(
                    onClick = {
                        manualPackageText = ""
                        manualError = null
                        showManualDialog = true
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.vault_linked_apps_add_package))
                }
            }
        }
    }

    if (showManualDialog) {
        val invalidPackageMsg = stringResource(R.string.vault_linked_apps_invalid_package)
        val duplicateMsg = stringResource(R.string.vault_linked_apps_duplicate)
        val limitMsg = stringResource(R.string.vault_linked_apps_limit_reached)

        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text(stringResource(R.string.vault_linked_apps_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualPackageText,
                        onValueChange = {
                            manualPackageText = it
                            manualError = null
                        },
                        label = { Text(stringResource(R.string.vault_linked_apps_dialog_hint)) },
                        singleLine = true,
                        isError = manualError != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (manualError != null) {
                        Text(
                            text = manualError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = manualPackageText.trim()
                        when {
                            !VaultValidation.isValidPackageName(trimmed) -> manualError = invalidPackageMsg
                            linkedApps.contains(trimmed) -> manualError = duplicateMsg
                            linkedApps.size >= VaultValidation.MAX_LINKED_APPS -> manualError = limitMsg
                            else -> {
                                onLinkedAppsChange(linkedApps + trimmed)
                                showManualDialog = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showAppPicker) {
        val availableApps = remember(installedApps, linkedApps, pickerSearchQuery) {
            installedApps.filter { app ->
                !linkedApps.contains(app.packageName) &&
                    (pickerSearchQuery.isBlank() ||
                        app.label.contains(pickerSearchQuery, ignoreCase = true) ||
                        app.packageName.contains(pickerSearchQuery, ignoreCase = true))
            }
        }

        AlertDialog(
            onDismissRequest = {
                showAppPicker = false
                pickerSearchQuery = ""
            },
            title = { Text(stringResource(R.string.vault_linked_apps_add_app)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = pickerSearchQuery,
                        onValueChange = { pickerSearchQuery = it },
                        placeholder = { Text(stringResource(R.string.action_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(availableApps, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (linkedApps.size < VaultValidation.MAX_LINKED_APPS &&
                                            !linkedApps.contains(app.packageName)
                                        ) {
                                            onLinkedAppsChange(linkedApps + app.packageName)
                                        }
                                        showAppPicker = false
                                        pickerSearchQuery = ""
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        showAppPicker = false
                        pickerSearchQuery = ""
                    },
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}


