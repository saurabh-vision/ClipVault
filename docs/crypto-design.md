# ClipVault Cryptographic Design

This document details the cryptographic architecture, key hierarchy, serialization formats, Keystore integration, and security trade-offs for ClipVault.

ClipVault is a 100% offline, privacy-first clipboard manager and secure vault. The cryptographic layer relies exclusively on standard JDK and Android platform cryptographic providers (JCA, `AndroidKeyStore`). No third-party crypto libraries (e.g., Bouncy Castle, Tink) or network calls are used.

---

## 1. Key Hierarchy

ClipVault manages two distinct root key lifecycles: the **Database Key** (for Room/SQLCipher transparent encryption) and the **Vault Master Key (VMK)** (for explicit user vault items and confidential data).

```
                      +-----------------------------+
                      | User Passphrase (10+ chars) |
                      +-----------------------------+
                                     |
                                     | PBKDF2-HMAC-SHA256
                                     | (600,000 iterations, 16B salt)
                                     v
                       +---------------------------+
                       |   Key Encryption Key      |
                       |       (Passphrase KEK)    |
                       +---------------------------+
                                     |
                                     | AES-256-GCM Wrap
                                     v
 +----------------------------+   +----------------------+   +----------------------------+
 | AndroidKeyStore Vault Key  |-->|  Vault Master Key    |<--| AndroidKeyStore DB Key     |
 | ("clipvault_vault_wrap")   |   |        (VMK)         |   | ("clipvault_db_wrap")      |
 | TEE / StrongBox + Auth     |   |   (256-bit Random)   |   | TEE / StrongBox (No Auth)  |
 +----------------------------+   +----------------------+   +----------------------------+
                                             |                             |
                                             | HKDF-SHA256                 | AES-256-GCM Wrap
                                             | (RFC 5869)                  v
                 +---------------------------+-------------------+  +---------------------+
                 |                           |                   |  | Encrypted DB Key    |
                 v                           v                   v  | ("clipvault_db_     |
        +------------------+       +------------------+  +-----+ |  |  key.bin")          |
        | Entries Subkey   |       | Backup Subkey    |  | ... | |  +---------------------+
        | ("cv-entries-v1")|       | ("cv-backup-v1") |  +-----+ |             |
        +------------------+       +------------------+          |             | Unwrapped at
                 |                           |                   |             v app launch
                 v                           v                   |  +---------------------+
        Per-item encryption        Encrypted Vault Export        |  | SQLCipher DB Master |
        (AES-256-GCM)              (AES-256-GCM)                 |  | Key (Prompt 17)     |
                                                                 |  +---------------------+
                                                                 v
                                                        +------------------+
                                                        | Key-Check Subkey |
                                                        | ("cv-keycheck-v1")
                                                        +------------------+
                                                                 | AES-256-GCM
                                                                 v
                                                        +------------------+
                                                        | Known Constant   |
                                                        | ("CLIPVAULT_OK") |
                                                        +------------------+
```

---

## 2. Key Responsibilities & Lifecycles

### 2.1 Database Key (`clipvault_db_key.bin`)
- **Purpose:** Protects the SQLite database at rest via SQLCipher (Room integration in Prompt 17).
- **Generation:** 256-bit cryptographically secure random bytes generated once on first run.
- **Protection:** Encrypted using AES-256-GCM by the hardware-backed AndroidKeyStore key `clipvault_db_wrap`.
- **Storage:** Persisted in `Context.noBackupFilesDir` inside `clipvault_db_key.bin`.
- **Authentication:** Does not require user biometric or passphrase authentication; unlocked transparently when the app process starts so clipboard capture and keyboard operations remain responsive.
- **Safety Invariant:** If the file already exists, `DbKeyManager` will **never** silently overwrite it, preventing data loss.

### 2.2 Vault Master Key (VMK)
- **Purpose:** The sovereign key for all protected vault secrets, confidential notes, credentials, and attachments.
- **Generation:** 256-bit cryptographically secure random bytes generated when the user creates a vault.
- **Dual Wrapping Mechanism:**
  1. **Passphrase KEK:** Derived from user passphrase using PBKDF2-HMAC-SHA256 (600,000 iterations default, 16-byte random salt). Always mandatory.
  2. **Biometric/Hardware Keystore KEK:** Wrapped by `clipvault_vault_wrap` stored in AndroidKeyStore (TEE or StrongBox), requiring user authentication (fingerprint/face/lockscreen). Optional, can be enabled or disabled at any time.
- **Passphrase Rotation:** When changing passphrases, the VMK remains untouched. A new KEK is derived from the new passphrase with a fresh salt and iteration count, and the existing VMK is re-encrypted. All previously encrypted vault items remain decryptable without re-encrypting the database.
- **In-Memory Lifecycle:** Unwrapped into a volatile `VaultSession` instance holding `SecretBytes`. When locked or timed out, `SecretBytes.wipe()` overwrites the key array with zeros, and the session becomes invalid.

### 2.3 Domain-Separated Subkeys (HKDF-SHA256)
Derived from the VMK using RFC 5869 HKDF-SHA256 (Extract-then-Expand) with distinct context info strings:
- `"cv-entries-v1"`: Item-level payload encryption.
- `"cv-backup-v1"`: Portable encrypted backup export key.
- `"cv-keycheck-v1"`: Verification token encrypting known constant `"CLIPVAULT_OK"` to validate passphrase correctness before accessing data.

---

## 3. Serialization & Wire Formats

### 3.1 Standard Ciphertext Envelope (`CryptoEnvelope`)
Every encrypted payload (DB key envelope, item payloads, subkey envelopes) uses a unified 14-byte header binary format:

```
+---------------+-------------------+--------------------+-----------------------------+
| Version (1B)  | Algorithm ID (1B) | IV / Nonce (12B)   | Ciphertext + GCM Tag (N B)  |
+---------------+-------------------+--------------------+-----------------------------+
```

- **Version (1 byte):** `0x01` (current specification).
- **Algorithm ID (1 byte):** `0x01` (`AES-256-GCM` with 128-bit authentication tag).
- **IV / Nonce (12 bytes):** Generated using `SecureRandom` per encryption operation. Nonces are never reused.
- **Ciphertext + Tag (N bytes):** AES-GCM output containing encrypted payload followed by the 16-byte (128-bit) authentication tag. Minimum ciphertext length is 16 bytes (empty plaintext + tag). Minimum envelope length is 30 bytes.

### 3.2 Vault Key File (`VaultKeyFile`)
Stored at `Context.noBackupFilesDir/clipvault_vault_key.bin`. Written atomically using a temporary file (`.tmp`) and backup file (`.bak`) to prevent corruption during unexpected power loss:

```
+-----------------------------------------------------------------------------------------+
| Magic Header "CVVK" (4 bytes: 0x43, 0x56, 0x56, 0x4B)                                   |
+-----------------------------------------------------------------------------------------+
| Format Version (2 bytes: Big-Endian Int16 = 1)                                          |
+-----------------------------------------------------------------------------------------+
| KDF Algorithm ID (2 bytes: Big-Endian Int16 = 1 -> PBKDF2-HMAC-SHA256)                  |
+-----------------------------------------------------------------------------------------+
| KDF Iteration Count (4 bytes: Big-Endian Int32 = 600,000)                               |
+-----------------------------------------------------------------------------------------+
| KDF Salt Length (2 bytes: Big-Endian Int16 = 16)                                        |
+-----------------------------------------------------------------------------------------+
| KDF Salt (16 bytes)                                                                     |
+-----------------------------------------------------------------------------------------+
| Passphrase Wrap Length (4 bytes: Big-Endian Int32)                                      |
+-----------------------------------------------------------------------------------------+
| Passphrase Wrap Envelope (CryptoEnvelope bytes)                                         |
+-----------------------------------------------------------------------------------------+
| Keystore Wrap Length (4 bytes: Big-Endian Int32, or 0 if biometric unlock disabled)    |
+-----------------------------------------------------------------------------------------+
| Keystore Wrap Envelope (CryptoEnvelope bytes, if present)                               |
+-----------------------------------------------------------------------------------------+
| Key Check Envelope Length (4 bytes: Big-Endian Int32)                                    |
+-----------------------------------------------------------------------------------------+
| Key Check Envelope (CryptoEnvelope bytes encrypting "CLIPVAULT_OK")                     |
+-----------------------------------------------------------------------------------------+
```

---

## 4. Hardware Keystore & Biometric Integration

### 4.1 Key Aliases
- `clipvault_db_wrap`: Protects the SQLite encryption key. Created once, persists across app updates.
- `clipvault_vault_wrap`: Protects the Vault Master Key for biometric unlock. Configured with user authentication requirements.

### 4.2 StrongBox Keymaster with TEE Fallback
ClipVault attempts to generate keys inside a dedicated hardware Security Element (`StrongBox`) whenever available. On devices lacking StrongBox hardware, `StrongBoxUnavailableException` is caught and generation seamlessly falls back to the standard Trusted Execution Environment (TEE):

```kotlin
try {
    keyGenerator.init(builder.setIsStrongBoxBacked(true).build())
    keyGenerator.generateKey()
} catch (e: StrongBoxUnavailableException) {
    keyGenerator.init(builder.setIsStrongBoxBacked(false).build())
    keyGenerator.generateKey()
}
```

### 4.3 API Level Differences for User Authentication
Android Keystore authentication APIs changed significantly across supported versions:
- **API 30+ (Android 11+):**
  Uses `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL)`. Setting timeout to `0` enforces per-use authentication, requiring a cryptographic authentication ticket from `BiometricPrompt.CryptoObject` for every operation.
- **API 26-29 (Android 8.0 - 10):**
  Uses `setUserAuthenticationValidityDurationSeconds(-1)`, which also enforces per-use cryptographic unlock on older API levels.

### 4.4 Biometric Enrollment Invalidation Trade-Off
In `AndroidKeystoreProvider`, `setInvalidatedByBiometricEnrollment(false)` is explicitly specified.

**Rationale:**
Setting `setInvalidatedByBiometricEnrollment(true)` automatically destroys keystore keys if the user enrolls a new fingerprint or face. While desirable in high-paranoia contexts, real-world Android devices frequently invalidate keys unintentionally during OEM system updates, sensor re-calibrations, or minor biometric adjustments.

Because ClipVault maintains the master passphrase wrap as the primary recovery mechanism, setting this to `false` prevents catastrophic accidental lockouts while keeping the hardware key protected against extraction outside the secure element.

### 4.5 Biometric Convenience vs Master Passphrase Recovery Hierarchy
1. **Canonical Root of Trust**: The user's Master Passphrase is the single canonical root for vault recovery. The VMK is wrapped under a KEK derived via PBKDF2-HMAC-SHA256 (>= 600,000 iterations).
2. **Convenience Layer**: Biometric unlock is strictly an optional convenience wrap. An AES-256-GCM hardware key (`clipvault_vault_wrap`) in AndroidKeyStore wraps a copy of the VMK and requires biometric authorization (`BIOMETRIC_STRONG`) on each use.
3. **Decoupled Key Rotation**: Changing the master passphrase only re-wraps the VMK with the new KEK. The underlying VMK does not change, meaning all existing vaulted data and active biometric wraps remain functional.
4. **Resilience to Biometric Failure**: If device biometrics are altered, invalidated, or locked out, the user simply authenticates with their master passphrase, which never relies on the Keystore.

---

## 5. Brute-Force & Denial-of-Service Defense

### 5.1 Passphrase Attempt Limiter
To prevent offline brute-force attacks via the app UI, `PassphraseAttemptLimiter` enforces exponential backoff:
- Attempts 1–3: No delay (0 ms)
- Attempt 4: 5-second cooldown
- Attempt 5: 30-second cooldown
- Attempt 6: 1-minute cooldown
- Attempt 7: 5-minute cooldown
- Attempt 8: 15-minute cooldown
- Attempt 9+: 1-hour cooldown (maximum cap)

Timestamps and failed attempt counts are persisted in `noBackupFilesDir/clipvault_vault_attempts.json`. Successful authentication clears failed attempt counts immediately.

### 5.2 Zero-Memory Hygiene
Plaintext secrets and cryptographic keys are never handled as immutable `java.lang.String` objects in the cryptographic core:
- Secrets are wrapped in `SecretBytes`, an `AutoCloseable` structure that zeros its internal `ByteArray` via `Arrays.fill(bytes, 0.toByte())` upon closure or garbage collection.
- Passphrases are received as `CharArray` and zeroed out immediately after key derivation using `CharArray.wipe()`.
- Constant-time comparison (`MessageDigest.isEqual`) is used for all sensitive token checks to mitigate timing side-channel attacks.

---

## 6. Strict No-Recovery Policy

ClipVault operates on zero-knowledge cryptographic principles:
1. **No Master Backdoor:** There is no alternate master key, cloud recovery service, or vendor escrow.
2. **Loss of Passphrase:** If a user forgets their passphrase and biometric authentication is unavailable or invalidated, **all encrypted vault data is permanently unrecoverable**.
3. **No Key Overwrite:** If a key file exists but cannot be decrypted, the app will never silently overwrite it. The user must explicitly confirm complete vault deletion if they wish to start over.

---

## 7. Database Encryption at Rest (SQLCipher)

ClipVault encrypts the entire Room database at rest using SQLCipher Community Edition (`net.zetetic:sqlcipher-android`).

### 7.1 Cipher Configuration & Raw Key Rationale
- **Cipher:** AES-256 in CBC mode with per-page HMAC-SHA512 authentication.
- **Page Size:** 4096 bytes (with 16 KB ELF alignment for Android 15 compatibility).
- **Raw Key Format (`x'<64 hex chars>'`):**
  SQLCipher by default applies 256,000 iterations of PBKDF2-HMAC-SHA512 when provided a string passphrase. However, ClipVault's DB key is already a 256-bit cryptographically secure random key generated via `SecureRandom` and protected by AndroidKeyStore. Passing the key in raw hex format (`x'<hex>'`) instructs SQLCipher to skip internal PBKDF2 key derivation and directly apply the 256 bits as the AES key. This avoids 150–200 ms of redundant CPU overhead during cold start without diminishing entropy.
- **Secrets Hygiene:**
  Passphrase byte arrays passed to `SupportOpenHelperFactory` are immediately zeroed in memory using `java.util.Arrays.fill(bytes, 0.toByte())`.

---

## 8. Plain to Encrypted Database Migration Algorithm

When upgrading an existing install from unencrypted SQLite to encrypted SQLCipher, ClipVault performs an atomic, verifiable migration:

1. **Prerequisite Key Retrieval:**
   Obtains or generates the 256-bit DB key from `DbKeyManager`. If key access fails (e.g., Keystore unavailable), migration immediately stops with `DatabaseFailure.KEY_UNAVAILABLE` without modifying any files.
2. **Free Disk Space Verification:**
   Ensures available storage is at least 2.5x the combined size of the database file and its WAL/SHM files. If space is insufficient, aborts with `DatabaseFailure.DISK_FULL`.
3. **WAL Checkpoint:**
   Executes `PRAGMA wal_checkpoint(TRUNCATE)` on the plain database using SQLCipher opened with an empty passphrase.
4. **Encrypted Temp Database Creation:**
   Opens the plain database, attaches `clipvault.db.enc.tmp` with the raw AES key (`ATTACH DATABASE '<tmp>' AS encrypted KEY "x'<hex>'"`), executes `SELECT sqlcipher_export('encrypted')`, copies `PRAGMA user_version`, and detaches.
5. **Multi-Point Verification:**
   Opens `clipvault.db.enc.tmp` using the raw key and verifies:
   - `PRAGMA integrity_check` returns `"ok"`.
   - Exact row count matches for `clips` and `clips_fts` against the plain database.
   - `PRAGMA user_version` matches the plain database.
   If verification fails, deletes `clipvault.db.enc.tmp` and fails closed with `DatabaseFailure.MIGRATION_FAILED`.
6. **Atomic File Swap & Room Open Validation:**
   Renames `clipvault.db` to `clipvault.db.plain.bak`, renames `clipvault.db.enc.tmp` to `clipvault.db`, and purges stale `-wal` and `-shm` files. Opens the encrypted database through Room (`SELECT 1`) to ensure full Room compatibility before deleting the backup.
7. **Secure Backup Disposal:**
   Overwrites `clipvault.db.plain.bak` with zeros (best-effort wear-leveling mitigation) before deleting it and its journal files.
8. **Resumable Crash Recovery:**
   On startup, `PlainToEncryptedMigrator` detects leftover artifacts:
   - Plain DB + leftover `.tmp` -> Deletes `.tmp` and migrates cleanly.
   - Missing DB + leftover `.bak` -> Verifies `.tmp` if present, otherwise restores `.bak` to `clipvault.db`.
   - Encrypted DB + leftover `.bak` -> Verifies DB opens, then securely deletes `.bak`.




---

## 9. Vault Entry Storage Format & Cryptographic Binding (v3)

In schema version 3, the `vault_entries` table stores encrypted vault items with strong cryptographic binding to row metadata.

### 9.1 Schema Columns & Sensitivity Categorization

| Column | Type | Storage Sensitivity | Description |
| :--- | :--- | :--- | :--- |
| `id` | `INTEGER PRIMARY KEY AUTOINCREMENT` | Non-sensitive | Row unique identifier. Included in AAD. |
| `type` | `TEXT` | Low sensitivity | `VaultEntryType` enum name (`LOGIN`, `CARD`, etc.). Included in AAD. |
| `title` | `TEXT` | Low sensitivity | Plaintext user-facing entry label. Required for fast search/ordering while unlocked. |
| `subtitle` | `TEXT` | Low sensitivity | Masked hint only (e.g. `•••• 1234`, `u***@domain.com`). Never contains raw secret data. |
| `payloadBlob` | `BLOB` | **Confidential** | Serialized `CryptoEnvelope` bytes containing AES-256-GCM ciphertext + 128-bit tag. |
| `payloadVersion` | `INTEGER` | Non-sensitive | Schema version of the payload (currently 1). |
| `folderId` | `INTEGER` | Non-sensitive | Container folder reference. |
| `isFavorite` | `INTEGER` | Non-sensitive | Pinned/favorite boolean flag. |
| `createdAt` | `INTEGER` | Non-sensitive | Millisecond creation timestamp. |
| `updatedAt` | `INTEGER` | Non-sensitive | Millisecond update timestamp. |
| `lastUsedAt` | `INTEGER` | Non-sensitive | Millisecond last-accessed timestamp. |
| `deletedAt` | `INTEGER` | Non-sensitive | Soft-delete timestamp for vault trash. |

### 9.2 Associated Authenticated Data (AAD) & Row Binding

Every encrypted payload blob is authenticated under AAD:
$$\text{AAD} = \text{toBigEndianBytes}(\text{id}) \mathbin{\Vert} \text{UTF8}(\text{type.name})$$

- **Blob-Swapping Prevention:** If an attacker swaps `payloadBlob` between row 1 and row 2, AES-GCM tag verification fails because the AAD includes the row `id`.
- **Type-Confusion Prevention:** If an attacker changes the `type` column from `CARD` to `LOGIN`, decryption fails because the `type` is authenticated in the AAD.

### 9.3 Atomic Insert Flow (Placeholder Pattern)

Because the row `id` is generated by SQLite upon insertion, new entries use a two-step transactional pattern:
1. Begin SQLite transaction.
2. Insert placeholder entity with an empty `payloadBlob` (`ByteArray(0)`). SQLite assigns the auto-generated `id`.
3. Compute $\text{AAD} = \text{VaultAad.compute}(\text{id}, \text{type})$.
4. Encrypt the serialized JSON payload under the derived entries subkey with the computed AAD.
5. If encryption fails, abort and roll back the transaction immediately (leaving zero placeholder rows in the database).
6. If encryption succeeds, execute `vaultDao.updateBlob(id, envelopeBytes, payloadVersion, now)` and commit.

### 9.4 Payload Serialization & Forward Compatibility

Payloads are serialized to JSON using `kotlinx.serialization` with tolerant parsing:
- `schemaVersion` is stored as an integer field within the JSON object and checked prior to deserialization.
- Unknown schema versions fail with typed `VaultError.UnsupportedPayloadVersion`.
- `ignoreUnknownKeys = true` ensures forward-compatible addition of future fields without breaking older entries.
- Intermediate `ByteArray` buffers containing decrypted JSON bytes are immediately zeroed in memory via `Arrays.fill(bytes, 0)`.

---

## 10. Portable Encrypted Backup Cryptography (v1)

Full specification documented in [`docs/backup-format.md`](backup-format.md).

### 10.1 Key Derivation & Passphrase Independence
- **Separation of Trust**: Backups do not reuse the device VMK. They are protected by an independent, user-chosen backup passphrase.
- **KDF Pipeline**:
  1. PBKDF2-HMAC-SHA256 with 600,000 iterations and a fresh 16-byte random salt per backup.
  2. HKDF-Expand with context `"clipvault-backup-v1"` deriving a 256-bit AES-GCM key.
  3. Master PBKDF2 keys are wiped immediately after HKDF expansion.

### 10.2 Chunk Streaming & Nonce Discipline
- **Chunk Size**: 64 KiB plaintext stream (GZIP-compressed JSON Lines).
- **Nonce Scheme**: 96-bit nonces composed of a 4-byte random file prefix and an 8-byte monotonic big-endian counter ($0, 1, 2, \dots$).
- **AAD Cryptographic Binding**: Each chunk binds the 44-byte plaintext header, the 8-byte chunk counter, and a 1-byte `isFinal` flag.
- **Verification Guarantee**: Tampering with header fields, reordering chunks, or truncating the file before the final chunk causes AES-GCM authentication tag failure (`WRONG_PASSPHRASE_OR_CORRUPT`).

