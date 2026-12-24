# Contributing

- Core: `cd core && blood test` (Blood v0.0.22). C ABI: `scripts/test_abi.sh`.
- iOS: `cd ios && swift test` (macOS).
- Android: `cd android && ./gradlew :lib:connectedDebugAndroidTest` with an API 35 emulator running.
- Small conventional commits. Do not commit secrets, hostnames, IPs or local paths.
