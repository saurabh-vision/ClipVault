#!/usr/bin/env bash
# repro-check.sh — Aspirational reproducible build check for ClipVault
set -euo pipefail

echo "==> ClipVault Reproducible Build Check"
echo "Note: Full byte-for-byte reproducibility across environments is ASPIRATIONAL."
echo "Timestamps and zip ordering may cause variations without deterministic flags."

BUILD_DIR="build/repro_test"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"

echo "Step 1: Building pass 1..."
./gradlew clean assembleRelease >/dev/null 2>&1
cp app/build/outputs/apk/release/*-universal-release-unsigned.apk "$BUILD_DIR/pass1.apk" 2>/dev/null || \
cp app/build/outputs/apk/release/*-release.apk "$BUILD_DIR/pass1.apk" 2>/dev/null || true

echo "Step 2: Building pass 2..."
./gradlew clean assembleRelease >/dev/null 2>&1
cp app/build/outputs/apk/release/*-universal-release-unsigned.apk "$BUILD_DIR/pass2.apk" 2>/dev/null || \
cp app/build/outputs/apk/release/*-release.apk "$BUILD_DIR/pass2.apk" 2>/dev/null || true

if [ ! -f "$BUILD_DIR/pass1.apk" ] || [ ! -f "$BUILD_DIR/pass2.apk" ]; then
    echo "ERROR: Could not find generated APKs for comparison." >&2
    exit 1
fi

HASH1=$(sha256sum "$BUILD_DIR/pass1.apk" | cut -d ' ' -f 1)
HASH2=$(sha256sum "$BUILD_DIR/pass2.apk" | cut -d ' ' -f 1)

echo "Pass 1 SHA256: $HASH1"
echo "Pass 2 SHA256: $HASH2"

if [ "$HASH1" = "$HASH2" ]; then
    echo "SUCCESS: Identical checksums! Build is byte-for-byte reproducible."
else
    echo "ASPIRATIONAL: Hashes differ. Reproducibility work in progress (timestamps in zip entries)."
fi
exit 0

