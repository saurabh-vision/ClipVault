# Development Guide — ClipVault

This guide provides instructions for building, testing, and debugging ClipVault.

## Build Setup

1. **JDK Version:** OpenJDK or Eclipse Temurin JDK 17 or 21.
2. **Android SDK:**
   - Compile SDK: `35`
   - Target SDK: `35`
   - Minimum SDK: `26` (Android 8.0 Oreo)
   - Build Tools: `35.0.0`

---

## Gradle Command Reference

| Task | Purpose |
|------|---------|
| `./gradlew ktlintCheck` | Verify Kotlin code formatting style |
| `./gradlew ktlintFormat` | Auto-format Kotlin source files |
| `./gradlew detekt` | Static code analysis and code smell detection |
| `./gradlew checkNoTrackerDependencies` | Guard against accidental inclusion of tracking libraries |
| `./gradlew testDebugUnitTest` | Run all local JVM unit tests |
| `./gradlew lintDebug lintRelease` | Run Android Lint checks |
| `./gradlew assembleDebug` | Assemble debug APK (`app-debug.apk`) |
| `./gradlew assembleRelease` | Assemble release APKs (with ABI splits) |

---

## Code Quality Rules

- **ktlint:** Strictly enforced. Run `./gradlew ktlintFormat` before committing.
- **detekt:** Configured via `config/detekt/detekt.yml`. Complexity, function length, and naming conventions must pass.
- **Zero Tracker Policy:** `checkNoTrackerDependencies` checks all runtime dependencies against Exodus Privacy and common tracker lists.
- **Localization Consistency:** Every new string in `values/strings.xml` must have matching keys in `values-hi/strings.xml`. Run `LocalizationConsistencyTest` to verify.

