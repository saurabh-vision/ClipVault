# ClipVault Features Specification

This document provides a consolidated technical reference for ClipVault's core user features, specifying architectural models, algorithmic parameters, limits, and operational boundaries.

---

## Table of Contents
1. [Clip Rules, Auto-Expiry & Excluded Apps](#1-clip-rules-auto-expiry--excluded-apps)
2. [Reusable Text Templates](#2-reusable-text-templates)
3. [Organizational Folders](#3-organizational-folders)
4. [Offline Text Tools, Smart Actions & Multi-Select Merge](#4-offline-text-tools-smart-actions--multi-select-merge)
5. [Password & Passphrase Generator](#5-password--passphrase-generator)
6. [Offline TOTP Authenticator](#6-offline-totp-authenticator)
7. [Offline Vault & 2FA Import Engine](#7-offline-vault--2fa-import-engine)
8. [Offline Scan to Text (OCR) & QR Scanner](#8-offline-scan-to-text-ocr--qr-scanner)
9. [Quick Access: Tiles, Widgets & Quick Panel](#9-quick-access-tiles-widgets--quick-panel)
10. [Android Autofill Service](#10-android-autofill-service)
11. [Vault Health & Security Check](#11-vault-health--security-check)
12. [Vault Data Model & Entity Schemas](#12-vault-data-model--entity-schemas)
13. [Local Statistics & Share Cards](#13-local-statistics--share-cards)

---

## 1. Clip Rules, Auto-Expiry & Excluded Apps

### 1.1 Platform Reality: Typing Context Exclusion
Android does not reveal which application copied text to the clipboard (`sourcePackage = null`). Accordingly, **Excluded Apps operate strictly by keyboard typing context**:
- While **ClipVault Keyboard** is open in an excluded app (`EditorInfo.packageName`), clipboard capture is skipped — including the catch-up read in `onStartInputView`.
- When **Hide Clips tab in excluded apps** is enabled (default: `true`), the keyboard Clips tab displays `"Clips hidden in this app"`. The Vault and Templates tabs remain accessible.
- ClipVault never requests `QUERY_ALL_PACKAGES` or `INTERNET`. The manifest declares only an `ACTION_MAIN` + `CATEGORY_LAUNCHER` `<queries>` filter so users can pick installed launcher applications offline.

### 1.2 Rules Model & Evaluation Engine
Rules live in `features/rules/` (`RuleModels.kt`, `RuleEngine.kt`) and persist as versioned JSON in `CapturePreferences` DataStore (`version = 1`, hard limit **20 rules**, serialized limit **64 KiB**).
- **Conditions (Logical AND):** Requires 1 to 5 conditions per rule. Text matching uses bounded literal string operations capped at **10,000 characters** (user regex is unsupported to eliminate ReDoS risk). Conditions: `TypeIs`, `SensitivityIs`, `Contains`, `StartsWith`, `LengthAtLeast`, `LengthAtMost`.
- **Actions (First-Match-Wins per Action Kind):** Evaluated top-to-bottom:
  1. `DontSave` — Skips saving **ONLY** for `ClipSource.KEYBOARD`. Deliberate actions (`SHARE`, `PROCESS_TEXT`, `MANUAL`) ignore `DontSave` while honoring other actions.
  2. `ExpireAfter(durationMillis)` — Sets automatic expiry relative to `now` (`60s .. 30d`).
  3. `MarkSensitive` — Upgrades `isSensitive` to `true` (never downgrades).
  4. `MoveToFolder(folderId)` — Assigns newly saved clips to a `CLIPS`-scoped folder. Rules pointing to deleted folders display `"Folder missing"` and are safely ignored at save time.

### 1.3 OTP Auto-Expiry & Manual Presets
- **OTP Auto-Expiry (`OtpExpiry`):** Options: 5m, 10m (default), 30m, 1h, Never. Applies to `ClipType.OTP` unless overridden by an explicit rule.
- **Merge Behavior:** Re-saved normal clips refresh `expiresAt` from `now`. Pinned and favorite clips never receive automatic expiry on merge.
- **Manual Presets:** 15m, 1h, 1d, 7d, Custom (`1m .. 30d`), and `Remove expiry`.
- **Dry-Run Testing:** The in-app "Test rules" panel evaluates sample text purely in memory inside `RulesViewModel` and is never persisted to disk or clipboard.

---

## 2. Reusable Text Templates

### 2.1 Syntax & Tokens
Templates provide reusable snippets and canned responses with fill-in variables:
- `{Name}`: Free-form text variable requesting user input at insertion time.
- `{Name=default}`: Text variable pre-populated with a default value.
- `{Status:Option 1|Option 2|Option 3}`: Choice variable (2 to 12 options; 1st is default).
- `{{` and `}}`: Escapes emitting literal `{` and `}` characters.
- **Built-in Dynamic Tokens (Case-Insensitive):**
  - `{Date}`: Current date formatted in locale `MEDIUM` style (e.g. `Nov 8, 2026`).
  - `{Time}`: Current time formatted in locale `SHORT` style (e.g. `3:30 PM`).
  - `{Year}`: 4-digit current year (e.g. `2026`).
  - `{Clipboard}`: Current plain text content from the system clipboard.
  - `{Cursor}`: Positions the editor cursor at this marker (omitted from rendered output).

### 2.2 Limits & Safety
- **Limits:** Max 500 templates, max 20,000 chars body length, max 100 chars title, max 20 distinct variables per template, variable names 1–40 chars.
- **Non-Recursive Expansion:** User-filled values and clipboard replacements are appended literally to the output buffer without re-scanning, preventing template injection attacks.
- **Keyboard Integration:** Simple templates paste instantly; templates with `{Cursor}` use cursor placement trick via `InputConnection.commitText`; choice templates show inline chips; text variable templates launch translucent `UseTemplateActivity`. Templates tab is suppressed when `isPasswordField == true`.
- **Portable JSON Import/Export:** Templates can be exported/imported as unencrypted JSON (max 2 MiB, max 500 items, conflict resolution: Overwrite / Rename / Skip). Also included in encrypted backups (`.cvault`).

---

## 3. Organizational Folders

### 3.1 Scopes & Capacity
Folders organize data across three independent scopes:
1. `CLIPS`: Clipboard history items.
2. `TEMPLATES`: Reusable text templates.
3. `VAULT`: Encrypted credentials, notes, cards, and identities.
- **Capacity:** Max **50 folders** per scope. Name length: 1–40 characters (trimmed). Case-insensitive name uniqueness enforced per scope via SQLite unique index `idx_folders_scope_name`.
- **Referential Integrity:** Items reference folders via nullable `folderId` columns. Deleting a folder atomically sets referencing items to `folderId = null` ("No folder"); **deleting a folder never deletes the items inside it**.

### 3.2 Visual Styling & WCAG Contrast
- **Palette:** 18 curated preset colors spanning red, orange, amber, yellow, green, teal, blue, indigo, purple, and gray. Custom `#RGB` and `#RRGGBB` hex codes normalized to `#RRGGBB`.
- **WCAG 2.1 AA Contrast Guarantee:** Computes relative luminance and contrast ratios. Badge text and icons select white or near-black ink to maintain at least 4.5:1 contrast ratio.
- **Icons:** 24 curated Material icons covering work, finance, security, and general categories.

### 3.3 Privacy & Maintenance
- When the vault is locked (`LockState.Locked`), `FolderRepository` emits an empty list for `VAULT` scope folders to prevent shoulder-surfing of folder names.
- A scheduled maintenance worker cleans up orphaned `folderId` references periodically.

---

## 4. Offline Text Tools, Smart Actions & Multi-Select Merge

### 4.1 Smart Actions (`SmartActions.kt`)
Available only on active, non-sensitive clips (`!clip.isSensitive && !clip.isTrashed`):
- `URL`: **Open link**, **Copy link without tracking**. Strict `http://` / `https://` validation; rejects `javascript:`, `intent:`, `file:`, `content:`.
- `PHONE`: **Dial** (`Intent.ACTION_DIAL`, never `ACTION_CALL`), **Send SMS** (`ACTION_SENDTO` with `smsto:`).
- `EMAIL`: **Send email** (`ACTION_SENDTO` with `mailto:`).
- `UPI`: **Pay via UPI app** (`upi://pay?pa=...`). Always opens a confirmation dialog showing payee ID, payee name, and amount before launching.
- `TRACKING` (UPS `1Z...`): Opens verified UPS tracking URL.
- **Link Cleaning & Lookalike Warnings:** Strips known tracking parameters (`utm_*`, `fbclid`, `gclid`, etc.) while preserving functional parameters. Warns on punycode hosts (`xn--`), mixed-script homographs, `@` in userinfo, raw IP hosts, or non-standard ports.

### 4.2 Offline Text Tools (`ToolsEngine.kt`)
- **Operational Limits:** Max input `100,000` chars; max output `200,000` chars. Inputs of `50,000+` chars offloaded to `@DefaultDispatcher`.
- **Tools:**
  - *Case:* `UPPERCASE`, `lowercase`, `Title Case` (Unicode `BreakIterator` boundaries), `Sentence case`.
  - *Cleanup:* `Trim`, `Collapse whitespace`, `Remove line breaks`, `Remove blank lines`, `Straighten quotes` (curly & guillemets &rarr; ASCII), `Strip invisible chars` (BOM, zero-width spaces/joiners, bidi controls).
  - *Lines:* `Sort A–Z` / `Sort Z–A` (locale Collator), `Remove duplicates` (preserves first occurrence), `Reverse lines`.
  - *Encode/Decode:* Base64 (standard and URL-safe, strict UTF-8 validation), URL encode/decode (strict RFC 3986).
  - *JSON (`RfcJsonProcessor`):* Streaming RFC 8259 parser, 64-level nesting limit, preserves token formatting and arbitrary-precision numbers with zero double-rounding.
  - *Extract:* Emails, URLs, Numbers.
  - *Text Statistics:* Grapheme clusters, code points, words, lines, UTF-8 bytes, reading time.
- **Standalone Tools Screen Privacy:** Text resides strictly in ViewModel memory (`MutableStateFlow`); no Room or DataStore writes; cleared on screen exit.

### 4.3 Multi-Select Merge (`MergeUtils.kt`)
- Available from Clips multi-selection bar. Order by Selection order, Newest first, or Oldest first. Presets (`\n`, `\n\n`, space, `, `) or custom separator (&le; 10 chars).
- **Sensitive clips are always skipped** and counted in the UI. Enforces hard caps of 200 merged clips and 100,000 characters.

---

## 5. Password & Passphrase Generator

### 5.1 Modes & Entropy Sources
1. **Randomized Passwords:** Length 8–128. Uppercase, lowercase, digits, symbols, ambiguous character filtering, custom character exclusion.
2. **Diceware Passphrases:** 3–10 words from the bundled EFF Large Wordlist (7,776 words, CC BY 3.0 US), configurable delimiters, capitalization, and optional numeric digits.
- **Entropy Source:** `java.security.SecureRandom` backed by Android's Linux kernel CSPRNG (`/dev/urandom` / `getrandom(2)`).

### 5.2 Mathematical Guarantees
- **Rejection Sampling:** Uses standard rejection sampling to eliminate modulo bias, ensuring every candidate character or word has an exact uniform probability of $1/N$.
- **Fisher-Yates Shuffle:** Enforced character requirements are shuffled in-place using Fisher-Yates, ensuring uniform positional distribution across all $L!$ permutations.
- **Shannon Entropy Formulas:**
  - Password: $E = L \times \log_2(S)$
  - Passphrase: $E = W \times \log_2(7776) + (\text{if number } \log_2(10) \text{ else } 0)$. Each EFF word provides $\approx 12.925$ bits.
- **Ephemeral Memory:** Secrets held in `GeneratedSecret` backed by `CharArray` with explicit `wipe()` on dismissal. Generator preferences persist only non-sensitive settings.

---

## 6. Offline TOTP Authenticator

### 6.1 Cryptographic Standards
- Implements RFC 4226 dynamic truncation and RFC 6238 counter calculation $T = \lfloor\text{UnixTime} / \text{period}\rfloor$.
- Primitives: `HmacSHA1` (default), `HmacSHA256`, `HmacSHA512`. Digits: 6 (default), 7, 8. Period: 15–120s (default 30s).
- **Base32 Codec:** RFC 4648 case-insensitive decoding, ignoring spaces, tabs, and dashes. Secrets normalized to uppercase unpadded Base32. Accepted secret size: 10–128 bytes (80–1024 bits).

### 6.2 `otpauth://` Import & Privacy Rules
- Supported: `otpauth://totp/<label>?secret=...`. Rejects `otpauth://hotp/...` (counter-based unsupported) and non-`otpauth` schemes.
- Max URI length: 2,000 chars, max 20 query parameters.
- **Privacy Rule:** ClipVault never generates QR codes or exports `otpauth://` URIs in the UI.
- **Memory Hygiene:** Decoded secret bytes reside strictly in `TotpSecretHandle` backed by wipeable `SecretBytes` (`fill(0)` on `close()`). Handles are closed immediately on vault lock, screen exit, or IME collapse.
- **Clock Warning:** `AutoTimeChecker` checks `Settings.Global.AUTO_TIME`. If network time is disabled, a non-blocking warning banner is surfaced.
- **Keyboard Integration:** Direct `InputActions.commitText` without clipboard exposure. If $< 2\text{s}$ remain, commits the next period's code so submission succeeds reliably.

---

## 7. Offline Vault & 2FA Import Engine

### 7.1 Supported Formats (`ImportFormatDetector`)
- **Bitwarden:** Unencrypted JSON (`BITWARDEN_JSON`) and CSV (`BITWARDEN_CSV`). Maps logins, notes, cards, identities, folders, favorites, TOTP, and custom fields. Encrypted JSON is rejected cleanly.
- **Chrome / Edge / Brave CSV:** Maps `LOGIN` entries (`url`, `username`, `password`, `notes`).
- **Firefox CSV:** Maps `LOGIN` entries; positive `timePasswordChanged` mapped to `passwordChangedAt`.
- **KeePass / KeePassXC XML 2.x:** Maps folders, entries, TOTP, and protected strings (`isHidden=true`). Binary `.kdbx` rejected cleanly with export guidance.
- **KeePassXC CSV:** Maps `LOGIN` entries, folders, and TOTP.
- **Google Authenticator (`GOOGLE_MIGRATION`):** Parses `otpauth-migration://offline?data=...` Base64 + protobuf `MigrationPayload` into TOTP secrets (SHA-1/256/512, 6/8 digits). Skips HOTP and MD5 cleanly with warnings.
- **Generic CSV:** Interactive column mapping with masked password previews (`••••••••`).
- **`androidapp://` URI Mapping:** Bitwarden and KeePass Android app URIs mapped into `LoginPayload.linkedApps` rather than web URLs.

### 7.2 Two-Pass Atomic Pipeline (`ImportService`)
- **Pass 1 (Parse & Preview):** Bounded streaming caps files at 20 MiB (`MAX_FILE_BYTES`), max 5,000 rows, max 64 KiB per field, max 100 columns. Computes in-memory deduplication and TOTP attachment plan using ephemeral HMAC-SHA256 digests. Never overwrites existing 2FA secrets.
- **Pass 2 (Atomic Transaction Commit):** Executes inside a single `RoomDatabase.withTransaction` block. Rolls back 100% of creations if cancelled or interrupted by vault lock.

---

## 8. Offline Scan to Text (OCR) & QR Scanner

### 8.1 On-Device OCR Pipeline
1. **Bounded Image Decode:** Max pixel budget $\le 12\text{ MP}$. Downscaled proportionally if dimensions exceed 2,400 px.
2. **Preprocessing:** EXIF rotation in memory, crop to camera guide, 8-bit luminance conversion, 256-bin histogram contrast stretching, Otsu binarization fallback for low contrast. Bitmaps recycled immediately.
3. **Bundled Tesseract Fast Models:** Bundles `eng.traineddata` (162 KB) and `hin.traineddata` (1.1 MB) in `assets/tessdata/` under Apache-2.0. Verified SHA-256 integrity on atomic extract. Native libraries (`libtesseract.so`, etc.) are 16 KB page-size aligned for Android 15+.
4. **Result Sanitization:** Normalizes newlines, trims trailing whitespace, collapses blank lines, strips control chars, caps at 100,000 chars. Mean confidence $< 60\%$ surfaces warning banner.

### 8.2 QR Code Classification
Classifies payloads up to 4,096 characters:
- `OtpAuth TOTP`: Handoff via single-slot memory token (2-minute TTL); requires vault unlock; never auto-copied.
- `OtpAuth Migration`: Multi-QR accumulation in memory (cap 20); requires vault unlock.
- `Wi-Fi Network`: Password masked; copy triggers auto-clear; save requires vault unlock.
- `URL`: Open link, Copy, Save as clip. Shows display host and local heuristic risk warnings.
- `UPI Payment`: Validates payee address; opens confirmation sheet; never invents amounts.
- `Phone / SMS / Email / Geo`: Explicit intent dispatch via system handlers.
- **Privacy Guarantees:** Camera permission requested strictly on user tap; no image files or frames saved to disk; `FLAG_SECURE` prevents screen recording of viewfinder.

---

## 9. Quick Access: Tiles, Widgets & Quick Panel

### 9.1 Quick Settings Tiles
- **Quick Clips (`ClipTileService`):** Opens translucent `QuickPanelActivity`. Uses `unlockAndRun { ... }` so device keyguard must be unlocked first.
- **Scan Text (`ScanTileService`):** Launches `MainActivity` with action `com.clipvault.app.action.SCAN`.

### 9.2 Quick Clips Panel (`QuickPanelActivity`)
- Transient bottom-sheet window for casual copy-pasting. Finishes immediately if device is locked (`isDeviceLocked() == true`).
- Excludes trashed, expired, sensitive (`isSensitive = true`), and OTP clips. Displays at most 10 clips (pinned first, then favorites, then newest).
- Task-isolated: `excludeFromRecents="true"`, `noHistory="true"`, `taskAffinity=""`. Zero access to vault records.

### 9.3 Home-Screen Widgets (Jetpack Glance)
- **Pinned Clips Widget (`PinnedClipsWidget`):** Displays 3, 5, or 8 items. Excludes trashed, expired, sensitive, and OTP items. Tapping dispatches `CopyClipActionCallback` by clip ID. Privacy toggle allows replacing text with type badges (e.g. `[TEXT]`, `[URL]`).
- **Quick Actions Widget (`QuickActionsWidget`):** 3 shortcut buttons: Scan, Add Clip, Clips.
- **Zero Background Polling:** `updatePeriodMillis="0"`. Updates are event-driven and debounced (~2s) in `@ApplicationScope`.
- **OEM Fallback:** If an aggressive OEM blocks background clipboard writing in widget callbacks, ClipVault catches the exception and falls back to opening `QuickPanelActivity`.

---

## 10. Android Autofill Service

### 10.1 Security Architecture
- **Zero Plaintext in FillResponse:** `FillResponse` datasets returned by `onFillRequest` contain only presentation metadata (title + masked username). Field values are strictly `null`. Filling occurs exclusively through dataset authentication via `AutofillAuthActivity` (`FLAG_SECURE`).
- **Minimal In-Memory Index (`AutofillMatchIndex`):** Maps hostnames and package names strictly to row IDs. Contains zero credentials, titles, or usernames, and is wiped immediately upon vault lock.
- **HTTPS Downgrade Protection:** Entries saved with HTTPS URLs are **never** filled on HTTP pages.
- **Anti-Phishing & PSL Matching:** Evaluates domains against the Mozilla Public Suffix List (ICANN + Private). Subdomains on shared hosts (`github.io`) are strictly isolated. Lookalike and confusable domains never match.
- **Explicit App Linking:** Android apps require exact package matches in `linkedApps`. Manual picks via "Search vault" display a red Domain Mismatch security dialog.
- **Ephemeral Save Holder (`PendingSaveHolder`):** Login values captured during `onSaveRequest` reside in a single slot with a 2-minute TTL, protected by a 192-bit secure random token, and are wiped on consumption or lock.

### 10.2 Role Detection Hierarchy
Priority order: (1) Autofill Hints (`AUTOFILL_HINT_PASSWORD`, `username`), (2) HTML `<input>` types, (3) InputType variations, (4) Heuristic exclusions (`search`, `captcha`, `pin`), (5) Keyword heuristics, (6) Fallback.

---

## 11. Vault Health & Security Check

### 11.1 Architecture & Offline Guarantee
Audits vault credentials on-device with zero network communication. Displays an honest disclaimer: *"This check works offline. It cannot tell whether a password appeared in a public data breach."*
- **Batch Processing:** Decrypted entries are evaluated in batches of 25 with `yield()`. Intermediate memory is zeroized if the vault locks or the coroutine cancels. Plaintext passwords are never stored in `HealthReport`.
- **SecLists Top 10k Dictionary:** Embedded asset (~78 KB, 10,000 entries) loaded lazily into an $O(1)$ `HashSet<String>` with leetspeak and punctuation normalization.

### 11.2 Check Categories
- `WEAK` (Critical): Low Shannon entropy or length $< 8$.
- `COMMON` (Critical): Matched against SecLists 10k dictionary.
- `REUSED` (Critical): Grouped via ephemeral HMAC-SHA256 digests under a single-use 32-byte key. Flagged when $\ge 2$ accounts share the same password digest.
- `DUPLICATE_ENTRY` (Info): Exact duplicate account entries (same title, username, password).
- `OLD` (Warning): Age exceeds threshold (90d, 180d, 1y, 2y) relative to `passwordChangedAt`.
- `INSECURE_URL` (Warning): Unencrypted `http://` website URLs (whitelists local/private IP ranges).
- `NO_TOTP` (Info): Recommends adding 2FA when website URL exists without `totpSecret`.

### 11.3 Health Score Formula
Normalized from 0 to 100:
$$\text{PenaltyPoints} = \sum (\text{CRITICAL} \times 25 + \text{WARNING} \times 12 + \text{INFO} \times 4)$$
$$\text{Score} = 100 - \min\left(100, \text{round}\left(\frac{\text{PenaltyPoints}}{\text{ScannedCount}} \times 2.5\right)\right)$$
Rating bands: 90–100 Excellent, 70–89 Good, 40–69 Needs Attention, 0–39 At Risk. Users can dismiss/ignore issues with automatic un-ignore when passwords are updated.

---

## 12. Vault Data Model & Entity Schemas

### 12.1 Row & Payload Storage
All entries reside in table `vault_entries` in SQLCipher database v5. Confidential payload data is serialized to JSON and encrypted via AES-256-GCM into `payloadBlob`.

| `VaultEntryType` | Description | Subtitle Masking Strategy | Primary Payload Fields |
| :--- | :--- | :--- | :--- |
| `LOGIN` | Account credentials & web portals | First char + `***` or `u***@domain` | `username`, `password`, `urls`, `notes`, `totpSecret`, `totpConfig`, `totpIssuer`, `customFields`, `passwordChangedAt` |
| `SECURE_NOTE` | Free-form encrypted notes | `null` (no subtitle hint) | `body` |
| `CARD` | Credit, debit, and payment cards | `•••• <last 4 digits>` | `cardholder`, `number`, `expiryMonth`, `expiryYear`, `cvv`, `pin`, `notes` |
| `WIFI` | Wi-Fi network credentials | SSID (network name) | `ssid`, `password`, `security`, `notes`, `passwordChangedAt` |
| `IDENTITY` | Passports, IDs, and licenses | Label (e.g. "Passport") | `label`, `idNumber`, `fullName`, `dateOfBirth`, `notes`, `customFields` |

### 12.2 Security Rules
- `CustomField`: Supports arbitrary user-defined fields (`label`, `value`, `isHidden`).
- Zero database migration required when adding new payload fields due to JSON blob serialization.
- Detail screens auto-hide revealed passwords after 30 seconds; cards copy unmasked numbers without spaces/formatting.

---

## 13. Local Statistics & Share Cards

### 13.1 Local Aggregate Counters
Stored in DataStore (`stats_preferences.preferences_pb`) and rolled up into monthly buckets (capped at 12 months; auto-pruned):
- `CAPTURED`, `MERGED`, `EXPIRED_DELETED`, `CLIPBOARD_AUTO_CLEARED`, `SENSITIVE_BLOCKED`, `SHARED`.
- **Privacy Invariants:** Counters are strictly integer values (`Long`). No text, snippet, URL, timestamp, or package name is ever recorded. Users can pause tracking or reset statistics at any time.

### 13.2 Real-Time Database Aggregates
Queried directly from SQLCipher Room database: active clips count, pinned/favorites count, trash count, templates count, database footprint on disk (`clipvault.db` + `-wal` + `-shm`), and content type distribution rendered via Canvas.

### 13.3 Shareable Image Cards
Generates a 1080x1350 ARGB image card (`Light`, `Dark`, `AMOLED` themes) via `android.graphics.Canvas`:
- **Privacy Card:** Renders only public application facts (GPL-3.0, zero internet permission, SQLCipher encryption).
- **Stats Card:** Renders aggregate counts and database footprint.
- **Strict Prohibition:** Clip text, entry titles, folder names, account names, passwords, and TOTP secrets NEVER enter the draw plan or canvas renderer.
- Exported via Android Storage Access Framework (`CreateDocument`) or transient system chooser cache (`FileProvider`).
