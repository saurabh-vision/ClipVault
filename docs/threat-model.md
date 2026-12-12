# ClipVault Threat Model

This document outlines the security boundaries, asset valuations, attacker profiles, threat vectors, and explicitly non-defended scenarios for ClipVault.

---

## 1. Assets to Protect

1. **Vault Master Key (VMK):** Unlocks all high-security vault credentials, notes, passwords, and sensitive clipboard captures.
2. **Database Key:** Protects the SQLite database at rest from cold storage extraction.
3. **User Plaintext Clipboard & Vault Contents:** Passwords, tokens, personal notes, credit card numbers, and 2FA seed codes.
4. **User Passphrase:** Master secret used to derive the Key Encryption Key.

---

## 2. Attacker Profiles & Capabilities

### Profile A: Lost / Stolen Device (Screen Locked, Unrooted)
- **Capability:** Physical possession of the device. Device screen is locked with PIN/biometrics. USB debugging disabled or unauthorized. Attacker cannot execute code in the context of the Android OS without unlocking.
- **Goal:** Extract clipboard history or vault contents via physical inspection, cold-boot attacks, or hardware extraction of flash memory.
- **Defense:**
  - Database is encrypted at rest using SQLCipher with a 256-bit AES-GCM wrapped key.
  - Keystore keys are protected by hardware TEE / StrongBox with user authentication flags.
  - Device disk encryption (FBE - File-Based Encryption) protects credentials under CE (Credential Encrypted) storage.
  - Vault Master Key is protected with PBKDF2-HMAC-SHA256 (600,000 iterations) and AES-256-GCM.

### Profile B: Unprivileged Rogue App / Malware on Device
- **Capability:** Third-party application installed on the same device without root privileges or special accessibility permissions.
- **Goal:** Read ClipVault's database, intercept clipboard changes, or access cryptographic keys.
- **Defense:**
  - Android application sandbox isolates ClipVault's private storage (`/data/data/com.saurabhvision.clipvault/`).
  - Sensitive key files are stored in `noBackupFilesDir`, preventing automatic cloud or local backup extraction via Android Backup Service.
  - No network permissions: ClipVault requests **no network permissions** (`android.permission.INTERNET` is absent), preventing exfiltration even if unauthorized reading were possible.
  - Clipboard monitoring is restricted to active keyboard sessions or explicit user actions (Share Sheet / Process Text), avoiding persistent background accessibility scraping.

### Profile C: ADB Data Extraction / Forensic Tooling (Device Unlocked)
- **Capability:** Attacker has USB access to an unlocked device or can execute `adb backup` or examine filesystem backups.
- **Goal:** Pull application private files using ADB or standard backup mechanisms.
- **Defense:**
  - `android:allowBackup="false"` is set in `AndroidManifest.xml`.
  - All critical keys (`clipvault_db_key.bin`, `clipvault_vault_key.bin`) reside in `noBackupFilesDir`.
  - Even if raw files are pulled, the DB key is wrapped with an AndroidKeyStore hardware-bound key that cannot be exported off-device.
  - The Vault Master Key is doubly protected by a strong passphrase KEK.

### Profile D: Compromised / Rooted Device
- **Capability:** Root access (Magisk, KernelSU) allowing arbitrary code injection, memory scraping, Frida hooking, or kernel manipulation.
- **Goal:** Extract plaintext keys from RAM, hook cryptographic functions, or bypass authentication checks.
- **Defense:**
  - In-memory keys are held in `SecretBytes` and zeroed out immediately upon session lock (`Arrays.fill(bytes, 0.toByte())`).
  - Passphrases are stored in `CharArray` and wiped after key derivation.
  - **Limitation:** As outlined in Section 3, a persistent root attacker with active memory inspection during an unlocked session cannot be completely defended against by any client application.

---

## 3. Explicit Non-Goals & Undefended Scenarios

ClipVault acknowledges fundamental Android security boundaries:

1. **Active Root Compromise During Unlocked Session:**
   If a device is actively compromised with root or kernel-level malware while the user has unlocked their vault, the attacker can hook memory allocations or inspect RAM directly to extract keys or decrypted records.
2. **Compromised Operating System / Malicious ROMs:**
   If the Android OS itself or underlying TEE firmware is backdoored, hardware keystore guarantees are nullified.
3. **Shoulder Surfing / Physical Screen Observation:**
   Visual observation of the device while unlocked is outside cryptographic scope.
4. **Keyloggers in Compromised Third-Party Keyboards:**
   If the user enters their master passphrase using an untrusted third-party IME (rather than ClipVault or the trusted system keyboard), the third-party IME could capture the passphrase.
5. **Forgotten Master Passphrase:**
   ClipVault does not operate recovery backdoors. If the user forgets their passphrase and biometrics are unavailable, data cannot be recovered.

---

## 4. Database Encryption Protections & Boundaries (SQLCipher)

### 4.1 What DB Encryption Defends Against
1. **Cold File Extraction:** If a powered-off, locked, or unrooted device has its physical flash memory imaged or pulled, the database file (`clipvault.db`) contains exclusively AES-256 ciphertext.
2. **Forensic Dumps without Hardware Keystore Access:** Without the device-bound private key sealed in the hardware TEE / StrongBox, extracting the database files yields no readable text or indices.
3. **Backup Extraction:** Combined with `android:allowBackup="false"` and `noBackupFilesDir` for the wrapped key blob, prevents automated backup scraping.

### 4.2 What DB Encryption Does NOT Defend Against
1. **Malware Running as ClipVault:** If malicious code executes with ClipVault's UID, it can request the hardware Keystore to unwrap the DB key.
2. **Rooted Device with Unlocked Phone:** A root user can attach a debugger, inspect process memory, or hook the SQLCipher library to read decrypted pages in RAM.
3. **Device-Bound Key Scope:** The database key is device-bound rather than user-passphrase bound; it unlocks transparently on app launch so that the IME keyboard service can capture clipboard data in the background without user interaction.
4. **Active Runtime Inspection:** While the database is open and active, plaintext clip contents exist temporarily in application memory and database caches.

### 4.3 Database Lifecycle on Vault Lock
- **Clips Database Stays Open After Vault Lock:** The SQLCipher database connection stays open after vault lock. This is required by design so that the background keyboard service (IME) can capture clips and store clipboard history without interrupting the user or requiring vault unlock.
- **Lock Boundary:** Only vault payloads (which are encrypted with the Vault Master Key, VMK) and active decrypted in-memory holders (e.g. `PendingSaveHolder`, `ScanHandoffHolder`, `VaultDetailViewModel` state) are locked and purged upon vault lock. The underlying encrypted database connection remains open for ongoing clip operations.

---

## 5. Security Hygiene & Defense-in-Depth Summary

| Vector | Mitigation Strategy | Implementation |
| :--- | :--- | :--- |
| **Network Exfiltration** | Zero network permissions in manifest | `android.permission.INTERNET` completely absent |
| **Ciphertext Tampering** | Authenticated encryption with 128-bit tag | AES-256-GCM (`CryptoEnvelope`) |
| **Nonce Reuse** | Fresh 12-byte cryptographically secure random nonce | `SecureRandom` per encryption |
| **Key Extraction** | Hardware-backed keystore encapsulation | StrongBox with TEE fallback |
| **Brute-Force Passphrase** | High iteration count + exponential UI throttle | PBKDF2 (600,000 iter) + `PassphraseAttemptLimiter` |
| **Memory Dump Inspection** | Immediate zeroing of sensitive buffers | `SecretBytes.wipe()`, `CharArray.wipe()` |
| **Cold Storage Leak** | Transparent SQLite encryption | SQLCipher via hardware-wrapped DB key |
| **Cloud Backup Leak** | Explicit exclusion from Android backups | `allowBackup="false"`, `noBackupFilesDir` |
| **Screen Capture / Recents Leak** | Screen protection flags + API 33+ recents blanking | `FLAG_SECURE`, `setRecentsScreenshotEnabled(false)` |
| **Inactivity / Session Hijack** | Monotonic background auto-lock & idle timers | `LockManager` with `TimeProvider.elapsedRealtime()` |
| **Shared-process IME Compromise** | Passive, read-only IME credential separation | Keyboard service never asks for or stores vault credentials |

---

## 6. Vault Lock Framework Protections & Boundaries

### 6.1 Screen Capture Protection (`FLAG_SECURE`)
- **What it defends against:**
  - Prevents non-root third-party applications from recording the screen via `MediaProjection` or accessibility APIs while vault screens are active.
  - Prevents the Android system recents manager from capturing and storing cached screenshots of vault content in recent tasks (further enforced by Android 13+ `setRecentsScreenshotEnabled(false)`).
  - Blocks accidental user screenshots that could expose credentials to gallery apps.
- **What it does NOT defend against:**
  - Physical photography of the device screen with external cameras.
  - Hardware display output capture (e.g. unencrypted HDMI display capture if HDCP is not enforced).
  - Kernel-level frame buffer capture on rooted devices.

### 6.2 Auto-Lock Timing Boundaries
- **Monotonic Clock Isolation:**
  - Auto-lock timeouts are calculated using `TimeProvider.elapsedRealtime()`. Because monotonic time only advances forward and cannot be manipulated by manual clock updates, users or attackers cannot manipulate device dates/times to bypass lock timeouts.
- **Boundary Limitations:**
  - Process destruction: If the operating system kills the application process while backgrounded, all in-memory keys are automatically destroyed (fail-secure).

### 6.3 Shared-Process IME Separation
- The `ClipKeyboardService` runs in the same Linux UID and process as the ClipVault application.
- **Architectural Mitigation:**
  - The IME component never requests, holds, or proxies vault passphrases or biometric authentications.
  - While on the keyboard's Vault tab, the user is presented exclusively with a prompt to "Open ClipVault", redirecting authentication strictly to the secure Activity surface.




---

## 7. Plaintext Metadata Storage & Threat Boundaries (v3)

### 7.1 Title & Subtitle Threat Model
- **Storage State:** `title` and `subtitle` columns in `vault_entries` are stored as unencrypted text fields inside the SQLCipher database.
- **Threat Boundary:**
  - Because the database file itself is encrypted at rest with the hardware-backed DB key, offline attackers without physical extraction of the Keystore DB key cannot read titles or subtitles from disk.
  - However, malware executing with the application's UID or anyone possessing the DB key can read titles and subtitles directly from SQLite without authenticating against the Vault Master Key (VMK).
  - Payloads (`payloadBlob`) strictly require the VMK, derived from the user's master passphrase or auth-bound biometric prompt.
  - **Mitigation & User Advice:**
    - Subtitles contain exclusively low-sensitivity, non-reversible masked hints (e.g., `•••• 1234`, `u***@example.com`).
    - Users are instructed not to place sensitive credentials or passwords inside entry titles.
    - When the vault is locked, the repository suppresses all summary and title queries, preventing on-screen presentation of titles or metadata.

### 7.3 Folder Metadata & Privacy Boundaries
- **Storage State:** `folders` table columns (`name`, `iconKey`, `colorHex`, `displayOrder`) are stored within the SQLCipher database under the device-bound DB key.
- **Vault Folder Privacy:**
  - Folders with `scope = VAULT` organize credentials and secrets.
  - While the database key opens at app launch, the application enforces cryptographic and architectural privacy: when the vault is locked (`LockState.Locked` or `LockState.SetupRequired`), `FolderRepository.observeFolders(FolderScope.VAULT)` and `observeFoldersWithCounts(FolderScope.VAULT)` emit empty lists.
  - Vault folder names, badge counts, and associated entry associations are strictly suppressed from UI layers, notifications, and keyboard panels whenever the vault is not unlocked.
  - Folder names and color labels are never logged or exported alongside plaintext credentials or clip content.
  - Deleting a folder is non-destructive: all items inside the folder have their `folderId` atomically reset to `null` ("No folder"). Items are never purged as a side-effect of folder deletion.

### 7.4 In-Memory Draft Volatility and State Bundle Protection
- **Threat:** Android OS state serialization (`SavedStateHandle`, `rememberSaveable`, `onSaveInstanceState`) writes process state to disk when an application is backgrounded or killed. Storing uncommitted passwords, CVVs, or cryptographic secrets in state bundles would leak plaintext secrets onto flash storage.
- **Mitigation:**
  - Form drafts are held strictly in volatile JVM memory within `VaultEditViewModel`.
  - `SavedStateHandle` only stores primitive non-secret navigation IDs (`id`, `type`).
  - Unsaved drafts are discarded by design upon process death, auto-lock timeout, or screen off.
  - Titles are accompanied by an on-screen hint reminding users that titles appear unmasked in the vault list.

---

## 8. Clipboard Exposure Window & Mitigation Architecture

### 8.1 The Threat: Clipboard as a Shared Medium
The Android system clipboard is a shared system resource:
- **Foreground App Access (All Android Versions)**: Any application currently holding window focus can read primary clipboard text.
- **Background App Access (Android 9 and below)**: On older Android versions, any background app with `android.permission.RECEIVE_BOOT_COMPLETED` or background services could poll and read clipboard contents silently.
- **Accessibility & Notification Scrapers**: Malicious accessibility services can intercept clipboard paste operations.

When users copy secrets (master passwords, login credentials, Wi-Fi keys) to the clipboard from the vault or clipboard history, the secret remains readable until overwritten or cleared.

### 8.2 Mitigation 1: Automatic Clipboard Clearing (`SecureClipboardClearer`)
ClipVault mitigates the clipboard exposure window via timed and event-driven auto-clearing:
1. **Configurable Timer**: Secrets are cleared after a user-selected delay (`OFF`, `15s`, `30s` (default), `60s`, `2m`).
2. **Immediate Lock Wipe**: When `clearOnLock == true`, locking the vault immediately triggers clearing of any pending secret.
3. **Collision Protection (Hash Invariant)**: ClipVault verifies that the SHA-256 of the clipboard text matches the secret before wiping, ensuring newer text copied by the user in another application is never accidentally destroyed.
4. **Platform Limitations & Fallback Heuristic**:
   - On Android 10+ (API 29+), background apps cannot inspect clipboard text. If `readPrimaryClipText()` is rejected by the OS, ClipVault inspects `clipboardHelper.isLastWrittenHash(expectedHash)` to safely clear only if ClipVault was the last writer.
   - If the device is killed by the OS, pending clear deadlines are saved to DataStore and executed immediately upon next app launch or IME session.

### 8.3 Mitigation 2 (Recommended): Keyboard Direct Commit
The most secure method of credential input is bypassing the clipboard entirely:
- **Mechanism**: The ClipVault Keyboard Vault tab directly inputs credentials into target text fields using `InputConnection.commitText()`.
- **Zero Exposure**: Because the text is sent directly to the active editor as keyboard input events, the credential **never enters the system clipboard**, nullifying clipboard scrapers and leaving zero trace in clipboard history.
- Users are advised to prefer the Keyboard Vault tab over manual clipboard copy for sensitive credentials.

---

## 9. Cryptographic Password & Passphrase Generator Threat Model

### 9.1 Potential Threats & Mitigations

#### Threat 1: RNG Predictability & Modulo Skew
- **Risk:** Weak pseudorandom generators or modulo bias can skew output distributions, severely reducing effective keyspace and rendering generated secrets susceptible to dictionary attacks.
- **Mitigation:**
  - `java.security.SecureRandom` backed by OS-level kernel CSPRNG (`/dev/urandom` / `getrandom(2)`).
  - JDK rejection sampling eliminates modulo bias across non-power-of-two pools.
  - Uniform Fisher-Yates positional shuffle prevents character-type placement predictability.

#### Threat 2: Secret Residue in Persistent Storage or Process Dumps
- **Risk:** Passwords retained in persistent preferences or surviving in memory post-use can be harvested in heap dumps or physical extractions.
- **Mitigation:**
  - Generated secrets exist exclusively as `CharArray` inside `GeneratedSecret` and are cleared (`wipe()`) immediately upon screen dismissal, regeneration, or selection.
  - DataStore retains only generation configurations (length, character classes, word count); generated text is NEVER persisted.
  - Not retained in `SavedStateHandle`.

#### Threat 3: Unintended Clipboard Interception
- **Risk:** Automatically copying generated secrets to the system clipboard exposes them to foreground scrapers.
- **Mitigation:**
  - In-form generation (`GeneratorSheet` in Vault Edit & Setup) inserts credentials directly into field state without touching the system clipboard.
  - Manual copy from `GeneratorScreen` triggers `SecureClipboardClearer` with user-configured clear deadlines.

---

### 11. Vault Health & Security Check (Prompt 23)

#### Threat 1: Credential Exposure during In-Memory Health Scan
- **Risk:** Scanning the entire vault decrypts passwords into memory, potentially increasing the attack surface for heap-inspection or lingering credential objects.
- **Mitigation:**
  - Scanning is strictly prohibited while the vault is locked.
  - Candidate records are batched (25 entries per batch) and wiped immediately with `candidates.clear()` upon scan completion, cancellation, or lock state change.
  - Lock listener on `DefaultHealthScanner` resets `latestReport` to null whenever the vault locks.
  - `HealthReport` and `HealthIssue` store only structural metadata (`groupSize`, `ageDays`, `isApproximateAge`, `insecureUrl`, `otherEntryTitles`). Decrypted passwords and plaintext fragments are NEVER stored or logged.

#### Threat 2: Plaintext Cross-Entry Password Comparison
- **Risk:** Grouping passwords by plaintext string creates lingering copies and comparison graphs in memory.
- **Mitigation:**
  - Password reuse detection generates a fresh, ephemeral 32-byte `HmacSHA256` key using `SecureRandom`.
  - Passwords are keyed by HMAC digest without retaining plaintext grouping maps.
  - The ephemeral HMAC key and raw byte arrays are zeroized (`Arrays.fill(..., 0.toByte())`) immediately after reuse grouping finishes.

#### Threat 3: False Sense of Breach Security
- **Risk:** Users may assume an offline health score guarantees their passwords were never leaked in public breaches (e.g. HaveIBeenPwned).
- **Mitigation:**
  - Prominent in-app disclosure: "This check works offline. It cannot tell whether a password appeared in a public data breach."
  - ClipVault strictly preserves its 100% offline commitment without network permissions (`android.permission.INTERNET` is omitted).

---

### 12. Encrypted Backup & Restore (Prompt 24)

#### Threat 1: Offline Attacker with Stolen Backup File
- **Risk:** The user stores their `.cvbak` file on external storage, USB, or cloud drives where an attacker can access the file bytes.
- **Mitigation:**
  - Standard AES-256-GCM encryption with keys derived using PBKDF2-HMAC-SHA256 at 600,000 iterations.
  - Salt is 16 cryptorandom bytes generated per file; precomputed rainbow tables are infeasible.
  - Live `StrengthMeter` and mandatory acknowledgment enforce that weak passphrases are discouraged.
  - The backup passphrase is never stored on disk, never placed in `SavedStateHandle`, and its in-memory character arrays are wiped (`Arrays.fill(..., '\u0000')`) immediately after key derivation.

#### Threat 2: Hostile File Injection & Decompression Bombs
- **Risk:** An attacker provides a maliciously crafted, corrupted, or zip-bomb backup file to cause denial of service or code execution.
- **Mitigation:**
  - File size capped at 500 MiB; minimum size checked (44 bytes).
  - Decompressed size strictly monitored during streaming and aborted if exceeding 256 MiB (`TOO_LARGE`).
  - Record count capped at 100,000; record line length capped at 10 MiB.
  - Strict UTF-8 decoding rejects malformed byte streams.
  - Unknown fields and record types are ignored for forward compatibility without throwing unhandled exceptions.

#### Threat 3: Truncation, Swapping, and Partial Restore
- **Risk:** An attacker truncates a backup file or modifies records to cause a half-restored corrupted database.
- **Mitigation:**
  - Every chunk binds the 44-byte header, sequential 64-bit chunk counter, and `isFinal` flag in AAD.
  - The final chunk carries `isFinal = 1` and EOF verification prevents appended garbage.
  - Two-pass architecture: Pass 1 stream-validates every chunk, tag, manifest, and end marker before touching the database.
  - Pass 2 runs inside a single database transaction (`db.withTransaction`). Any mid-restore failure or lock state change rolls back all database modifications completely.

---

### 13. Reusable Text Templates (Prompt 25)

#### Threat 1: Template Injection & Recursive Expansion
- **Risk:** User-supplied variable values or clipboard data containing template syntax (e.g. `{Cursor}`, `{Date}`) trigger secondary evaluation or infinite recursion.
- **Mitigation:**
  - Non-recursive substitution: replacement values are appended directly to the output buffer without re-scanning or recursive evaluation.

#### Threat 2: Memory Exhaustion via Malformed or Unbounded Template Files
- **Risk:** Importing hostile JSON files with millions of entries or enormous bodies exhausts device heap.
- **Mitigation:**
  - File size limit: JSON transfer files are strictly capped at 2 MiB.
  - Template limits: Max 500 templates, max 20,000 characters body length, max 100 characters title, max 20 variables per template.
  - Scanner safety: Parser uses single-pass bounds-checked scanning and never throws unhandled exceptions on malformed syntax.

#### Threat 3: Password Field Leakage via Keyboard
- **Risk:** User inadvertently pastes sensitive canned templates or snippets into password fields.
- **Mitigation:**
  - Keyboard template panel is automatically disabled and displays a security banner whenever the editor reports `isPasswordField == true`.

#### Threat 4: Persistence of Filled Variables
- **Risk:** Sensitive values entered into variable prompt dialogs are logged or cached in local storage.
- **Mitigation:**
  - Ephemeral variables: values entered into the Use sheet exist solely in in-memory Compose state and are never written to Room, DataStore, or system logs.

---

### 14. Clip Rules, Auto-Expiry & Excluded Apps (Prompt 27)

#### Threat 1: Regular-Expression Denial of Service (ReDoS) in User Rules
- **Risk:** User-supplied or imported complex regex patterns freeze the keyboard capture pipeline on large clipboard strings.
- **Mitigation:**
  - User regular expressions are strictly unsupported. Text matching offers only literal `Contains` / `StartsWith` (`1..100` chars) and bounded evaluation analyzing at most the first 10,000 characters.

#### Threat 2: Over-Broad Package Visibility (`QUERY_ALL_PACKAGES`) & Misleading Attribution
- **Risk:** Querying all installed packages raises Play/privacy scrutiny, and UI wording implying "ignore copies from App X" misleads users when Android never identifies copy-source apps.
- **Mitigation:**
  - Zero new permissions: the manifest uses only a `<queries>` intent declaration for `MAIN`/`LAUNCHER` apps (no `QUERY_ALL_PACKAGES`, no `INTERNET`).
  - Excluded Apps explicitly operate by keyboard typing context (`EditorInfo.packageName` while ClipVault Keyboard is open), documented across the UI, `docs/privacy-and-behavior.md`, and `docs/features.md`. `sourcePackage` remains strictly `null`.

#### Threat 3: Persistence of Sensitive Samples in Rule Dry-Run Testing
- **Risk:** Sample clipboard snippets pasted into the "Test rules" panel remain saved in DataStore, `SavedStateHandle`, or Room.
- **Mitigation:**
  - `testSampleText` is kept solely in a volatile `MutableStateFlow` in `RulesViewModel` and cleared both on screen disposal and in `ViewModel.onCleared()`.

#### Threat 4: Corrupted Rules JSON Causing Silent Security Bypass
- **Risk:** Deserialization failure on rules JSON silently resets or drops user-configured `DontSave` / `MarkSensitive` rules, or crashes startup capture.
- **Mitigation:**
  - Bounded tolerant JSON decoding (64 KiB cap, 20-rule limit) preserves unparseable raw JSON intact on disk and surfaces `rulesParseError = true` with an explicit user confirmation dialog before resetting rules.

---

### 15. Smart Actions, Offline Text Tools & Link Safety (Prompt 28)

#### Threat 1: Dangerous URI Schemes & Lookalike Phishing URLs
- **Risk:** Malicious clipboard text containing `javascript:`, `intent:`, `file:`, `content:`, `data:` URIs or IDN homograph/userinfo URLs (`https://google.com@evil.example`, `xn--` punycode, Cyrillic/Latin mixed scripts) tricks the user or Android intent resolver when tapped.
- **Mitigation:**
  - `UrlTools.normalizeForOpen` permits **only** `http://` and `https://` URLs (defaulting safe `www.` / bare domains to `https://`) and rejects unsafe/unknown schemes (`RejectionReason.UNSUPPORTED_SCHEME`).
  - `UrlTools.assessUrl` performs strictly local heuristic checks (`PUNYCODE_HOST`, `MIXED_SCRIPT_HOST`, `USERINFO_IN_URL`, `IP_HOST`, `NON_STANDARD_PORT`) via `Character.UnicodeScript` and `java.net.IDN` without remote lookups, surfacing a confirmation dialog (`LookalikeLinkDialog`) when enabled (`warnLookalikeLinks`, default `true`).

#### Threat 2: Accidental UPI Transfers or Phone Calls
- **Risk:** Tapping a UPI ID or phone number immediately initiates a charge or `ACTION_CALL`, or injects a default payment amount.
- **Mitigation:**
  - Phone actions use `Intent.ACTION_DIAL` exclusively (never `ACTION_CALL`).
  - UPI actions always parse `pa`, `pn`, `am`, and `cu` cleanly, reject `upi://` links missing `pa`, **never pre-fill an amount**, display `UpiConfirmDialog` for explicit user approval, and dispatch via `Intent.createChooser`.

#### Threat 3: Hostile Tool Inputs & JSON Recursion Exhaustion
- **Risk:** Enormous clipboard blobs, malformed percent/Base64 byte streams, or deeply nested `[[[...` JSON crash the UI thread or cause stack overflow / mojibake.
- **Mitigation:**
  - `ToolsEngine` enforces `100,000`-char input, `200,000`-char output, and a `64`-level nesting limit (`ToolError.TOO_DEEP`) directly inside the streaming RFC 8259 JSON parser, and offloads inputs `>= 50,000` chars onto `@DefaultDispatcher` via cancellable suspend wrappers.
  - Base64 and RFC 3986 percent decoders validate UTF-8 strictly with `CodingErrorAction.REPORT` (`INVALID_UTF8`), refusing silent replacement characters (`U+FFFD`).

#### Threat 4: Sensitive Clip Leakage & Tools Scratchpad Persistence
- **Risk:** Sensitive clips leak into quick actions, bulk merges, or keyboard transforms; text pasted into standalone Text Tools persists on disk or in instance state.
- **Mitigation:**
  - Sensitive and trashed clips return zero smart actions, omit overflow **More actions…** / **Text tools…**, are skipped in `MergeUtils` and **Copy all**, and are excluded from the keyboard **Tools** tab.
  - Standalone `ToolsViewModel` stores buffers purely in RAM (`MutableStateFlow`) without `SavedStateHandle`, `rememberSaveable`, Room, or automatic clipboard reads, wiping buffers on screen dispose and `onCleared()`.

#### Threat 5: Package Enumeration via Unverified Intents
- **Risk:** Querying target apps via `resolveActivity()` or `queryIntentActivities()` expands `<queries>` surface in `AndroidManifest.xml`.
- **Mitigation:**
  - Zero new permissions and zero new `<queries>` added (`android.permission.INTERNET` remains omitted). `DefaultSmartActionLauncher` dispatches directly inside `try/catch (ActivityNotFoundException | SecurityException)`. Tracking links support verified UPS (`1Z...`) only and drop unverified carrier formats.

---

### Offline TOTP Authenticator (Prompt 29)

#### Threat 1: Plaintext Secret Retention in Memory, Saved State, or Logs
- **Risk:** TOTP seeds (`totpSecret`), `otpauth://` URIs, or raw decoded HMAC keys leak through `SavedStateHandle` process-death bundles, long-lived strings, `toString()`, or Logcat.
- **Mitigation:**
  - Decoded key material is held in `TotpSecretHandle` backed by wipeable `SecretBytes` (`ByteArray` zero-filled on `.close()`), never retained as plaintext keys outside active `VaultSession` scope.
  - `TotpSecretHandle.close()` is wired into keyboard collapse/hide/lock/`onCleared()`, `AuthenticatorViewModel` lock/refresh/`onCleared()`, and `VaultDetailViewModel` lock/`onCleared()`.
  - Edit form TOTP drafts and pasted `otpauth://` strings stay purely in `MutableStateFlow` RAM (zero `SavedStateHandle` or `rememberSaveable` storage) and wipe on vault lock.
  - `LoginPayload.toString()` and `ParsedOtpAuth.toString()` redact `totpSecret`, `normalizedSecret`, and TOTP configuration secrets.

#### Threat 2: Hostile or Malformed `otpauth://` URI Parsing (Parser DoS & Confusion)
- **Risk:** Crafted `otpauth://` links in the clipboard or pasted manually trigger unbounded allocations, regex backtracking, recursive crashes, duplicate `secret=` confusion, or wrong `+`-to-space decoding.
- **Mitigation:**
  - `OtpAuthUri.parse()` enforces a `2,048`-char cap (`MAX_OTPAUTH_URI_LENGTH`), a `20`-query-param cap (`MAX_OTPAUTH_QUERY_PARAMS`), non-recursive iterative percent decoding preserving literal `+` characters, strict rejection of duplicate `secret` parameters, strict separation between `otpauth://hotp/` (`NOT_SUPPORTED_HOTP`) and `otpauth-migration://` (`NOT_SUPPORTED_YET`), and safe bounds checking for algorithm (`SHA1`/`SHA256`/`SHA512`), digits (`6`–`8`), and period (`15`/`30`/`60`).
  - `DefaultClipClassifier` classifies `otpauth://` and `otpauth-migration://` (case-insensitive, standalone or leading token) with `SensitivityHint.POSSIBLE_SECRET`, preventing untagged credential links in general clipboard capture.

#### Threat 3: Clipboard Exposure, Screenshot Capture, and Clock Drift
- **Risk:** Copied OTP codes remain on the system clipboard longer than needed; Authenticator screen is captured by screenshots/Recents; device clock drift produces invalid codes without user awareness.
- **Mitigation:**
  - Copying any TOTP code enforces `capTotpClearDelay(delay)`: any configured auto-clear delay > 2 minutes (`ClearDelay.MIN_2`) is capped to 2 minutes before scheduling `SecureClipboardClearer`, while `ClearDelay.OFF` remains opt-out.
  - `AuthenticatorScreen` applies `WindowSecurityEffect()` (`FLAG_SECURE`) and never renders export `otpauth://` URIs or QR codes.
  - `DefaultAutoTimeChecker` inspects local `Settings.Global.AUTO_TIME` offline (no network, NTP, or `INTERNET` permission added) and surfaces a dismissible warning banner when automatic network time is disabled.

---

### Offline Vault & 2FA Import Threats (Prompt 30)

#### Threat 1: Hostile or Pathological Export Files (XXE, Billion-Laughs, Zip/JSON/CSV Bombs)
- **Risk:** Untrusted `.xml`, `.json`, `.csv`, or `otpauth-migration://` inputs trigger XXE external resource fetches, entity expansion DoS, stack-overflow recursion, integer-overflow allocations, or out-of-memory crashes.
- **Mitigation:**
  - `BoundedCountingInputStream` enforces a hard `20 MiB` byte limit on every stream before buffering; `CsvParser` caps rows (`5,000`), columns (`100`), and per-field UTF-8 bytes (`64 KiB`) with strict `CodingErrorAction.REPORT`.
  - `BitwardenJsonParser` performs an O(N) iterative bracket depth pre-check (`MAX_JSON_DEPTH = 32`) prior to deserialization.
  - `KeePassXmlParser` iterates via `XmlPullParser.nextToken()`, explicitly disables `FEATURE_PROCESS_DOCDECL`, aborts immediately on any `DOCDECL` token or custom non-predefined `ENTITY_REF` (blocking XXE & billion-laughs), ignores `<History>`/`<Binary>`, and caps XML depth at `32`.
  - `GoogleMigrationParser` uses bounded pure-Kotlin Base64 + iterative protobuf wire reading with strict slice bounds and `64 KiB` URI caps.

#### Threat 2: Plaintext Secret Leakage Across Process Boundaries, Logs, Preferences, or Clipboard
- **Risk:** Passwords, CSV rows, TOTP seeds, or SAF URIs leak through DataStore, `SavedStateHandle`, exception messages, `toString()`, accessibility semantics, or accidental clipboard writes.
- **Mitigation:**
  - `ImportPreferencesDataStore` persists ONLY three safe UI toggles (`duplicatesPolicy`, `createFolders`, `includeRecycleBin`) — zero URIs, filenames, timestamps, counts, or mappings.
  - `ImportViewModel` persists only a boolean sentinel (`import_had_active_session`) in `SavedStateHandle` to surface a clean reset notice after process death while wiping all secrets, URIs, CSV tables, and sessions on completion, cancel, back, error, cleared, or vault lock.
  - `ImportCandidate.toString()`, `ImportSession.toString()`, `ImportPreview`, `ImportResultSummary`, and `ImportUiState.toString()` redact all credentials.
  - Password columns in the Generic CSV mapper display only `••••••••`; `ImportRoute` enforces `WindowSecurityEffect` (`FLAG_SECURE`), clears `migrationTextInput` immediately after parsing, and reads clipboard ONLY when the user explicitly taps `"Paste from clipboard"`. Imports never call `ClipboardHelper.copy` or insert `ClipEntity` rows.

#### Threat 3: Partial Writes, Duplicate Blindness, and Existing 2FA Overwrite
- **Risk:** Interrupted imports leave partial vault state, plain dedupe compares store long-lived cleartext dictionaries, or Google Authenticator import overwrites an existing entry's active TOTP secret.
- **Mitigation:**
  - Pass 2 executes inside one atomic `Room.withTransaction` (`TransactionRunner.inTransaction`); lock transitions or cancellation roll back the entire import.
  - Duplicate detection generates a fresh per-import 32-byte `SecureRandom` `HmacSHA256` key, compares digests in batches of 25 without retaining existing decrypted payloads, and zeros all key/buffer arrays immediately after use.
  - TOTP attachment never overwrites an existing `totpSecret` and only attaches on unambiguous single-login matches without TOTP.

---

### Autofill Service Threats (Prompt 31)

#### Threat 1: Credential Leakage in FillResponse Datasets
- **Risk:** Malicious apps or OS inspection components inspect `FillResponse` or `Dataset` structures before user authentication.
- **Mitigation:**
  - `FillResponse` datasets NEVER contain plaintext passwords or usernames (`setValue` is strictly `null`).
  - Presentation displays only title and masked username (`u***@example.com` or `••••••••`).
  - Filling requires explicit dataset authentication to `AutofillAuthActivity`, which is `FLAG_SECURE`, translucent, and decrypts only the chosen entry at that exact moment.
  - Intent extras carry only opaque database IDs and request metadata (`packageName`, `webDomain`, `webScheme`) with `FLAG_MUTABLE` (required on API 31+).

#### Threat 2: Phishing via Lookalike Domains, Insecure Schemes, or Unlinked Apps
- **Risk:** Malicious sites (e.g. `login.example.com.evil.net` or `http://example.com`) or rogue apps solicit autofill for legitimate credentials.
- **Mitigation:**
  - Public Suffix List (ICANN + Private domains) standard matching ensures subdomains of shared platforms (e.g. `a.github.io` vs `b.github.io`) are treated as distinct registrable domains.
  - HTTPS downgrade protection prevents offering credentials stored with `https://` on unencrypted `http://` pages or unknown schemes.
  - Android apps match only via explicit `linkedApps` package list; manual selection from "Search vault" triggers a high-severity red mismatch warning dialog with default focus on "Cancel".

#### Threat 3: Ephemeral Save Window and In-Memory Index Exposure
- **Risk:** Credentials captured during `onSaveRequest` or cached in memory for fill matching linger indefinitely.
- **Mitigation:**
  - `AutofillMatchIndex` stores only hostnames, registrable domains, and package names mapped to row IDs; it contains zero usernames, passwords, or titles, and is wiped immediately upon vault lock or process termination.
  - `PendingSaveHolder` is a single-slot memory-only structure guarded by a 192-bit cryptographic token with a strict 2-minute TTL, wiped immediately after save confirmation or lock.

---

### Verification, Local Statistics, and Share Cards (Prompt 32)

#### Threat 1: False Trust Claims & Marketing Spoofing
- **Risk:** User or auditor cannot distinguish marketing claims from actual binary reality or fears hidden tracking libraries.
- **Mitigation:**
  - Build-time task `checkNoTrackerDependencies` breaks the build if any prohibited coordinate from the 27 tracker SDK denylist is present in `releaseRuntimeClasspath`.
  - `VerifyScreen` derives runtime proof directly from `PackageManager` (`requestedPermissions`, `signatures`, `activities`, `services`, `providers`, `receivers`), `ApplicationInfo` (`flags`), and `DatabaseHeaderDetector` (verifying SQLCipher non-plain magic bytes).
  - Copyable outside commands provide instructions for independent verification with standard Android SDK tools (`adb`, `aapt2`, `apksigner`, `apkanalyzer`).
  - Clear, honest limitation disclaimers state what runtime checks cannot prove (e.g. past build history, kernel/firmware compromises).

#### Threat 2: Telemetry Exfiltration via "Usage Stats"
- **Risk:** Aggregate usage metrics or counts leak clipboard content, sensitive patterns, or user identifiers.
- **Mitigation:**
  - Stats are 100% on-device and stored in local DataStore with monthly bucketing and 12-month pruning.
  - Counters store ONLY integer tallies (counts of clips saved, duplicates merged, OTPs deleted, clipboard clears, and sensitive blocks).
  - No text, snippet, URL, timestamp, package name, or title is ever stored in stats.
  - Tracking can be paused or wiped at any time by the user.

#### Threat 3: Data Leakage in Exported Share Cards
- **Risk:** Generated share cards accidentally include user snippets, titles, folder names, or vault items.
- **Mitigation:**
  - Pure `ShareCardPlanGenerator` acts as an allowlist gatekeeper: only predefined static strings, system version, and aggregated numbers can enter the draw plan.
  - Vault entries, folder names, clip contents, and package names are strictly excluded from the card generation API.
  - Temporary share bitmaps in `cacheDir/share/` are purged after 1 hour and accessible only via `FileProvider` with temporary read permission grants.

#### Threat 4: Camera Frame & Scanned Secret Interception
- **Risk:** Camera frames or scanned secrets (TOTP secrets, Wi-Fi credentials) leak to disk, cache, MediaStore, or unauthenticated apps.
- **Mitigation:**
  - Camera frames and picked images are processed strictly in memory and immediately recycled; zero bytes touch flash storage.
  - CAMERA permission is requested strictly on tap on the Scan screen; no background camera use is possible.
  - `FLAG_SECURE` is active on scan screens to prevent screenshotting, mirroring, and recents leakage.
  - Secret-bearing QR codes (OTP, Wi-Fi passwords) are NEVER auto-copied and NEVER saved to clip history.
  - Handoff to the vault (`ScanHandoffHolder`) uses a single-slot memory token with a 2-minute TTL, wiped on consumption, lock, or timeout.

#### Threat 5: Casual Surface Data Exposure (Widgets & Quick Panel)
- **Risk:** Sensitive clips or vault passwords are displayed on the home-screen widget or quick settings panel, visible to shoulder-surfers or the launcher process.
- **Mitigation:**
  - Casual surface filtering strictly excludes all trashed, expired, sensitive (`isSensitive = true`), and OTP clips.
  - Quick access surfaces have zero dependencies on vault repositories and never query vault records.
  - `QuickPanelActivity` checks `KeyguardManager.isDeviceLocked()` at creation and immediately finishes if the device is locked.
  - The "Show clip text on widgets" privacy setting allows users to mask previews with type tags only.
  - `MainActivity` enforces an explicit intent whitelist (`com.clipvault.app.action.SCAN`, `com.clipvault.app.action.ADD_CLIP`), ignoring all unknown actions, extras, and content.







