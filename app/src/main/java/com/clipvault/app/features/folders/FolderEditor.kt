package com.clipvault.app.features.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R

/**
 * Bottom sheet editor for creating or updating a folder.
 * Includes live name validation, icon picker grid, 18-preset color swatches with custom hex,
 * and real-time WCAG 2.1 contrast checking with visual preview.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FolderEditorSheet(
    folder: Folder?,
    onDismiss: () -> Unit,
    onSave: (name: String, iconKey: String, colorHex: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(folder) { mutableStateOf(folder?.name ?: "") }
    var selectedIconKey by remember(folder) { mutableStateOf(folder?.iconKey ?: FolderIcons.DEFAULT_KEY) }
    var selectedHex by remember(folder) { mutableStateOf(folder?.colorHex ?: FolderColors.DEFAULT_HEX) }
    var customHexInput by remember(folder) { mutableStateOf(folder?.colorHex ?: "") }
    var isCustomHexMode by remember(folder) {
        mutableStateOf(folder != null && folder.colorHex !in FolderColors.PRESET_HEX_LIST)
    }

    val nameError = FolderValidation.validateName(name)
    val isNameValid = nameError == null

    val normalizedCustom = FolderColors.parseAndNormalizeHex(customHexInput)
    val isHexValid = if (isCustomHexMode) normalizedCustom != null else true
    val activeHex = if (isCustomHexMode) (normalizedCustom ?: selectedHex) else selectedHex

    val isFormValid = isNameValid && isHexValid

    val style = resolveFolderStyle(activeHex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(
                    if (folder != null) R.string.folders_edit_folder else R.string.folders_new_folder,
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // Live Preview Badge
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = style.containerColor,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(style.accentColor.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = FolderIcons.resolveIcon(selectedIconKey),
                            contentDescription = null,
                            tint = style.accentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        val previewText = if (name.isNotBlank()) {
                            name.trim()
                        } else {
                            stringResource(R.string.folders_preview_label)
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = style.onContainerColor,
                        )
                        Text(
                            text = pluralStringResource(R.plurals.folders_item_count, 0, 0),
                            style = MaterialTheme.typography.bodySmall,
                            color = style.onContainerColor.copy(alpha = 0.7f),
                        )
                    }
                }
            }

            // Contrast warning notice if ratio is below 4.5:1
            if (!style.isContrastCompliant) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.folders_contrast_warning, 0.0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            // Name Input
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= FolderValidation.MAX_NAME_LENGTH) name = it },
                label = { Text(stringResource(R.string.folders_name_label)) },
                placeholder = { Text(stringResource(R.string.folders_name_hint)) },
                isError = name.isNotBlank() && !isNameValid,
                supportingText = {
                    Text("${name.length}/${FolderValidation.MAX_NAME_LENGTH}")
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // Icon Picker Grid
            Text(
                text = stringResource(R.string.folders_icon_label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FolderIcons.ALL_KEYS.forEach { iconKey ->
                    val isSelected = iconKey == selectedIconKey
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            )
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else Color.Transparent,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { selectedIconKey = iconKey },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = FolderIcons.resolveIcon(iconKey),
                            contentDescription = iconKey,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Color Swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.folders_color_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FilterChip(
                    selected = isCustomHexMode,
                    onClick = { isCustomHexMode = !isCustomHexMode },
                    label = { Text(stringResource(R.string.folders_color_custom)) },
                    colors = FilterChipDefaults.filterChipColors(),
                )
            }

            if (!isCustomHexMode) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FolderColors.PRESET_HEX_LIST.forEach { hex ->
                        val isSelected = hex.equals(selectedHex, ignoreCase = true)
                        val color = FolderColors.parseColor(hex)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                    else Color.Black.copy(alpha = 0.15f),
                                    shape = CircleShape,
                                )
                                .clickable {
                                    selectedHex = hex
                                    customHexInput = hex
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (FolderColors.relativeLuminance(hex) > 0.4) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = customHexInput,
                    onValueChange = { customHexInput = it },
                    label = { Text(stringResource(R.string.folders_color_custom)) },
                    placeholder = { Text("#RRGGBB") },
                    isError = customHexInput.isNotBlank() && !isHexValid,
                    supportingText = {
                        if (customHexInput.isNotBlank() && !isHexValid) {
                            Text(stringResource(R.string.folders_error_hex_invalid))
                        }
                    },
                    trailingIcon = {
                        if (isHexValid && normalizedCustom != null) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(FolderColors.parseColor(normalizedCustom))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                val saveLabelRes = if (folder != null) {
                    R.string.folders_edit_folder
                } else {
                    R.string.folders_new_folder
                }
                Button(
                    onClick = {
                        if (isFormValid) {
                            onSave(name.trim(), selectedIconKey, activeHex)
                        }
                    },
                    enabled = isFormValid,
                ) {
                    Text(stringResource(saveLabelRes))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

