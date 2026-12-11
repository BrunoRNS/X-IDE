#!/bin/sh
set -eu

root="${XIDE_CLEAN_TMP_ROOT:-/tmp}"
uid="${XIDE_SANDBOX_UID:-65534}"

if [ ! -d "$root" ]; then
    exit 0
fi

find "$root" -mindepth 1 -maxdepth 1 -uid "$uid" -exec rm -rf -- {} + 2>/dev/null || true
