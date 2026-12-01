# ClipVault Privacy, Keyboard & System Behavior Specification

This consolidated specification defines ClipVault's privacy guarantees, ingestion pipelines, keyboard implementation, layout engine, onboarding lifecycle, and vault lock architecture.

---

## Table of Contents
1. [Clipboard Ingestion & Capture Mechanics](#1-clipboard-ingestion--capture-mechanics)
2. [Automatic Clipboard Clearing (`SecureClipboardClearer`)](#2-automatic-clipboard-clearing-secureclipboardclearer)
3. [Keyboard Privacy & Security Guarantees](#3-keyboard-privacy--security-guarantees)
4. [Keyboard Layout Architecture & Contributor Guide](#4-keyboard-layout-architecture--contributor-guide)
5. [First-Run Onboarding Flow & Startup Lifecycle](#5-first-run-onboarding-flow--startup-lifecycle)
6. [Vault Lock Framework & Session Lifecycle](#6-vault-lock-framework--session-lifecycle)

---

## 1. Clipboard Ingestion & Capture Mechanics

ClipVault operates 100% offline with zero network permissions (`android.permission.INTERNET` omitted). It provides four ingestion paths to capture copied or shared text without background polling or data leakage.

### 1.1 The Four Ingestion Paths

| Path | Source Mechanism | Trigger | `ClipSource` | Attribution (`sourcePackage`) |
| :--- | :--- | :--- | :--- | :--- |
| **Keyboard Auto-Capture** | `ClipKeyboardService` + `CaptureCoordinator` | Copy event while keyboard is active / catch-up read on open | `KEYBOARD` | `null` |
| **Android Share Sheet** | `ShareReceiverActivity` (`ACTION_SEND text/plain`) | User taps "Share" &rarr; "ClipVault" in any application | `SHARE` | `null` |
| **Text Selection Toolbar** | `ShareReceiverActivity` (`ACTION_PROCESS_TEXT`) | User selects text &rarr; "Save to ClipVault" | `PROCESS_TEXT` | `null` |
| **Manual Addition** | In-app Add Clip dialog / FAB | User pastes or types text inside ClipVault UI | `MANUAL` | `null` |

### 1.2 Sensitivity Handling Matrix Across Paths

| Rule / Setting | Keyboard Auto-Capture (`KEYBOARD`) | Explicit Share (`SHARE` / `PROCESS_TEXT`) | Manual Addition (`MANUAL`) |
| :--- | :--- | :--- | :--- |
| **Master Auto-Capture Switch** | Enforced (drops if disabled) | **Bypassed** (deliberate user action) | **Bypassed** (direct user input) |
| **Pause Capture Timer** | Enforced (drops if paused) | **Bypassed** (deliberate user action) | **Bypassed** (direct user input) |
| **System-Sensitive Flag (`EXTRA_IS_SENSITIVE`)** | Dropped unless `saveSystemSensitive == true` | **N/A** (not propagated through Share/Process Text) | **N/A** |
| **Password Field Detection** | Dropped (`PASSWORD_FIELD`) | **N/A** (not in editor context) | **N/A** |
| **Incognito Field Detection** | Dropped if `skipIncognitoFields == true` | **N/A** (not in editor context) | **N/A** |
| **Classifier: `SensitiveHandling.DONT_SAVE`** | **Dropped** (`SENSITIVE_CONTENT`) | **Saved Masked** (`isSensitive = true`)* | **Saved Masked** (`isSensitive = true`)* |
| **Classifier: `SensitiveHandling.SAVE_MASKED`** | Saved Masked (`isSensitive = true`) | Saved Masked (`isSensitive = true`) | Saved Masked (`isSensitive = true`) |
| **Excluded Apps (Typing Context)** | **Dropped** (`EXCLUDED_APP`, skips catch-up read) | **N/A** (explicit Share/Process Text) | **N/A** (in-app manual entry) |
| **User Clip Rule: `DontSave`** | **Dropped** (`RULE`) | **Ignored** (`dontSaveOverridden`; applies expiry/folder) | **Ignored** (`dontSaveOverridden`; applies expiry/folder) |
| **User Clip Rule: Expiry / Sensitive / Folder** | **Applied** | **Applied** | **Applied** |
| **Built-in `OtpExpiry` Preference** | **Applied** (overridden by rule `ExpireAfter`) | **Applied** (overridden by rule `ExpireAfter`) | **Applied** (overridden by rule `ExpireAfter`) |

*\*Rationale for Deliberate Share Override: When a user explicitly taps "Save to ClipVault" or shares text, dropping the snippet would cause silent data loss. ClipVault honors deliberate intent while enforcing privacy by saving sensitive items masked (`isSensitive = true`).*

### 1.3 Why `sourcePackage` Remains Strictly `null` Across All Capture Paths

ClipVault strictly records `sourcePackage = null` across all automated and shared capture events:
1. **Spoofability & Untrusted Boundaries:** On Android, `callingActivity` and `getReferrer()` can be forged, omitted, or spoofed by sender apps.
2. **Host vs. Content Disconnect:** In `ACTION_SEND`, the calling activity is the sharing host app (e.g. browser or social client), not the true author or origin of the snippet.
3. **Editor vs. Copy Source Disconnect:** In `ClipKeyboardService`, the active editor (`editorInfo.packageName`) is where the user is currently *typing*, NOT where text was copied. Android does not expose copy-source attribution. **Excluded Apps** pauses keyboard capture and optionally hides the Clips tab whenever ClipVault Keyboard is open in an excluded editor package — without claiming copy-source detection.
4. **Privacy & Fingerprinting:** Logging package names creates an unnecessary audit trail of user application usage.
5. **Semantic Accuracy:** `sourcePackage` is reserved strictly for authenticated, deterministic local origins.

### 1.4 Headless Share Receiver Architecture (`ShareReceiverActivity`)

Saving via Share (`ACTION_SEND`) or Selection toolbar (`ACTION_PROCESS_TEXT`) is invisible, fast, and isolated:
- **Manifest Configuration:** `Theme.ClipVault.Transparent` (`windowIsTranslucent=true`, `windowBackground=@android:color/transparent`, `windowNoTitle=true`, `windowIsFloating=true`, `backgroundDimEnabled=false`, `windowAnimationStyle=@null`, `windowDisablePreview=true`).
- **Stack Isolation:** `taskAffinity=""`, `launchMode="standard"`, `excludeFromRecents="true"`, `noHistory="true"`. Never brings the main app to the foreground or enters recent apps.
- **Plain Text Strictness:** Reads only `EXTRA_TEXT` and `EXTRA_PROCESS_TEXT`. Ignores `EXTRA_SUBJECT` to avoid altering content, and ignores `EXTRA_STREAM` (never resolves content URIs, open file streams, or storage).
- **Selection Toolbar Non-Interference:** For `ACTION_PROCESS_TEXT`, the activity always calls `setResult(RESULT_CANCELED)`. This guarantees the host app leaves the user's selected text untouched.
- **Asynchronous Persistence:** Handled within an injected `@ApplicationScope` coroutine scope with a short database timeout (`withTimeoutOrNull(2000L)`) before terminating via `finishAndCleanUp()`.
- **Short Feedback Toast:** Displays a short toast ("Saved to ClipVault" or "Merged with existing clip") when `CapturePreferences.showShareConfirmation` is true (default).

### 1.5 Keyboard Auto-Capture Architecture (Android 10+ Fact Sheet)

- **Platform Clipboard Isolation:** Starting with Android 10 (API 29), background apps cannot read the primary clipboard. Only the application with current window focus or the **currently selected default Input Method Service (IME)** can access primary clipboard data.
- **No Background Polling:** ClipVault does not run background polling services, accessibility services, or persistent foreground notifications. Clipboard observation occurs exclusively through `ClipKeyboardService`.
- **Catch-up Reads:** When ClipVault Keyboard opens (`onStartInputView`), a safe catch-up read occurs to capture text copied while the keyboard was closed, provided the item has not already been processed.

```
[Clipboard Changed Callback / Catch-up Read]
                      │
                      ▼
       ┌──────────────────────────────┐
       │ Step a: Enabled & Paused?    ├─► [Drop: DISABLED / PAUSED]
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step b: Own-Write Loop?      ├─► [Drop: OWN_WRITE]
       │ (ClipboardHelper hash check) │
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step c: In-memory Debounce?  ├─► [Drop: DEBOUNCED (< 1000ms)]
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step d: Blank / Non-Text?    ├─► [Drop: BLANK_OR_NON_TEXT]
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step e: System Sensitive?    ├─► [Drop: SYSTEM_SENSITIVE (if opt-out)]
       │ (ClipDescription flag)       │
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step f: Context Rules?       ├─► [Drop: PASSWORD_FIELD / INCOGNITO_FIELD]
       │ (Password / Incognito field) │
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step g: Content Sensitivity? ├─► [Drop: SENSITIVE_CONTENT (if DONT_SAVE)]
       │ (Cards, PAN, Aadhaar, etc.)  │   + EXCLUDED_APP checked against typing context
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step rules: RuleEngine       ├─► [Drop: RULE (if KEYBOARD + DontSave)]
       │ (RuleApplier + OtpExpiry)    │
       └──────────────┬───────────────┘
                      ▼
       ┌──────────────────────────────┐
       │ Step h: Repository Persist   │
       │ (saveClip, merge, bump,      │
       │  upgrade sensitive/folder/   │
       │  non-protected expiry)       │
       └──────────────────────────────┘
```

### 1.6 Invariants & Security Controls
1. **Plain Text Only:** `DefaultClipboardSource` strictly reads `item.text?.toString()`. It never calls `item.coerceToText()` or resolves content URIs, file descriptors, or remote providers.
2. **Ephemeral Memory State:** Last-processed hashes and timestamps reside in volatile memory and are never written to disk or Room tables.
3. **Output-Only Event Architecture:** `CaptureEvent` exposes only clip IDs or `SkipReason` enums. Plaintext strings and hashes are never emitted in events or logged to Logcat.
4. **Fail-Closed Resilience:** Any `SecurityException` or platform error fails closed silently without crashing the service or receiver.

---

## 2. Automatic Clipboard Clearing (`SecureClipboardClearer`)

Copying credentials to the system clipboard creates an exposure window where other apps or accessibility services could inspect them. ClipVault minimizes this exposure window by automatically clearing the system clipboard after a user-configured delay.

### 2.1 Trigger Points
- **Vault Detail Screen:** Copying passwords, usernames, or Wi-Fi keys schedules auto-clear.
- **Clipboard History:** Copying sensitive clips (`isSensitive = true`) schedules auto-clear when `applyToSensitiveClips == true`.
- **Immediate Clear on Vault Lock:** If `clearOnLock == true`, locking the vault immediately triggers clearing for any pending secret.

### 2.2 Delay Configuration
- Options: `OFF`, `15s`, `30s` (default), `60s`, `2m`.
- Configured under **Settings &rarr; Vault Security &rarr; Clipboard Safety**.

### 2.3 Safe Clear Invariants (Hash Verification)
- ClipVault computes SHA-256 of the copied secret (`writtenTextHash`).
- When the timer executes, ClipVault reads the current clipboard and verifies its SHA-256 hash.
- **Abort on Mismatch:** If the hash does not match, clearing is aborted (`ClearEvent.SkippedChanged`), preventing ClipVault from destroying text the user copied subsequently.

### 2.4 Android 10–15 Background Restrictions
- On Android 10+ (API 29+), background processes cannot read the clipboard (`readPrimaryClipText()` throws `SecurityException` or returns null).
- **Unreadable Clipboard Fallback:** When background restrictions prevent reading clipboard text directly, `DefaultSecureClipboardClearer` checks `clipboardHelper.isLastWrittenHash(expectedHash)`. If ClipVault was the last entity to write to the clipboard and matches the hash, it proceeds to call `clear()`. If another write occurred, it aborts.
- **API 28+ vs API 26–27:** API 28+ uses `ClipboardManager.clearPrimaryClip()`. API 26–27 falls back to writing an empty `ClipData.newPlainText("", "")` marked as an own-write to prevent capture loops.

### 2.5 Process Death Catch-Up
- Pending clears are persisted in `SecurityPreferencesDataStore` as `PendingClearRecord(deadlineEpochMs, writtenTextHash)`.
- Upon app launch, IME activation, or vault unlock, `catchUpPendingClear()` verifies whether the deadline expired while the app was dead and clears the clipboard immediately if valid.

---

## 3. Keyboard Privacy & Security Guarantees

ClipVault includes an optional custom Input Method Service (`com.clipvault.app.service.ClipKeyboardService`) to allow one-tap clipboard pasting and vault credential insertion without window switching.

### 3.1 Zero Network Access (100% Offline)
- `AndroidManifest.xml` does not declare `android.permission.INTERNET`.
- Linux kernel sandboxing guarantees the process cannot open TCP/UDP sockets, perform DNS queries, or connect to remote servers.

### 3.2 No Keystroke Logging or Buffering
- **Zero Keylogging:** ClipVault never records, logs, buffers, or analyzes keystrokes. Keystrokes commit directly to `InputConnection` on touch dispatch with no word buffers or history.
- **Strict Read Prevention:** The keyboard service never calls `getTextBeforeCursor`, `getTextAfterCursor`, `getSelectedText`, or any method of `InputConnection` that reads text out of the host application.
- **Output-Only:** The service exclusively issues write commands:
  - `commitText` (to type characters, paste a clip, or insert a space)
  - `deleteSurroundingText(1, 0)` / `KeyEvent.KEYCODE_DEL` (for Backspace)
  - `performEditorAction` / `KeyEvent.KEYCODE_ENTER` (for Enter / Done / Search)
- **Auto-Capitalization via Bitmask Flags Only:** Auto-capitalization queries only `InputConnection.getCursorCapsMode(reqModes)` to inspect integer bitmask flags (`CAP_MODE_CHARACTERS`, `CAP_MODE_WORDS`, `CAP_MODE_SENTENCES`). It never reads text.
- **Double-Space Period Privacy:** Double-space period replacement uses a volatile in-memory boolean flag `lastCommitWasSpace` and a timestamp. No character history is stored.

### 3.3 Password Field Suppression & Shoulder-Surfing Prevention
- **Automatic Detection:** Input fields flagged as password variations (`TYPE_TEXT_VARIATION_PASSWORD`, `WEB_PASSWORD`, `NUMBER_PASSWORD`, etc.) are detected via `InputTypeAnalyzer`.
- **No Clips Loaded:** In password fields, clip querying is suppressed at the ViewModel layer. No clips are loaded into Compose state or displayed on screen.
- **Key Preview Popups Disabled:** In password fields, key preview popup bubbles are strictly disabled to prevent shoulder-surfing and screen recording leaks.
- **Explicit Notice:** In CLIPS_ONLY mode, the panel renders a clear "Clipboard hidden in password fields" notice alongside system controls. In FULL typing mode, standard QWERTY typing keys are active with previews and clip history disabled.

### 3.4 Incognito Field Awareness
- When an editor specifies `IME_FLAG_NO_PERSONALIZED_LEARNING`, ClipVault flags the input context as incognito and surfaces an "Incognito field" badge.
- ClipVault never maintains personalized learning dictionaries, predictive models, or typing profiles.

### 3.5 Sensitive Item Masking
- Clips classified as sensitive (payment cards, credentials, government IDs) are masked on the keyboard panel (`•••• Sensitive`).
- Sensitive clips require deliberate double-tap confirmation ("Paste anyway") before committing to the editor.

### 3.6 Ephemeral Memory Lifecycle
- When the keyboard is hidden (`onFinishInputView`), all clip state in the keyboard view model is immediately cleared from UI memory.

### 3.7 Keyboard Vault Tab Privacy
- **Direct `InputActions.commitText`:** Credentials pasted via the keyboard Vault tab (`[Username]`, `[Password]`, or `[Code]`) commit directly to `InputConnection`. Credentials **never touch the system clipboard**, eliminating clipboard exposure windows.
- **Scoped Entry Types:** The keyboard surfaces only `LOGIN` and `WIFI` entries. High-risk types (`CARD`, `SECURE_NOTE`, `IDENTITY`) are excluded.
- **Password Field Rules:** In password fields, the Clips tab is hidden, but the Vault tab remains accessible so users can paste credentials and OTPs.
- **Ephemeral Decryption:** Decrypted payloads and ephemeral `TotpSecretHandle` objects are wiped immediately when an entry is collapsed, another entry is tapped, the vault locks, or the keyboard closes.
- **Idle Timer Interlock:** User interactions in the keyboard Vault tab call `LockManager.onUserInteraction()`, preventing the vault from locking mid-login.

### 3.8 Keyboard Tools Tab Privacy
- Surfaces at most the 5 most recent active, non-sensitive, non-expired clips with quick transforms (`UPPERCASE`, `lowercase`, `Title Case`, `Trim`, `Remove line breaks`, `Remove tracking parameters`, `Base64 encode`, `URL encode`).
- Quick transforms commit results via `InputActions.commitText` without reading editor content.
- Transformed output exceeding 10,000 characters cleanly disables the Paste button.
- Suppressed entirely in password fields and excluded apps.

---

## 4. Keyboard Layout Architecture & Contributor Guide

ClipVault features a pure Kotlin, data-driven keyboard layout engine decoupled from Android framework dependencies, making layout components testable on the JVM.

### 4.1 Core Data Models (`ui.keyboard.layout`)
- **`KeyboardLayout`:** Top-level definition of a language keyboard (`languageName`, `languageCode`, `lettersLayer`, `symbolsLayer1`, `symbolsLayer2`, optional `numberRow`, optional `phoneLayer`).
- **`KeyLayer`:** Vertically stacked list of `KeyRow` objects.
- **`KeyRow`:** Horizontally arranged list of `KeySpec` objects.
- **`KeySpec`:** Individual key definition (`label`, `output`, `weight`, `type`, `longPressAlternates`).
- **`KeyType`:** Enum categorizing key behavior (`CHARACTER`, `SHIFT`, `BACKSPACE`, `ENTER`, `SPACE`, `LAYER_SWITCH`, `LANGUAGE_SWITCH`, `ACTION`).

### 4.2 Multi-Layer Navigation Flow
- **LETTERS:** 4 standard rows (plus optional top number row).
- **SYMBOLS_1:** Digits `1234567890` on row 1, common punctuation (`- / : ; ( ) $ & @ "`) on row 2, symbols on row 3 with `=\<` toggle.
- **SYMBOLS_2:** Specialized punctuation (`[ ] { } # % ^ * + = _ \ | ~ < >`).
- **NUMERIC:** 4x4 layout (`1 2 3`, `4 5 6`, `7 8 9`, `* 0 #` with backspace and enter).

### 4.3 Field-Aware Dynamic Adaptations
- **Email fields (`isEmailField`):** Bottom row inserts a dedicated `@` key to the left of the spacebar.
- **URL/URI fields (`isUriField`):** Bottom row inserts `/` and `.com` action keys.
- **Password fields (`isPasswordField`):** Key preview popups are suppressed, and clip history is cleared from memory.
- **Phone fields (`isPhoneField`):** Numeric keypad is automatically activated.

### 4.4 Contributor Guide for Adding Language Layouts
1. **Create Layout Object:** Create a layout file in `com.clipvault.app.ui.keyboard.layout` (e.g. `SpanishQwertyLayout.kt`, `HindiInscriptLayout.kt`).
2. **Zero Android Imports:** All layout classes must remain 100% pure Kotlin.
3. **Add Unit Tests:** Validate row counts, key counts, alternate characters on vowels/accents, and dynamic field adaptations in `app/src/test`.

---

## 5. First-Run Onboarding Flow & Startup Lifecycle

ClipVault provides a 3-screen first-run onboarding sequence designed to explain offline privacy, guide users through enabling and selecting the keyboard, and provide alternative capture mechanisms if skipped.

### 5.1 User Journey & Screens
- **Screen 1 (Welcome):** Presents offline value propositions (zero internet permission, private clipboard history, fast search). Actions: "Get started" (advances to Screen 2) and "Skip setup" (navigates to Clips tab).
- **Screen 2 (Enable Keyboard):** Explains the Android 10+ clipboard restriction. Features a two-step checklist:
  - *Step 1 (Enable):* Opens `ACTION_INPUT_METHOD_SETTINGS` and detects completion via `KeyboardStatusChecker.isEnabled()`.
  - *Step 2 (Select):* Invokes `showInputMethodPicker()` and detects completion via `KeyboardStatusChecker.isSelected()`.
  - Honest warning note explains Android's standard warning dialog and clarifies ClipVault's lack of internet permission. "Not now" allows skipping.
- **Screen 3 (Try It / All Set):** If keyboard is active, shows a live test field and usage tip. If inactive, explains the 3 alternative capture paths (Share Sheet, Text Selection Toolbar, In-app Add Clip).

### 5.2 Startup Gating & Splash Architecture
1. **`androidx.core:core-splashscreen`:** Keeps system splash screen visible via `splashScreen.setKeepOnScreenCondition { mainViewModel.startDestination.value == null }`.
2. **Preference Resolution:** If `onboardingCompleted == false`, navigates to `NavDestination.Onboarding(isReplay = false)`. If `true`, navigates to `NavDestination.Clips`.
3. **Zero UI Flashing:** The navigation shell is not drawn until start destination is resolved.

### 5.3 Navigation & Back Stack Rules
- Pressing Back on Screen 1 exits the application.
- Completing or skipping onboarding purges the onboarding flow from the back stack (`popUpTo(NavDestination.Onboarding) { inclusive = true }`).
- Replay setup guide is accessible in **Settings &rarr; About &rarr; Replay setup guide** (`isReplay = true`).

### 5.4 Lifecycle & Polling Safety
- Polling is owned by `OnboardingViewModel` using `KeyboardStatusObserver` and active only while Page 1 is in `ON_RESUME`. On `ON_PAUSE` or page transition, polling terminates immediately.
- If an OEM fork fails to launch `ACTION_INPUT_METHOD_SETTINGS`, ClipVault gracefully falls back to `Settings.ACTION_SETTINGS`.

---

## 6. Vault Lock Framework & Session Lifecycle

The vault lock framework protects encrypted credentials, private keys, and sensitive notes stored in SQLCipher database v5.

### 6.1 Security Philosophy
1. **Volatile In-Memory Session:** Decrypted Vault Master Key (VMK) material exists only in memory inside an active `VaultSession`. Locking zeroizes the key buffer immediately via `SecretBytes.wipe()`.
2. **Monotonic Auto-Lock Clock:** Auto-lock elapsed time is measured exclusively with `SystemClock.elapsedRealtime()` (`TimeProvider.elapsedRealtime()`), making auto-lock immune to device wall-clock manipulation or NTP spoofing.
3. **No Credential Entry in IME:** The keyboard service is an output-only tool that observes `LockManager.state` reactively and never prompts for or accepts vault passphrases or biometric authentications.
4. **Display Security:** Vault screens enforce `WindowManager.LayoutParams.FLAG_SECURE` and API 33+ `setRecentsScreenshotEnabled(false)` to prevent screenshots, screen recordings, and recents thumbnail leakage.

### 6.2 Lock State Machine
- `SetupRequired`: Initial launch with no master key file. User acknowledges zero-recovery policy, sets passphrase (validated with strength meter), and optionally enrolls biometrics.
- `Locked`: Vault key file exists. Biometric prompt automatically offered once (if enrolled); fallback passphrase field throttles inputs with a cool-down timer after 3 consecutive failed attempts.
- `Unlocked`: `VaultSession` initialized in RAM. Active session resets idle timer on user touch interaction and expires when inactivity exceeds `autoLockTimeout`.

### 6.3 Auto-Lock Timeout Matrix

| Trigger | Condition | Behavior | Clock Mechanism |
| :--- | :--- | :--- | :--- |
| **App Backgrounded** | `autoLockTimeout == IMMEDIATE` | Locks immediately upon `ProcessLifecycleOwner.onStop()`. | Monotonic `elapsedRealtime()` |
| **App Backgrounded** | `autoLockTimeout > 0` | On `onStart()`, calculates `elapsed = now - backgroundTimestamp`. Locks if `elapsed >= durationMillis`. | Monotonic `elapsedRealtime()` |
| **Screen Off** | `lockOnScreenOff == true` | Locks immediately upon receiving `Intent.ACTION_SCREEN_OFF`. | BroadcastReceiver |
| **Idle Inactivity** | Vault screen visible & `autoLockTimeout > 0` | Coroutine delay triggers `lock()`. Reset on touch/pointer event. | Coroutine timer (`delay`) |
| **Explicit Lock** | User taps "Lock Vault Now" | Immediately closes `VaultSession` and transitions to `Locked`. | Synchronous |

### 6.4 Biometric Authentication & Invalidation
- Requires `BiometricManager.Authenticators.BIOMETRIC_STRONG` with a `CryptoObject` backed by `AndroidKeyStore`.
- If the user enrolls a new biometric on their device, AndroidKeyStore invalidates the auth-bound key. `DefaultBiometricAuthenticator` catches `KeyPermanentlyInvalidatedException` and surfaces `BiometricResult.KeyInvalidated`, directing the user to unlock using their master passphrase to re-enable biometric access.

### 6.5 Open Screens & Draft Handling on Vault Lock
When the vault locks:
1. **Immediate Backstack Pop:** Active vault secondary screens (`VaultEntryDetail`, `VaultEntryEdit`, `VaultTrash`) observe `LockState.Locked` and trigger `popUpTo(NavDestination.Vault, inclusive = false)`.
2. **Volatile Memory Wiping:** ViewModels immediately clear decrypted models, cancel reveal timers, and discard uncommitted form fields.
3. **Intentional Draft Loss:** Form drafts are strictly transient in-memory state and are never written to `SavedStateHandle` or Android bundles. When the vault locks or the process dies, unsaved drafts are wiped by design to prevent unencrypted secret leakage on disk.
4. **Post-Unlock Landing:** After unlocking, `VaultRoute` renders `VaultListScreen`, ensuring the user returns to a clean, authenticated entry point.
