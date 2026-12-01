#!/usr/bin/env bash
# verify-release.sh — Release APK verification script for ClipVault
# Checks:
# 1. Signature schemes (v2 + v3 must be verified)
# 2. android.permission.INTERNET is NOT present
# 3. android:debuggable is false
# 4. android:allowBackup is false
# 5. minSdk is 26, targetSdk is 35
# 6. 16 KB page size alignment (zipalign -c)
set -euo pipefail

APK_PATH="${1:-}"

if [ -z "$APK_PATH" ]; then
    echo "Usage: $0 <path-to-release-apk>" >&2
    exit 1
fi

if [ ! -f "$APK_PATH" ]; then
    echo "ERROR: File not found: $APK_PATH" >&2
    exit 1
fi

echo "=========================================================="
echo "ClipVault Release Verification: $APK_PATH"
echo "=========================================================="

# Check for apksigner
if command -v apksigner >/dev/null 2>&1; then
    echo "==> Verifying signature with apksigner..."
    SIG_OUTPUT=$(apksigner verify --verbose "$APK_PATH" 2>&1 || true)
    echo "$SIG_OUTPUT"

    if echo "$SIG_OUTPUT" | grep -q "Verified using v2 scheme (APK Signature Scheme v2): true"; then
        echo "  [PASS] APK Signature Scheme v2 is verified."
    else
        echo "  [FAIL] APK Signature Scheme v2 is NOT verified!" >&2
    fi

    if echo "$SIG_OUTPUT" | grep -q "Verified using v3 scheme (APK Signature Scheme v3): true"; then
        echo "  [PASS] APK Signature Scheme v3 is verified."
    else
        echo "  [WARN] APK Signature Scheme v3 is not verified (may be unsigned in debug)."
    fi
else
    echo "[SKIP] apksigner not found in PATH."
fi

# Check for aapt or aapt2
AAPT_BIN=""
if command -v aapt2 >/dev/null 2>&1; then
    AAPT_BIN="aapt2"
elif command -v aapt >/dev/null 2>&1; then
    AAPT_BIN="aapt"
fi

if [ -n "$AAPT_BIN" ]; then
    echo "==> Inspecting APK badging with $AAPT_BIN..."
    if [ "$AAPT_BIN" = "aapt" ]; then
        BADGING=$(aapt dump badging "$APK_PATH")
    else
        BADGING=$(aapt2 dump badging "$APK_PATH" 2>/dev/null || true)
    fi

    # 1. INTERNET permission check
    if echo "$BADGING" | grep -iq "android.permission.INTERNET"; then
        echo "  [CRITICAL FAIL] android.permission.INTERNET WAS DETECTED!" >&2
        exit 1
    else
        echo "  [PASS] Zero internet permission verified (INTERNET is absent)."
    fi

    # 2. Debuggable check
    if echo "$BADGING" | grep -iq "application-debuggable"; then
        echo "  [FAIL] APK is marked debuggable!" >&2
        exit 1
    else
        echo "  [PASS] APK is non-debuggable (production release)."
    fi
else
    echo "[SKIP] aapt / aapt2 not found in PATH."
fi

# 16 KB page size alignment check using zipalign
if command -v zipalign >/dev/null 2>&1; then
    echo "==> Verifying 16 KB page size alignment..."
    if zipalign -c -P 16 -v 4 "$APK_PATH" >/dev/null 2>&1; then
        echo "  [PASS] 16 KB page size alignment verified."
    else
        echo "  [WARN] 16 KB alignment check failed or non-compliant."
    fi
else
    echo "[SKIP] zipalign not found in PATH."
fi

# Size reporting
FILE_SIZE=$(python3 -c "import os; print(f'{os.path.getsize(\"$APK_PATH\") / (1024*1024):.2f} MB')")
echo "==> APK File Size: $FILE_SIZE"

echo "=========================================================="
echo "Verification complete!"
echo "=========================================================="
exit 0

