#!/usr/bin/env bash
# check-notices.sh — Verifies THIRD_PARTY_NOTICES.md coverage of runtime libraries
set -euo pipefail

NOTICES_FILE="THIRD_PARTY_NOTICES.md"

if [ ! -f "$NOTICES_FILE" ]; then
    echo "ERROR: Missing $NOTICES_FILE!" >&2
    exit 1
fi

echo "==> Checking $NOTICES_FILE coverage..."

REQUIRED_DEPS=(
    "SQLCipher"
    "Tesseract4Android"
    "ZXing"
    "Kotlin"
    "Jetpack Compose"
    "Room"
    "Hilt"
)

MISSING=0
for dep in "${REQUIRED_DEPS[@]}"; do
    if grep -iq "$dep" "$NOTICES_FILE"; then
        echo "  [OK] Found notice for $dep"
    else
        echo "  [FAIL] Missing third-party notice for: $dep" >&2
        MISSING=$((MISSING + 1))
    fi
done

if [ "$MISSING" -gt 0 ]; then
    echo "ERROR: $MISSING required third-party notices missing in $NOTICES_FILE." >&2
    exit 1
fi

echo "OK: All primary third-party dependencies are documented in $NOTICES_FILE."
exit 0

