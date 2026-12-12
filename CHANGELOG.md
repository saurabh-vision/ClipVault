# Changelog

All notable changes to ClipVault will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0+2] - 2026-12-13

### Changed
- **Application ID:** Changed `applicationId` to `com.saurabhvision.clipvault` to avoid F-Droid / Play Store package ID collision.
- **Gradle Wrapper:** Synced `gradle-wrapper.jar` to Gradle `8.12` to match `gradle-wrapper.properties`.

## [1.0.0+1] - 2026-12-12

### Fixed
- **Settings UI Layout:** Constrained right-side value labels in `SettingRowItem` and stacked health status text in `HealthStatusRow` to prevent narrow text wrapping on smaller screens.

### Added
- **Release Readiness:** Added PowerShell signing instructions in `RELEASE.md` and user-facing `RELEASE_NOTES_1.0.0.md`.

## [1.0.0] - 2026-12-03

### Added
- **Guided Beginner Onboarding:** Plain-language 2-minute setup wizard with live Try-it verification and OEM battery/autostart guidance.
- **Full Daily-Use Keyboard:** Auto-capitalization, Caps Lock, numbers/symbols layers, accelerated/word backspace, adaptive Enter key, emoji panel, and inline template fill strip.
- **Clips UX:** Persistent FTS4 search, `Pinned` filter, `This week` grouping, swipe-to-pin / swipe-to-trash with Undo, and Clip Detail & edit-in-place sheet.
- **Templates:** `{Day}`/`{Month}` built-ins, `{Name|Default}` pipe defaults, sort options, 8 bilingual EN/HI sample templates, and remembered form values.
- **Vault & Security:** Backup reminder banner, P4 empty states, keyboard Vault lock-on-close, `AppErrorMapper`, and Keystore-invalidation recovery option.
- **Offline Scan:** Wired Text shutter capture, pinch-to-zoom, background gallery EXIF/OCR decoding, OOM retry, Cancel button, and QR quick actions.
- **Documentation:** Added `BACKUP_FORMAT.md`, `PRIVACY.md`, and `MANUAL_TEST_CHECKLIST.md`.

## [1.0.0-rc.1] - 2026-11-13

### Added
- **100% Offline Architecture:** Strictly zero network permissions, zero analytics, zero external trackers.
- **Clipboard History:** Automatic capture via ClipVault Keyboard, full-text search, categorization, expiration filtering, and manual add.
- **Custom Keyboard (IME):** Integrated Input Method Editor with direct access to clips, templates, vault credentials, and quick tools.
- **Encrypted Vault:** SQLCipher AES-256 database encryption with PBKDF2-HMAC-SHA256 key derivation and optional Class 3 biometric unlock.
- **Vault Item Types:** Support for Logins, TOTP Two-Factor Authenticator tokens, Payment Cards, Secure Notes, Identities, and Wi-Fi credentials.
- **Local Health Scanner:** On-device security scanner detecting weak passwords, reused credentials, and missing 2FA.
- **On-Device OCR & QR Scanner:** Offline text recognition powered by Tesseract4Android and QR code parsing for Wi-Fi, links, and OTP auth.
- **Quick Access:** Home screen widgets for pinned clips and quick actions, plus Android Quick Settings tiles.
- **Smart Actions:** Automatic classification and action shortcuts for OTPs, UPI payment IDs, IFSC codes, phone numbers, and URLs.
- **Localizations:** Complete support for English (en) and Hindi (hi) with Android 13+ per-app language selection.
- **Material 3 Design:** Dynamic color theming, high-contrast support, and true AMOLED dark mode.

