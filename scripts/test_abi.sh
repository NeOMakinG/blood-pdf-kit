#!/usr/bin/env bash
# Build the Blood core as a cdylib and run the C ABI test against it.
set -euo pipefail
cd "$(dirname "$0")/.."
BLOOD="${BLOOD:-blood}"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
python3 -I scripts/make_fixtures.py "$T/fx"
(cd core && "$BLOOD" build pdfkit --emit cdylib --emit-header "$T/pdfk.h" -o "$T/libpdfk.so")
cc -std=c11 -I"$T" tests/abi/abi_test.c -L"$T" -lpdfk -Wl,-rpath,"$T" -o "$T/abi_test"
"$T/abi_test" "$T/fx"
