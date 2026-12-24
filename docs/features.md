# Feature matrix

## By platform and minimum OS version

"Core" means the Blood core (`pkg/pdf`), which is pure code and works on every OS version the app supports.
"Platform" means the OS engine.

| Feature | Source | iOS (PDFKit) | Android 8-14 (API 26-34) | Android 15+ (API 35+) |
|---|---|---|---|---|
| Open, page count, page size | platform | iOS 15+ | yes | yes |
| Render page to PNG/JPEG | platform | yes | yes | yes |
| Password-protected files | platform | yes | no (`E_UNSUPPORTED`) | yes |
| Text extraction | platform | yes | no | yes |
| Text search with rects | platform | yes | no | yes |
| Form-field reading | platform | yes | no | yes |
| Metadata, outline | platform | yes | not yet | not yet |
| Rotate pages | platform | yes | not yet | not yet |
| Page count, split/extract pages, merge | core | via C ABI | via C ABI | via C ABI |
| Raw ASCII text (no OS engine) | core | via C ABI | via C ABI | via C ABI |

Core limits: no encrypted files (`E_UNSUPPORTED` / -12), simple fonts only for text. See `pkg/pdf` limits.
Android 12-14 with SDK extension 13 could use `PdfRendererPreV`. The adapter exists behind `PdfEngine.experimentalPreV`
but is untested on hardware, so it does not count as support.

## Against other npm packages

Sources: each package's npm metadata and README (checked 2026-12-24). Not every cell was tested by us. `?` means not documented.

| Package | Downloads/wk | Viewer | Render to image | Text/search | Password | Merge/split | Forms | Notes |
|---|---|---|---|---|---|---|---|---|
| react-native-pdf | ~990k | yes | no (`singlePage` view only) | iOS text selection only, no search API | yes | no | no | PDFium on Android; needs react-native-blob-util |
| react-native-pdf-renderer | ~92k | yes | ? | no | ? | no | no | platform engines |
| react-native-pdf-thumbnail | ~44k | no | thumbnails | no | ? | no | no | |
| @react-native-documents/viewer | ~56k | system preview | no | no | system | no | no | |
| react-native-pdf-light | ~55k | yes | ? | ? | ? | no | no | |
| react-native-pdf-lib | ~1.3k | no | no | no | no | create only | no | last release 2022 |
| @pdftron/react-native-pdf, react-native-pspdfkit | ~11k, ~12 | yes | yes | yes | yes | yes | yes | commercial licence, large native SDK |
| **blood-pdf-kit** | new | not in v0.1 (headless) | yes | yes (iOS, Android 15+) | yes (iOS, Android 15+) | yes (core) | read (iOS, Android 15+) | no bundled PDFium |

This kit is headless in v0.1: it renders pages to images and processes documents. It is not a drop-in viewer component.
