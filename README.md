# ClipVault

**Clipboard manager and vault for Android with no internet permission. Verify it yourself.**

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![No Internet](https://img.shields.io/badge/Permission-No_Internet-brightgreen.svg)](#permissions-breakdown)
[![Min Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)](https://developer.android.com/about/versions/oreo)
[![Target Android](https://img.shields.io/badge/Target-Android%2015%20(API%2035)-blue.svg)](https://developer.android.com/about/versions/15)
[![Languages](https://img.shields.io/badge/Languages-en%20%7C%20hi-orange.svg)](CONTRIBUTING.md#translations)
[![CI Build](https://github.com/saurabh-vision/clipvault/actions/workflows/build.yml/badge.svg)](https://github.com/saurabh-vision/clipvault/actions/workflows/build.yml)
[![Offline](https://img.shields.io/badge/Network-100%25%20Offline-brightgreen.svg)](#permissions-breakdown)

**ClipVault** is an open-source, 100% offline clipboard manager and encrypted password vault for Android. It combines seamless clipboard capture via a dedicated custom keyboard (IME) with a zero-knowledge credential vault protected by SQLCipher and AES-256-GCM.

> **Status:** Release `v1.0.0+2` — 100% offline, open-source Android clipboard manager, templates engine, encrypted vault, and offline OCR/QR scanner.

### 📥 Download APK
- **[Download Latest Signed APK (GitHub Releases)](https://github.com/saurabh-vision/ClipVault/releases/latest)**
  - `app-arm64-v8a-release.apk` — Recommended for most modern Android phones (~20 MB)
  - `app-universal-release.apk` — Works on all Android devices (~56 MB)

> [!IMPORTANT]
> **Zero Network Permission:** `android.permission.INTERNET` is deliberately and strictly omitted from `AndroidManifest.xml`. ClipVault makes zero network calls, contains zero analytics or crash-reporting SDKs, and serves zero advertisements. Your data never leaves your device.

---

## Visual Preview

![ClipVault UI Preview](clipvault_actual_ui.jpg)

---

## Why ClipVault?

- **Offline by design:** Deliberately built with zero network permissions (`android.permission.INTERNET` is completely omitted). No data ever leaves your device.
- **Modern keyboard capture:** Reliable clipboard saving that works within modern Android 10+ background restrictions through a dedicated custom keyboard (IME).
- **Encrypted vault:** High-entropy local database encryption via SQLCipher 4.6.1 and AES-256-GCM vault payloads protected by PBKDF2-HMAC-SHA256.
- **Open source & verifiable:** Inspect runtime evidence in-app via the **"Verify it yourself"** screen or independently using standard Android SDK command-line tools.
- **Free with zero ads:** No commercial trackers, no telemetry SDKs, no subscriptions, and no analytics frameworks.

---

## Feature Overview

<details open>
<summary><b>Feature Summary by Category</b></summary>

### 📋 Clipboard History & Capture
- **Automatic IME Capture:** Captures copied text reliably while using the ClipVault Keyboard, respecting modern Android 10+ background clipboard restrictions.
- **Alternative Capture Routes:** Capture clips on-demand via Android Share Sheet and the text selection context menu (*"Save to ClipVault"*).
- **Privacy First:** Automatic pause in incognito/password fields, exclusion of sensitive apps (banking, password managers), and masked storage for payment cards.
- **Smart Classification:** On-device pattern detection for OTP codes, URLs, phone numbers, emails, UPI IDs, and IFSC codes with one-tap smart actions.
- **Duplicate Handling:** Automatic content-hash deduplication merges repeat copies and increments copy counters without cluttering history.
- **Organization & Search:** Pin, favorite, swipe-to-delete, and full-text search (including Devanagari Hindi text) powered by SQLite FTS4.
- **Trash & Expiry:** Auto-expiry for sensitive OTPs (configurable 5–60 minutes) and soft-delete trash retention (30–90 days).
- **Folders:** Custom organization with 18 curated color presets.
- **Rules & Excluded Apps:** Domain-level and typing-context rules to ignore specific apps (e.g. banking apps or password managers).
- **Text Tools & Smart Actions:** Direct UPI payment launch with confirmation prompt, link look-alike warnings, and tracking query parameter stripper.
- **Templates:** Quick-paste snippets with dynamic variable expansion (`{date}`, `{time}`, `{clipboard}`, custom variables).

### 🔒 Encrypted Password Vault
- **SQLCipher AES-256 GCM:** Database encrypted at rest using industry-standard SQLCipher v5.
- **Biometric Unlock:** Optional biometric authentication (Class 3 strong biometrics) with cryptographic key wrapping via Android KeyStore.
- **Diverse Vault Item Types:** Store Logins, TOTP Two-Factor Authenticator secrets, Credit/Debit Cards, Secure Notes, Identities, and Wi-Fi credentials.
- **Local Health Scanner:** On-device security analysis for weak passwords, reused credentials, and missing 2FA without external API queries.
- **TOTP Authenticator:** Integrated RFC 6238 / RFC 4226 two-factor authenticator with real-time 30-second countdown rings.
- **Screen Security:** `FLAG_SECURE` enforced dynamically across all vault screens to block screenshots and recents previews.
- **Automatic Clipboard Wipe:** Configurable delayed clipboard clearer (10s to 120s) that purges copied passwords from system memory.
- **Password & Passphrase Generator:** Cryptographically secure offline generator supporting custom symbol sets and EFF dice passphrase wordlists.
- **Import:** Import data locally from Bitwarden (JSON/CSV), Chrome/Firefox (CSV), KeePass (XML/CSV), and Google Authenticator (`otpauth-migration://`).
- **Encrypted Backup & Restore:** Authenticated AES-256-GCM backup envelopes with atomic two-pass database restoration.
- **Autofill Service:** Native Android Autofill framework service (`ClipAutofillService`) that fills logins only after explicit user unlock.

### ⌨️ ClipVault Custom Keyboard (IME)
- Built-in Input Method Editor (`ClipKeyboardService`) allowing direct insertion of clipboard items, templates, and vaulted credentials into any Android application without switching apps.
- Dedicated tabs for Clips, Templates, Vault credentials, and Text Tools directly inside your keyboard.
- Never logs keystrokes, never stores typed passwords, and automatically disables learning in password fields.

### 📷 Offline OCR & QR Scanner
- **Offline OCR:** On-device text recognition powered by Tesseract4Android (bundled with English and Hindi traineddata models in `assets/tessdata/`).
- **QR & Barcode Scanner:** Instant camera decoding (ZXing) for Wi-Fi configurations, OTP authentication links, UPI payments, and web URLs.

### ⚡ Quick Access Panel & Widgets
- **Quick Panel (`QuickPanelActivity`):** A lightweight, transparent bottom-sheet activity (`Theme.ClipVault.Transparent`) launched instantly from Quick Settings or app shortcuts. Gives immediate access to search and recent clips without intrusive `SYSTEM_ALERT_WINDOW` overlay permissions.
- **Quick Settings Tiles:** Dedicated tiles for toggling clipboard capture (`ClipTileService`) and opening text/QR scan (`ScanTileService`).
- **Home Screen Widgets:** AppWidgets for pinned clips list and quick-action shortcuts for instant search.

### 🎨 Material 3 Design & Accessibility
- Dynamic color theming, high-contrast mode, and AMOLED true-black theme.
- Multilingual: Full support for English and Hindi (हिंदी).
</details>

---

## Permissions Breakdown

ClipVault requests the absolute minimum permissions required for local operation:

| Permission | Level | Plain-Language Reason |
| :--- | :--- | :--- |
| `android.permission.INTERNET` | **OMITTED** | **Not declared.** ClipVault cannot open network sockets, connect to web endpoints, or transfer data off-device. |
| `android.permission.ACCESS_NETWORK_STATE` | **REMOVED** | Explicitly stripped with `tools:node="remove"` to ensure no third-party library merges network inspection. |
| `android.permission.USE_BIOMETRIC` | Normal | Optional biometric authentication for convenient vault unlocking via `BiometricPrompt`. |
| `android.permission.CAMERA` | Dangerous | On-demand text recognition (OCR) and QR scanning on the Scan screen. No photos are saved to disk. |
| `android.permission.BIND_INPUT_METHOD` | Signature/System | Android OS framework permission binding ClipVault's dedicated clipboard keyboard (`ClipKeyboardService`). |
| `android.permission.BIND_AUTOFILL_SERVICE` | Signature/System | Android OS framework permission binding ClipVault's offline login autofill provider (`ClipAutofillService`). |
| `android.permission.BIND_QUICK_SETTINGS_TILE` | Signature/System | Android OS framework permission binding Quick Settings toggle tiles (`ClipTileService`, `ScanTileService`). |

> [!NOTE]
> `BIND_*` attributes are framework-level barriers ensuring that **only the official Android OS system services** can bind to ClipVault's components; they are not permissions requested from or granted by the user.

---

## Roadmap & Implementation Status

- [x] **100% Offline Core:** Absolute omission of `android.permission.INTERNET`.
- [x] **IME Clipboard Capture:** Custom keyboard with clipboard history, templates, and vault tabs.
- [x] **SQLCipher v5 Database:** 256-bit AES encryption for all local tables.
- [x] **Biometric Unlock:** Android KeyStore integration with hardware-backed key protection.
- [x] **Offline OCR:** Embedded Tesseract4Android supporting English (`eng.traineddata`) and Hindi (`hin.traineddata`).
- [x] **Offline QR Scanner:** ZXing camera decoding for Wi-Fi, OTP migration, and URLs.
- [x] **Quick Access Panel:** Non-intrusive transparent panel activity without overlay permissions.
- [x] **Quick Settings Tiles:** `ClipTileService` and `ScanTileService`.
- [x] **App Widgets:** Glance/AppWidget support for pinned clips and quick actions.
- [x] **Snippet Templates:** Dynamic expansion of `{date}`, `{time}`, `{clipboard}`.
- [x] **Folder Organization:** 18 curated color presets with custom labeling.
- [x] **Vault Health Auditor:** Local checks for weak/reused passwords and missing 2FA.
- [x] **Encrypted Backup & Restore:** Authenticated AES-256-GCM envelope export & two-pass restore.
- [x] **Autofill Service:** Android Autofill framework integration (`ClipAutofillService`).
- [ ] **Local P2P Sync (Future Roadmap):** Encrypted local-area network Wi-Fi sync between PC and phone without cloud servers.

---

## Verify It Yourself (Zero-Trust)

You can independently verify ClipVault's offline guarantees using standard Android SDK tools:

```bash
# 1. Verify that INTERNET permission is NOT declared in the APK package
aapt dump badging app-universal-debug.apk | grep -i permission

# 2. Check running process network sockets on a connected device
adb shell pidof com.saurabhvision.clipvault
adb shell cat /proc/<PID>/net/tcp /proc/<PID>/net/tcp6

# 3. Check dumpsys package permissions
adb shell dumpsys package com.saurabhvision.clipvault | grep -i permission
```

---

## Building from Source

### Prerequisites
- **JDK 17 or JDK 21** (Eclipse Adoptium Temurin recommended)
- **Android SDK:** Platforms 35, Build-Tools `35.0.0`
- **Git**

### Build Commands
```bash
# Clone the repository
git clone https://github.com/saurabh-vision/clipvault.git
cd clipvault

# 1. Run unit tests (830+ tests)
./gradlew testDebugUnitTest

# 2. Build debug APK
./gradlew assembleDebug

# 3. Build release APKs (unsigned by default if signing env vars are absent)
./gradlew assembleRelease
```

Release signing configuration and environment variables (`CLIPVAULT_KEYSTORE_PATH`, `CLIPVAULT_KEYSTORE_PASSWORD`, `CLIPVAULT_KEY_ALIAS`, `CLIPVAULT_KEY_PASSWORD`) are detailed in [RELEASE.md](RELEASE.md).

---

## Tech Stack & Versions

- **Version:** `1.0.0` (`minSdk 26`, `targetSdk 35`, `compileSdk 35`)
- **Language & Build:** Kotlin `2.1.0`, Android Gradle Plugin `8.7.3`, Jetpack Compose BOM `2024.12.01`, Room `2.6.1`, SQLCipher `4.6.1`, Hilt `2.54`

## Permissions Breakdown

| Permission | Purpose |
| --- | --- |
| `CAMERA` | Offline OCR text scanning and QR code scanning on the Scan screen. Gallery picking (`PickVisualMedia`) works without this permission. |
| `USE_BIOMETRIC` | Optional Class 3 biometric unlock for the encrypted Vault. |
| `POST_NOTIFICATIONS` | Optional Quick-Save notification shortcut (Android 13+). |
| `INTERNET` | **Strictly omitted.** `ACCESS_NETWORK_STATE` is also removed (`tools:node="remove"`). |

## How Capture Works (Android 10+ Restrictions)

Android 10+ blocks background apps from reading the system clipboard. ClipVault solves this cleanly in two modes:
1. **Auto Mode (ClipVault Keyboard active):** When ClipVault is your active IME, clipboard changes are saved automatically while typing.
2. **One-Tap Tile Mode (any keyboard active):** Copy anywhere, then tap the **Save Clip** Quick Settings tile (or Quick-Save notification) to launch a transparent foreground `CaptureActivity` that saves the clip in one tap.

## Known Limitations

- **No word suggestions / autocorrect:** The ClipVault QWERTY keyboard focuses on fast typing, symbols, emoji, and instant clip/template/vault pasting without predictive dictionary suggestions.
- **No Hindi typing layout yet:** App UI and offline OCR support both English and Hindi (`en` / `hi`), while the typing keyboard currently provides an English QWERTY layout.
- **OEM battery optimization:** Aggressive OEMs (Xiaomi/MIUI, Oppo/Realme/OnePlus, Vivo, Samsung, Huawei) may stop background services unless battery optimization / autostart is adjusted in device settings.

## License & Legal Notices

- **Source Code License:** ClipVault is free software licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See the [LICENSE](LICENSE) file for the full text.
- **Privacy Policy:** See [PRIVACY.md](PRIVACY.md) and [BACKUP_FORMAT.md](BACKUP_FORMAT.md).
- **Third-Party Software:** Open-source third-party dependencies (SQLCipher, Tesseract4Android, ZXing, KotlinX, AndroidX) are acknowledged in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
