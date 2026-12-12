# ClipVault Documentation

Welcome to the technical documentation repository for **ClipVault**.

## Security, Privacy & Behavior
- [Threat Model](threat-model.md) — Security boundaries, attacker models, and out-of-scope assumptions.
- [Cryptographic Design](crypto-design.md) — SQLCipher, key derivation, key wrapping, and IV generation.
- [Backup Format](../BACKUP_FORMAT.md) — Encrypted backup payload specification and restore verification.
- [Privacy & System Behavior](privacy-and-behavior.md) — Clipboard ingestion, auto-clear, keyboard privacy, layouts, onboarding, and vault lock architecture.
- [Privacy Model](../PRIVACY.md) — Offline guarantees, permission minimization, and telemetry exclusion.

## Core Features & Architecture
- [System Architecture](architecture.md) — High-level architecture, module decomposition, and Clean Architecture.
- [Features Specification](features.md) — Comprehensive technical reference for all 13 features (rules, templates, folders, text tools, generator, TOTP, import, OCR/QR scan, quick access, autofill, vault health, data model, stats).

## Release & Contributing
- [Development Guide](development.md) — Setup, gradle commands, code style, and test suite.
- [Release Guide](../RELEASE.md) — Version formula, ABI offsets, signing configuration, pre-flight checklist, and publishing.
- [F-Droid Publication](fdroid.md) — Fastlane metadata and F-Droid recipe notes.
- [Verification Guide](verify.md) — Verifying signatures, zero-network permissions, and building from source.
