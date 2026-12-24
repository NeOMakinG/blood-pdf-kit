# ADR 0001: Scope and differentiation

Status: superseded by docs/gate/value-gate.md (2026-12-24): its claim that no package offers these features was wrong, and the Blood core did not pass the value gate

## Context (step 0 spike, npm and GitHub data, 2026-12-24)

| Package | Downloads/week | Notes |
|---|---|---|
| react-native-pdf | ~990k | Viewer only. Bundles PDFium on Android (AndroidPdfViewer + pdfiumandroid). 400+ open issues. Open: text search (requested since 2018), Android native memory leak, new-architecture failures, password-file failures. |
| react-native-blob-util | ~1.34M | File transfer. No PDF features. |
| react-native-pdf-renderer | ~92k | Android PdfRenderer and iOS PDFKit viewer. No text, search or editing. |
| @react-native-documents/viewer | ~56k | Opens the system viewer. Nothing programmable. |
| react-native-pdf-thumbnail | ~44k | Thumbnails only. |
| react-native-pdf-lib | ~1.3k | Last release 2020. Ships a 56 MB package. |

No incumbent offers text extraction, search, merge, split, rotate, metadata, outline or form reading.
No package combines them behind one small API.

## Decision

Go. Differentiation comes from capability (the processing and text features above) and from added app size
(no bundled PDFium; use PDFKit/CoreGraphics on iOS and PdfRenderer/androidx.pdf on Android).

## Scope (v0.1)

- Open (path or bytes), password unlock, page count and sizes.
- Render a page or thumbnail to an image file or bytes.
- Metadata and outline.
- Text extraction and search (iOS: PDFKit; Android: androidx.pdf where available, otherwise reported as unsupported).
- Split, merge, rotate, page extract.
- Form-field reading.
- Shared validation and page-range logic in Blood, exposed through the `@export` C ABI.

## Non-goals

- Creating PDFs from scratch, OCR, signing, and a custom viewer UI in v0.1.
- Bundling PDFium or any large third-party binary.
- Text extraction on Android devices without androidx.pdf (PdfRenderer cannot read text). This is documented as a known limit.

## Risks

- Blood issues #417 (jni/objc dependents refused), #689 (no Android staticlib) and the cdylib bugs. Native code stays in Kotlin and Objective-C/Swift layers that call the Blood C ABI. Workarounds go in `docs/known-issues.md`.
- The bridge repo is still moving. The core and native layers are built standalone first.
