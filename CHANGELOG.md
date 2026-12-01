# Changelog

All notable changes to ClipVault will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0-rc.1] - 2026-11-13

### Added
- **100% Offline Architecture:** Strictly zero network permissions, zero analytics, zero external trackers.
- **Clipboard History:** Automatic capture via ClipVault Keyboard, full-text search, categorization, expiration filtering, and manual add.
- **Custom Keyboard (IME):** Integrated Input Method Editor with direct access to clips, templates, vault credentials, and quick tools.
- **Encrypted Vault:** SQLCipher AES-256 database encryption with Argon2id key derivation and optional Class 3 biometric unlock.
- **Vault Item Types:** Support for Logins, TOTP Two-Factor Authenticator tokens, Payment Cards, Secure Notes, Identities, and Wi-Fi credentials.
- **Local Health Scanner:** On-device security scanner detecting weak passwords, reused credentials, and missing 2FA.
- **On-Device OCR & QR Scanner:** Offline text recognition powered by Tesseract4Android and QR code parsing for Wi-Fi, links, and OTP auth.
- **Quick Access:** Home screen widgets for pinned clips and quick actions, plus Android Quick Settings tiles.
- **Smart Actions:** Automatic classification and action shortcuts for OTPs, UPI payment IDs, IFSC codes, phone numbers, and URLs.
- **Localizations:** Complete support for English (en) and Hindi (hi) with Android 13+ per-app language selection.
- **Material 3 Design:** Dynamic color theming, high-contrast support, and true AMOLED dark mode.

