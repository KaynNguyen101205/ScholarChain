VERDICT: REQUEST_CHANGES

Repair 01 closes the worst defects: H1, H2, M1, M6, L1, L2, L3, L5, L6, L7 and L8 hold under every variant I tried. M3's bulk exception is sound. The remaining problems are four small changes, listed under "Required to reach APPROVE".

I traced every finding by hand and ran nothing. The orchestrator should replay the failure inputs after repair.

## Required to reach APPROVE

1. **N1:** normalize or reject non-canonical paths, and require a real script.
2. **N2:** tie artifacts to authorized limits.
3. **N3:** apply the release rule to XML records, or correct `api-capture.md:21`.
4. **N4:** add a status that lets a non-3A observation clear readiness, or state plainly that no source can honestly reach READY under schema v1.

N5 to N9 may be fixed or documented.

## New or remaining findings

**N1. MEDIUM. Path checks compare raw strings, so traversal defeats M2 and M5.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:604-609, :636-643, :879-884, :1519`
- Failure inputs:
  - evidence path `docs/agent-runs/phase-03/./phase-3b/00-work-order.txt` on a `DECIDED` or `SATISFIED` record
  - evidence path `docs/agent-runs/../../README.md`
  - `script: datasets/scripts/../scripts/plan_acquisition.py`
  - `script: datasets/scripts/.gitkeep`
- Trace: `startswith` and set membership see the raw string, while `exists()` resolves it.
- Impact: `NON_AUTHORIZING_EVIDENCE` and `RETRIEVAL_IS_DRY_RUN` are bypassed. This falsifies `manifest-schema.md:58, :87, :129` and the report's "Clearance cannot cite 3A or 3B". No test covers it.
- Owner: dataset-engineer

**N2. MEDIUM. A fabricated artifact still passes after one stage edit.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:662, :858-862`; `/home/namkhanh/ScholarChain/datasets/tests/test_manifest_structure.py:364-366`
- Failure input: set `acquisition_execution: IMPLEMENTED`, keep `authorized_limits` at 0/0, and add an artifact with `byte_size: 1`, a fake SHA-256 and `retrieval_evidence: docs/agent-runs/phase-02/evidence-index.md`.
- Impact: structural PASS, exit 3, with a claimed download under zero authorized bytes. No check relates `byte_size` to `payload_bytes`. The test at :364 accepts this shape, leaving the limits at zero.
- Owner: dataset-engineer

**N3. MEDIUM. The XML fixture is outside the M3 release rule.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:1239-1261, :1382-1384`; `/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md:21`
- Failure input: `<article key="fixture/synthetic/work-0001" snapshot="2026-10-03">` or `<note>snapshot=2026-10-03</note>`, with the sidecar resynced.
- Trace: `reject_release_attribution` never runs on XML records. Only full release identifiers are scanned in text, and labels and `snapshot=` are not.
- Impact: a real-snapshot claim passes in a fixture, and "Every synthetic fixture record" is false.
- Owner: dataset-engineer

**N4. MEDIUM. No honest path to READY exists, and the docs do not say so.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:101, :292-305, :585-586`; `/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:125-127`; `/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:228-231`
- Failure input: a human reads the DBLP FAQ and records `download_rate_limits`.
- Trace: only `OBSERVED_INHERITED` and `OBSERVED_LOCALLY` clear a fact. The first must cite 3A, and the second needs an artifact. No status records a later documentation read.
- Circular items: `anonymous_payload_get` needs "the first approved GET", and `schema_version` and `expected_transfer_size` are recorded after acquisition, but all block the READY state that would precede it. Repair 01 widened this by adding those two fields.
- Impact: the only way to reach READY is a false 3A citation, which is what `stub_every_readiness_input` does. Its docstring hints at this, but `manifest-schema.md` does not state it.
- Owner: dataset-engineer

**N5. LOW. Partition labels are rejected as exact values, including legitimate dates.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:936-938`
- Failure input: a LIVE_API real sample with `provenance.source_updated_at: "2026-10-14"`, the proposed OpenAlex `updated_date` form, gets `API_RELEASE_ATTRIBUTION`.
- Impact: a legitimate future API sample is rejected.
- Owner: dataset-engineer

**N6. LOW. The flat XML rule rejects title markup.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:1258-1260`
- Failure input: `<title>a<i>b</i></title>` gives `FIXTURE_PARSE_ERROR`, though `dblp.md:13` says titles are mixed content.
- Owner: dataset-engineer

**N7. LOW. M7 restored pre-C13 wording.**
- File: `/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:411`
- Failure input: the quote says "Single-entity GETs are free", while C13 refines this to "listed as free".
- Impact: the quote is verbatim but superseded, and no addendum citation sits beside it.
- Owner: dataset-engineer

**N8. LOW. Fabricated values can sit where required-field checks do not reach.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:999-1000, :738-782`
- Failure inputs:
  - `retrieval_date: "2026-11-01"` on a NOT_PLANNED route
  - a new key `downloaded_bytes: 1107081001` on a dataset, since no unknown-key check exists
- Owner: dataset-engineer

**N9. LOW. A real sample has no stage gate.**
- File: `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:1386-1426`
- Failure input: a `real_samples` entry with a file and a review citing `docs/agent-runs/phase-02/evidence-index.md` passes while the stage authorizes 0 bytes.
- Impact: this is defensible, since the order keeps real samples allowed, but the gap should be documented.
- Owner: dataset-engineer

**N10. LOW. The index omits two facts about the open cleanup.**
- File: `/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/README.md:79-83`
- Failure input: a reader relying on the index alone misses the disclosed `shutil.rmtree` and that the baseline holds the only pre-repair code.
- Owner: orchestrator

## Status of first-review findings

| ID | Status | Basis, or variant that defeats it |
|---|---|---|
| H1 | FIXED | Exit 0 needs all four sources READY; a fifth source fails |
| H2 | FIXED | Types enforced, `applies_to` validated, five SP records required |
| H3 | PARTIAL | Required fields fixed; N8 remains |
| M1 | FIXED | Decisions scanned directly; the APPROVED plus empty-refs variant still blocks |
| M2 | PARTIAL | Zero limits and uncleared fields block; N1 defeats the path rules |
| M3 | PARTIAL | JSONL fixed; XML open (N3) |
| M4 | FIXED | Key, value and field-list checks hold; unknown wordings are a stated limit |
| M5 | PARTIAL | NOT_IMPLEMENTED case fixed; N2 defeats it |
| M6 | FIXED | Line 705 is PROPOSED; the rule depends on the word "proposal" |
| M7 | FIXED | Values moved with evidence; see N7 |
| M8 | PARTIAL | Most namespaces fixed; `"authors":["Ada Lovelace"]` passes (documented as string values only) |
| M9 | PARTIAL | Mostly rewritten; N1, N3 and N4 leave false or missing statements |
| L1 | FIXED | Both tracebacks gone; only extreme YAML nesting remains unguarded |
| L2 | FIXED | `route_blockers` shown by both scripts |
| L3 | FIXED | Exact paths only; sidecar extra keys stay unscanned, within byte limits |
| L4 | PARTIAL | Wrappers rejected; attribute-only child records, or one JSONL line holding an array of records, count as one. Byte limits bound this |
| L5 | FIXED | `LICENSES.md:5, :77` |
| L6 | FIXED | Test scope matches its docstring |
| L7 | FIXED | `verification-repair-01` has exact commands and exit statuses; the old capture is labelled |
| L8 | FIXED | Lines 325-326 cite correctly |
| L9 | PARTIAL | Wrong-type sweep is strong and bars `INTERNAL_VALIDATION_ERROR`; weak tests removed, but none covers N1, N2 or N3 |

## Item 3: M3 interpretation

The exception is sound under section 3. A `fixture-release-*` value names no real release. The bulk fixture's digest is a real hash of the fixture itself, and the addendum rule permits a release only on records extracted from it, which holds here.

One tightening is needed. `fileUri` is matched by substring, so `s3://x/snapshot=2026-10-03/snapshot=fixture-release-a/f.xml` passes. Anchor it to the full `s3://${RAW_BUCKET}/<source>/snapshot=<release>/` form. I class this as LOW and it can travel with N3.

## Item 4: Known limits

| Limit | Assessment |
|---|---|
| L7 | Closed, honest |
| Deleted entries | Honest and acceptable, with human diff review |
| Truth of cited evidence | Acceptable, except "It can reject 3A and 3B paths", which N1 falsifies |
| Pattern-based checks | Honest and acceptable |
| ETag relabelled as MD5 | Honest and acceptable |
| Real-sample question outside readiness | Honest and acceptable; `redistribution_review` gates it |

## Item 5: `datasets/.repair-baseline/`

- **Effect on results:** none. `load_sample_tree` reads only `datasets/samples`, test discovery stops at `datasets/tests`, script inspection stays in `datasets/scripts`, and evidence paths resolve under `docs/`. The grep in `verification-repair-01/11` and my own found no references. Traversal (N1) could reach it, but only by a deliberate path.
- **Contents:** `stub_bounded_fetch.py` is one comment line. I found nothing secret-shaped in what I read, though I did not read all 76 files.
- **`shutil.rmtree`:** targets at `replay.py:9, :138, :142` are confined to `BASE` children. It was disclosed. Whether it ran after the block cannot be verified. Do not rerun `replay.py`.
- **Cleanup:** safe as an open human action, with these conditions:
  - keep it until the re-review ends;
  - consider having the orchestrator archive the three pre-repair files first, because nothing is committed and they are the only pre-repair copy;
  - confirm it is absent from `git status` before staging.

## Items 6 and 7: Report and source facts

- **Verified:** 219 tests split 27+54+36+39+50+13; 39 regression tests by count; 13 modified files; blockers 20/35/32/36; 22,362 bytes. The repair report's corrections are accurate.
- **Could not verify:** the mutation runs, the 34 replays, and byte identity of the replayed copies.
- **Replay coverage:** `05-review-replay-after-repair.txt` omits two H3 inputs that `03` replayed. It claims no parity, so this is not a defect.
- **"No source fact changed":** holds, apart from the N7 wording. Each moved quote at manifest lines 224, 365, 407-412, 539, 579-580 and 778-779 matches its cited evidence. Lines 325-326 match. Line 412 is an inference from an UNVERIFIED table, and its text says so.
- **README:** accurate on L7, the files and the counts, apart from N10.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Phase 3B-REVIEW-02, read-only re-review at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. Read, Grep and Glob only.
TEST RESULTS: Not run by me. Supplied output shows Ran 219 tests, OK, exit 0.
VALIDATION RESULTS: Supplied validator exit 3, planner exit 0, refusals exit 4. Findings verified by code tracing, not execution.
ASSUMPTIONS: pathlib resolution of "." and ".." comes from language knowledge, not observation here.
RISKS: Passing tests do not cover N1, N2 or N3. Under schema v1, READY cannot be honestly earned.
MANUAL ACTION REQUIRED: Human removes datasets/.repair-baseline/ after re-review, before any staging.
BLOCKED-ON OWNER: dataset-engineer for N1-N9; orchestrator for N10; human for the cleanup.
BLOCKED-ON EVIDENCE: Findings above.
NEXT GATE: dataset-engineer repair of items 1 to 4, orchestrator rerun and replay of these inputs, then code-reviewer.
```

Key files:
- `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py`
- `/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml`
- `/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md`
- `/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md`
- `/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3b/04-dataset-engineer-repair-01-report.md`
- `/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/README.md`
