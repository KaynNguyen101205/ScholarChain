# Record 746: code-reviewer 5A-SD14-REVIEW (order 745): REQUEST_CHANGES

Stored by the orchestrator. The report text is the reviewer's, apart from this header and the orchestrator note at the end.

VERDICT: REQUEST_CHANGES

STATUS: COMPLETE (the review is complete; the verdict is REQUEST_CHANGES)
OWNER: code-reviewer
WORK ORDER: 5A-SD14-REVIEW (record 745). The orchestrator stores this report as record 746.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I have no Bash, so I used Read, Grep and Glob only.
TEST RESULTS: none run by me. I reviewed the recorded outputs listed below.
VALIDATION RESULTS: see "What I verified" and "Findings".
ASSUMPTIONS: the files I read are the bytes the order names. I could not compute any SHA-256 (no Bash). See F2 and I-6.
RISKS: F1 lets a protected identifier in a synthetic fixture pass the freeze scan.
MANUAL ACTION REQUIRED: orchestrator fixes F1 and F2, then reruns both control harnesses. The human reviews the "other" and "testResources" hit lists (I-4).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: re-review of the revised l3_content_scan.py, the revised controls and their new outputs, before the freeze-commit L3 runs.

Out-of-bounds compliance: I did not open any of the four membership files, anything under /home/namkhanh/scholarchain-er-gold, any return CSV, or any run data under modules/hadoop/target or docs/agent-runs/phase-04/**/raw. I read no identifier value. I read pool/blind-package-b2-01.config.json for path keys only. Its `ext_zip` key points into the gold directory, and I confirmed that no reviewed tool reads that key.

## Findings

**F1. MEDIUM. Synthetic fixtures outside the path-word list are classed as non-refusing `testResources`. EV §13 is violated.**
- File: pool/l3_content_scan.py lines 52-65 (`path_class`).
- A path counts as a fixture only if it is under modules/entity-resolution/**, tests/evaluation/** or tests/matching/**, or if one of its components contains "fixture", "synthetic" or "development". These tracked files carry SYN- IDs (they are synthetic fixtures under EV §10) but fall to `testResources` through the `tests/` or `/src/test/` rule:
  - tests/contracts/src/test/resources/contracts/llm-output-crosscheck-v1.json. This is a copy of tests/matching/fixtures/llm-output-crosscheck-v1.json, which is classed `fixtures`.
  - tests/contracts/tools/researcher_resolution_expected.py
  - modules/core/src/test/scala/scholarchain/matching/LlmOutputValidatorSpec.scala
- Failure scenario: a protected candidate ID or DBLP key gets into one of these files before the freeze. The scan puts it in `testResources`, sets `refused` false (line 183), records `decision: PASS` and exits 0. EV §13 says a hit in development or synthetic fixtures refuses the freeze, and that synthetic fixtures "must have no hit at all".
- Current result: none of these paths appears in the C4 hit list, so the 32b660f outcome is unaffected. The same tool is planned for the freeze-commit runs, though.
- The controls do not catch this: the C2 examples in l3_controls.py lines 40-54 include no SYN-bearing path without a path word.
- Suggested fix: add a content rule. For example, any blob that contains `SYN-` is a synthetic fixture. Add a C2 control for each kind of path listed above.
- Owner: orchestrator (SD-14 tool).

**F2. MEDIUM. The control outputs are not bound to the bytes they tested.**
- Files: select_development_controls.py line 145 and l3_controls.py line 64. Recorded outputs: select-development-controls-run2.out.json and l3-controls-run1.out.json.
- Neither harness records the SHA-256 of the tool it imports or of itself. The run log says controls run 1 failed and the harness was then edited. Nothing recorded shows that run 2 exercised select_development_set.py 66c1c4… or the control file 0ca89a…, or that l3-controls run 1 exercised l3_content_scan.py 9788d39… or the control file d90e23….
- Partial binding exists elsewhere. The real-run output and selection report record toolSha256 66c1c4…, and the L3 scan output records toolSha256 9788d39… and selectionToolSha256 66c1c4…. Both match the order.
- Failure scenario: the tool is edited between the control run and the real run, and the record cannot show it. The EV §10 item 6 controls are "in its review", and §8 item 7 binds the tool hash to its review record, so the control evidence must carry the hash.
- Fix: have each harness print sha256 of itself and of the imported module, then rerun both.
- Owner: orchestrator.

**F3. LOW. The "fixture" path word over-refuses earlier-phase fixtures, contrary to EV §13's example.**
- File: l3_content_scan.py lines 49 and 61. l3_controls.py line 48 asserts `datasets/tests/dblp_raw_fixtures.py` -> `fixtures`, which refuses.
- EV §13 says that "a DBLP key in an earlier phase's sample fixture" is a hit elsewhere, listed by path for the human. Under this rule, an earlier-phase file such as datasets/tests/*fixtures* or modules/hadoop/src/test/resources/fixtures/** with a hit would refuse the freeze instead.
- This fails closed, and the fixtures count at C4 is 0, so it is LOW. Fixing F1 with a content rule would let this broad word rule be narrowed.
- Owner: orchestrator.

**F4. LOW. Every docs/** path is classed "other" before any fixture or development test.**
- File: l3_content_scan.py lines 57-58.
- EV §13 says no tracked "development artifact" may name one of the 200, and EV §10 lets the development membership become a tracked record. Its natural home is docs/agent-runs/…, where a hit could never refuse. The separate pool/ scan (line 180) covers only the untracked copy.
- pool/ itself holds the protected membership files and is not in /home/namkhanh/ScholarChain/.gitignore (I verified there is no "pool" or "agent-runs" entry). If pool/ were committed by accident, the scan would list those files under "other" and still PASS. No phase-05 path appears in the C4 hit list, so nothing has leaked.
- Suggested fix: give docs/agent-runs/phase-05/phase-5a/pool/** and any tracked development membership a refusing class.
- Owners: orchestrator for the tool. build-engineer for any .gitignore change, if the human wants one.

**F5. LOW. The L3 controls do not exercise the scan's refusal path.**
- File: l3_controls.py lines 57-63.
- C3 recomputes `found and path_class(p) in REFUSING` inside the harness, so it repeats C2. Nothing tests `main`'s `refused` expression (l3_content_scan.py line 183), the dev-membership refusal, exit 4, or the output-value guard (lines 201-203).
- Failure scenario: a regression in line 183 that drops `fixtures` from the refusal check passes every control.
- Suggested fix: factor the scan over a {path: bytes} map out of `main` and drive it in memory with planted values.
- Owner: orchestrator.

## Informational (no change required)

- **I-1 (matcher residuals for the human).** The matcher compares exact bytes with an [A-Za-z0-9_] boundary. It misses lowercase OpenAlex IDs (for example …/works/w…), percent-encoded or JSON-`\/`-escaped DBLP keys, an ID glued to "_", and content inside compressed tracked blobs. I could not check with git whether any compressed blobs are tracked. No .gitattributes or LFS is present.
- **I-2 (report guard).** In select_development_set.py, ID_SHAPES (lines 71-72, 274-276) has no DBLP-key shape. The report is built only from counts, digests, run IDs and fixed text, and I confirmed the written report holds no identifier. A guard against the in-memory protected values, as L3 has at lines 201-203, would be stronger.
- **I-3 (6b scope).** Control 6b calls `run_selection` directly, so step 1 and the record-550 reproduction gate are not exercised on synthetic input. The planted rows also decouple K, P and record IDs, which `entry()` never produces. I accept both: steps 1 and 2 have fixed real digests, and the decoupling isolates each predicate.
- **I-4 (for the human's "elsewhere" list).** These hits are non-refusing by design, and the human decides on them:
  - modules/core/src/main/scala/scholarchain/domain/OpenAlexEntityId.scala, a production source file. L1 does not cover identifiers.
  - tests/adversarial/hadoop/expected/candidate-demo-{a,b}.expected.json and the other 41 testResources paths.
  - 887 "other" paths, mostly docs/agent-runs/phase-04 raw runs and datasets/sampling-policy/*.
- **I-5 (count naming).** "distinctValueHitsByClassAndType" sums per-file distinct counts. It is not a count distinct across the class.
- **I-6 (hashes).** I could not recompute any SHA-256. The orchestrator should recompute the four tool hashes and the builder hash 1a478062… before recording this review.

## What I verified and how (by order item)

1. **§10 item 1: verified.**
   - `read_ids` (lines 100-110) checks the raw-byte digests against constants identical to EV §1.1 (3f1e11fa…, 6f5902db…). It also checks the count, distinctness and sorting.
   - Main checks the b2 summary's membership, key-line and ZIP digests against §1.1 (lines 350-352).
   - The 24's K and P are recomputed through the builder's `resolve` and `key_of` on the completion-bound 4e run (record 535 §2), then cross-checked against the builder's `heldout_set`. That function asserts 24 K, 5 WORK P, and every MENTION P within the WORK P (builder lines 283-284).
   - Kind counts are checked as 44/132 and 5/19.
   - **Deviation judgment: equivalent for §10's purposes.**
     - The 176 IDs are bound by the membership digest. Their rows come from base run B, which is bound by completion 8fed90… and equals the summary's.
     - The recomputed key lines match key-line digest 0a29a47b…, so the set of K equals the issued manifest's.
     - P, the DBLP key and the OpenAlex work ID are all projections of K: P = (K[1], K[2]) for WORK and (K[1], K[3]) for MENTION.
     - So every one of the five protected value sets is bound.
     - Not bound: the per-card ID-to-K pairing. §10 never uses it, because both the exclusions and the intersections work on sets.
     - The report discloses the deviation: `b2ZipSha256NotOpened` and `vs176KeyLineSha256Recomputed`.
2. **§10 item 2: verified.**
   - Reasons (a) to (d) are coded as specified (lines 141-180).
   - The (d) rule copies the builder's first-match order (builder lines 391-396).
   - Main reproduces record 550's `exclusionsByReasonAndKind` before any write (lines 393-400). The recorded values are DUP W2/M8 and REC W2/M315, the same as blind-package-b2-01-summary.json.
   - The N rule is CAP=150 per kind. The rank is sha256("er-dev-b2-01" + US + join(US, K)), with ties broken by NUL-joined K bytes (lines 183-184, 209).
3. **§10 item 3: verified.** `intersection_counts` (lines 225-231) uses only the development list and the raw protected lists. It reads no flags and no exclusion sets.
4. **§10 items 4 and 5: verified.**
   - REFUSED returns before any write.
   - The outputs are checked as absent, both early (lines 344-346) and before writing (277-280), and are opened with "x".
   - out_dir is fixed to the realpath of pool/.
   - The report holds counts, digests, run IDs and fixed text only.
   - Possible residual: a race between the existence check and the "x" open could leave partial outputs. This is negligible.
5. **§10 item 6: verified, subject to F2.**
   - 6a: `control_step3_step4` has no writer and is never called by main. The run2 output shows every one of the ten counts at 1 with REFUSED, each planted key flagged alone with exactly its own count non-zero, the clean list at WOULD_WRITE, and the pool listing unchanged.
   - 6b: the normal `run_selection` runs on synthetic input. Each planted pair is flagged with exactly its expected reasons. That includes HELD_OUT_COHORT not counting as (d), and (d) appearing alongside (b) or (c) for the 24. All ten counts are 0, the cap holds (150/20), and the output went to scratch, with pool/ unchanged.
   - The run-1 harness defect and its fix are consistent with the current harness (line 109).
6. **§13 L3: partly verified. See F1, F3, F4 and F5.**
   - Protected sets: the candidate ID, mention IDs, work IDs (pair IDs and every side's parent workId), DBLP keys and OpenAlex work IDs. The counts are 200, 242, 237, 64 and 173.
   - These agree with record 570's 64 DBLP records and 173 OpenAlex works. They are also internally consistent: 237 = 64 + 173.
   - The tool reads the tree through `git ls-tree` and `cat-file --batch`, with no filters or textconv.
   - The output's paths and counts are checked against every protected value before writing.
   - The dev membership is scanned (all 0), and its digest 463b2f… matches the selection report.
7. **No label, return-file or gold path is reachable.**
   - None of the four tools reads cfg["ext_zip"].
   - Every path read comes from: the membership files under pool/; the 4e runs under docs/agent-runs/phase-04/phase-4e/raw, read by the tools and not by me; base run B and its upstreams under modules/hadoop/target/5a/b2-pipe; pool/pool-summary.json; and pool/blind-package-b2-01-summary.json.
   - The controls only list pool/ (names, sizes, mtimes) and write only to a scratch directory outside the repository.
8. **The recorded outputs agree with records 570 and 550.**
   - First-match counts: a 44/132, b 11/126, c 72/1859, d 0/0. Remaining and selected: WORK 13 and MENTION 90.
   - The rows close: 127 + 13 = 140 and 2117 + 90 = 2207.
   - The builder counts equal record 550's.
   - Protected distinct K is 24 + 176 and P is 5 + 170. These are consistent with record 570's 200 / 175.
   - The (d) first-match count of 0 is expected, because (d) is contained in (b) ∪ (c).

## Orchestrator note (I-6 and I-1)

- The orchestrator recomputed the five hashes before storing this record:
  - `select_development_set.py` 66c1c4ce…;
  - `select_development_controls.py` 0ca89a4c…;
  - `l3_content_scan.py` 9788d39a…;
  - `l3_controls.py` d90e2336…;
  - `build_blind_package_b2.py` 1a478062….

  All five equal the order.
- I-1: `git ls-tree -r HEAD` shows one compressed tracked blob: `docs/agent-runs/phase-02/phase-2b/repair-02/ok-c-provenance/ok-c.jar`. It is a Phase 2 build-provenance test jar that predates every dataset acquisition.
