# Benchmarks

Raw data: [`bench/receipts.json`](bench/receipts.json). Harness: [`bench/android`](bench/android).

## Methodology

- **Hardware: an Android emulator, not a phone.** QEMU/KVM x86_64, API 35 google_apis image, 3 GB RAM, on a 20-thread Linux x86-64 host.
  Numbers are relative, not absolute. Device numbers are pending a physical phone.
- **What is compared:** the two Android *engines* in an identical bare Kotlin app, not the full npm packages yet.
  `platform` is `android.graphics.pdf.PdfRenderer`, which this kit and react-native-pdf-renderer use.
  `pdfium` is `io.legere:pdfiumandroid:1.0.32`, which react-native-pdf 7.x bundles.
- **Fixture:** `scripts/make_bench_fixture.py`, 60 pages of dense text and vector art, rendered at 1080 px width (ARGB_8888, about 6 MB per page).
- **Method:** each measurement is a fresh process (`am force-stop`, then `am instrument`). Medians over 15 (timing) or 9 (memory) runs. Both engines clear bitmaps with `eraseColor`.
  Memory is sampled with the page bitmap live.
- **Correction note:** an earlier harness cleared bitmaps through `Canvas.drawColor`, which keeps pixels alive until GC and produced a false 388 MB peak for PdfRenderer. That result was discarded.

## Results (emulator)

| Metric | PdfRenderer (platform) | PDFium |
|---|---|---|
| Cold open (first engine in process, includes library load) | 17.2 ms | 15.8 ms |
| Cold first page | 13.5 ms | 6.9 ms |
| Warm open (repeat opens in the same process) | 0.36 ms | 9.8 ms |
| Warm first page | 5.1 ms | 5.2 ms |
| Page render, 1080 px, median | 4.47 ms | 4.22 ms |
| Peak PSS, new bitmap per page | 48 MB | 44 MB |
| Peak PSS, one reused bitmap | 50 MB | 47 MB |

Reading: render speed and memory are at parity. We claim no speed win. Cold start is slightly worse for the platform engine on first page.
Warm opens are faster on the platform engine.

## App size (arm64)

| | Added native code | Zip-compressed |
|---|---|---|
| react-native-pdf (libpdfium + libpdfiumandroid, arm64) | 5.2 MB | 2.6 MB |
| blood-pdf-kit Blood core (arm64, stripped) | 0.32 MB | 0.17 MB |

Not included yet: the bridge runtime (Nitro) and the Kotlin layer on our side, and react-native-blob-util on theirs. A full minimal-app APK/IPA delta
will be added when the bridge packages. The 18 KB APK in the receipts is an engine-only bench app with no kit code and is not a kit figure.
iOS size is not measured yet; both approaches use PDFKit, so no iOS size difference is expected.

## Reproduce

```sh
python3 scripts/make_bench_fixture.py bench/android/app/src/androidTest/assets/bench.pdf
cd bench/android && gradle :app:assemblePlatformDebug :app:assemblePdfiumDebug :app:assemblePlatformDebugAndroidTest :app:assemblePdfiumDebugAndroidTest
MODES="timing memAlloc memReuse" N=15 ./run_mem.sh
```
