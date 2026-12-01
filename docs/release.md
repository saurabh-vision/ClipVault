# Release Guide — ClipVault

## Version Formula

ClipVault uses a numeric `versionCode` derived from semantic version components stored in `version.properties`:

```
versionCode = MAJOR × 1_000_000 + MINOR × 10_000 + PATCH × 100 + PRERELEASE
```

| Component    | Field in version.properties | Multiplier  |
|--------------|-----------------------------|-------------|
| Major        | `VERSION_MAJOR`             | × 1,000,000 |
| Minor        | `VERSION_MINOR`             | × 10,000    |
| Patch        | `VERSION_PATCH`             | × 100       |
| Pre-release  | `VERSION_PRERELEASE`        | × 1         |

**Example:** `1.0.0-rc.1` → `1×1_000_000 + 0×10_000 + 0×100 + 1` = **1,000,001**

> [!NOTE]
> `VERSION_PRERELEASE = 0` for a stable release. Pre-release builds always have a lower versionCode than the corresponding stable release (e.g., rc.1 = 1 < stable = 0 is **wrong** — ensure PRERELEASE is incremented only for genuine pre-releases and reset to 0 on stable).

---

## version.properties Fields

| Field               | Type    | Description                                      |
|---------------------|---------|--------------------------------------------------|
| `VERSION_NAME`      | String  | Human-readable version string (e.g. `1.0.0-rc.1`) |
| `VERSION_MAJOR`     | Integer | Major version — incremented on breaking changes  |
| `VERSION_MINOR`     | Integer | Minor version — incremented on new features      |
| `VERSION_PATCH`     | Integer | Patch version — incremented on bug fixes         |
| `VERSION_PRERELEASE`| Integer | Pre-release index (0 = stable, 1+ = rc/alpha/beta) |

---

## ABI Split versionCode Offsets

Each ABI split APK gets a unique versionCode so app stores can serve the right binary:

| ABI           | Offset | Example versionCode (base = 1,000,001) |
|---------------|--------|----------------------------------------|
| `arm64-v8a`   | +0     | 1,000,001                              |
| `armeabi-v7a` | +1     | 1,000,002                              |
| `x86_64`      | +2     | 1,000,003                              |
| universal APK | +3     | 1,000,004                              |

> [!IMPORTANT]
> The universal APK always has the **highest** versionCode offset (+3). ABI-specific APKs are preferred by the Play Store when available; the universal APK acts as a fallback for unlisted ABI targets.

---

## Signing Configuration

Release builds are signed using environment variables. **Never commit keystore files or passwords.**

| Environment Variable           | Description                                   |
|--------------------------------|-----------------------------------------------|
| `CLIPVAULT_KEYSTORE_PATH`      | Absolute path to the `.jks` / `.keystore` file |
| `CLIPVAULT_KEYSTORE_PASSWORD`  | Password protecting the keystore file          |
| `CLIPVAULT_KEY_ALIAS`          | Alias of the signing key inside the keystore   |
| `CLIPVAULT_KEY_PASSWORD`       | Password for the signing key alias             |

If `CLIPVAULT_KEYSTORE_PATH` is absent or blank, Gradle emits a **warning** and skips signing (the release APK will be **unsigned**). CI pipelines must inject these variables via secrets.

Signature schemes enabled for release builds:

| Scheme | Enabled |
|--------|---------|
| v1 (JAR signing)   | ❌ disabled |
| v2 (APK Signature) | ✅ enabled  |
| v3 (Rotation)      | ✅ enabled  |
| v4 (ADB incremental install) | ✅ enabled |

---

## Keystore Generation (Template)

> [!CAUTION]
> Replace every `PLACEHOLDER` with real values. Run this command **locally only** — never in CI logs.

```bash
keytool -genkeypair \
  -keystore PLACEHOLDER_KEYSTORE_FILENAME.jks \
  -alias PLACEHOLDER_KEY_ALIAS \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass PLACEHOLDER_KEYSTORE_PASSWORD \
  -keypass PLACEHOLDER_KEY_PASSWORD \
  -dname "CN=PLACEHOLDER_NAME, OU=PLACEHOLDER_OU, O=PLACEHOLDER_ORG, L=PLACEHOLDER_CITY, ST=PLACEHOLDER_STATE, C=PLACEHOLDER_COUNTRY_CODE"
```

---

## Keystore Storage Advice

> [!CAUTION]
> Loss of a release keystore is **irreversible** — you cannot re-upload a new APK under the same Play Store listing without it.

- Store the `.jks` file in an **encrypted, offline backup** (e.g., encrypted USB, password manager attachment).
- Do **not** commit the keystore to version control. The `.gitignore` excludes `*.jks`, `*.keystore`, and `keystore.properties`.
- In CI (e.g., GitHub Actions), store the keystore as a **base64-encoded secret** and decode it at build time.
- Rotate the key alias password periodically and document the rotation date.

---

## Pre-release Notes Caveat

> [!WARNING]
> Pre-release builds (rc, alpha, beta) with `VERSION_PRERELEASE > 0` **must not** be published to the stable Play Store track. Use the **internal**, **alpha**, or **beta** tracks only. Promoting a pre-release build to production can confuse users and complicate future rollbacks.

Always verify the versionCode formula before tagging a release:
```bash
# Example: 1.0.0-rc.1
echo $((1 * 1000000 + 0 * 10000 + 0 * 100 + 1))
# Expected output: 1000001
```

---

## Release Pre-Flight Checklist

Complete each item in this checklist sequentially before publishing an official release:

### 1. Version Bump & Properties
- [ ] Update `version.properties` in project root:
  - `VERSION_NAME` (e.g. `1.0.0-rc.1` or `1.0.0`)
  - `VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH`
  - `VERSION_PRERELEASE` (`0` for stable, `1`, `2`... for pre-release candidates)
- [ ] Verify `versionCode` computation matches formula: `major*1_000_000 + minor*10_000 + patch*100 + prerelease`

### 2. Changelog & Release Notes
- [ ] Update `CHANGELOG.md` with new version section following [Keep a Changelog](https://keepachangelog.com/).
- [ ] Update `fastlane/metadata/android/<locale>/changelogs/<versionCode>.txt` (&le; 500 characters each).
- [ ] Run `bash scripts/check-fastlane.sh` to ensure limits are respected.

### 3. Localization Consistency
- [ ] Ensure all new strings are translated in `values-hi/strings.xml`.
- [ ] Run `./gradlew testDebugUnitTest --tests com.clipvault.app.LocalizationConsistencyTest`.

### 4. Code Quality & Tracker Check
- [ ] Run `./gradlew ktlintCheck detekt checkNoTrackerDependencies`.
- [ ] Run `./gradlew lintDebug lintRelease` (no fatal errors).
- [ ] Run `./gradlew testDebugUnitTest` (all tests pass).

### 5. Security Check
- [ ] Run `bash scripts/check-no-secrets.sh` to ensure no keystore or credentials are tracked.
- [ ] Verify `android.permission.INTERNET` is not declared.

### 6. Build & Verification
- [ ] Build release APK:
  ```bash
  export CLIPVAULT_KEYSTORE_PATH="/path/to/keystore.jks"
  export CLIPVAULT_KEYSTORE_PASSWORD="..."
  export CLIPVAULT_KEY_ALIAS="..."
  export CLIPVAULT_KEY_PASSWORD="..."
  ./gradlew assembleRelease
  ```
- [ ] Run release verification script:
  ```bash
  bash scripts/verify-release.sh app/build/outputs/apk/release/app-universal-release.apk
  ```

### 7. Tagging & Publishing
- [ ] Commit version bump: `git commit -am "chore(release): bump to v1.0.0-rc.1"`
- [ ] Create signed git tag: `git tag -s v1.0.0-rc.1 -m "Release v1.0.0-rc.1"`
- [ ] Push tag to GitHub: `git push origin v1.0.0-rc.1`
- [ ] Check GitHub Actions release workflow execution.
