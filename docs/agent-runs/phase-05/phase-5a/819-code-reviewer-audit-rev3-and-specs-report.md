# Record 819: code-reviewer 5A-REVIEW-805-B (order 817): Part A REQUEST_CHANGES (audit rev 3), Part B REQUEST_CHANGES (DRAFT specs)

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer had no shell and opened no forbidden path.

## Part A: push audit rev 3

**Resolved:** F2, F4, F9, F10, F11, F12 and F13 (200 + 242 + 237 + 64 + 173 = 916). F1 and F8 hold for delimited and short rows, JSON `label` members and note tokens.

**The disposition mechanism is safe.** An entry is keyed by blob, line number and line SHA-256. It clears REVIEW_COUNT_FINAL only, and cannot clear another line or file. The single disposition is accurate (record 552: "317").

**CLEAR on `37eb4e5` is meaningful** for the categories as defined. The rev 2 blocking hits were exactly the triaged false positives. The gaps below limit what it covers.

| ID | Severity | Finding |
|---|---|---|
| A1 | MEDIUM | Secret values containing `/` are dropped, yet about 47% of AWS secret keys contain one. Dotted names (`fs.s3a.secret.key`) and the arrow form (`"…" -> "…"`) never match. |
| A2 | MEDIUM | The review-count rule misses: (a) a count followed by `.` or `-pair`; (b) counts inside link text or code spans; (c) a count after a record-list continuation; (d) table data rows without the review word, including the gold-set count tables in D07 and final-report §8.1. |
| A3 | LOW | Prose label words in lower or Title case next to non-candidate protected values become informational only. |
| A4 | LOW | Compressed streams without a listed magic number and with few NUL bytes (zlib, zstd, PDF Flate) are scanned as text. |
| A5 | LOW | Many sub-detectors and boundaries have no control. The controls docstring says rev 2. `push_audit_controls.r2.py` is missing from `superseded/`. |
| A6 | LOW | Cleared lines are not visible in the output. |
| A7 | INFO | (i) Path checks run only on outgoing blobs. (ii) A module-level load failure exits 1, not 3. (iii) A rerun on the final HEAD is required, and the moved D07 line will need a new disposition. |

## Part B: `exact-identifier-v2` and `candidate-features-v3`

**Confirmed:**
- R-B1 and R-B3 are addressed at the specification level.
- The router is consistent with v1 DOI handling.
- The adoption dependencies cited (`source-identifier-assertion-v2`, `UNSUPPORTED_UPSTREAM_POLICY`, MS `UNSUPPORTED_FEATURE_SET`, RR C-5, C-7 and S-4) exist.
- The arXiv grammar facts hold.
- Name order, the vocabulary ban and the catalog sizes (29 and 32) hold.
- Nothing frozen is restated.
- About 60 vectors were recomputed by hand and all match (EI A/R/S/G; CF §9.1, T1–T5, T11, M1–M5, Q1, Q3–Q5).

| ID | Severity | Finding |
|---|---|---|
| B1 | MEDIUM | CF3 Q2, C1 and C3 contradict `blocking-key-v1` §3: a single-token name **has** a family, so K = 4, not 3. |
| B2 | MEDIUM | CF3 §11 omits authoring and accepting `blocking-key-v3`, and its core changes (version constant, `labelPairs`, `supported`, `bindingFor`, candidate ID), which §12 requires. |
| B3 | LOW | "Automatically" for K-scope conflicts relies on CF v1 §2.7's observation list. A successor label must restate §2.7 over the new namespaces. |
| B4 | LOW | §1's character refusal must be stated to bind the four new namespaces only, never the DOI router, so v1 DOI behaviour is kept. |
| B5 | LOW | A GitLab path can exceed 512 UTF-16 units; the `.git` removal versus case-folding order is unstated. |
| B6 | LOW | OQ-EI-3 and OQ-EI-4 are verification tasks, not human decisions. Record 816 omitted OQ-EI-4 and gave the vector count as "about 75"; it is 85. |
| B7 | LOW | Self-citation in `CB(w)` is undefined. |
| B8 | INFO | The placement of the new arXiv rules relative to the DOI side-conflict and uncorroborated rows decides the reason codes. The successor scoring label must fix it. |

## Dispositions

- **Part A:** the orchestrator writes rev 4 (record 821) as a fail-closed design. Every protected value, every non-UTF-8 blob, broadened credential matches and broadened final-document count lines block unless an explicit disposition, keyed to blob, line and SHA-256, clears them. Dispositions are visible in the output. Then re-review.
- **Part B:** entity-resolution-engineer revises both DRAFTs (order 820), then review.
- **Record 816 correction (B6):** there are 85 EI vectors, not about 75. OQ-EI-4 (dataset-engineer to confirm that OpenAlex `primary_location` and `best_oa_location` are always members of `locations`) was omitted.
