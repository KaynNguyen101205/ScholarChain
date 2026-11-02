# Correction supplement 1 to the Phase 3 acceptance-review package (documentation only)

Order: `00-work-order.txt` in this directory (verbatim). Triggered by an external advisory review of archive SHA-256 `58aa6407fa5ae3ff0d2a15d6817d238b864cab3912196de2cdce2b8c70714262`, which reported that all 482 candidate hashes, 14 package hashes, 108 non-dataset Scala/build snapshot entries and 71 dataset snapshot entries matched.

Rule followed: the original archive, the original package files `00-` to `11-`, the verdicts, the raw outputs and the snapshot hash lists are UNCHANGED and stay as the historical record. Where an original statement is wrong, this supplement supersedes it by name. No sbt, no 941-test rerun, no network, no cache read, no sampling, no staging or commit, no `human-gate.md`, no `commit.txt`.

## 1. Superseded statements (exact old, exact correction)

| Where (original, unchanged) | Statement | Correction |
|---|---|---|
| `08-scoped-decisions-and-limitations.md` section 4, bullet 1 | "No bulk release, observed total size or bulk checksum exists for any source." | WRONG for DBLP. DBLP has an acquired pinned compressed object with registered integrity evidence (section 2 below). OpenAlex, Crossref and ORCID have no acquired bulk artifact (`locally_acquired_artifacts` empty for them) |
| `04-acceptance-matrix.md` A1.1, "Remaining limitation" cell | "Every source readiness is BLOCKED: observed total sizes, bulk checksums and S3 raw prefixes depend on a human acquisition order ..." | Imprecise. Route readiness is BLOCKED for all four sources, but DBLP's observed gzip size and local SHA-256 exist; the missing items are for the other three sources, and S3 raw prefixes (no AWS use) remain unset |
| `04-acceptance-matrix.md` A1.2, "Remaining limitation" cell | "Network paths exercised live exactly once each (DBLP bounded range, one API batch, one ORCID CSV lookup)" | "Range" is wrong. DBLP was the full pinned compressed object fetched with plain GET under explicit request and byte bounds (section 2). The API batch and the ORCID lookup are as stated |
| `08-...` section 4 first bullet and `09-DRAFT-acceptance-note.md` "does NOT establish: ... any bulk snapshot" | reads as if no bulk artifact exists | Replace by: no bulk artifact exists for OpenAlex, Crossref or ORCID; DBLP's gzip is held locally and was only sampled by a bounded prefix, so its full-corpus content is unmeasured |
| `10-proposed-commit-message.txt`, final line | `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` | Removed from the current draft: the order says not to name a specific contributing model without observed evidence (`05-proposed-commit-message-v2.txt`) |
| `datasets/schemas/orcid.md` line 5 ("PLANNED, not run") and line 63 ("13 with an `orcid` string") | stale / ambiguous | Corrected by the dataset-engineer; see section 3. This also closes the reference gap in `06-...` (c) and `07-carried-findings.md` (orcid.md row) |

## 2. DBLP acquisition: facts and what BLOCKED does and does not mean

Observed facts (manifest `datasets.dblp` records; `docs/agent-runs/phase-03/phase-3e-supplement/execution/independent-verification.txt`; `datasets/acquisition-orders/dblp-2026-10-03.yaml`):

- One acquisition, run `dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f`, 2026-11-02T01:46:58Z to 01:58:10Z, host `drops.dagstuhl.de` only, 4 HEAD and 4 GET requests, all HTTP 200, no redirects, 1,107,094,224 body bytes received against a 1,107,094,320 byte cap; downloader exit 0; order status CONSUMED.
- Four objects: `dblp-2026-10-03.xml.gz` (1,107,081,001 bytes), its MD5 sidecar (57), the versioned DTD (13,134) and the DTD's MD5 sidecar (32). Nothing was decompressed.
- Integrity: local SHA-256 of the gzip `20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969` (downloader record plus the orchestrator's independent post-run `sha256sum`); `md5sum` of the gzip `cbd329100ea1bbb2873fa2f6d414ea00`, equal to the published value recorded as supplied external research. The manifest notes the SHA-256 was not recomputed during the 3E closure.
- Transfer form: the full pinned compressed object, requested as an ordinary GET to completion under explicit bounds. It was not a Range request and not a partial-object download. Evidence for the form: the received gzip size equals the recorded `size_bytes`; the downloader (`datasets/scripts/acquire_dblp.py`, `dblp_http_transport.py`) contains no Range header, its only partial-read code accounts bytes after a failed read. (This is a read of the scripts' text by the orchestrator; the reviewer was not asked to re-derive it.)
- The gzip and its sidecars live in the ignored cache `datasets/cache/dblp/2026-10-03/`, not in the repository; the repository holds the registered hashes and sizes.

Meaning of BLOCKED: a source's route readiness is BLOCKED while its prerequisites (notably SP-ACQUISITION-WORK-ORDER, reopened at the 3E closure) are open. That setting stops FUTURE transfers: the downloader refuses unless the route computes READY, and a new human-issued work order is required. It does not invalidate, reverse or unregister the completed, consumed acquisition or its evidence.

## 3. ORCID schema note (dataset-engineer, work order 3-ACCEPT-DOC-1)

File: `datasets/schemas/orcid.md` only. sha256 before `3d34877a522f8207d2f70a11d27c5ca13ee23a9bc77961b4efe1e5f399c97103`, after `aec097a4ae0e3f5a89f1caf5756a6e9efcfa726558a4c578fcce12c91cf57e16` (orchestrator-observed). Changes: line 5 now states the single lookup HAS RUN and is CONSUMED (HTTP 200, `text/csv;charset=UTF-8`, 63 bytes, header plus one row, OK_RECORDED) with the limits kept (one observed request/response; not general access, not an authenticated identity, not a DBLP-to-ORCID verdict, not linkage yield; no further request; DEC-3 PENDING; readiness BLOCKED). Line 63 is labelled "Historical (Phase 3H/pre-lookup)", the count sentence now says 13 is the `author.orcid` strings only (the historical sidecar list, under-reports, hash-pinned) and points to `datasets/schemas/orcid-sample-inventory.md` as authoritative (32 occurrences, 19 unique normalized iDs). The orchestrator diffed the file against the frozen candidate copy: lines 5 and 63 only, and the strings asserted by `datasets/tests/test_orcid_csv.py` (lines 313-322) are present once each.
Focused check (dataset-engineer, repo root, `python3 -B -m unittest discover -s datasets/tests -p <module>`): `test_orcid_csv.py` 76 tests OK, `test_orcid_inventory.py` 12 tests OK; the `-m unittest datasets.tests...` import form does not work in this repo because the tests import `dataset_test_support` (an import-path matter, not a content failure). No `__pycache__` created. The orchestrator then reran both modules itself after the review: `08-focused-test_orcid_csv.*` (76 tests OK, exit 0) and `08-focused-test_orcid_inventory.*` (12 tests OK, exit 0), no `__pycache__`. The 941-test suite and sbt were not rerun.
Tests that assert the edited documentation: only `test_orcid_csv.py` (above). No product code, manifest field or sidecar pins the file's hash; only historical evidence lists do (`phase-3i-closure/11-snapshot-before-final-suite.sha256`, `02-candidate-copy-inventory.sha256`, `05-candidate-inventory.sha256`), left unchanged. The current inventory is `07-current-candidate-inventory.sha256` here.

## 4. Documentation delta (changed paths)

Changed by this supplement: `datasets/schemas/orcid.md` (dataset-engineer); `docs/agent-runs/phase-03/README.md` (one-line pointer to this supplement; orchestrator). Added: everything under `docs/agent-runs/phase-03/phase-3-acceptance/supplement-1/`. Unchanged and still hash-listed in the historical `11-package-hashes.sha256`: all other package files.

## 5. Pending

Focused read-only review of sections 1-3 and `01-sample-coverage-assessment.md`: `06-focused-review.md` (APPROVE for this documentation delta only; not human acceptance). Human acceptance of Phase 3 is not given and remains the human's decision (`04-DRAFT-acceptance-note-v2.md`).
