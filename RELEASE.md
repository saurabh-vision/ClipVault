# Releasing & Signing ClipVault

ClipVault release builds are signed **only** from environment variables or `local.properties` (never committed to Git). If no keystore is configured, `assembleDebug` and unsigned `assembleRelease` builds still succeed.

> **Warning:** **Do not lose your release keystore.** If you lose the `.jks` file or its passwords, you will never be able to publish an update to existing installs of ClipVault (users would have to uninstall and lose local data).

## 1. Create a Release Keystore

Generate a PKCS12/JKS release keystore with `keytool` (choose strong passwords when prompted):

```bash
keytool -genkeypair -v \
  -keystore clipvault-release.jks \
  -alias clipvault \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

## 2. Store and Back Up the Keystore Safely

- Store `clipvault-release.jks` **outside** the repository (for example, `~/.android/keystores/clipvault-release.jks` or an encrypted vault/hardware drive).
- Keep at least **two encrypted offline backups** (e.g., encrypted USB drive + password manager) along with the alias and passwords.
- Never commit `.jks`, `.keystore`, `local.properties`, or `keystore.properties` (all are listed in `.gitignore`).

## 3. Configure Signing Credentials

Provide the four properties via **environment variables** (recommended for CI) or in `local.properties`:

- `CLIPVAULT_KEYSTORE_PATH`
- `CLIPVAULT_KEYSTORE_PASSWORD`
- `CLIPVAULT_KEY_ALIAS`
- `CLIPVAULT_KEY_PASSWORD`

### PowerShell (Windows)

```powershell
$env:CLIPVAULT_KEYSTORE_PATH = "C:\path\to\clipvault-release.jks"
$env:CLIPVAULT_KEYSTORE_PASSWORD = "<your-store-password>"
$env:CLIPVAULT_KEY_ALIAS = "clipvault"
$env:CLIPVAULT_KEY_PASSWORD = "<your-key-password>"
```

### `local.properties` (alternative)

```properties
CLIPVAULT_KEYSTORE_PATH=/path/to/clipvault-release.jks
CLIPVAULT_KEYSTORE_PASSWORD=<your-store-password>
CLIPVAULT_KEY_ALIAS=clipvault
CLIPVAULT_KEY_PASSWORD=<your-key-password>
```

## 4. Build a Signed Release

- **Release APKs (per-ABI + universal):**
  ```bash
  ./gradlew assembleRelease
  ```
- **Android App Bundle (Play / store distribution):**
  ```bash
  ./gradlew bundleRelease
  ```

## 5. Verify the Signature

Verify any built APK before distributing:

```bash
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-arm64-v8a-release.apk
```
