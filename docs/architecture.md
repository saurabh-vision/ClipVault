# Architecture — ClipVault

ClipVault is architected as an offline-first, single-module Android application following Clean Architecture principles and modern Android Jetpack best practices.

```mermaid
graph TD
    UI[Jetpack Compose UI & Activities] --> FeatureVM[Feature ViewModels]
    IME[ClipVault Keyboard IME Service] --> Coordinator[CaptureCoordinator / InputActions]
    Autofill[Autofill Service] --> VaultRepo[VaultRepository]
    
    FeatureVM --> Repo[ClipRepository / VaultRepository]
    Coordinator --> Repo
    
    Repo --> Room[Room Database + SQLCipher v5]
    Repo --> DataStore[Preferences DataStore]
    Repo --> Crypto[CryptoManager / Argon2id / Keystore]
```

## Layers

### 1. Presentation Layer (UI & Services)
- **Jetpack Compose & Material 3:** Declarative UI with single activity architecture (`MainActivity`).
- **ViewModels:** Expose immutable `StateFlow<UiState>` and consume one-shot actions via `Channel`.
- **Services:**
  - `ClipVaultKeyboardService`: Custom IME service managing keyboard input, tabs, and safe clipboard reads.
  - `ClipVaultAutofillService`: Android framework autofill provider for matching logins to apps/browsers.
  - `QuickAccessTileService`: Android Quick Settings tiles.

### 2. Domain & Feature Layer
- Business logic isolated into feature modules (`features/clips`, `features/vault`, `features/generator`, `features/scan`, `features/health`, etc.).
- Explicit results modeling with sealed classes (`SaveResult`, `VaultResult`, `CryptoResult`).
- Pure Kotlin algorithms (e.g. `OtpAuthUri`, `TotpEngine`, `ToolsEngine`).

### 3. Data & Security Layer
- **Room with SQLCipher:** Encrypted local SQLite storage. Key derived via Argon2id from master passphrase or unsealed via Android Keystore biometric prompt.
- **Preferences DataStore:** Fast, asynchronous key-value storage for non-sensitive user preferences.
- **LockManager:** Coordinates memory session states, idle lock timers, and memory wipe upon locking.

