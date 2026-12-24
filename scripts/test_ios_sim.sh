#!/usr/bin/env bash
# macOS only. Runs the Swift tests on an iOS Simulator with the Blood core (ios-sim-arm64) linked.
# Usage: scripts/test_ios_sim.sh [simulator-name-or-udid]  (default: first booted device)
set -euo pipefail
cd "$(dirname "$0")/.."
DEV="${1:-booted}"
OUT="${OUT:-build/ios/ios-sim-arm64}" scripts/build_ios_native.sh ios-sim-arm64 >/dev/null
cd ios
BLOOD_PDFK_LIB="$(cd .. && pwd)/build/ios/ios-sim-arm64" xcodebuild test -scheme BloodPdfNative \
  -destination "platform=iOS Simulator,id=$(xcrun simctl list devices "$DEV" -j | python3 -c 'import sys,json;d=json.load(sys.stdin)["devices"];print(next(x["udid"] for v in d.values() for x in v if x["state"]=="Booted"))' 2>/dev/null || echo "$DEV")" 2>&1 | tail -n 40
