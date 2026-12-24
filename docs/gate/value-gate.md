# Value gate for a Blood-core-only processing kit (option C)

Date: 2026-12-24. Question: is the pure Blood core (`pkg/pdf` on Blood v0.0.22) worth shipping as a React Native page-processing kit
(extract/split, merge, raw text), against pdf-lib and the alternatives? Gate (set by the coordinator): at least 3x faster OR 3x less peak memory than the best JS option on large files,
AND a corpus success rate no worse than pdf-lib's. Borderline results are reported as measured.

**Result: the gate is not met. Correctness fails, memory does not pass, text is not usable, and the speed half passes only narrowly once timing is made like-for-like.**

Corrections after an independent review (kept here on purpose): (a) the first draft compared Blood's call-only timer with pdf-lib timers that include file I/O; the like-for-like ratio is now given (about 3x);
(b) 25 of Blood's 40 failures are one parser quirk, disclosed in section 4; (c) form and outline rows mean "file processed", not "structure preserved" (every tool drops /AcroForm and /Outlines when extracting pages).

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
  (a baseline run that loads the script with the base64 string but does not decode or run the PDF work, so the real cost is somewhat higher). Hermes memory figures for the large file are therefore not meaningful; its inner times are.
  Node (V8 JIT) is the favourable case for JS in the large rows.
- Not measured: react-native-pdf-jsi in an app (needs a full React Native build), peak memory inside a real app, Android devices.

Known harness limits (from review): the pass criterion treats an unavailable render comparison as not failed (0 Blood outputs had no render comparison); text recall is a word-multiset metric (no order, no false positives, `\w+` tokens are crude for CJK); the text table's "reference words < 5" bucket is not proven to be graphics-only; PDFium rows were run after, not interleaved with, the others; failure causes in section 4 are error codes and one verified cluster, not full root-cause analyses.

## 3. Speed and memory (Mac mini M4, native)

Inner time = time of the operation inside the process. **Blood's inner time covers only the C ABI call; file read/write are outside it, whereas the pdf-lib, PDFium and PDFKit timers include file I/O.**
Whole-process wall time (below) includes process start and I/O for every tool, but also each runtime's start-up (Node about 40 ms, Python about 38 ms), so it penalises the interpreted tools; the fairest single figure is the in-process time of JS/PDFium tools (which includes file I/O) against Blood's whole process (which includes launch and I/O). RSS = peak resident set of the process; Blood and pdf-lib/Node hold the input in memory, PDFium and PDFKit open by path.

| Case | Blood core | PDFKit | PDFium (pypdfium2) | pdf-lib on Node | pdf-lib on Hermes |
|---|---|---|---|---|---|
| 5 pages, extract | 0.1 ms / 2 MB | 24 ms / 22 MB | 2.1 ms / 24 MB | 7.0 ms / 72 MB | 4 ms / 58 MB |
| 100 pages, extract | 0.2 ms / 4.5 MB | 64 ms / 23 MB | 7.2 ms / 25 MB | 20.7 ms / 75 MB | 25 ms / 70 MB |
| 100 pages, merge | 0.7 ms / 12 MB | 195 ms / 26 MB | 26 ms / 28 MB | 45.6 ms / 80 MB | 74 ms / 79 MB |
| 69 MB scan, extract half | **5.7 ms / 141 MB** | 261 ms / 114 MB | 15.7 ms / 93 MB | **68.5 ms / 180 MB** | 446 ms / n.m. |
| 69 MB scan, merge x2 | **21 ms / 554 MB** | 924 ms / 233 MB | 59.6 ms / 232 MB | **215 ms / 355 MB** | 1706 ms / n.m. |

Whole-process wall time on the 69 MB file (median of 7): extract Blood 22.5 ms, PDFium 55.8, pdf-lib/Node 142, PDFKit 268, pdf-lib/Hermes 5901; merge Blood 69.9, PDFium 97.6, pdf-lib/Node 290, PDFKit 932, pdf-lib/Hermes 12294.

Reading:
- **Speed: borderline.** Like-for-like on the M4 (Node's in-process time including file I/O, versus Blood's whole process including launch and I/O): 68.5 ms / 22.5 ms = 3.0x for extract and 215 / 69.9 = 3.1x for merge. The inner-call-only ratios (12x, 10x) overstate it, and whole-process wall for Node (142/290 ms) is unfair to JS because it includes Node start-up that an app does not pay. Against pdf-lib on Hermes the inner times differ by about 80x (446 vs 5.7 ms) and 80x (1706 vs 21 ms), with I/O excluded on both sides. Against PDFium on the same basis (its in-process time with I/O vs Blood's whole process) PDFium is slightly faster: 15.7 vs 22.5 ms extract, 59.6 vs 69.9 ms merge; on inner call only Blood is 2.7x/2.8x faster. Whole-process wall time penalises Python start-up (about 38 ms) and is not used here.
  An independent re-run by a reviewer on a loaded Linux x86 host, with matched accounting, saw only about 1.4-1.5x over pdf-lib/Node, so the margin is hardware dependent and the 3x bar is not robust.
- **Peak memory: fails.** Extract is 141 MB vs 180 MB for pdf-lib/Node (1.3x less) and 93 MB for PDFium. Merge is 554 MB, which is **more** than pdf-lib/Node (355 MB) and 2.4x PDFium (232 MB). There is no 3x memory advantage.
- PDFKit on iOS does the same job for free: about 12x (extract) and 13x (merge) slower end to end on the large file, with less memory on merge (233 vs 554 MB) and similar on extract (114 vs 141 MB).
- Hermes memory on the large file is dominated by embedding the input (704 MB before any work), so it is not reported; small/medium Hermes RSS is also mostly that baseline. Hermes inner times are valid, Hermes is not slower than Node in every row (5-page extract: 4 ms vs 7 ms).
- Blood's merge keeps both the inputs and the framed copy in memory (about 138 MB extra at this size); a leaner wrapper would lower it but not below pdf-lib/Node's 355 MB at this size.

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

- **Failure rate is 40 files (15.7%) against 4 for pdf-lib.** Blood's errors on the 40: invalid xref (-3) 28 files, syntax (-16) 3, bad decompress (-11) 2 (both Flate streams that fail to decode; unsupported filters would be -12), invalid stream (-6) 2, and single cases of -2, -5, -13. Only 12 of the 40 are flagged damaged by qpdf.
- **One cluster explains 25 of the 40 (found in review):** 24 `bitmap-*.pdf` JBIG2 test files and `issue17871_top_right.pdf` have an intact xref but a free entry written `0000000000 65536 f`. `pkg/pdf` rejects generation numbers above 65535 (`parse/xref.blood`).
  With that single constant relaxed in a scratch copy, all 25 passed our validation. So the fair reading is: **as shipped 214/254 (84.3%); excluding the 25-file cluster 214/229 (93.4%) vs pdf-lib 225/229 (98.3%); with the quirk fixed upstream about 239/254 (94.1%) vs 98.4%.**
  Even then Blood is 4-5 points behind pdf-lib, and it has no xref reconstruction for genuinely broken files. The criterion still fails, by 14 points as shipped and about 4-5 points with the quirk fixed.
- Two outputs were produced but flagged: `issue269_1.pdf` (render difference 12.27, identical for **every** tool, the source has optional-content properties) and `issue11651.pdf` (the source already contains an undecodable stream). These are not Blood-specific.
- 237 of the 254 files have one page, so "extract the first half" copies the whole document for most of them; on the 17 multi-page files Blood passes 14 and pdf-lib 17.
- Links and widget annotations on the extracted pages were kept by every tool (counted per file). **The forms and outlines rows mean "the file was processed"; every tool drops the document-level /AcroForm and /Outlines when extracting pages**, which the harness did not compare.
- The gate said "no worse than pdf-lib": **fail**, by 14 points.
- These failures are upstream limits of `pkg/pdf` in Blood v0.0.22, not bugs in this kit's wrapper, and they might improve in later Blood releases.

## 5. Text

Reference: PDFium text (pypdfium2), on the 77 corpus files that have extractable reference text (the other 177 have fewer than 5 reference words; Blood returns Unsupported on 72 of them, so many do contain text).

| Script | Files | Blood errors | Blood median word recall | Blood >= 90% | poppler pdftotext median recall |
|---|---|---|---|---|---|
| Latin | 70 | 52 (45 unsupported fonts, 7 parse/decompress errors) | 0.00 | 16 (23%) | 1.00 |
| Other non-Latin | 4 | 4 | 0.00 | 0 | 1.00 |
| Right-to-left | 2 | 2 | 0.00 | 0 | 0.50 |
| CJK | 1 | 1 | 0.00 | 0 | 1.00 |

Blood's raw text refuses documents with Type0/embedded/ToUnicode fonts, which covers every font type most documents use (not measured on a representative sample). It is **not good enough for search or for feeding an LLM**, so the text claim is dropped.
It would also not give Android below 15 a useful text path.

## 6. Verdict against the gate

| Criterion | Required | Measured | Result |
|---|---|---|---|
| Speed vs best JS on large files | >= 3x faster, or | like-for-like 3.0x extract, 3.1x merge vs pdf-lib on Node on the M4 (inner call only: 12x/10x; 1.4-1.5x on a reviewer's loaded x86 host, not in the receipts); about 80x vs pdf-lib on Hermes | borderline: right at the bar, hardware dependent |
| Peak memory vs best JS on large files | >= 3x less, or | 1.3x less (extract), 1.6x more (merge) | fail |
| Corpus success rate | no worse than pdf-lib | 84.3% vs 98.4% as shipped (93.4% vs 98.3% excluding a 25-file parser quirk) | **fail** |
| Text useful for search/LLM | good enough, else drop | 23% of Latin files >= 90% recall, 0% otherwise | drop |

The speed advantage is real on large files but modest end to end, and the correctness criterion fails with or without the quirk. Per the gate, this points to option B.
Where the core could still matter: very large files where JS is slow and memory is not the limit, if a later `pkg/pdf` release repairs broken xrefs and supports more filters/fonts.

Receipts: `bench/gate/receipts/`. Harness: `bench/gate/` (build_hermes.sh, corpus.py, correctness.py, speed.py, text_gate.py, make_large.py, blood_cli.c, pdflib_cli.mjs, swift_pdfkit/).
