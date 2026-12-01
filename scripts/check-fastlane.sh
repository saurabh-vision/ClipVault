#!/usr/bin/env bash
# check-fastlane.sh — Validates F-Droid / Fastlane metadata presence and length limits
set -euo pipefail

export LC_ALL=C.UTF-8
export LANG=C.UTF-8

echo "==> Checking Fastlane metadata limits..."

check_file_length() {
    local file="$1"
    local max_len="$2"
    local desc="$3"

    if [ ! -f "$file" ]; then
        echo "ERROR: Missing metadata file: $file" >&2
        return 1
    fi

    # Read content length in characters using UTF-8 aware wc -m
    local len
    len=$(tr -d '\r\n' < "$file" | wc -m)

    if [ "$len" -gt "$max_len" ]; then
        echo "ERROR: $file ($desc) exceeds limit! Current: $len chars, Max allowed: $max_len chars." >&2
        return 1
    fi
    echo "  [OK] $file: $len / $max_len chars ($desc)"
}

LOCALES=("en-US" "hi-IN")

for loc in "${LOCALES[@]}"; do
    echo "Checking locale: $loc"
    check_file_length "fastlane/metadata/android/$loc/title.txt" 30 "title"
    check_file_length "fastlane/metadata/android/$loc/short_description.txt" 80 "short_description"
    check_file_length "fastlane/metadata/android/$loc/full_description.txt" 4000 "full_description"
    check_file_length "fastlane/metadata/android/$loc/changelogs/1000001.txt" 500 "changelog"
done

echo "==> All Fastlane metadata checks passed successfully!"
exit 0
