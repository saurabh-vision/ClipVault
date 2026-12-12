# ClipVault 1.0.0+2 — Release Notes

ClipVault is a **100% offline** clipboard manager, snippet templates tool, offline text/QR scanner, and encrypted password vault for Android.

## What ClipVault Does
- **Clipboard History (Clips):** Search your saved clips, pin favorites, organize into colored folders, recover deleted items from Trash, and trigger one-tap actions for links, phone numbers, emails, and OTPs.
- **Templates:** Write reusable messages with blanks like `{Name}` or `{Date}`, fill them in seconds, and paste directly from the keyboard.
- **Encrypted Vault:** Store logins, Wi-Fi passwords, and secure notes protected by SQLCipher + AES-256-GCM encryption and optional biometric unlock.
- **Offline Scan:** Point your camera (or pick a photo) to extract printed text (English & Hindi) or scan QR codes without sending anything online.
- **Encrypted Backups:** Export and restore your data with a password-protected offline backup file.

## How Auto-Save Works (Android 10+)
Android blocks background apps from reading the clipboard. ClipVault works around this cleanly in two ways:
1. **Auto Mode (ClipVault Keyboard):** When the ClipVault keyboard is active, copied text is saved automatically as you type and switch apps.
2. **One-Tap Tile Mode (Any Keyboard):** If you prefer another keyboard, copy any text and tap the **Save Clip** Quick Settings tile to save it in one tap.

## Privacy Promise
- **No `INTERNET` permission:** ClipVault cannot connect to the internet, send analytics, or upload your data. Everything stays on your phone.
- **No recovery servers:** If you forget your Vault or Backup password, nobody can recover it. Keep a safe backup.

## Known Limitations
- **No word suggestions / autocorrect:** The built-in QWERTY keyboard focuses on typing, symbols, emoji, and fast clip/template/vault pasting without predictive dictionary suggestions.
- **No Hindi typing layout yet:** The app interface and offline OCR support both English and Hindi, while the typing keyboard currently offers an English QWERTY layout.
- **OEM battery settings:** Some phones (Xiaomi/MIUI, Oppo/Realme/OnePlus, Vivo, Samsung, Huawei) restrict background services by default; follow the in-app battery/autostart guide if needed.

## Which APK should I download?
- **`app-arm64-v8a-release.apk` (20.3 MB):** Recommended for almost all modern Android phones.
- **`app-universal-release.apk` (56.1 MB):** Works on all Android devices if you are unsure which one to pick.

> **Package ID:** `com.saurabhvision.clipvault` (updated in `1.0.0+2` to avoid F-Droid / Play Store package ID collisions).
