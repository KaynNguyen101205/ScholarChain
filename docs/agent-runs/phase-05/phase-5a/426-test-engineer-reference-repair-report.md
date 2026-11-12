# Record 426: test-engineer 5A-TE-19 — reference and binding repair (records 412, 415, 418, 421): COMPLETE

Stored by the orchestrator. Order `422`. tests/** only; no modules/** change; Scala 2.12 binding still a recorded gap (D11).

**Orchestrator verification (observed):** tool f0797b1f… (was 7e64ae13…; diff `426-reference-tool-te19.diff` against the stored 7e64ae13 snapshot), vectors c7cefa2d…, binding spec fc66219b…, ReferenceJson 6ff62ef9… unchanged; core pins unchanged (ResolutionModel 6bb34c45…, ResolutionInvariants 4dfedc4b…, ResolutionRules ec3fbd01…, ResolutionRunOutcome 70e10341…); marker 2026-11-10 09:46:41 (owner's `sbt check`, exit 0: contractTests 2175, core 2502, core212 2502, hadoop 2201, sparkAnalytics 173 per owner). Orchestrator observation on tool f0797b1f (script output stored as `426-orchestrator-controls-observed.txt`): `--check` "vectors file matches" exit 0; all 24 `--check --control` runs "vectors file DIFFERS" exit 1 (record 418 L-4 / record 273 finding 1 closed for this tool version); selftest "TOTAL 3575 checks: 3575 passed, 0 failed; 0 findings" exit 0. Orchestrator binding-spec rerun: "Tests: succeeded 1243, failed 0", exit 0.

**Routing:** FINDING-4 (failed-invariant sets differ on 6 failure inputs; listing agrees [X-10]) → ER reading (order 427); then code-reviewer re-review (order 428). Owner risk: 130 other STATED items may still derive full listings from quotes without "exactly" (not in this order's scope) — to the re-review.

**Process deviations (owner, disclosed):** file edits by Python scripts on stdin (own files only); one selftest with `> /dev/null`; killed one of its own duplicate selftest processes; first `sbt check` ran out of memory in the sbt launcher (1 GB), then reduced retained outputs.

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0. contractTests ran 2175 tests, all passed. Of those, 1243 are in `ResolutionReferenceBindingSpec` (contractTests had 932 before this spec).

- FINDING-1 is fixed in the reference and is now an ordinary INDEPENDENT check.
- FINDING-2 is fixed for all three vectors record 421 named, and is now an ordinary INDEPENDENT check.
- No other vector's listing moved when `provenance_ok` was made as strict as the frozen validator.
- One new disagreement came out of binding the 125 failure inputs. I recorded it as FINDING-4 and did not edit either side.

OWNER: test-engineer

WORK ORDER: 5A-TE-19, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/422-test-engineer-reference-binding-repair-order.txt
- Inputs: records 412, 415, 418 and 421.
- Build variant: `contractTests` on `core` (Scala 3). In the same `sbt check`, `core` and `core212` each passed 2502 tests. The Scala 2.12 independent binding is still not built (D11 gap).
- No modules/** or build file was changed.
- Policy is 7c7b8abd… (DRAFT, unchanged).
- Core files are at the order-408 pins: ResolutionModel 6bb34c45, ResolutionInvariants 4dfedc4b, ResolutionRules ec3fbd01, ResolutionRunOutcome 70e10341.

FILES CREATED: none

FILES MODIFIED (sha256):
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py: 7e64ae13… → f0797b1f81c03d7804bc3508be0642b0443fc1835dc19061f15733eeba91751b
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/researcher-resolution-v1-vectors.synthetic.independent.json: 60f9874b… → c7cefa2d274c3df2a09c97c42639fef8e66eeb8af6698dcde1d4bd09ee87109c (10,469,768 bytes)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ResolutionReferenceBindingSpec.scala: ae98227f… → fc66219bbf9f7137453ad5e1f00de818d7bdc0af3757b225e4dd171029aed703
- ReferenceJson.scala is unchanged (6ff62ef9…).

COMMANDS RUN:
- Reference tool, always with `python3 -I -B`:
  - generate, `--check`, `selftest`, and `--check --control` for all 24 controls;
  - in-memory leaf diffs through `runpy.run_path(..., run_name='leafdiff')` fed on stdin.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` with:
  - `contractTests/Test/scalafmt`, `contractTests/Test/scalafmtCheck` and `testOnly …ResolutionReferenceBindingSpec`, several times;
  - `check`, four times: the first ran out of memory (see RISKS), the next three exited 0, and only the last printed the markTestRun counts.
- Read-only `grep`, `sed` and `sha256sum` inside the repository.

TEST RESULTS:
- **`sbt check`** exit 0. Marker written 2026-11-10 09:46:41. markTestRun per project:

| Project | Tests | Result |
|---|---|---|
| contractTests | 2175 | Passed |
| core | 2502 | Passed |
| core212 | 2502 | Passed |
| hadoop | 2201 | Passed |
| sparkAnalytics | 173 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

  Format check passed.
- **selftest** (tool f0797b1f): `TOTAL 3575 checks: 3575 passed, 0 failed; 0 findings`, python exit 0.
- **`--check`**: `vectors file matches`, exit 0.
- **Controls**: all 24 `--check --control` runs on f0797b1f printed `vectors file DIFFERS` and exited 1. That is the 21 earlier ones plus 3 new ones: `provenance_lenient`, `mention_decodes_flag_only`, `t3_source_split_scalar`.
  - The first run of `t3_source_split_scalar` crashed with a KeyError before it could print DIFFERS.
  - I fixed `generate()` so that a base vector refused under a control is recorded, not dereferenced.
  - I then reran all 24 controls on the final tool.
- **Binding spec**: 1243 tests, 1243 passed.

Binding accounting, vectors (541):

| Disposition | Count | Detail |
|---|---|---|
| Fully bound | 382 | |
| Partly bound | 157 | 114 gate classification (M-1), 36 copy-pass stops, 6 UNSAFE_RUN_PATH, 1 completion-encoder stop |
| Not bindable | 2 | adv-oversize-1024 and -1025: input stored as a hash only |

Binding accounting, outputFailureInputs (125, M-2):

| Disposition | Count | Detail |
|---|---|---|
| Fully bound | 77 | |
| Partly bound | 41 | 35 through stand-in (e), 5 abstract completion-encoder refusal, 1 both |
| Not bindable | 7 | 5 change only `files`, `jobs` or `runDir`, which core's `CompletionValue` does not carry; 1 changes a membership row's own `schemaVersion`; 1 has the hashed adv-oversize-1025 as its base |

Checks per group:

| Group | Checks | Open mismatches |
|---|---|---|
| INDEPENDENT, vectors | 3152 | 0 |
| INDEPENDENT, failure inputs | 194 | 0, plus 6 T-id sets pinned under FINDING-4 |
| INDEPENDENT, outcome-codec cases | 14 | 0 |
| SELF-CONSISTENCY | 3251 | 0 |
| REFERENCE-CONSISTENCY (new group, L-2) | 652 | 0 |

- **In-spec negative controls (16 tests, all pass).** Each catches a perturbed expectation:
  - an added listed rule, and a flipped one (rc4-provenance-sources-empty, X-5 to X-6);
  - one changed authorship byte, an ALL cell, a DBLP partial-row cell;
  - the scalar `N/A` form that record 415 refused;
  - a reversed breakdown and reversed completion upstreams (L-3 order checks);
  - a changed completion runId, membership class, researcher displayName and review-item kind;
  - a changed state, DRAFT listing or CFG stop;
  - all 14 outcome `decodes` flags flipped;
  - every bound failure input with its failed invariants emptied, and one with its added record dropped.
  - The unperturbed controls are now x1, x2, x9 and r364-d2-added-member. Each is asserted fully bound, so the D3 gate vector is no longer used.
- **File-perturbation control (L-4):**
  - Command: `python3 -I -B -c` loaded the vectors JSON, changed rc4-provenance-sources-empty's expected listing from X-5 to X-6, changed the last character of x1's `authorship[0].workId`, and set `outputFailureInputs[3].failedInvariants` (r133-d, "year 2024") to []. It wrote the file back in the tool's render form (sha256 75737d2f398d54e29564a4618bc4c4de64c209c384c6cbdc87ac9582454fe262).
  - Then `sbt … "contractTests/testOnly scholarchain.contracts.ResolutionReferenceBindingSpec"`.
  - Result: 1236 passed, 7 failed. The failures were INDEPENDENT x1, INDEPENDENT rc4-provenance-sources-empty, INDEPENDENT failure input #3, FINDING-4, and the unperturbed, flipped-rule and output-byte controls.
  - Restore: I regenerated the file. sha256 was back to c7cefa2d… and `--check` printed "vectors file matches".

VALIDATION RESULTS:

Reference changes:
1. **FINDING-1** (record 415, s7.3 :473, A.5 :864): source rows write the three entries NO_CROSS_SOURCE_PARTNER, OVER_CAP, ALL_PARTNERS_WITHHELD, each `N/A`. Changed in make_table, in the second builder, and in T-3, which now requires exactly those entries.
2. **FINDING-2** (record 421, :738, :682, :684): new `mention_decodes()`. A mention line decodes only if it is not flagged undecodable, its provenance meets the frozen validator, and its suffix is not blank. Every mention-decode site uses it.
   - Listings that moved, the only ones in all 541 vectors (expected and expectedDraft compared): rc4-provenance-sources-empty, rc4-provenance-sources-two-same and rc4-provenance-and-shared-slot. Each went [X-7] → [X-5, X-7], and DRAFT [X-7, X-9] → [X-5, X-7, X-9].
3. **FINDING-3**:
   - `provenance_ok` now applies the frozen rules: source or pointer, distinct sources, at least one version, version labels for all three versions, and the nested `schemaVersion` `provenance-v1`.
   - The encoder writes `schemaVersion` first. So do pair provenance and every emitted record (A.10 :933).
   - Pair provenance gets the test-local pointer `synthetic-decision-sources`. It gets a `modelVersion` only when the decision-policy text is not a version label.
   - Dc `jobs` = [{MatchDecisionJob, sha}], per JOBS.md "The `jobs` member of both completions".
4. **STATED (L-1, record 421)**: the :6903-6921 items are now "X-n is in the listing" items, with a new query `listed:X-n`. Stale refs are fixed (:503→:684, :509→:690). Two :738/:682 X-5 items were added. rc4-provenance-and-shared-slot now cites the decode clause, not the shared-slot clause.
5. **L-5**: I kept the two R7 cases and now cite R7 as JOBS.md's codec rule, which belongs to hadoop-engineer and is outside this label. The comment, A-40, the framing and the case sources are corrected. The selftest now checks that exactly those two cases break R7 and that they are refused by R7 only. The old "R1-R8" selftest is retitled to what it actually checks (R2, R3, R5, R8).
6. **M-3**:
   - Empty suffix → null in x9-contrast-empty, r96-e-contrast and adv-c8-same-and-empty (:64, :712 (d)). x9-contrast-empty now has the same input as x9-contrast-null.
   - A works line now lists one author per position. In 6 shared-slot vectors this drops the second mention from the works line; it stays a mentions line.
   - Input repairs: adv-c1-and-c3's d2 moved from position 3 to 1 (work-v1 requires position = index). x1-scope-* d13's sources changed from [] to [DBLP, OPENALEX], so d13 still decodes and the input keeps the X-13 and X-7 conditions it was built for.
   - All 7 shared-slot vectors and the 3 suffix vectors now bind.
7. **NIT**: `DC_TOP = [` restored.
8. **M-2 support**: each failure input now carries `outputChange` (records removed and added per artifact, and any changed table or completion).

Leaf diff against 60f9874b (observed in memory before the rewrite): 20,825 leaves changed. Every changed expected value:
- **Listings**: the 3 vectors in item 2 (3 expected and 6 DRAFT listing leaves changed, 6 added).
- **Uncovered split**: in 99 completing vectors the scalar `N/A` in DBLP and OPENALEX became three entries (198 leaves removed, 1188 added). Justified by :473 and A.5 :864.
- **Nested `schemaVersion`** added to every emitted record's provenance, 1003 leaves (A.10 :933): authorship 310, membership 310, mapping decisions 169, researchers 79, review items 36, table 99.
- **DECISION completionSha256** in the completion upstream and the table header, 99 + 99. The Dc's own SHA-256 changed because its `jobs` and decision-line bytes changed (§2.1, Dc-own).
- **Completion artifact `files` bytes and sha256**, 458 + 458. The artifact bytes changed; `files` is not compared (A-30).
- **Output hashes** of the two hashed oversize vectors, 7 leaves, for the same causes.
- **adv-c1-and-c3**, about 25 leaves that follow from the repaired position through mnt1, the component digest, md2 and rqi1, including the C-3 fact positions [0, 3] → [0, 1].
- **Unchanged**: no failure input's failedInvariants or listing changed. The 13,761 added leaves are `outputChange`.

The second regeneration (x1-scope d13 repair) changed the inputs of 3 vectors and no expected value. I did not count those leaves exactly.

Stand-in mappings left in the binding:
- (a) CFG member names (A-40).
- (b) works lines model only labels, so the work and its embedded mentions get a synthetic provenance.
- (c) the researcher-count layout, which A.5 leaves to domain-engineer.
- (d) completion `files`, `jobs`, `runDir` and `schemaVersion`.
- (e), new: in failure inputs, a changed value that core's codec refuses becomes an encode refusal of its artifact (:687).

Removed: frozenProvenance, the Dc `jobs` stand-in, the file-SHA remap, provenance-schemaVersion stripping, the `modelVersion` fallback, the homonymSuffix exclusion, the shared-slot adapter refusal, and the FINDING-1 and FINDING-2 pins.

Binding-spec items:
- (9, M-1) A vector is Partial with gap "gate classification is the reference model, transcribed (hadoop gates)" whenever the transcribed gate leaves the plain path anywhere. That includes slot entry counts other than 1, closed gates, and lines flagged as not decoding, so it covers more than the reviewer's list.
- (11, L-2) "S4 has bound runs" and "invariants hold on core's own OUT" moved to SELF-CONSISTENCY. The CFG-DRAFT and "completes ⇔ outputs" checks moved to REFERENCE-CONSISTENCY. X-15 stays INDEPENDENT, and X-10 is INDEPENDENT only where the reference lists it.
- (12, L-3) Order is compared for row breakdowns, the histogram, and completion upstreams and artifacts. Member order within an object is not compared: :473 says "Member names and order are domain-engineer's", so the policy does not fix column order.

FINDINGS:
- **FINDING-4** (open; listing agrees as [X-10], failed-invariant sets differ; J11 records these sets in the outcome's `failedInvariants`). Owner: entity-resolution-engineer reading first, then domain-engineer or test-engineer. Each case is pinned in the FINDING-4 test as (reference, core):

| Failure input | Reference | Core | My reading |
|---|---|---|---|
| #73 extra derived decision for a non-MAPPED mention | [T-10] | [T-9, T-10] | Lean reference: T-9 (:485) covers the decisions "of its members". |
| #77 extra membership row outside B-3 | [T-1, T-6, T-7, T-14] | adds T-9, T-10 | Ambiguous |
| #83 duplicate researcher rows | [T-1, T-6, T-14] | [T-14] | Ambiguous: T-6 sums "over researchers", rows or IDs. |
| #84 extra researcher row with no recomputed researcher | [T-1, T-8, T-9, T-14] | [T-14] | Lean core incomplete: T-8's read set (:211) is the OUT researchers' members. |
| #109 and #120 computed researcher row missing | [T-1, T-6, T-14] | [T-14] | Ambiguous: (ah) says "T-14 fails" but not "only". |

- **Informational, not compared** (stand-in (e)): 7 of the 36 inputs bound through (e) have different T-id sets: #10, #11, #34, #86, #87, #91, #92. Core treats a table it cannot encode as no table, so T-1 to T-4, T-6 and T-11 also fail. The reference reads the value as if it were written.

ASSUMPTIONS:
- Mention-line provenance in the input model has no `schemaVersion` member. It is validated by the frozen rules otherwise; decision lines and emitted records do carry it.
- Stand-in (e) is a faithful reading of X-10 :687.
- The first mention presented takes a shared slot in the works line.

RISKS:
- 130 STATED items still give a full listing from a quote without "exactly". The order scoped only :6903-6921; I did not audit the rest.
- The gate model is transcribed. The 2.12 binding is missing (D11). Stand-in (e) means 35 failure inputs compare the listing only.
- The first `sbt check` ran out of memory in the sbt launcher (default -Xmx1024m). I then retained computed outputs only for failure-input bases, and the next three runs passed (about 10.5 minutes each). Memory headroom is thin.
- The vectors file grew to 10.47 MB.

Process deviations:
- File edits were Python scripts fed on stdin, writing only my files.
- One selftest run used `> /dev/null`.
- I killed one of my own duplicate selftest processes.
- No gold or packet file was read. No process is left running.

MANUAL ACTION REQUIRED: route FINDING-4 to entity-resolution-engineer. The orchestrator should observe the selftest and the 24 controls on f0797b1f, then send to code-reviewer.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer re-review of the reference (f0797b1f), the vectors (c7cefa2d) and the binding spec (fc66219b); an ER reading on FINDING-4.