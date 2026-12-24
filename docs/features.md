# Feature matrix

## By platform and minimum OS version

"Core" means the Blood core (`pkg/pdf`), which is pure code and works on every OS version the app supports.
"Platform" means the OS engine.

| Feature | Source | iOS (PDFKit) | Android 9-14 (API 28-34) | Android 15+ (API 35+) |
|---|---|---|---|---|
| Open, page count, page size | platform | iOS 15+ | yes | yes |
| Render page to PNG/JPEG | platform | yes | yes | yes |
| Password-protected files | platform | yes | no (`E_UNSUPPORTED`) | yes |
| Text extraction | platform | yes | no | yes |
| Text search with rects | platform | yes | no | yes |
| Form-field reading | platform | yes | no | yes |
| Metadata, outline | platform | yes | not yet | not yet |
| Rotate pages | platform | yes | not yet | not yet |
| Page count, split/extract pages, merge | core | via C ABI (about 84% of a 254-file stress corpus; pdf-lib 98%) | same | same |
| Raw ASCII text (no OS engine) | core | not usable on most real fonts | same | same |

Core limits: no encrypted files (`E_UNSUPPORTED` / -12), simple fonts only for text. See `pkg/pdf` limits.
Android 12-14 with SDK extension 13 could use `PdfRendererPreV`. The adapter exists behind `PdfEngine.experimentalPreV`
but is untested on hardware, so it does not count as support.

## Against other npm packages

Sources: npm metadata and each package's README or docs (checked 2026-12-24). Cells come from documentation, not our own testing of those packages.

| Package | Downloads/wk | Engines | Viewer | Text search | Password | Forms | Merge/split/extract | Native size claim |
|---|---|---|---|---|---|---|---|---|
| react-native-pdf 7.0.5 | ~990k | PDFium (Android), PDFKit (iOS) | yes | no | yes | no | no | 5.2 MB PDFium (arm64) |
| **react-native-better-pdf 1.3.1** | ~564k | PdfRenderer, PDFKit (Nitro Views) | yes | yes (Android 15+, or 12-14 with ext 13 via PdfRendererPreV) | yes (same rule) | read, fill, export | no (documented: page images, metadata, outline) | ~2.1 MB per ABI (their README), plus nitro-modules ~1 MB |
| react-native-pdf-jsi 6.2.2 | ~124k | PDFium (Android, ~23 MB downloaded at build), PDFKit (iOS) | yes | yes | yes | yes | yes (merge, split, extract, compress) | large (PDFium) |
| react-native-pdf-renderer 3.2.0 (4.0.0-next) | ~92k | PdfRenderer, PDFKit | yes | 4.0.0-next adds search | 4.0.0-next adds it | no | no | none (platform engines) |
| react-native-pdf-light 3.2.1 | ~55k | PdfRenderer, CGPDFDocument | yes | no | no | no | no | none |
| react-native-pdf-thumbnail 2.0.0 | ~44k | PdfRenderer, PDFKit | no | no | no | no | no | none |
| @react-native-documents/viewer 4.1.0 | ~56k | QuickLook / system | system preview | no | system | no | no | none |
| expo-pdf-text-extract 1.1.0 | ~5.5k | PDFKit, PDFBox | no | text extraction only | ? | no | no | PDFBox (Android) |
| pdf-lib 1.17.1, @cantoo/pdf-lib 2.11.1 | ~41M, n/a | pure JS | no | no | no (no text extraction) | no | fill/read | yes (copy pages) | none (JS) |
| react-native-pdf-lib 1.0.0 | ~1.3k | native PDF libs | no | no | no | no | modify/create (last published 2020) | 56 MB package |
| @pdftron/react-native-pdf | ~11k | commercial SDK | yes | yes | yes | yes | not documented in its API.md | commercial licence |
| **blood-pdf-kit** (headless, paused) | new | PdfRenderer, PDFKit, Blood core | no | platform engines: iOS; Android 15+ (core raw text unusable) | iOS; Android 15+ | read (iOS; Android 15+) | core select/merge, about 84% corpus success vs 98% for pdf-lib | 0.32 MB core (arm64), bridge runtime unmeasured |

Honest reading: react-native-better-pdf (Sept 2026) uses the same engines and the same Android version rules as this kit and already covers viewing, search, passwords and forms.
react-native-pdf-jsi covers merge/split/extract but with PDFium.
The kit's page processing (select, merge) in a small Blood core is faster on large files but less reliable than pdf-lib (84% vs 98% on a stress corpus), and its raw text is not usable on most fonts; see docs/gate/value-gate.md. Native size claims cover the core only; the bridge runtime is unmeasured.
It is not a viewer and does not replace react-native-better-pdf; it can sit beside one.
