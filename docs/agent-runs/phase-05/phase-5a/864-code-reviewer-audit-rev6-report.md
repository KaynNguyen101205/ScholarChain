# Record 864: code-reviewer 5A-REVIEW-805-K (order 863): REQUEST_CHANGES on pre-push audit rev 6

Stored by the orchestrator and condensed here. The findings are kept in substance. The reviewer had no shell, opened only the permitted pool/ files, and copied no identifier.

## Verified

- **Controls.** The controls output matches record 861: 137 positives and 15 negatives, with every exit code as expected.
- **F-1 (partly).** Both of review 857's inputs are now flagged, and each control discriminates.
- **F-2.** Every requested control is present and non-vacuous. The guard control now blinds only the pattern.
- **F-3.** Every NON_TEXT blob is scanned. A BOM-decode failure now falls back to the raw bytes.
- **F-4.** All six corrected reasons match their lines.
- **F-5.** The transcript method matches the tool's line hash, and `origin/main` is `234cc8c`.
- **F-6.** The counts are 63 = 51 + 10 + 2.
- **F-7.** Every new form is detected, and widening INT_TOKEN adds no false negative.

## Findings

| ID | Severity | Finding |
|---|---|---|
| G-1 | MEDIUM | **Residual of F-1.** A value that runs past `&` and holds a placeholder swallows a later real assignment on the same line, because `finditer` resumes after the whole value. Example: `?api_key=YOUR_API_KEY&access_token=<secret>`. Rev 4 caught it. |
| G-2 | MEDIUM | **New false negative.** Rev 6 excluded `\` from the value class, so a JSON-escaped secret is missed. Example: `{"api_secret":"Q9kz\/Lm3…"}`. Rev 5 caught it. |
| G-3 | LOW | **New false negative.** The typed-declaration group is tried first. When it matches, the untyped reading is never evaluated. Example: `password: Abc123xyz789=notdigits_here`. |
| G-4 | LOW | **Weak or missing controls.** The bz2, xz and zlib branches have no control with planted content, and neither does the broken-stream fallback. The guard's stop reason is not asserted, and its identifier-shape branch has no control. |
| G-5 | INFO | A dead conditional (two identical branches), and stale or overstated docstring lines. |
| G-6 | INFO | No rev 6 run on the real repository exists yet. The rerun on the final HEAD is the gate. |

## Remaining known false negatives, for the human

**Compressed content not unpacked:**
- content inside zip, 7z, zstd, parquet and PDF streams;
- nested compression;
- later members of concatenated gzip, bz2 or xz streams;
- anything past 64 MiB.

NON_TEXT still blocks in every one of these cases, so a blob disposition on such a file is the human's decision.

**UTF-16 or UTF-32 without a byte-order mark.**

**CREDENTIAL limits:**
- values under 12 characters, values without a digit, and values containing a placeholder substring;
- names with other suffixes (passphrase, credential, auth, bearer);
- multi-line or block secrets;
- a PEM body without its BEGIN line;
- generic typed declarations such as `Option[String] = Some(…)`.

**Scope:** HEAD only. Other refs pushed alongside it are not audited.

## Disposition

The orchestrator writes rev 7 for G-1 to G-5 (record 868), reruns the controls, and runs the audit on the final HEAD.
