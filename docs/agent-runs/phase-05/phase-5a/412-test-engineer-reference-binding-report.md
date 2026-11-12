# Record 412: test-engineer 5A-TE-18 — reference re-pinned to A16b (7c7b8abd) and bound to the Scala 3 implementation (D11): COMPLETE

Stored by the orchestrator. Order `408`. tests/** only; no modules/** change; Scala 2.12 independent binding not built (D11 gap recorded).

**Orchestrator verification (observed):** tool 7e64ae13… (was 6e4c72af…), vectors 60f9874b… (was c20e1784…), new ResolutionReferenceBindingSpec ae98227f…, ReferenceJson 6ff62ef9…; policy 7c7b8abd… unchanged; `--check` "vectors file matches" (17.7 s); marker 2026-11-10 04:10:20 (owner's `sbt check`, exit 0: contractTests 2026, core 2502, core212 2502, hadoop 2198, sparkAnalytics 173 per owner); tool diff stored as `412-reference-tool-a16b.diff` (against 6e4c72af…, reconstructed by applying record 271's stored diff to the record-268 snapshot; reconstruction hash observed 6e4c72af). Orchestrator rerun (`sbt "contractTests/testOnly scholarchain.contracts.ResolutionReferenceBindingSpec"`): "Tests: succeeded 1094, failed 0"; exit 0. Selftest not rerun by the orchestrator (owner: 3557/3557).

**Routing:** FINDING-1 (count-table `mentionsUncoveredByReason` in DBLP/OPENALEX rows: scalar "N/A" in the reference vs three-entry breakdown of "N/A" in core; §7.3 ambiguous) → entity-resolution-engineer reading (order 414), then the owner of the wrong side. FINDING-2 (reference wrong; core's [X-5, X-7] correct) and FINDING-3 (reference stand-in gaps) → test-engineer later order. Code-reviewer on the re-pin and binding spec: order 413.

**Binding summary (owner):** 541 vectors + 14 outcome-codec cases; 486 fully bound, 43 partly bound (hadoop-only stops), 12 not bindable (frozen contracts cannot hold the input); INDEPENDENT 3844 checks / 0 open mismatches (FINDING-1 cell in 93 vectors and FINDING-2's 2 vectors pinned); SELF-CONSISTENCY 2904 + 14 / 0 failures; 6 in-spec negative controls, a file-perturbation control, 21 reference controls all DIFFER.

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0. Part A (re-pin) is done, with `selftest` and `--check` passing. Part B (the Scala 3 binding) is built: 0 open mismatches in either group, but three disagreements came out of it, and they need routing. I did not change any expectation to match the code. One is an open policy-reading question, one is a defect in my own reference (core is right there), and one is a pair of stand-in gaps in the reference that the adapter covers (the reference's lines don't decode as written). The two core-vs-reference disagreements are pinned as FINDING-1 and FINDING-2 tests, so `sbt check` stays green; each test fails if either side changes.

OWNER: test-engineer

WORK ORDER: 5A-TE-18, docs/agent-runs/phase-05/phase-5a/408-test-engineer-reference-binding-order.txt (human order 358 D11).
- Build variant: `contractTests` on `core` (Scala 3) only. No `modules/**` file was changed. In the same `sbt check`, `core` and `core212` both passed 2502 tests.
- As D11 directs, the Scala 2.12 independent binding was not built. It is recorded as a gap.

FILES CREATED:
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ResolutionReferenceBindingSpec.scala, sha256 ae98227f0e0beb56e0f44eb9e61cfff76f316d7caef84f84d2ec1115d54c78b1
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ReferenceJson.scala, sha256 6ff62ef99084b9be80463221753d74cff215e01cd8ddd4ec5acf3ff47454e34f
  - A test-local JSON tree built on ujson's visitor interface. It keeps each number's exact text (so 0 and 0.0 stay different) and refuses a repeated member name. It does not use core's wire layer.

FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/contracts/tools/researcher_resolution_expected.py: 6e4c72af… to 7e64ae1384d99a5a9da264b870ea9e56cbfafa7ae3c8bde3f117c8e0196e3e8a
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/researcher-resolution-v1-vectors.synthetic.independent.json: c20e1784… to 60f9874b7a2cc837514cb8f27d6e27b7636f6ffb83a761630dfd8c4e21b70b5b (9,553,654 bytes)

COMMANDS RUN:
- Reference tool, all with `python3 -I -B`: generate; `--check`; `selftest` (twice); `--check --control NAME` for all 21 controls.
- An in-memory leaf diff against the committed vectors file before rewriting it.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`:
  - `contractTests/testOnly …ResolutionReferenceBindingSpec`, iterated about 10 times.
  - `contractTests/Test/scalafmt` and `contractTests/Test/scalafmtCheck`. These touched only my two Scala files.
  - `check`.
- Read-only `grep`, `sed` and `sha256sum` inside the repository, with no search over target directories.
- Edits went through Edit/Write, plus Python rewrites run from Bash on my own files under tests/** (no other path written).
- No network, no scratchpad file and no redirected output.
- Three long commands were moved to the background by the harness: a selftest recount, the second batch of controls, and `sbt check`. All three finished; `pgrep` then showed no sbt, tool or wait process left running.
- No gold, packet, label or return file was read.

TEST RESULTS:
- `selftest`: `TOTAL 3557 checks: 3557 passed, 0 failed; 0 findings`, exit 0. That is 3490 + 67, and the selftest output counted exactly 67 checks naming A16 or an r364 vector.
- `--check`: `vectors file matches`, exit 0.
- `sbt check`: exit 0 (PIPESTATUS 0), 5037 s.
  - contractTests 2026 passed (932 before this order + 1094 new); core 2502; core212 2502; hadoop 2198; sparkAnalytics 173.
  - entityResolution, rag, services and storage each ran 0 tests; that counts as passed.
  - Format check passed.
- Binding spec on its own: 1094 tests, 1094 passed, 0 failed.

Binding counts (541 vectors plus 14 outcome-codec cases):
- **Fully bound: 486 vectors.** All 486 pass both INDEPENDENT and SELF-CONSISTENCY, except that 2 of them (FINDING-2) have their INDEPENDENT test replaced by the FINDING-2 pin.
- **Partly bound: 43 vectors**, each with a named hadoop-only gap:
  - 36 copy-pass stops. Core's state and empty listing are bound; the stop itself is hadoop's copy pass.
  - 1 completion-encoder stop (r259-d3-encoder-refuses). The refusal is abstract (A-37) and the stop is hadoop's.
  - 6 UNSAFE_RUN_PATH vectors. Core's configuration codec is bound (it reads these configurations, as the policy requires). The stop belongs to hadoop's `ResolutionPipeline.slotRunDirProblem`.
- **Not bindable: 12 vectors.**
  - adv-oversize-1024 and adv-oversize-1025: the input is stored only as a hash.
  - x9-contrast-empty, r96-e-contrast and adv-c8-same-and-empty: each has a mention with an empty homonymSuffix, which the frozen author-mention-v1 refuses.
  - refuse-x7-shared-slot, adv-c1-and-c3, r115-e-prime-shared-slot, x1-scope-only-x1, x1-scope-with-x6-x9, x1-scope-two-policy-versions and rc4-provenance-and-shared-slot: each has a works line with two authors at one position, which no work-v1 line can hold.
- **INDEPENDENT:** 3844 checks, 0 open mismatches. 2 are pinned under FINDING-2, and one table cell in 93 vectors is pinned under FINDING-1. The 14 outcome-codec cases all pass: R9 and R10 refuse their cases, Q-1 option (a) decodes, Q-2's per-state values hold, and reader (g) gives NOT_READABLE, ACCEPTED or REFUSED_BY_OUTCOME_RULE as the reference expects.
- **SELF-CONSISTENCY:** 2904 vector checks, 0 failures, plus 14 outcome round trips. These cover:
  - configuration, Dc and outcome round trips;
  - every output record re-encoding to the same bytes;
  - `evaluate` and `compute` being deterministic;
  - `state` and `binding` agreeing with `evaluate`;
  - the binding state not depending on ACC;
  - the invariants giving the same result on outputs re-read through the codecs.

Negative controls:
- **In-spec, 6 tests, passing.** The binding catches each of these perturbed expectations:
  - an added listed rule;
  - a flipped listed rule (X-2 to X-1);
  - one changed byte in an authorship record;
  - one changed table cell;
  - a changed binding state, DRAFT listing or CFG stop;
  - all 14 outcome `decodes` flags flipped.
- **File perturbation.** I edited the vectors file to flip rc44-rundir-no-open from [X-2] to [X-1] and change one byte of x1's authorship workId (sha256 became 5399a25d…). The spec then failed 5 tests, the two targets and three in-spec controls. I regenerated the file and confirmed it was back at sha256 60f9874b… and `--check` matched.
- **Reference controls.** All 21 `--check --control` runs printed "vectors file DIFFERS" and exited 1: the 7 new ones (run_path_unchecked, cfg_missing_member_readable, cfg_nesting_unbounded, rundir_preread_off, outcome_r9_off, outcome_r10_off, outcome_q1_refuses) and the 14 earlier ones. This also covers record 273's finding 1, which asked for the 14 to be re-observed.

VALIDATION RESULTS:

Part A, derived from the A16 and A16b text only:
- **Pin and label.** POLICY_SHA256 is now 7c7b8abd…, the work-order label is 5A-TE-18, and the docstring has a 5A-TE-18 paragraph.
- **D1 run paths and D2 configuration reading.** Both are modelled as operational stops decided before the gate pass, with no state, no X-ID and the same stop while DRAFT. The configuration check (items 1, 3, 4, 5 and 6, using the A16b nesting count) comes first, then the run-path check (POSIX, absolute, no `.` or `..`, no NUL).
- **D3 run-directory pre-read.** Added a new run-directory state `not-directory`, which is not strict by row (i).
- **D7.** Added `outcomeCodecCases`: 14 SYNTHETIC records covering R9, R10, Q-1 option (a) and Q-2.
- **Not modelled:** D4, D5, D6, D8 and the readers (A-39). W-6 needs no change, because score_ok already reads a score as its nearest binary64 value.
- **Assumption A-40** added.
- **15 new vectors:**
  - the two stated §11 examples;
  - five slot run-path cases;
  - seven configuration cases, including a lone surrogate and nesting depth 65;
  - the depth-64 boundary control;
  - the link-to-FIFO run directory, which hung before A16 and is now S2 with [X-2].
- **Input repair.** r115-e-prime-two-j01 presented a J01 entry with no run directory, which CFG item 5 makes unreadable. Its second entry now presents one; the expected [X-2] is unchanged.
- **Leaf diff, counted as in record 271.** No expected value of any existing vector changed.
  - 820 pin-derived leaves, the same make-up as record 271: 517 `input/acc`, 99 completion `policySha256`, 99 table-header `policySha256`, 99 COUNTS file sha256, 2 `inputSha256`, 2 `spec/config/acc`, 1 `policy.sha256`, 1 `workOrder`.
  - 2 input-repair leaves.
  - Additions: 1 assumption (A-40), 3 framing keys, 521 leaves for `outcomeCodecCases`, and 15 new vectors (526 → 541).

Part B binding gaps:
- Hadoop-level publication (the J11 runner, copy pass, encoder stop, UNSAFE_RUN_PATH, U2/U3, settle and the gates) cannot be reached from `contractTests`, which may depend on `core` only. Hadoop's own F-17 specs cover it: ResolutionPipelineSpec, ResolutionRunnerSpec, ResolutionGateSpec and DecisionRunGateSpec. No dependency was added.
- The harness writes out the reference's own gate model as an adapter. Core decides everything after the gates.
- The Scala 2.12 binding is not built (D11).

FINDINGS:
- **FINDING-1** (needs a policy reading; owner entity-resolution-engineer, then domain-engineer or test-engineer depending on the answer).
  - What differs: in the DBLP and OPENALEX rows, `mentionsUncoveredByReason` (whose split §7.3 says is not stated) is the single string "N/A" in the reference. Core writes the three-entry breakdown with each value "N/A".
  - Where: all 93 completing vectors.
  - Which side I think is right: §7.3 says "a value that a row does not state is `N/A`, and that cell is present" but also "one column has one type". The second supports core's form, so I lean towards the reference being wrong. The text is ambiguous, though.
- **FINDING-2** (reference side wrong; owner test-engineer).
  - What differs: in rc4-provenance-sources-empty and rc4-provenance-sources-two-same, the reference expects [X-7]; core lists [X-5, X-7].
  - Why core is right: the mention line's provenance has no source and no pointer, or one source twice. The frozen provenance-v1 validator, which the policy cites, refuses both, so the line does not decode and the decision record that cites it gets X-5 as well.
- **FINDING-3** (reference stand-in gaps; owner test-engineer; Low; covered by the adapter, no expectation changed).
  - The reference encoder omits the nested `"schemaVersion":"provenance-v1"`, which Appendix A.10 (A16, W-4) states.
  - Its pair provenance has `sources []` with a null pointer, which the frozen validator refuses. `provenance_ok` is weaker than the frozen validator in several ways: source-or-pointer, distinct sources, at least one version, and version labels.
  - Its Dc `jobs` is [], while JOBS.md requires at least one job.
  - Its table and completion member layout differs from core's. Appendix A.5 leaves member names to domain-engineer.
  - The adapter maps all of these (documented in the spec). Recommendation: fix them in the reference at the next pass that may change inputs.

ASSUMPTIONS:
- The adapter's stand-in mappings listed under FINDING-3 change no outcome in the reference's own model.
- A works line's embedded mentions take the work's provenance, labelled with `authorPolicyVersions`.
- A mention or work line that the frozen contract refuses counts as not decoding at the J01/J02 gate.
- The test-local stop label is CONFIG_UNREADABLE (A-35 and A-40).

RISKS:
- 12 vectors are not bindable and 43 are only partly bound.
- The gate adapter is a Scala copy of the reference's own model, so the gate classification itself is tested only by hadoop's specs.
- The Scala 2.12 binding is missing (D11).
- Q-3 (J10's repeated job name) is not modelled.
- `sbt check` took 84 minutes this time.
- The vectors file is 9.55 MB, and `selftest` takes about 4 minutes.

MANUAL ACTION REQUIRED: route FINDING-1 to entity-resolution-engineer. Then a code-reviewer review of the A16 re-pin and the binding spec.

BLOCKED-ON OWNER: none

BLOCKED-ON EVIDENCE: none

NEXT GATE: code-reviewer review of order 408's reference delta and ResolutionReferenceBindingSpec. After that, an entity-resolution-engineer ruling on FINDING-1, and test-engineer fixes for FINDING-2 and FINDING-3 in a later order.