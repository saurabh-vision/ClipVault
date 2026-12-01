# F-Droid & IzzyOnDroid Publishing Guide

ClipVault is designed for distribution via F-Droid, IzzyOnDroid, and direct GitHub Release APKs.

## Distribution Channels

1. **GitHub Releases:** Official pre-compiled signed APKs with verifiable SHA-256 checksums and GPG/Sigstore signatures.
2. **IzzyOnDroid:** Automated repository tracking GitHub release tags (`v*.*.*`). Serves upstream release APKs.
3. **F-Droid Official Repository:** Builds directly from source on F-Droid infrastructure.

> [!NOTE]
> Local verification status: **UNTESTED with fdroidserver locally** (build environment lacks local Debian/Linux fdroidserver setup). The draft metadata recipe in `docs/fdroid/com.clipvault.app.yml` is prepared according to standard F-Droid standards.

---

## F-Droid Metadata Structure

ClipVault uses the Fastlane metadata format under `fastlane/metadata/android/`:

```
fastlane/metadata/android/
├── en-US/
│   ├── title.txt                  (≤ 30 characters)
│   ├── short_description.txt      (≤ 80 characters)
│   ├── full_description.txt       (≤ 4000 characters)
│   └── changelogs/
│       └── 1000001.txt            (≤ 500 characters)
├── hi-IN/
│   ├── title.txt
│   ├── short_description.txt
│   ├── full_description.txt
│   └── changelogs/
│       └── 1000001.txt
        └── 1000001.txt
```

Run `bash scripts/check-fastlane.sh` to validate character limits before committing metadata changes.

---

## F-Droid Build Recipe

The draft build recipe is located at `docs/fdroid/com.clipvault.app.yml`.

### Key F-Droid Compliance Aspects
- **No Non-Free Dependencies:** Verified via `./gradlew checkNoTrackerDependencies`.
- **No Internet Permission:** F-Droid flags any network access; ClipVault requires none.
- **Deterministic Build Pipeline:** Built with standard dependencies, pinned Gradle toolchains, and no network during compilation.

