#!/usr/bin/env bash
# check-no-secrets.sh — Ensures no keystore files or raw private keys are tracked in git
set -euo pipefail

echo "==> Checking for committed secrets or keystore files..."

# 1. Check for tracked keystore files
FOUND_KEYSTORES=$(git ls-files | grep -E '\.(jks|keystore|p12|pfx)$' || true)
if [ -n "$FOUND_KEYSTORES" ]; then
    echo "ERROR: Forbidden keystore / certificate files found in git tracking:" >&2
    echo "$FOUND_KEYSTORES" >&2
    exit 1
fi

# 2. Check for tracked keystore properties or credentials
FOUND_CRED_FILES=$(git ls-files | grep -E '(keystore\.properties|local\.properties|secrets\.properties)$' || true)
if [ -n "$FOUND_CRED_FILES" ]; then
    echo "ERROR: Forbidden credentials properties files found in git tracking:" >&2
    echo "$FOUND_CRED_FILES" >&2
    exit 1
fi

# 3. Check for private keys in files
FOUND_PRIVATE_KEYS=$(git grep -I -E -e '-----BEGIN (RSA|EC|OPENSSH|DSA|PGP)? *PRIVATE KEY-----' || true)
if [ -n "$FOUND_PRIVATE_KEYS" ]; then
    echo "ERROR: Private key pattern detected in repository:" >&2
    echo "$FOUND_PRIVATE_KEYS" >&2
    exit 1
fi

echo "OK: No committed keystores or private key secrets found."
exit 0

