# 4K post-run handoff: batch `orcid-works-anchor-2026-11-06-b1` verified, projected and recorded (orchestrator; human order `15`)

**Status:** reviewed post-run handoff, with a code-reviewer **APPROVE**. The approval was conditional on the r7 gate, and the r7 gate now meets every condition (§5).
- No retry, continuation at record 03, cap increase, new batch, network request, deletion, staging, commit or push took place.
- HEAD is `27ec5676484d3271131636e5fd6297ff1f773872`, with 0 staged.
- The 644 exclusions are preserved.

## 1. The human-reported run (order `15`)

The run ended STOPPED / BODY_OVER_CAP, with capture exit 6, and is CONSUMED.
- Record 01: OK_RECORDED.
- Record 02: stopped on the per-body cap.
- Records 03-12: SKIPPED after the stop.
- `tracked_cap_excluded`: 0.
- Batch-record sha256: `54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f`.

## 2. Verification before projection (dataset-engineer, work order 4K-POST-DSE-8; all checks passed)

**Files read.** Only four private files were read, each by its explicit path. None was copied, and none of their content entered any log.

| File | sha256 |
|---|---|
| `batch-record.json` | `54eca6fc…`, which **equals** the human-reported value |
| `requests.jsonl` | `966a9309…` (14 lines) |
| `attempt-started.json` (marker) | `e20819a4…` |
| `record-01.body` | `cd5a2699…`, 11,188 B |

**Pins** in the batch record and the marker all equal the tracked files:
- the issued order `8bf5dcda…`;
- the cohort `bc2156e5…`, N = 12;
- the capture script `7cab3fa3…`, the transport, the body rules, the pilot capture and the selectors.

**Accounting** is 1 + 0 + 1 + 10 = 12, with 2 attempted.
- Record 02 is `BODY_OVER_CAP`: HTTP 200 with no declared length, and the full 1,048,576 B allowance consumed. No body was stored for it.
- Records 03-12 are `AFTER_STOP`.
- `requests.jsonl` agrees with the batch record.

**Body integrity.** The `record-01.body` hash and length equal the recorded pins. Reclassification gives `OK_RECORDED`, and `emptyWorksList` is **false**: 4 work groups and 4 work summaries.

## 3. Projection of record 01 (K-3c (a), frozen 29-DOI scope)

The fixture was produced by the reviewed tool `project_orcid_anchor.py`, sha256 `6d8d0e64…`. It was written to an ignored staging directory and verified there before any copy into a Git-bound path.

**Retention check, against the private body:**
- none of the 21 title, name, URL, client-ID or display-index strings remains;
- none of the 4 put-code values remains;
- none of the 3 non-anchor DOIs remains;
- the body contained no iD belonging to another person;
- non-anchor groups survive as a count only;
- no time of day remains;
- the holder iD is kept, which K-3c (a) and record `12` allow.

**Conformance with `orcid-work-claim-v1`.** The contract rules were re-applied in Python; this is not J02. The one kept summary is admissible:
- doiStatus `ONE`, on an anchor DOI;
- `externalIdTypes` empty (the ISSN is `part-of`);
- `HOLDER_OWN_ID` and `IMPLIED`;
- public visibility, with a four-digit year.

**No claim records were written.** The order defines claims as J02's output, and J02 does not exist yet.

**Git-bound files.** These are registered as `real_samples` entry `orcid-anchor-projection-2026-11-06-b1-record-01`, of the new kind `LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE`, with validator rules:

| File | sha256 |
|---|---|
| `datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json` (3,211 B) | `5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a` |
| `datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json` | `eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6` |

**Coverage**, each figure with its numerator, denominator and unit. Every entry with no observation stays **unresolved**.

| Figure | Value | Unit and denominator |
|---|---|---|
| Claim records written | **0** | J02 is absent |
| Retained work summaries | **1** of 4 in record 01 | work summary. The 1 summary gives **1 admissible `orcid-work-claim-v1` field set** |
| Distinct matching anchor DOIs | **1 / 29** | anchor DOI in the frozen scope |
| Distinct DBLP works represented | **1 / 29** | DBLP anchor work. The 29 anchor DOIs map one-to-one to the 29 works |
| (holder iD, anchor DOI) pairs observed | **1** of the cohort's (iD, anchor DOI) pairs. There are **at least 12** such pairs, one per cohort iD; the exact total was not computed in this stage | pair. Only record 01 was observed |
| iDs observed | **1 / 12** | cohort iD. Record 01 had a non-empty list |
| iDs stopped | **1 / 12** | record 02, `BODY_OVER_CAP`; **unresolved** |
| iDs skipped | **10 / 12** | records 03-12, `AFTER_STOP`; **unresolved**, no observation |
| iDs unresolved | **11 / 12** | |
| Record-01 non-anchor work groups | **3** | count only. Their values are never tracked |

**A replay of the tool after its change.** The projection tool was changed after it ran (`fb45a4f4…`). The change makes its tracked-sample sentinel scan skip its own fixture directory.
- **The as-run version was reconstructed** by reversing that one edit. The reconstruction hashes to **`6d8d0e64…`, a MATCH**: `gates/dse8/f1/project_orcid_anchor.as-run.py`.
- **The change is only the scan.** The unified diff is `gates/dse8/f1/project_orcid_anchor.6d8d0e64-to-fb45a4f4.diff`.
- **The replay under `fb45a4f4` is byte-identical to the fixture.**

## 4. The manifest record and the refusal of a second execution

**The manifest entry** moves from ISSUED to **EXECUTED**, in the 4I-precedent vocabulary:
- `execution`: date 2026-11-07, `consumed_state` CONSUMED, `run_state` STOPPED, `ended_by` **BODY_OVER_CAP**;
- `records`: ok [1]; stopped {2, BODY_OVER_CAP}; skipped {3-12, AFTER_STOP};
- `accounting`: {12, 1, 0, 1, 10, attempted 2};
- `human_report`: order `15`, by sha256;
- `batch_record`: sha256 `54eca6fc…`.

Validator rules were added for the executed form. Readiness reports the blocker **CONSUMED**. DEC-3 prose was updated, and the 4I entry is byte-unchanged.

**A second execution is refused.** The real CLI `--execute --confirm-batch orcid-works-anchor-2026-11-06-b1` was run against the real tree inside a one-off harness, with fail-hard guards on network, mkdir, O_CREAT and write opens (review F9, disclosed here). It produced:
- exit **4**, in the exact pre-marker form;
- 0 network calls, 0 writes, 0 transport-factory calls and 0 cache probes;
- refusals from the manifest gate and the validator-verdict gate. The cache gate never ran;
- byte-unchanged private files.

No tracked test runs real-tree `--execute`; the static guard enforces this.

## 5. Gates and review

| Gate | Result |
|---|---|
| **r7** (`gates/check-package-r7/`, the final tree) | Dataset suite **1472 OK**. Validator: **STRUCTURAL PASS**; batch verdict `NOT_EXECUTABLE (1 blockers; batch_state=EXECUTED)` with blocker CONSUMED; **global exit 3**; byte-identical to r6. Cohort: **MATCH**. `--plan` gives exactly two consumed refusals: the manifest batch is EXECUTED or CONSUMED, and the validator verdict is NOT_EXECUTABLE with the CONSUMED blocker. Tree before and after: OK. Delta: 35 OK. Fixtures: 98 OK. No `__pycache__` |
| Scala | Reused from r1: `sbt check` exit 0, 0 FAILED, 1 known permission test canceled. Nothing outside `datasets/` has changed since r1 |
| code-reviewer | Round 1: REQUEST_CHANGES (F1 MEDIUM; F2-F8 LOW; F9-F10 INFO). F1-F4 resolved. **Re-review: APPROVE**, conditional on r7, and the condition is met |

**Pins (r7):**

| Pin | sha256 |
|---|---|
| `gates/delta-4k-package-r7.sha256` | `60ebd3007c2d0f90f48eb8a5ef42fc983cc8059eba9dd0d87dac0b13ffa3e915` |
| `gates/delta-4k-cumulative-r7.sha256` (35 paths) | `0fe21df2afd7376cd4049c262ea441aeaf4d7e0bacb0c293916599554275d5e5` |
| `gates/tree.4k-package-r7.sha256` | `dfdac7cbbc59821178e1077e49811fa1204772c2e3a13f0e9304154fa33beb16` |
| `gates/check-package-r7/check.summary.txt` | `be0bf39d80df7ede280432c333179ebe48bbb2e2bfd8784c181daf34c482407c` |
| `datasets/dataset-manifest.yaml` | `f9a6947a7a06be436f79dba8ef7041bda1237673ea6b9a65661241b8490386a2` |
| `datasets/scripts/validate_manifest.py` | `bad2e32a89ec5081829be7bc7814edafdfc8590c21d21b0696879dc298d670df` |

## 6. Items for the human

**Deviations, for acknowledgement:**
- (i) dataset-engineer ran `find datasets -name __pycache__`. It **traversed directory names under `datasets/cache`**, which order `15` forbids. Nothing was opened. Every later check used explicit paths.
- (ii) **The order's `note` and header are frozen** with the pre-run text "No request has been made". The batch record, the marker and the sidecar pin the order's sha256 `8bf5dcda…`, so editing the order would break them. The correction lives in the manifest comments and the schema.

**Further points:**
- **F6.** The capture script's docstring at lines 4-5 still says "DRAFTED, NOT RUN". The batch record pins the script hash, so this text is frozen in the same way. It needs acknowledgement.
- **F7, a decision.** The sample attribution wording "used under the ORCID Terms of Use" (`dataset-manifest.yaml:554`, `LICENSES.md:151`) stands next to NOASSERTION and "Not claimed: a provider grant". Ratify it or reword it.
- **F2, a disposition.** `gates/dse8/replay/` holds a second copy of the fixture, with the holder iD. It is **excluded from any commit proposal**, in the same way as the 644 exclusions. Its hashes equal the tracked fixture's: `5613beff…` and `eea61650…`.
- **Gate labels.** Some lines in the summaries say "r5" or "vs r4" where the content is from a later round. The values are correct.

**Retention.** The private files remain in the ignored cache until **2026-11-30 23:59 America/Chicago**. Deletion is a separate decision.

## 7. What the retained evidence now supports, and what remains

**What it supports for the third-dataset (ORCID) normalizer:**
- **One real, minimized works summary** (1 group, 1 summary), verified and conforming to `orcid-work-claim-v1`. It shows only documented keys, and its `doi` type string is lower case.
- That is enough for **one real positive-path J02 golden input**, on 1 of 29 anchor DOIs and 1 of 29 DBLP works.

**What it does not support:**
- statuses CONFLICT, MALFORMED or NONE;
- source kinds `CLIENT` or `OTHER_ORCID_ID`;
- redacted DOIs inside a kept group, or multi-summary ordinals;
- an empty list (D4);
- tier coverage or linkage claims.

These remain synthetic-test territory. With n = 1, D1 and D3 stay settled by ruling, not by documentation. Record 02 shows that at least one cohort holder's works list exceeds the 1 MiB per-body cap; any further capture needs a human cap decision.

**Work still to implement:**
1. **J02,** the ORCID works normalizer (hadoop-engineer; Scala 3 on `core`). It reads the `orcid-anchor-projection-v1` fixture and emits `orcid-work-claim-v1` with provenance. The tracked claims are J02's output on the tracked projection.
2. **The D-1 private equivalence check** (dataset-engineer and hadoop-engineer). It runs J02 on `record-01.body` and on the projection, and compares the non-redacted fields. Per review F10, the count comparison must be **narrowed to the summaries in kept anchor groups**: the real body yields 4 summaries, the projection 1. Only the result and the digest are tracked.
3. **J03 and J04** exact-DOI joins, using `joinableDoi`. The per-tier and per-work coverage tables follow.
4. **The scoped deletion step,** brought to the human by the cutoff.

**The smallest next step:** a human-authorized **hadoop-engineer work order for J02**. It is offline only, with no cache access, and tested on SYNTHETIC fixtures plus the tracked projection. A separate order then covers the D-1 check, which reads `record-01.body`.

**Deadline decision to schedule now.** The order requires the D-1 check before deletion, and the cutoff is **2026-11-30 23:59 America/Chicago**. If J02 cannot be implemented, reviewed and run by then, the human must choose between:
- extending retention; or
- deleting without D-1, which leaves that check permanently unavailable.
