# ClipVault Privacy Policy

**Effective for ClipVault v1.0.0**

ClipVault is built to be **100% offline** and verifiable.

## 1. Zero Network Access
- ClipVault **does not request `android.permission.INTERNET`**.
- ClipVault **removes** `ACCESS_NETWORK_STATE` at manifest merge time (`tools:node="remove"`).
- ClipVault contains **no analytics, no telemetry, no crash-reporting SDKs, and no advertisements**.

## 2. Where Your Data Lives
- **Clipboard History, Templates, Folders, and Vault Entries:** Stored locally in an encrypted SQLCipher database inside your device's private app storage (`filesDir` / `databases/`).
- **Preferences & Settings:** Stored locally in Jetpack DataStore inside private app storage.
- **Vault Keys & Biometrics:** Protected by Android KeyStore and PBKDF2-HMAC-SHA256 + AES-256-GCM. Passwords and keys are never written to logs.
- **Encrypted Backups (`.cvbak`):** Created only when you explicitly choose a destination via Android's Storage Access Framework (SAF), encrypted with your chosen backup password.
- **OCR & QR Scanning:** Camera frames and picked photos are processed strictly in memory and discarded immediately after recognition. Scanned images are never saved to your gallery or disk.
- **Cloud Backup Disabled:** `android:allowBackup="false"` and `data_extraction_rules.xml` exclude app databases, files, and preferences from cloud backup and device transfer.

## 3. How Deletion Works
- **Trash:** Deleted clips and vault entries move to local Trash first (auto-purged per your retention setting) so accidental deletes can be undone.
- **Permanent Delete / Empty Trash / Clear All Data:** Permanently removes records from the local encrypted database.
- **Uninstall:** Uninstalling ClipVault deletes all app-private databases, keys, and preferences from your device.
