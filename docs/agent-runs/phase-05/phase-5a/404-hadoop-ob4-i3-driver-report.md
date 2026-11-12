# Record 404: hadoop-engineer 5A-HE-I3 — J11 driver (I3), F-17 regressions 2/3/4/6, record 396/397 follow-ups: COMPLETE

Stored by the orchestrator. Order `398`. modules/hadoop/** only; `hadoop` on `core` (Scala 3); core/core212 untouched.

**Orchestrator verification (observed):** every hash in the owner's report matches (main: ResolutionPipeline 46273bfa…, DecisionRunGate d692f797…, CandidatePublication 774cac59…, ResolutionPublication 1774ec19…; unchanged PublicationGate 604a6a63…, ResolutionAcceptance 680f1f50…; tests: ResolutionChainFixture 1dfa4613…, ResolutionPipelineSpec 56c6199b…, ResolutionRunnerSpec f4aeff0b…, LocalResolutionRunner 8c3db3ca…, DecisionRunFixture 9e0b7c87…, StrictUtf8GateSpec 7a4c4374…, ResolutionGateFifoSpec 98e2151a…); JOBS.md 045d8269… (diff against 85ff50c4… stored as `404-hadoop-jobs-i3.diff`, 161 lines); policy 7c7b8abd… unchanged; core tracked diff unchanged (5 files, +11/−5); no main source names `SyntheticPolicyAcceptance` or a stand-in (grep, target excluded: no match); marker 2026-11-10 01:18:49 (owner's `sbt check`); no sbt or waiter process left. Orchestrator targeted rerun (`sbt "hadoop/testOnly scholarchain.hadoop.Resolution* scholarchain.hadoop.StrictUtf8GateSpec scholarchain.hadoop.DecisionRunGate*"`): 8 suites (DecisionRunGateFifoSpec, DecisionRunGateSpec, ResolutionAcceptanceSpec, ResolutionGateFifoSpec, ResolutionGateSpec, ResolutionPipelineSpec, ResolutionRunnerSpec, StrictUtf8GateSpec); "Tests: succeeded 168, failed 0"; exit 0 (was 131 at record 393; +37 matches the owner's hadoop delta).

**Routing:** BC-I3-1..9 unreviewed. docs/agents.md requires an ER consult before code-reviewer on resolution behaviour: order 405 (ER: BC-I3-3, -4, -6, plus -7, -8 where they touch policy semantics), then code-reviewer order 406. H-1/H-2 remain human items.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/398-hadoop-ob4-i3-driver-order.txt (5A-HE-I3). Build target: `hadoop` on `core` (Scala 3). `core212` and `modules/core` were not touched. Policy 7c7b8abd…eef6 is unchanged and still DRAFT; nothing accepts it.

**Summary.** The J11 driver now works end to end on the SYNTHETIC chain through the F-17 seam: gate pass, rules, copy pass, the core computation, the job, X-15/X-10, staging, commit, the in-run check and `settle`. The committed run is accepted by `openResolutionWith(…, SyntheticPolicyAcceptance)` and refused `POLICY_NOT_ACCEPTED` by the public `openResolution`. The public `run` refuses every run with X-9 before any run directory exists. Final `sbt check` exited 0.

One design choice needs review first (BC-I3-6). The resolution computation runs in the driver, through `ResolutionModel.compute` on the staged copy's decision lines and the gate pass's upstream lines. `ResearcherResolutionJob` is a routing MapReduce job that only writes the core-encoded lines into the six artifact directories. JOBS.md had left "the computation and its jobs" to a later order, so this is my choice and I have documented it.

FILES CREATED (sha256):
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPipeline.scala `46273bfa907465ea6758eb94ecf5c165f8b05ac76e5b403822c60c7ddd339d1c`
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionChainFixture.scala `1dfa4613c00c3f963a2bd3ca48ca2a31e3c4acbf87d1009b5c7cc00a404b5068`
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionPipelineSpec.scala `56c6199bbf2e0b6fd210430ec1598e1f7a2a0e97d3097b4bce0e7d0d5318b75e`
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionRunnerSpec.scala `f4aeff0bc50f44f863d6783d2768e1eda05138df55558beef8ace20bb7e5e40a`
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/LocalResolutionRunner.scala `8c3db3cabea1155044b10f9e7964fcc0ad7cb23f1332ca66d6f72435081c8f15` (holds `ResolutionRunnerArguments`, `LocalResolutionChild`, `LocalResolutionRunner` and `SyntheticResolutionMain`)

FILES MODIFIED (old → new sha256):
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md 85ff50c4… → `045d8269847d7d09b1693277124f7096083ffaa3eca4eb097c71d501e10b4c1d`
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionRunGate.scala 54f1f140… → `d692f797935976842751075ae69a6b85021aabe2fcd6c0e40bbeab7849050146`
  - Adds `DecisionVisitor` and `openDecisionRunVisiting`. `openDecisionRunWith` is now that call with a visitor that never stops, so the gate keeps one implementation.
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidatePublication.scala 69f55ae3… → `774cac59c80831e57139240a21046e6d48fedfbe3c59149f7c71b8c28f537921`
  - Adds `openCandidateOutcome` and `openIdentifierOutcome`: the existing gates, same rules in the same order, also returning the outcome text they accepted.
  - Adds `openLines`, the record 397 finding 1 fix (see follow-up 2).
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/ResolutionPublication.scala 302af481… → `1774ec19b9c0730c23ff093f4cbec0d74d9c0d6315fa51e382b485f1641243bd`
  - `openResolutionInRun` gains a `private[hadoop]` test-only `jobNames` parameter, defaulting to `ResolutionJobNames.All`.
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/DecisionRunFixture.scala 9d613540… → `9e0b7c87a47a08f6eb862cc69197c843428270eb58d0f09546c0d1fc3e725dd2` (candidate and role entries are now parameters; defaults unchanged)
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/StrictUtf8GateSpec.scala 5eb7b013… → `7a4c4374192464fe34b84fd94eb2972cfdece18780bdab24257a98bcbefd10b5` (+2 tests)
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionGateFifoSpec.scala aa82ddee… → `98e2151ad8fa6720bdb23866d9c613942f07cb2aaf75f24e42da7d93c59d8578` (+1 test)

Unchanged: `PublicationGate.scala` 604a6a63…, `ResolutionAcceptance.scala` 680f1f50…, the policy 7c7b8abd…, and core `ResolutionModel` 6bb34c45…, `ResolutionInvariants` 4dfedc4b…, `ResolutionRules` ec3fbd01…. `git diff --stat -- modules/core` is still 5 files, +11/−5.

COMMANDS RUN:
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` with: `hadoop/compile`, several `hadoop/testOnly` runs (the new specs, `StrictUtf8GateSpec`, `ResolutionGateFifoSpec`), `hadoop/scalafmtAll` with `hadoop/Test/compile`, two negative-control `testOnly` runs, and the final `check`.
- `python3 -I` for edits and reversible mutations, `sha256sum`, `git status`/`git diff --stat`, `pgrep`, `find`/`wc` inside one test run's target directory, and read-only `grep`/`sed` inside the repository with target excluded.

TEST RESULTS:
- Final `sbt check`: exit 0 (PIPESTATUS=0), 592 s, marker 2026-11-10 01:18:49.
  - markTestRun: contractTests 932, core 2502, core212 2502, hadoop 2198 (was 2161, +37), sparkAnalytics 173, all Passed. entityResolution, rag, services and storage ran 0.
  - The cancelled count was not in the output I kept.
- New or extended tests, all passing in targeted runs and in `check`:
  - **ResolutionPipelineSpec (28, in process):**
    - Control: a J11 run committed through the seam (F-17 regression 5, now on a real J11 run).
    - Determinism: C1+C2 (another run root and a 256-byte split give byte-identical artifacts and completion) and C3 (reducers 1 and 4 give the same multiset of lines).
    - F-17 regression 2 in process; F-17 regression 6.
    - D1: all five slots × relative, `.`, `..` and NUL; two decision entries, one relative; a relative path that resolves from the working directory. Each case records zero gate calls, no binding state, no listing and no run root. The absolute control reaches step 7.
    - Obligation (a): each gate gets its own entry's arguments; no gate is called after an unbound run; a candidate result that names another run is not used.
    - Obligation (b): the computation is never called under X-4 or X-9.
    - Obligation (c): the S4 throw gives `PRECONDITION_FAILED`; a computation throw gives `RUN_PROTOCOL_FAILED`/`NOT_STAGED`; an encoder refusal gives `COMPLETION_ENCODE_REFUSED`. No X-ID in any of them.
    - Copy pass in process: changed completion, changed file, unwritable copy, moved run directory, and both order cases.
    - F7: `NOT_STAGED`, not published, SHA null, the detail says the foreign file is present and refused, and (g) refuses the run.
    - Pre-staging bounds: listed-bytes, job-completion and completion bounds each commit at exactly the bound and stop at one byte under.
    - `afterCommit` → `RESOLUTION_CHECK_REFUSED` with innerReason `STAGED_COMPLETION_MISMATCH`, `COMPLETION_MISMATCH`, `MISSING_FILE`, `JOB_COMPLETION_NOT_REGULAR`, `SUCCESS_MARKER_MISSING` and `UNLISTED_FILE`. Each run ends `REVOKED`.
    - (p)(2) at gate level: removed file, link, directory, wrong length, wrong hash; the public reader refuses the two-job list.
    - BC-6 pin.
  - **ResolutionRunnerSpec (6, child JVMs):** F-17 regression 2 through the runner's child; regression 3 with an environment variable set; regression 4 (five flag combinations with a system property set, five bypass names, one bypass name through the child, a configuration with an added acceptance member → `CONFIG_UNREADABLE`); the three copy-pass FIFO cases within 120 s.

VALIDATION RESULTS:
- **Deterministic local sample:** C1/C2 byte-identical, C3 equal multisets.
- **Committed control run:**
  - Pre-run counts: 1 decision entry; 4 lines, all records; J01 5 mentions / 3 works; J02 4 mentions / 2 works; 8 observations; 3 groups; 4 candidates.
  - Job counters: ScholarChainIngest INPUT 18, ACCEPTED 18, REJECTED 0, SCHEMA_FAILURE 0; ScholarChainResolution ROUTED_AUTHORSHIPS 9, ROUTED_MEMBERSHIP 9, everything else 0.
  - **Reject total: 0 by construction.** A malformed upstream line is counted for X-7, never dropped.
  - No researcher was minted: the chain has no openalex-author anchors.
- **Job contract (`ResearcherResolutionJob`):** mapper `ResolutionRouteMapper`, key = the whole input line; reducer `ResolutionRouteReducer`, which decodes each line canonically under its core codec and writes it through MultipleOutputs. INTEGRITY reasons `PLAN_LINE_MALFORMED` and `OUTPUT_NOT_DECODED`. Counter invariants are in JOBS.md "J11 counters".
- **Negative controls:** each mutation was applied, observed failing, reverted, and the hashes rechecked against 774cac59… and 46273bfa….
  - Lines-close fix removed: both leak tests failed, naming the open `blocks` and `candidates` streams.
  - Step 6a disabled: 3 D1 tests failed.
  - Bound-decision guard removed: the obligation (a) test failed.
- No main source names the test-only set, the stand-in or its hash.

Follow-ups 1–6 from the work order:
1. **BC-6 / NIT 4:** JOBS.md "As implemented" now states the per-role behaviour: four roles go through Hadoop `Path(URI)`, which normalizes `.`/`..`; DECISION uses the java.nio path as given. The CandidatePublication.scala:851 and PublicationGate.scala:1279 pattern is documented, not changed. The pin is a regression (four roles accepted, DECISION `UPSTREAM_REFUSED` row `RUN_DIRECTORY`). Behaviour is unchanged.
2. **Finding 1:** fixed with `openLines`, with regressions. The result code is still `COMPLETION_MISMATCH`.
3. **Finding 2:** the parent-link FIFO case was added to `ResolutionGateFifoSpec` and passes.
4. **Finding 3:** the D10 caller list is corrected in JOBS.md. There are two callers; neither is vulnerable, and the reasons are stated.
5. **NIT 5:** the detail difference is stated in JOBS.md (e).
6. **BC-1/BC-2:** the table now gives the sorted order, and "bound by the completion SHA-256 chain" is made precise. H-2 was not touched.

ASSUMPTIONS:
- Platform: OpenJDK 17.0.20.1 on WSL2 6.18.33.2.
- The chain's real candidate-run counters satisfy T-3/T-4; observed true, since X-10 did not hold.
- `Path.toUri` of an existing directory adds a trailing `/`, observed; the test compares without it.

RISKS:
- **Not built** (classified in JOBS.md):
  - J11-side child FIFO cases at `afterCommit`.
  - The remaining `afterCommit` job-completion, segment and artifact cases. These are covered at gate level since I2b.
  - The optional oversize-before-staged case.
  - The (p)(2) FIFO case; a directory at the file gives `FILE_NOT_REGULAR` in process instead.
- **Untested paths:** `PRESCAN_LIMIT_EXCEEDED`, `MAX_OUTPUT_LINE_BYTES`, TIMED_OUT/kill, `REVOCATION_FAILED` and `STAGED_NOT_COMMITTED` for J11.
- `sbt check` time rose by the new J11 runs, about 25 of them at roughly 7 s each.
- BC-I3-1..9 are unreviewed.

MANUAL ACTION REQUIRED: none. These are returned for review, not decided by me:
- BC-I3-1: `logDir` is an optional parameter, checked by step 2.
- BC-I3-2: test-only seams `rules`, `computation` and `encodeCompletion`.
- BC-I3-3: an upstream file whose length or SHA-256 no longer matches its listing at pre-scan gives `PRECONDITION_FAILED`.
- BC-I3-4: counter reading: `NOT_RECORDED` when absent at any level, `OtherForm` for any other form or two reports of one job.
- BC-I3-5: the copy pass is streamed only.
- BC-I3-6: computation in the driver plus a routing job, with an internal `resolution-input/` directory.
- BC-I3-7: a SHA-256 or class difference at U2/U3 has a null innerReason.
- BC-I3-8: an exception in F7's check under `STAGED_NOT_COMMITTED` counts as accepted.
- BC-I3-9: the test-only `jobNames` parameter.

Human decisions H-1 and H-2 are still open.

PROCESS DEVIATIONS:
- The harness moved three sbt commands and one `tail --pid` waiter to the background. I read the harness output files for results; I wrote no scratchpad file.
- One mistaken `cp -p … /dev/null` failed with no effect.
- Edits were made with `python3 -I` as well as Write/Edit.
- No background command is left running. Nothing was denied. No gold, packet, label or return file was read.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer on I3 and the BC-I3 choices, with an entity-resolution-engineer consult on BC-I3-3, -4 and -6; then the H-1 decision.