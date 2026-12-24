# blood-pdf-kit

PDF processing for React Native through each OS's own PDF engine, with a small [Blood](https://github.com/anomalyco/blood) core.
No PDFium is bundled.

- **iOS:** PDFKit and CoreGraphics.
- **Android:** the platform `PdfRenderer` (text, search, forms and passwords on Android 15+).
- **Blood core (`core/`):** page count, split/extract, merge and raw text on `pkg/pdf`, exposed as a C ABI (`pdfk_*`). It behaves the same on both platforms; raw text is not usable on most real documents and split/merge fail on about 16% of a stress corpus (see the gate report).

Status: **paused.** A value gate on the Blood core (see [docs/gate/value-gate.md](docs/gate/value-gate.md)) found it about 3x faster than pdf-lib on Node on large files (like-for-like, one machine) but less reliable (84% vs 98% of a 254-file corpus) and not better on memory. The React Native package is not ready and no release is planned until that is resolved. Merge and split already exist elsewhere: react-native-pdf-jsi (native, PDFium) and pdf-lib / @cantoo/pdf-lib (pure JS, more reliable on our corpus), and iOS PDFKit does it for free. The 'Why' table below compares only with react-native-pdf; see docs/features.md for the wider field. The native engines, the Blood core and the C ABI are built and tested.
The React Native surface is not published yet: it depends on [blood-react-native](https://github.com/NeOMakinG/blood-react-native), which has not shipped packaging.
Until then you use the Kotlin and Swift APIs below directly. See [docs/adr/0001-scope.md](docs/adr/0001-scope.md) for scope and non-goals.

## Why

| | react-native-pdf (~990k/week) | blood-pdf-kit |
|---|---|---|
| Native code added on Android arm64 | 5.2 MB (2.6 MB compressed) of PDFium | 0.32 MB (0.17 MB compressed), plus the bridge runtime (not measured yet) |
| Text search, text extraction | no (react-native-pdf-renderer 4.0.0-next adds search) | platform engines only (iOS; Android 15+); the Blood core's raw text is not usable |
| Merge, split, extract pages | no | yes, but less reliable than pdf-lib (84% vs 98% on a 254-file stress corpus) |
| Form-field reading | no | yes (iOS; Android 15+) |
| Render speed | PDFium | PdfRenderer, within ~6% on the emulator: no speed claim |
| Viewer component | yes | **no** (headless in v0.1) |

Other libraries are closer than react-native-pdf: see the competitor table in [docs/features.md](docs/features.md) (by OS version and against other npm packages) and [BENCHMARKS.md](BENCHMARKS.md).

## Feature support

| Feature | iOS | Android 9-14 | Android 15+ |
|---|---|---|---|
| Open, page count, size, render to PNG/JPEG | yes | yes | yes |
| Password, text, search, form fields | yes | no (`E_UNSUPPORTED`) | yes |
| Metadata, outline, rotate | yes | not yet | not yet |
| Split/extract, merge (Blood core) | yes, ~84% of a 254-file stress corpus (pdf-lib: 98%) | same | same |
| Raw text (Blood core) | not usable: fails on most real fonts (23% of Latin files reach 90% recall) | same | same |

`PdfRendererPreV` could bring the Android 15 features to Android 12-14 with SDK extension 13. It is in the code behind `PdfEngine.experimentalPreV`,
untested on hardware, and not counted as support.

## Quick start (native)

Prerequisites: Blood v0.0.22 on `PATH`; for Android, an NDK 27+ in `ANDROID_NDK_HOME`.

Android:
```sh
scripts/build_android_native.sh          # libpdfk.so + JNI shim into android/lib/src/main/jniLibs
cd android && ./gradlew :lib:assembleRelease
```
```kotlin
val engine = PdfEngine()
val doc = engine.open(path, password = null)
engine.renderToFile(doc, i = 0, width = 1080, format = "jpeg", quality = 85, path = out)
val hits = engine.search(doc, "invoice")            // Android 15+
val firstTwo = PdfCore.select(File(path).readBytes(), "1-2")   // any version
val merged = PdfCore.merge(listOf(a, b))
engine.close(doc)
```

iOS (Swift package in `ios/`):
```sh
scripts/build_ios_native.sh ios-arm64    # libpdfk.a
(cd ios && BLOOD_PDFK_LIB=$PWD/../build/ios/ios-arm64 swift build)   # host build; links the core and enables PdfCore. For devices build in Xcode with the same variable
```
```swift
let engine = PdfEngine()
let doc = try engine.open(path: path, password: nil)
let hits = try engine.search(doc, query: "invoice")
try engine.renderToFile(doc, page: 0, width: 1080, to: out)
let merged = try PdfCore.merge([a, b])
```

## API

Engine (platform; handles are ints, errors are `E_*` codes):

| Function | iOS | Android |
|---|---|---|
| `open(path[, password])`, `open(data)` | yes | path only |
| `close`, `pageCount`, `pageSize` | yes | yes |
| `renderToFile(page, width, format, quality, path)` | yes | yes |
| `text(page)`, `search(query, limit)` | yes | Android 15+ |
| `formFields()` | yes | Android 15+ |
| `metadata()`, `outline()`, `rotate(pages, degrees, to)` | yes | not yet |

Errors (Kotlin and Swift engines; core errors are `E_CORE_<code>` in Kotlin and `PdfCoreError.code` in Swift, encrypted files are `-12`): `E_NOT_FOUND`, `E_INVALID_PDF`, `E_LOCKED`, `E_WRONG_PASSWORD`, `E_BAD_HANDLE`, `E_BAD_PAGE`, `E_RENDER`, `E_WRITE`, `E_ARG`, `E_UNSUPPORTED`.
Render limits: width up to 16384 px and 64 megapixels.

Core (`PdfCore`): `pageCount`, `checkSpec`, `select(pdf, "1-3,5,8-")`, `merge([pdf])`, `text` (`text` is not usable on most real documents, see the gate report). The C ABI is documented in [docs/abi.md](docs/abi.md).
Core limits: encrypted files are rejected (`E_UNSUPPORTED`), text covers simple fonts only, and 16% of the stress corpus could not be processed (invalid xref and other parse errors).

## TypeScript API

[ts/index.ts](ts/index.ts) is the public contract (no bridge types). It is typechecked in CI; the implementation lands when the React Native package runs through the bridge.

## Tests

| Layer | What runs | Command | Result when last run |
|---|---|---|---|
| Blood core | 5 unit tests (count, select, merge, bad spec, garbage) | `cd core && blood test` | 5/5 |
| C ABI | every `pdfk_*` export, stable error codes, trap behaviour, size-probe protocol | `scripts/test_abi.sh` | pass |
| iOS engine and core binding | 12 XCTests: open, errors, password, metadata, text, search, render PNG/JPEG, rotate, outline, forms, concurrency, core ops | `cd ios && swift test` (add `BLOOD_PDFK_LIB` for core tests); `scripts/test_ios_sim.sh` for the simulator | 12/12 on macOS and iOS Simulator |
| Android engine and core binding | 15 instrumented tests (the arm64 Blood core runs under the emulator's ARM translation, because Blood only targets android-arm64; minSdk is 28): render, password, text, search, forms, limits, close race, 60-page scroll memory ceiling, core ops, >64 KiB output retry | `cd android && ./gradlew :lib:connectedDebugAndroidTest` (API 35 emulator) | 15 run, 1 skipped by design |
| CI | core, C ABI, TS typecheck, Swift tests on macOS and Android emulator tests on GitHub Actions (iOS Simulator run is manual) | `.github/workflows/ci.yml` | see the Actions tab |

Not covered yet: React Native e2e (waiting on the bridge), physical devices, Android 12-14, x86_64 Android natively.

## Benchmarks

Emulator numbers (API 35 x86_64, not a phone; PDFium is about 2x faster on the cold first page and slightly faster per page; PdfRenderer opens faster warm). Engine-level, same app, fresh process per run. Raw data in [bench/receipts.json](bench/receipts.json); method in [BENCHMARKS.md](BENCHMARKS.md).

| Metric | PdfRenderer | PDFium (react-native-pdf) |
|---|---|---|
| Page render, 1080 px, median | 4.47 ms | 4.22 ms |
| Cold open (first open in a fresh process, includes library load) | 17.2 ms | 15.8 ms |
| Cold first page | 13.5 ms | 6.9 ms |
| Warm open (repeat opens in one process) | 0.36 ms | 9.8 ms |
| Peak PSS, bitmap per page / reused | 48 / 51 MB | 44 / 47 MB |
| Native code added, arm64 | 0.32 MB (0.17 MB gz) | 5.2 MB (2.6 MB zip) |

Against react-native-pdf specifically we claim a native-size advantage, not a rendering speed advantage; other packages already cover merge/split/search (see docs/features.md).
Still to come: a full minimal-app APK/IPA delta including the bridge runtime, and physical-device numbers.

## Known limits

See [docs/known-issues.md](docs/known-issues.md). Contributing: [CONTRIBUTING.md](CONTRIBUTING.md). Changes: [CHANGELOG.md](CHANGELOG.md). License: MIT.
