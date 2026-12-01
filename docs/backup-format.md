# ClipVault Encrypted Backup File Format (v1)

## 1. Overview & Security Goals

ClipVault encrypted backups (`.cvbak`) provide an authenticated, tamper-evident, offline export of clips and vault entries. The format is designed with zero trust toward untrusted storage providers and hostile inputs:

1. **End-to-End Cryptographic Authentication**: Every chunk is encrypted and authenticated with AES-256-GCM.
2. **Tamper, Reordering, and Truncation Resistance**: Modifying any header byte, swapping/dropping chunks, or truncating the file before the final authenticated chunk immediately fails validation with `WRONG_PASSPHRASE_OR_CORRUPT`.
3. **No Ciphertext Oracles**: A single generic error (`WRONG_PASSPHRASE_OR_CORRUPT`) is emitted for bad passphrases and corrupt payloads to prevent key-verification or padding oracles.
4. **Hostile Input Hardening**: Bounded streaming protects against decompression bombs (zip bombs), memory exhaustion, and integer overflows.
5. **Separation of Passphrases**: Backups are encrypted with a user-chosen backup passphrase, deliberately separated from the device Vault Master Key (VMK).

---

## 2. Binary Layout

A `.cvbak` file consists of a 44-byte fixed plaintext header followed by one or more sequential AES-256-GCM encrypted chunks.

```
+-------------------------------------------------------------------+
|                        HEADER (44 bytes)                          |
+-------------------------------------------------------------------+
| Offset | Size (bytes) | Type        | Description                 |
|--------|--------------|-------------|-----------------------------|
| 0      | 4            | ASCII       | Magic: "CVBK" (0x4356424B)  |
| 4      | 4            | UInt32 (BE) | Format version: 1           |
| 8      | 4            | UInt32 (BE) | KDF ID: 1 (PBKDF2-SHA256)   |
| 12     | 4            | UInt32 (BE) | KDF Iterations: e.g. 600,000|
| 16     | 16           | Bytes       | Salt: 16 cryptorandom bytes |
| 32     | 4            | UInt32 (BE) | Chunk size: 65,536 (64 KiB) |
| 36     | 4            | Bytes       | Nonce Prefix: 4 random bytes|
| 40     | 4            | UInt32 (BE) | Header length: 44           |
+-------------------------------------------------------------------+
|                        BODY CHUNKS                                |
+-------------------------------------------------------------------+
For chunk index i = 0, 1, 2, ... N:
| Size (bytes) | Type        | Description                          |
|--------------|-------------|--------------------------------------|
| 4            | UInt32 (BE) | Ciphertext + Tag length (L)          |
| 1            | Byte        | isFinal flag (0x00 or 0x01)          |
| L            | Bytes       | AES-256-GCM ciphertext + 16-byte tag |
+-------------------------------------------------------------------+
```

---

## 3. Cryptographic Specification

### 3.1 Key Derivation
1. **PBKDF2-HMAC-SHA256**:
   - Salt: 16 cryptographically random bytes.
   - Iterations: 600,000 (minimum allowed in production is 600,000; maximum 5,000,000).
   - Key length: 256 bits (32 bytes).
2. **HKDF-Expand (RFC 5869)**:
   - PRK: The 32-byte PBKDF2 output.
   - Info: ASCII bytes `"clipvault-backup-v1"`.
   - Output length: 32 bytes (256-bit AES key).
   - Intermediate PBKDF2 keys are zeroized immediately after subkey derivation.

### 3.2 Nonce Construction (96 bits)
Each chunk is encrypted with a unique 12-byte nonce:
$$\text{Nonce} = \text{NoncePrefix (4 bytes)} \parallel \text{ChunkCounter (8 bytes, Big-Endian UInt64)}$$

**Why counter nonces are safe here:**
- The 4-byte `NoncePrefix` is generated freshly per backup using `SecureRandom`.
- The 64-bit `ChunkCounter` begins at `0L` and increments monotonically per chunk.
- A 64-bit counter cannot overflow in practice ($2^{64} \times 64\text{ KiB} \approx 1\text{ zettabyte}$).
- Because each backup file derives a fresh key from a fresh 16-byte salt, nonce collision across files with the same key is impossible, and counter monotonicity guarantees zero nonce reuse within a single file.

### 3.3 Additional Authenticated Data (AAD)
To cryptographically bind the file structure together, every chunk incorporates 53 bytes of AAD:
$$\text{AAD} = \text{HeaderBytes (44 bytes)} \parallel \text{ChunkCounter (8 bytes, Big-Endian UInt64)} \parallel \text{isFinal (1 byte)}$$

- **Header Tampering**: Any modification to iterations, salt, version, or chunk size causes all chunks' GCM tag verification to fail.
- **Chunk Swapping / Dropping**: The `ChunkCounter` in the AAD and nonce ensures chunks cannot be reordered or omitted without tag failure.
- **Truncation Resistance**: The final chunk must have `isFinal = 0x01`. An attacker who truncates the file causes the stream to end without seeing `isFinal = 0x01`, which the reader rejects as incomplete.
- **Trailing Data Prevention**: The reader verifies EOF immediately following the final chunk (`isFinal = 0x01`). Any extraneous trailing bytes trigger `MALFORMED`.

---

## 4. Plaintext Payload & Record Schema

The plaintext within the encrypted chunks is a **GZIP compressed stream of UTF-8 JSON Lines** (newline-delimited JSON objects).

### 4.1 Record 1: Manifest Record
The first line MUST be the manifest:
```json
{
  "type": "manifest",
  "appVersion": 1,
  "createdAt": 1731000000000,
  "clipCount": 10,
  "vaultCount": 5,
  "templateCount": 4,
  "folderCount": 3,
  "includeTrash": false,
  "schemaVersion": 5
}
```

### 4.2 Folder Record
```json
{
  "type": "folder",
  "folderRef": 1,
  "scope": "CLIPS",
  "name": "Work",
  "iconKey": "work",
  "colorHex": "#3b82f6",
  "displayOrder": 0
}
```
- **Folder Reference (`folderRef`)**: A file-local synthetic integer (1, 2, 3...) that maps items within the backup file to this folder without exposing local database row IDs.
- **Scope (`scope`)**: Target entity collection: `"CLIPS"`, `"TEMPLATES"`, or `"VAULT"`.
- **Name (`name`)**: Trimmed display name (1–40 characters).
- **Icon Key (`iconKey`)**: String key resolving to curated Material icons (falls back to `"folder"` if unrecognized).
- **Color Hex (`colorHex`)**: 6-digit hex string with `#` prefix (e.g. `"#3b82f6"`).
- **Display Order (`displayOrder`)**: Integer controlling folder list ordering.

### 4.3 Clip Record
```json
{
  "type": "clip",
  "content": "Secret text or clipboard history",
  "clipType": "TEXT",
  "source": "MANUAL",
  "sourcePackage": null,
  "flags": 1,
  "copyCount": 3,
  "createdAt": 1731000000000,
  "updatedAt": 1731000000000,
  "lastUsedAt": 1731000000000,
  "expiresAt": null,
  "deletedAt": null,
  "folderRef": 1
}
```
- **Flags Bitmask**:
  - `bit 0` (value 1): `isPinned`
  - `bit 1` (value 2): `isFavorite`
  - `bit 2` (value 4): `isSensitive`
- `folderRef`: Optional file-local integer referencing a folder record with `scope = "CLIPS"`. Omitted or null if unfiled. Local SQLite IDs are excluded.

### 4.4 Vault Record
```json
{
  "type": "vault",
  "entryType": "LOGIN",
  "title": "GitHub",
  "payloadJson": "{\"username\":\"dev@example.com\",\"password\":\"correct-horse\",\"schemaVersion\":1}",
  "isFavorite": true,
  "createdAt": 1731000000000,
  "updatedAt": 1731000000000,
  "lastUsedAt": null,
  "folderRef": 2
}
```
- `payloadJson` contains the decrypted canonical JSON string of the entry payload.
- `folderRef`: Optional file-local integer referencing a folder record with `scope = "VAULT"`.

### 4.5 Template Record
```json
{
  "type": "template",
  "title": "Meeting Notes",
  "body": "Meeting: {Meeting Title}\nDate: {Date}\nAttendees: {Attendees}\n\nKey Decisions:\n- {Decision}\n\nAction Items:\n- [ ] {Cursor}",
  "isFavorite": false,
  "useCount": 0,
  "createdAt": 1731000000000,
  "updatedAt": 1731000000000,
  "lastUsedAt": null,
  "folderRef": 3
}
```
- `folderRef`: Optional file-local integer referencing a folder record with `scope = "TEMPLATES"`.

### 4.6 Forward Compatibility
- Unknown JSON fields in any record are ignored (`ignoreUnknownKeys = true`).
- Unknown record types (lines with unrecognized `"type"`) are skipped without error.
- If `formatVersion > 1`: rejected with `UNSUPPORTED_VERSION`.
- If manifest `schemaVersion > 5`: rejected with `TOO_NEW`.

---

## 5. Hostile-Input Hardening & Bounds

To defend against hostile or corrupted files, strict bounds are enforced before processing:

| Parameter | Constraint | Behavior on Breach |
|---|---|---|
| Maximum File Size | 500 MiB | Reject immediately with `TOO_LARGE` |
| Minimum File Size | 44 bytes | Reject with `WRONG_PASSPHRASE_OR_CORRUPT` |
| Maximum Decompressed Bytes | 256 MiB | Abort immediately during streaming with `TOO_LARGE` (Zip bomb defense) |
| Maximum Record Line Length | 10 MiB | Abort with `MALFORMED` |
| Maximum Record Count | 100,000 | Abort with `TOO_LARGE` |
| PBKDF2 Iterations | 600,000 .. 5,000,000 | Reject with `MALFORMED` |
| Chunk Size | 16 KiB .. 1 MiB | Reject with `MALFORMED` |
| UTF-8 Encoding | Strict decoding | Reject with `MALFORMED` on invalid byte sequences |

---

## 6. Two-Pass Restore Architecture

Restoration uses a two-pass streaming process to guarantee database atomicity:

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant Service as BackupService
    participant Reader as BackupReader
    participant DB as AppDatabase (Room + SQLCipher)

    Note over Service: Pass 1: Stream-Validate
    Service->>Reader: Decrypt & parse all chunks
    Reader-->>Service: Authenticate GCM tags, verify isFinal, parse Manifest
    Service->>User: Display Preview (counts, date, size)

    Note over User,Service: User selects Merge/Replace & confirms
    Note over Service,DB: Pass 2: Atomic Transaction
    Service->>DB: Begin Room withTransaction
    Service->>Reader: Re-stream validated records
    alt Merge Mode
        Service->>DB: Deduplicate clips by ContentHash & update
        Service->>DB: Canonical HMAC comparison for vault entries
    else Replace Mode
        Service->>DB: clipDao.deleteAll() & vaultDao.deleteAll()
        Service->>DB: Insert backup records
    end
    DB-->>Service: Commit transaction
    Service->>User: Display Summary (added, merged, renamed)
```

If any failure occurs in Pass 2 (e.g. vault auto-locks, invalid payload), the single Room transaction automatically rolls back, leaving the database completely unmodified.

---

## 7. Writing a Compatible Reader

Any third-party or command-line reader for `.cvbak` files should follow these exact steps:
1. Read first 44 bytes and check magic `"CVBK"`. Check version == 1, kdfId == 1, iterations $\in [600000, 5000000]$.
2. Derive 32-byte key via PBKDF2-HMAC-SHA256(passphrase, salt, iterations) $\to$ HKDF-Expand(ikm, info = "clipvault-backup-v1", 32).
3. Read chunks sequentially:
   - Read 4-byte big-endian ciphertext length $L$.
   - Read 1-byte `isFinal` flag.
   - Read $L$ bytes ciphertext + tag.
   - Nonce = prefix (4 bytes) + chunkIndex (8 bytes big-endian).
   - AAD = header (44 bytes) + chunkIndex (8 bytes big-endian) + isFinal (1 byte).
   - Decrypt with AES/GCM/NoPadding (128-bit tag).
   - Stop after reading chunk with `isFinal == 1`, and assert EOF on the underlying stream.
4. Feed decrypted plaintext bytes into a standard GZIP decompressor and parse JSON Lines.

