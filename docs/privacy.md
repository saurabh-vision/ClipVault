# Privacy Policy & Design — ClipVault

**Last updated:** November 2026

ClipVault is built on a single, uncompromising promise: **your data belongs solely to you and never leaves your device.**

---

## 1. Zero Network Access
- `android.permission.INTERNET` is not included in `AndroidManifest.xml`.
- ClipVault is fundamentally incapable of initiating network connections, transmitting telemetry, making DNS requests, or contacting remote servers.

## 2. No Analytics, No Tracking, No Advertisements
- The codebase contains **zero** commercial tracking SDKs, analytics frameworks (e.g. Firebase Analytics, Google Analytics), or ad networks.
- Every release build is automatically verified via the Gradle task `checkNoTrackerDependencies` to ensure no known tracking libraries are packaged.

## 3. Keyboard Isolation
- The ClipVault Keyboard service does not record keystrokes or log user typing.
- Clipboard capture is restricted to explicit copy actions occurring while ClipVault Keyboard is active, or user-initiated shares.
- Password fields (`TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_WEB_PASSWORD`) and incognito fields are detected at runtime; sensitive clip capture is automatically suspended.

## 4. Local Cryptographic Protection
- All vaulted credentials and clipboard clips are encrypted at rest using SQLCipher (AES-256 GCM) with Argon2id key derivation.
- Android system backups (`android:allowBackup="false"`) are disabled to prevent cloud backup extraction without user knowledge.

## 5. Offline OCR and QR Scanning
- Image recognition and QR code decoding run strictly on-device using embedded offline libraries.
- Captured camera frames are processed in memory and discarded immediately after recognition; images are never saved to disk.

