#!/usr/bin/env bash
# Build libpdfk.so (Blood core, android-arm64) and the JNI shim into android/lib/src/main/jniLibs/arm64-v8a.
# Needs: blood on PATH (v0.0.22), ANDROID_NDK_HOME pointing at an NDK >= 27.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME}"
OUT=android/lib/src/main/jniLibs/arm64-v8a
mkdir -p "$OUT"
(cd core && blood pkg lock >/dev/null && blood build pdfkit --emit cdylib --target android-arm64 --opt z --lto full -o "../$OUT/libpdfk.so")
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$TC/aarch64-linux-android28-clang" -shared -fPIC -O2 -Wall -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -o "$OUT/libpdfk_jni.so" android/lib/src/main/cpp/pdfk_jni.c -L"$OUT" -lpdfk
"$TC/llvm-strip" "$OUT/libpdfk.so" "$OUT/libpdfk_jni.so"
"$TC/llvm-readelf" -lW "$OUT/libpdfk.so" "$OUT/libpdfk_jni.so" | grep -E "LOAD" | awk '{print $NF}' | sort -u | grep -qx 0x4000 || { echo "libs are not 16 KB aligned" >&2; exit 1; }
ls -l "$OUT"
