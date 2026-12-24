# C ABI (`pdfk_*`, version 1)

All functions are binary-safe: pass `(ptr, len)` slices. Return values are `i64`: `>= 0` success, `< 0` error code.
Output-writing calls return the **full** output length; if it exceeds your capacity nothing was written, so call again with a larger buffer.
Input and output buffers must not overlap. A call that traps (for example overlapping buffers) returns `0` and records a trap:
check `blood_cdylib_last_trap() == 0` after calls when you cannot guarantee the contract.

| Function | Result |
|---|---|
| `pdfk_version()` | `1` |
| `pdfk_page_count(data)` | page count |
| `pdfk_check_spec(spec, total)` | number of selected pages (>= 1) |
| `pdfk_select(data, spec, out)` | output length (split / extract / reorder) |
| `pdfk_merge(frames, out)` | output length; `frames` = repeated `[u32 LE len][pdf bytes]` |
| `pdfk_text(data, out)` | output length; raw ASCII text (pkg/pdf limits) |

Errors: -1 InvalidHeader, -2 MissingStartXref, -3 InvalidXref, -4 InvalidTrailer, -5 InvalidObject, -6 InvalidStream,
-7 UnexpectedEof, -8 DepthLimitExceeded, -9 CycleDetected, -10 ObjectNotFound, -11 BadDecompress, -12 Unsupported
(for example encrypted files), -13 InvalidPageTree, -14 InvalidPageRange, -15 LimitExceeded, -16 Syntax,
-17 bad merge frame, -18 argument is not UTF-8.
