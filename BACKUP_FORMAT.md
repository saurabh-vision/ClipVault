# ClipVault Encrypted Backup Format (v1)

ClipVault backups (`.cvbak`) are **100% offline**, authenticated, streaming encrypted archives.

## 1. Binary Layout

```
+----------------------------------------------------------+
| Plaintext Header (44 bytes, big-endian)                  |
+----------------------------------------------------------+
| Encrypted Chunk 0 (AES-256-GCM + 16B GCM tag)            |
+----------------------------------------------------------+
| Encrypted Chunk 1 (AES-256-GCM + 16B GCM tag)            |
+----------------------------------------------------------+
| ...                                                      |
+----------------------------------------------------------+
| Final Encrypted Chunk N (isFinal = 1, AES-256-GCM + tag) |
+----------------------------------------------------------+
```

### Plaintext Header (44 bytes)

| Offset | Size | Field | Description |
| --- | --- | --- | --- |
| 0 | 4 B | Magic | ASCII `CVBK` (`0x43 0x56 0x42 0x4B`) |
| 4 | 2 B | Format Version | Unsigned 16-bit integer (`1`) |
| 6 | 2 B | KDF ID | `1` = PBKDF2-HMAC-SHA256 |
| 8 | 4 B | Iterations | PBKDF2 iteration count (default `600,000`) |
| 12 | 16 B | Salt | Cryptographically random per-backup salt |
| 16 | 4 B | Chunk Size | Plaintext chunk size in bytes (default `65,536`) |
| 20 | 4 B | Nonce Prefix | Random 4-byte prefix for chunk nonces |
| 24 | 20 B | Reserved | Zero-filled reserved bytes (verified/bound in AAD) |

## 2. Key Derivation

1. User enters a backup password (never stored, never reused silently from the Vault master password).
2. `masterKey = PBKDF2-HMAC-SHA256(password, salt, iterations, 256 bits)`
3. `backupKey = HKDF-Expand(masterKey, info = "clipvault-backup-v1", 256 bits)`

## 3. Authenticated Chunk Encryption (AES-256-GCM)

- **Plaintext Stream:** UTF-8 JSON Lines (`.jsonl`), GZIP-compressed (`BackupManifest` first, followed by selected `FolderEntity`, `ClipEntity`, `TemplateEntity`, and encrypted `VaultEntry` records).
- **Vault Secrets:** Vault entries remain encrypted; restoring Vault entries requires an unlocked `VaultSession`.
- **Nonce (12 bytes):** `noncePrefix (4 B) || chunkCounter (8 B, big-endian, 0..N)`
- **AAD (53 bytes):** `headerBytes (44 B) || chunkCounter (8 B, big-endian) || isFinal (1 B: 0x00 or 0x01)`
- **Truncation & Reordering Defense:** Binding `headerBytes`, `chunkCounter`, and `isFinal` into every chunk's AAD guarantees that any header tampering, chunk reordering, or mid-stream truncation fails GCM authentication immediately.

## 4. Safety Caps & Atomic Restore

- **Hostile Input Caps:** Max file size `500 MiB`, max decompressed size `256 MiB`, max record line `10 MiB`, max records `100,000`.
- **Restore Transaction:** All database writes during Merge or Replace restore execute inside a single Room/SQLCipher transaction (`TransactionRunner.inTransaction`), rolling back automatically if any error occurs mid-restore.
