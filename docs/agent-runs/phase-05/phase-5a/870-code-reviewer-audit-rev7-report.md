# Record 870: code-reviewer 5A-REVIEW-805-M (order 869): REQUEST_CHANGES on pre-push audit rev 7 (two LOW regressions)

The orchestrator stored this report, condensed. The reviewer had no shell and opened only the permitted pool/ files.

## Findings G-1 to G-5

| Finding | Status | Note |
|---|---|---|
| G-1 | Resolved | The control discriminates between rev 6 and rev 7. |
| G-2 | Resolved | The control discriminates. |
| G-3 | Resolved | The control discriminates. |
| G-4 | Resolved | The decompression controls are non-vacuous. Both guard branches assert their stop reason. |
| G-5 | Resolved, except for one docstring sentence | See I-1. |

The orchestrator confirmed that the rev 7 tool and controls SHA-256 values in the controls output equal the files on disk: `6a0614c0…` and `2e980092…`.

## New findings

| ID | Severity | Finding |
|---|---|---|
| R-1 | LOW (regression) | `NAME_TYPED` no longer reads a typed declaration followed by `=>`. Example: `case apiKey: String => "<secret>"`. Rev 6 caught it. |
| R-2 | LOW (regression against rev 5) | The trailing-backslash strip before the path test exempts a value that ends in a listed extension followed by backslashes. Example: a shell line continuation after `PASSWORD=…txt`. |
| N-1 | INFO (residual) | An 11-character value after `:=` is no longer read. This falls under "values under 12 characters". |
| W-1 | LOW | There is no control that isolates reading 2, and no control for the strip. |
| I-1 | INFO | When a compressed stream fails part way (a bad CRC, a corrupt block), its partial output is discarded. Only the raw bytes are scanned. This is not a regression. The docstring overstates the behaviour. |

The audit on the final HEAD (G-6) is still the push gate.

**Disposition:** rev 8 (record 871) addresses R-1, R-2, W-1 and I-1.
