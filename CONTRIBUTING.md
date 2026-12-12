# Contributing to ClipVault

Thank you for your interest in improving ClipVault! As an open-source (GPL-3.0), 100% offline project, we welcome contributions that preserve our strict privacy model and high code standards.

## Core Rules

1. **Zero Network:** Never introduce `android.permission.INTERNET`, network clients, analytics, or crash reporters.
2. **Offline First:** All features must operate completely without network connectivity.
3. **No Regressions:** All unit tests must pass, and code quality tools (`ktlint`, `detekt`) must report zero violations.

---

## Development Setup

### Requirements
- **JDK 17 or JDK 21**
- **Android SDK:** Compile SDK 35, Build Tools 35.0.0
- **Android Studio** Ladybug or newer recommended

### Workflow
1. Fork and clone the repository:
   ```bash
   git clone https://github.com/<your-username>/clipvault.git
   cd clipvault
   ```
2. Create a feature branch:
   ```bash
   git checkout -b feature/my-new-feature
   ```
3. Verify your environment builds cleanly:
   ```bash
   ./gradlew assembleDebug testDebugUnitTest
   ```

---

## Code Quality Standards

Before pushing commits or opening a PR:

```bash
# 1. Format code using ktlint
./gradlew ktlintFormat

# 2. Check ktlint, detekt, and verify no tracker libraries exist
./gradlew ktlintCheck detekt checkNoTrackerDependencies

# 3. Run Android lint
./gradlew lintDebug lintRelease

# 4. Run test suite
./gradlew testDebugUnitTest
```

---

## Commit Message Format

We follow the [Conventional Commits](https://www.conventionalcommits.org/) convention:

- `feat(vault): add export progress indicator`
- `fix(keyboard): prevent crash on rapid orientation change`
- `docs(release): update ABI offsets table`
- `refactor(scan): simplify Otsu threshold computation`
- `test(localization): assert placeholder consistency`

---

## Submitting Pull Requests

1. Keep PRs focused on a single change or feature.
2. Ensure new features include corresponding unit tests under `app/src/test/`.
3. If strings are added or modified, update `values/strings.xml` and `values-hi/strings.xml`.
4. Fill out the [.github/PULL_REQUEST_TEMPLATE.md](.github/PULL_REQUEST_TEMPLATE.md).

---

## Translations

ClipVault supports English (`en`, source) and Hindi (`hi`). String files reside in `app/src/main/res/values-<locale>/strings.xml`. Format specifiers (`%s`, `%d`, `%1$s`) and brand/technical terms (e.g. `ClipVault`, `TOTP`, `AES-256`, `SQLCipher`) must be preserved exactly, with apostrophes (`\'`) and quotes (`\"`) escaped. Verify translation consistency by running `./gradlew testDebugUnitTest --tests com.clipvault.app.LocalizationConsistencyTest`.

