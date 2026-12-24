#!/usr/bin/env bash
# macOS only. Builds libpdfk.a for a Blood target (macos-arm64 | ios-sim-arm64 | ios-arm64) into $OUT (default build/ios/<target>).
set -euo pipefail
cd "$(dirname "$0")/.."
T="${1:-macos-arm64}"; OUT="${OUT:-build/ios/$T}"; mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
(cd core && blood pkg lock >/dev/null && blood build pdfkit --emit staticlib --target "$T" --emit-header "$OUT/pdfk.h" -o "$OUT/libpdfk.a")
echo "$OUT/libpdfk.a"
