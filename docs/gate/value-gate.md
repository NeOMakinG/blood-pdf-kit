# Value gate for a Blood-core-only processing kit (option C)

Date: 2026-12-24. Question: is the pure Blood core (`pkg/pdf` on Blood v0.0.22) worth shipping as a React Native page-processing kit
(extract/split, merge, raw text), against pdf-lib and the alternatives? Gate (set by the coordinator): at least 3x faster OR 3x less peak memory than the best JS option on large files,
AND a corpus success rate no worse than pdf-lib's. Borderline results are reported as measured.

**Result: the gate is not met. The speed half passes, the correctness half fails clearly, memory does not pass, and text is not usable.**

## 1. Who else does this (npm search, 2026-12-24)

| Package | What | Notes |
|---|---|---|
| pdf-lib 1.17.1, @cantoo/pdf-lib 2.11.1, @pdfme/pdf-lib, @registered/pdf-lib | pure JS create/modify, copy pages, forms | pdf-lib tested in React Native; no text extraction |
| react-native-pdf-jsi 6.2.2 | merge, split, extract, text, forms | native, bundles PDFium (~23 MB download) |
| pdfjs-dist, unpdf | text extraction (pure JS) | no editing |
| @embedpdf/pdfium | PDFium WebAssembly | |
| expo-pdf-text-extract, @paul_sizon/expo-pdf-text-extract | text via PDFKit / PDFBox | PDFBox on Android |
| react-native-better-pdf 1.3.1 | viewer, search, forms | no merge/split documented |
| @amafil/react-native-pdf-toolkit | react-native-pdf fork | |
| iOS PDFKit | page extract/merge is free in the OS | measured below |

## 2. Method and honesty notes

- Corpus: 260 PDFs chosen by a deterministic hash order from the pdf.js test suite (mozilla/pdf.js `test/pdfs`, commit 1086b40; Apache-2.0 repository, per-file provenance varies, so **the files are not redistributed**: see `bench/gate/receipts/corpus-manifest.json` for names, sha256 and features).
  254 are processable (5 encrypted and 1 unopenable are excluded for every tool). It includes 63 xref-stream, 62 object-stream, 52 incremental-update, 31 form, 38 outline, 16 link files and 37 that qpdf flags as damaged, plus some CJK/bidi names.
  The brief asked for at least 200 files: met. It is a pdf.js regression corpus (edge cases), not a sample of typical user documents, so absolute rates are pessimistic for every tool.
- Operations per file: extract the first half of the pages; merge the file with itself. Validation of every output: qpdf check (via pikepdf 9.11), page count, and PDFium render of the first and last output page compared with the source page (mean pixel difference < 8 of 255).
  Loss of links and form widgets was counted per file.
- Tools: Blood core (this repo, native build), pdf-lib 1.17.1 and @cantoo/pdf-lib 2.11.1 on Node 22, PDFium via pypdfium2 5.16 (a proxy for PDFium-based editors such as react-native-pdf-jsi, not that package itself).
  iOS PDFKit was run on the Mac for speed only.
- Speed/memory: Mac mini, Apple M4, 16 GB, macOS 26.7, arm64 native (not the emulator). Each measurement is a fresh process under `/usr/bin/time -l`, 7 interleaved rounds, median and [min-max].
  This is **outside any app**, and **the React Native bridge cost is not included** (JSI/Nitro calls, copying a 69 MB buffer across the bridge would add to every native option).
  Inputs: a 5-page and a 100-page text+vector PDF, and a synthetic 69 MB, 140-page scan-like PDF (noisy JPEG pages). Real scans may differ.
- Hermes: pdf-lib bundles were run in the Hermes CLI (v0.13, `-O`, with `-Xes6-class` because Metro normally transpiles classes). Hermes has no filesystem, so input is embedded as base64, which costs 704 MB of RSS for the large file before any PDF work
  (decode-only baseline). Hermes memory figures for the large file are therefore not meaningful; its inner times are.
  Node (V8 JIT) is faster than Hermes and is the favourable case for JS.
- Not measured: react-native-pdf-jsi in an app (needs a full React Native build), peak memory inside a real app, Android devices.

## 3. Speed and memory (Mac mini M4, native)

Inner time = time of the operation inside the process; RSS = peak resident set of the process (includes the input file held in memory).

| Case | Blood core | PDFKit | PDFium (pypdfium2) | pdf-lib on Node | pdf-lib on Hermes |
|---|---|---|---|---|---|
| 5 pages, extract | 0.1 ms / 2 MB | 24 ms / 22 MB | 2.1 ms / 24 MB | 7.0 ms / 72 MB | 4 ms / 58 MB |
| 100 pages, extract | 0.2 ms / 4.5 MB | 64 ms / 23 MB | 7.2 ms / 25 MB | 20.7 ms / 75 MB | 25 ms / 70 MB |
| 100 pages, merge | 0.7 ms / 12 MB | 195 ms / 26 MB | 26 ms / 28 MB | 45.6 ms / 80 MB | 74 ms / 79 MB |
| 69 MB scan, extract half | **5.7 ms / 141 MB** | 261 ms / 114 MB | 15.7 ms / 93 MB | **68.5 ms / 180 MB** | 446 ms / n.m. |
| 69 MB scan, merge x2 | **21 ms / 554 MB** | 924 ms / 233 MB | 59.6 ms / 232 MB | **215 ms / 355 MB** | 1706 ms / n.m. |

Reading:
- **Speed: passes.** On the large file Blood is 12x faster than pdf-lib on Node for extract and 10x for merge (and about 80x faster than pdf-lib on Hermes). Against PDFium it is 3-4x faster on large files.
- **Peak memory: fails.** Extract is 141 MB vs 180 MB for pdf-lib/Node (1.3x less) and 93 MB for PDFium. Merge is 554 MB, which is **more** than pdf-lib/Node (355 MB) and 2.4x PDFium (232 MB). There is no 3x memory advantage.
- PDFKit on iOS does the same job for free, 40-50x slower on large files but in far less memory than Blood.

## 4. Correctness (254 processable files, all must open in qpdf, have the right page count and render like the source)

| Subset | Blood core | pdf-lib | @cantoo/pdf-lib | PDFium |
|---|---|---|---|---|
| **All processable (extract)** | **214 / 254 (84.3%)** | 250 (98.4%) | 250 (98.4%) | 252 (99.2%) |
| All processable (merge) | 214 (84.3%) | 249 (98.0%) | 249 (98.0%) | 252 (99.2%) |
| Not flagged damaged | 189 / 217 | 215 | 215 | 216 |
| Flagged damaged by qpdf | 25 / 37 | 35 | 35 | 36 |
| Xref streams | 60 / 63 | 63 | 63 | 63 |
| Object streams | 59 / 62 | 62 | 62 | 62 |
| Incremental updates | 50 / 52 | 52 | 52 | 52 |
| Forms | 31 / 31 | 31 | 31 | 31 |
| Outlines | 37 / 38 | 38 | 38 | 38 |
| Links | 15 / 16 | 16 | 16 | 16 |

- **Failure rate is 40 files (15.7%) against 4 for pdf-lib.** Blood's errors on the 40: invalid xref (-3) 28 files, syntax (-16) 3, bad decompress (-11) 2 (LZW/ASCII85/etc. unsupported), invalid stream (-6) 2, and single cases of -2, -5, -13.
  Many are damaged or unusual files that pdf-lib and PDFium repair by rebuilding the xref; `pkg/pdf` does not. Two outputs were produced but wrong (a render mismatch and a stream that fails to decode).
- On what it can open, losses were: **no links or form widgets lost** by any tool in the extract operation (counts per file are in the receipts).
- The gate said "no worse than pdf-lib": **fail**, by 14 points.
- These failures are upstream limits of `pkg/pdf` in Blood v0.0.22, not bugs in this kit's wrapper, and they might improve in later Blood releases.

## 5. Text

Reference: PDFium text, on the 77 corpus files that have extractable reference text (177 files are graphics-only).

| Script | Files | Blood errors | Blood median word recall | Blood >= 90% | poppler pdftotext median recall |
|---|---|---|---|---|---|
| Latin | 70 | 52 (Unsupported fonts) | 0.00 | 16 (23%) | 1.00 |
| Other non-Latin | 4 | 4 | 0.00 | 0 | 1.00 |
| Right-to-left | 2 | 2 | 0.00 | 0 | 0.50 |
| CJK | 1 | 1 | 0.00 | 0 | 1.00 |

Blood's raw text refuses documents with Type0/embedded/ToUnicode fonts, which is most real documents. It is **not good enough for search or for feeding an LLM**, so the text claim is dropped.
It would also not give Android below 15 a useful text path.

## 6. Verdict against the gate

| Criterion | Required | Measured | Result |
|---|---|---|---|
| Speed vs best JS on large files | >= 3x faster, or | 12x extract, 10x merge (vs pdf-lib on Node) | pass |
| Peak memory vs best JS on large files | >= 3x less, or | 1.3x less (extract), 1.6x more (merge) | fail |
| Corpus success rate | no worse than pdf-lib | 84.3% vs 98.4% | **fail** |
| Text useful for search/LLM | good enough, else drop | 23% of Latin files >= 90% recall, 0% otherwise | drop |

The speed advantage is real but alone does not meet the stated bar, because the correctness criterion fails. Per the gate, this points to option B.
Where the core could still matter: very large files where JS is slow and memory is not the limit, if a later `pkg/pdf` release repairs broken xrefs and supports more filters/fonts.

Receipts: `bench/gate/receipts/`. Harness: `bench/gate/` (corpus.py, correctness.py, speed.py, text_gate.py, make_large.py, blood_cli.c, pdflib_cli.mjs, swift_pdfkit/).
