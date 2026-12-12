package com.clipvault.app.features.settings

import com.saurabhvision.clipvault.R
import com.clipvault.app.data.local.BackupPreferences
import com.clipvault.app.security.LockState

/**
 * Top-level Settings categories shown on the Settings home screen.
 */
enum class SettingsCategory {
    KEYBOARD_CAPTURE,
    LOOK_LANGUAGE,
    PRIVACY_SECURITY,
    DATA_STORAGE,
    BACKUP_RESTORE,
    HELP_ABOUT,
}

/**
 * Searchable catalog entry mapping each setting to exactly one [SettingsCategory].
 */
data class SettingSearchEntry(
    val id: String,
    val category: SettingsCategory,
    val titleRes: Int,
    val descRes: Int,
    val isAdvanced: Boolean = false,
)

/**
 * Complete catalog of all ClipVault settings for search and completeness verification.
 */
object SettingsCatalog {

    val allEntries: List<SettingSearchEntry> = listOf(
        // 1. Keyboard and Capture
        SettingSearchEntry(
            id = "keyboard_status",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.keyboard_status_title,
            descRes = R.string.settings_auto_save_explain_short,
        ),
        SettingSearchEntry(
            id = "ongoing_notif",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_ongoing_notif_title,
            descRes = R.string.settings_ongoing_notif_desc,
        ),
        SettingSearchEntry(
            id = "auto_save",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_auto_save_title,
            descRes = R.string.settings_auto_save_desc,
        ),
        SettingSearchEntry(
            id = "keyboard_mode",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_keyboard_mode_title,
            descRes = R.string.settings_keyboard_mode_helper,
        ),
        SettingSearchEntry(
            id = "key_height",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_key_height_title,
            descRes = R.string.settings_key_height_helper,
        ),
        SettingSearchEntry(
            id = "number_row",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_number_row_title,
            descRes = R.string.settings_number_row_desc,
        ),
        SettingSearchEntry(
            id = "key_previews",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_key_previews_title,
            descRes = R.string.settings_key_previews_desc,
        ),
        SettingSearchEntry(
            id = "auto_capitalize",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_auto_capitalize_title,
            descRes = R.string.settings_auto_capitalize_desc,
        ),
        SettingSearchEntry(
            id = "double_space_period",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_double_space_period_title,
            descRes = R.string.settings_double_space_period_desc,
        ),
        SettingSearchEntry(
            id = "keyboard_haptics",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_keyboard_haptics_title,
            descRes = R.string.settings_keyboard_haptics_desc,
        ),
        SettingSearchEntry(
            id = "keyboard_sound",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_keyboard_sound_title,
            descRes = R.string.settings_keyboard_sound_desc,
        ),
        SettingSearchEntry(
            id = "excluded_apps",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_excluded_apps_title,
            descRes = R.string.settings_excluded_apps_desc,
        ),
        SettingSearchEntry(
            id = "hide_clips_excluded",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_hide_clips_excluded_title,
            descRes = R.string.settings_hide_clips_excluded_desc,
        ),
        SettingSearchEntry(
            id = "sensitive_handling",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_sensitive_handling_title,
            descRes = R.string.settings_sensitive_handling_helper,
        ),
        SettingSearchEntry(
            id = "save_system_sensitive",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_save_system_sensitive_title,
            descRes = R.string.settings_save_system_sensitive_desc,
        ),
        SettingSearchEntry(
            id = "skip_incognito",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_skip_incognito_title,
            descRes = R.string.settings_skip_incognito_desc,
        ),
        SettingSearchEntry(
            id = "show_saved_indicator",
            category = SettingsCategory.KEYBOARD_CAPTURE,
            titleRes = R.string.settings_show_saved_indicator_title,
            descRes = R.string.settings_show_saved_indicator_desc,
        ),

        // 2. Look and Language
        SettingSearchEntry(
            id = "theme",
            category = SettingsCategory.LOOK_LANGUAGE,
            titleRes = R.string.settings_theme_title,
            descRes = R.string.settings_theme_subtitle,
        ),
        SettingSearchEntry(
            id = "language",
            category = SettingsCategory.LOOK_LANGUAGE,
            titleRes = R.string.pref_language,
            descRes = R.string.pref_language_subtitle,
        ),

        // 3. Privacy and Security
        SettingSearchEntry(
            id = "vault_autolock",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_autolock_title,
            descRes = R.string.settings_vault_autolock_helper,
        ),
        SettingSearchEntry(
            id = "vault_screen_off",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_screen_off_title,
            descRes = R.string.settings_vault_screen_off_desc,
        ),
        SettingSearchEntry(
            id = "vault_biometric",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_biometric_title,
            descRes = R.string.settings_vault_biometric_desc,
        ),
        SettingSearchEntry(
            id = "vault_change_passphrase",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_change_passphrase_title,
            descRes = R.string.settings_vault_change_passphrase_desc,
        ),
        SettingSearchEntry(
            id = "vault_lock_now",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_lock_now_title,
            descRes = R.string.settings_vault_lock_now_desc,
        ),
        SettingSearchEntry(
            id = "clipboard_autoclear",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_autoclear_title,
            descRes = R.string.settings_autoclear_helper,
        ),
        SettingSearchEntry(
            id = "clipboard_autoclear_lock",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_autoclear_on_lock_title,
            descRes = R.string.settings_autoclear_on_lock_desc,
        ),
        SettingSearchEntry(
            id = "clipboard_autoclear_sensitive_clips",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_autoclear_sensitive_clips_title,
            descRes = R.string.settings_autoclear_sensitive_clips_desc,
        ),
        SettingSearchEntry(
            id = "block_screenshots",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_vault_block_screenshots_title,
            descRes = R.string.settings_vault_block_screenshots_desc,
        ),
        SettingSearchEntry(
            id = "about_security",
            category = SettingsCategory.PRIVACY_SECURITY,
            titleRes = R.string.settings_about_security_title,
            descRes = R.string.settings_about_security_desc,
        ),

        // 4. Data and Storage
        SettingSearchEntry(
            id = "history_retention",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_history_retention_title,
            descRes = R.string.settings_history_retention_helper,
        ),
        SettingSearchEntry(
            id = "auto_delete_expired",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_auto_delete_expired_title,
            descRes = R.string.settings_auto_delete_expired_desc,
        ),
        SettingSearchEntry(
            id = "trash_retention",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_trash_retention_title,
            descRes = R.string.settings_trash_retention_helper,
        ),
        SettingSearchEntry(
            id = "empty_trash",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_empty_trash_title,
            descRes = R.string.settings_empty_trash_desc,
        ),
        SettingSearchEntry(
            id = "run_cleanup",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_run_cleanup_title,
            descRes = R.string.settings_run_cleanup_desc,
        ),
        SettingSearchEntry(
            id = "storage_used",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_storage_used_title,
            descRes = R.string.settings_storage_used_helper,
        ),
        SettingSearchEntry(
            id = "clear_cache",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_clear_cache_title,
            descRes = R.string.settings_clear_cache_helper,
        ),
        SettingSearchEntry(
            id = "clear_remembered_templates",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_clear_remembered_templates_title,
            descRes = R.string.settings_clear_remembered_templates_desc,
        ),
        SettingSearchEntry(
            id = "clear_all_data",
            category = SettingsCategory.DATA_STORAGE,
            titleRes = R.string.settings_clear_all_data_title,
            descRes = R.string.settings_clear_all_data_desc,
        ),

        // 5. Backup and Restore
        SettingSearchEntry(
            id = "backup_create",
            category = SettingsCategory.BACKUP_RESTORE,
            titleRes = R.string.settings_backup_create_title,
            descRes = R.string.settings_backup_create_helper,
        ),
        SettingSearchEntry(
            id = "backup_restore",
            category = SettingsCategory.BACKUP_RESTORE,
            titleRes = R.string.settings_backup_restore_title,
            descRes = R.string.settings_backup_restore_desc,
        ),
        SettingSearchEntry(
            id = "vault_import",
            category = SettingsCategory.BACKUP_RESTORE,
            titleRes = R.string.settings_vault_import_title,
            descRes = R.string.settings_vault_import_desc,
        ),

        // 6. Help and About (plus Advanced)
        SettingSearchEntry(
            id = "replay_onboarding",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_replay_onboarding_title,
            descRes = R.string.settings_replay_onboarding_desc,
        ),
        SettingSearchEntry(
            id = "verify_offline",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.title_verify,
            descRes = R.string.desc_verify_short,
        ),
        SettingSearchEntry(
            id = "about_app",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.title_about,
            descRes = R.string.about_app_description,
        ),
        SettingSearchEntry(
            id = "support_project",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.title_support,
            descRes = R.string.desc_support,
        ),
        SettingSearchEntry(
            id = "clip_rules",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_clip_rules_title,
            descRes = R.string.settings_clip_rules_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "otp_expiry",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_otp_expiry_title,
            descRes = R.string.settings_otp_expiry_helper,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "show_action_button",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_show_action_button_title,
            descRes = R.string.settings_show_action_button_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "strip_tracking",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_strip_tracking_title,
            descRes = R.string.settings_strip_tracking_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "warn_lookalike",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_warn_lookalike_title,
            descRes = R.string.settings_warn_lookalike_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "share_confirmation",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_show_share_confirmation_title,
            descRes = R.string.settings_show_share_confirmation_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "totp_hide_codes",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_totp_hide_codes_title,
            descRes = R.string.settings_totp_hide_codes_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "totp_group_digits",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_totp_group_digits_title,
            descRes = R.string.settings_totp_group_digits_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "totp_time_warning",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_totp_time_warning_title,
            descRes = R.string.settings_totp_time_warning_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "health_old_password",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_health_old_password_title,
            descRes = R.string.settings_health_old_password_helper,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "health_suggest_totp",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_health_suggest_totp_title,
            descRes = R.string.settings_health_suggest_totp_desc,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "widget_settings",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.settings_quick_access_title,
            descRes = R.string.settings_widget_count_helper,
            isAdvanced = true,
        ),
        SettingSearchEntry(
            id = "autofill_settings",
            category = SettingsCategory.HELP_ABOUT,
            titleRes = R.string.autofill_settings_title,
            descRes = R.string.autofill_settings_helper,
            isAdvanced = true,
        ),
    )

    fun entriesForCategory(category: SettingsCategory): List<SettingSearchEntry> =
        allEntries.filter { it.category == category }

    fun search(
        query: String,
        resolveString: (Int) -> String,
    ): List<SettingSearchEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return allEntries.filter { entry ->
            resolveString(entry.titleRes).contains(trimmed, ignoreCase = true) ||
                resolveString(entry.descRes).contains(trimmed, ignoreCase = true)
        }
    }
}

enum class HealthTone {
    GOOD,
    WARNING,
    ACTION_NEEDED,
}

data class SettingsHealthSummary(
    val keyboardTone: HealthTone,
    val tileTone: HealthTone,
    val backupTone: HealthTone,
    val vaultTone: HealthTone,
    val notificationTone: HealthTone?,
)

/**
 * Pure evaluator for the Settings home health status card.
 */
object SettingsHealthEvaluator {

    fun evaluate(
        keyboardStatus: KeyboardStatus,
        isTileConfirmed: Boolean,
        lastBackupTimestampMs: Long?,
        nowMs: Long,
        lockState: LockState,
        ongoingNotificationEnabled: Boolean,
        hasNotificationPermission: Boolean,
    ): SettingsHealthSummary {
        val keyboardTone = when (keyboardStatus) {
            KeyboardStatus.ACTIVE -> HealthTone.GOOD
            KeyboardStatus.ENABLED_NOT_SELECTED -> HealthTone.WARNING
            KeyboardStatus.NOT_ENABLED -> HealthTone.ACTION_NEEDED
        }
        val tileTone = if (isTileConfirmed) HealthTone.GOOD else HealthTone.WARNING
        val backupTone = when {
            lastBackupTimestampMs == null -> HealthTone.WARNING
            (nowMs - lastBackupTimestampMs) > BackupPreferences.THIRTY_DAYS_MS -> HealthTone.WARNING
            else -> HealthTone.GOOD
        }
        val vaultTone = when (lockState) {
            is LockState.SetupRequired -> HealthTone.WARNING
            is LockState.Locked, is LockState.Unlocked -> HealthTone.GOOD
        }
        val notificationTone = if (!ongoingNotificationEnabled) {
            null
        } else if (hasNotificationPermission) {
            HealthTone.GOOD
        } else {
            HealthTone.ACTION_NEEDED
        }
        return SettingsHealthSummary(
            keyboardTone = keyboardTone,
            tileTone = tileTone,
            backupTone = backupTone,
            vaultTone = vaultTone,
            notificationTone = notificationTone,
        )
    }
}
