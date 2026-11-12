# Record 399: domain-engineer 5A-DE-I3c — record 391 finding 1 (quadratic costs) plus optional findings 2-3: COMPLETE

Stored by the orchestrator. Order `392`. modules/core/** only; both variants.

**Orchestrator verification (observed):** ResolutionModel 6bb34c45…, ResolutionInvariants 4dfedc4b…, ResolutionRules ec3fbd01…, new ResolutionScaleSpec f41e2935…, ResolutionOutcomeRefusalSpec 30e8d045…; unchanged ResolutionRunOutcome 70e10341…, ResolutionComputationSpec 9d94f884…, ResolutionRunSpec 6b837154…, JavaSerializationSpec b591274d…, generator 8046a04c…; `git diff --stat -- modules/core` still 5 files, +11/−5 (record 353); generator `--check` "checked 27 files, 0 differ"; test marker `.claude/.last-test-run` at 2026-11-10 00:26:08 (owner's passing `sbt check`). Orchestrator targeted rerun (`sbt "core/testOnly scholarchain.domain.Resolution* scholarchain.domain.JavaSerializationSpec" "core212/testOnly …same…"`, both variants): 10 suites each incl. ResolutionScaleSpec and ResolutionOutcomeRefusalSpec; core "Tests: succeeded 719, failed 0"; core212 "Tests: succeeded 719, failed 0"; exit 0.

**Notes:** the scale test uses 50,000 components (order example 200,000) with a thread-CPU budget — accepted as the owner's reasoned deviation, open to review. The new duplicate-mentionId throw in `compute` goes to an ER consult (order 400) before code review (order 401), per docs/agents.md. Process: the owner's own `timeout 590` ended one mutation sbt run (SIGTERM) — disclosed; no stray process observed afterwards.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 5A-DE-I3c (docs/agent-runs/phase-05/phase-5a/392-domain-ob4-perf-fix-order.txt), which fixes record 391 finding 1 and the optional findings 2 and 3, plus the record 374 decode risk. Shared source only, both variants: core (Scala 3) and core212 (Scala 2.12). Policy pin 7c7b8abd….

Record 391 finding 1 is fixed: the resolution computation is now near-linear, all existing tests pass unchanged, and `sbt check` exits 0. Two things need your decision. The scale test uses 50,000 components rather than the order's example of 200,000, with a CPU-time budget rather than a wall-clock one. And the new mentionId guard may need an ER consult.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionScaleSpec.scala  sha256 f41e2935a975f44b006441747098a2e582c40799655f5a039c4ac2eec08013e3
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionOutcomeRefusalSpec.scala  sha256 30e8d045cd88cd9d1ac33002336153f713bbfcb71418bcb3f5d86d88a0794b8c

FILES MODIFIED (all untracked files; `git diff --stat -- modules/core` is unchanged, still record 353's 5 files, +11/-5):
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionModel.scala  2c0d8085… -> 6bb34c45198f6c5ce64612228813914196a711085fff68d7c4c1b5ee6000135f
  1. Finding 1, decisions: `mmBetween` is gone. A new `innerDecisions(compOf, mm)` buckets MENTION_MENTION decisions by component in one pass and keeps the order of `mm`. A decision is in a bucket only if both endpoints are in the same component of two or more members. `compOf` is now built once, from the components of two or more members, and is reused for the mention classes.
  2. Finding 1, ORCID: `researchersByValue` builds the ORCID value -> ascending researcher indexes map once. It replaces the per-value `count` and `filter` scans.
  3. Sorting: with the quadratic parts gone, sorting dominated, because `UnsignedUtf8.compare` re-encodes both strings on every comparison. A 400k-element sort took about 4 s. The new private `sortedByUtf8` encodes each key once and compares the same unsigned bytes. It replaces only three sorts: `nodes`, the `effectiveDecisions` keys (lexicographic over three strings, as `Ordering.Tuple3`), and the order of components by first member. The order is identical; `UnsignedUtf8` itself is not touched. This took compute at 200k from 18.4 s to 9.8 s.
  4. Finding 2 (optional): `compute` throws `IllegalStateException("computation precondition violated: … repeat a mentionId …")` when two decoded mention lines share a `mentionId`. It is an operational stop like `s4Findings`, never a listed rule, and is documented in the scaladoc. It cannot happen under the precondition: a `mentionId` is H(workId, position, rawName), so a repeat is a shared slot, and X-7 refuses that before computation.
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala  c6f1efc2… -> 4dfedc4b0c293e9001f344bc2283f6769b0597ae50a08c3dda7c3ab9b171c510
  - I found and fixed a second quadratic cost of the same kind, outside the reviewer's finding. T-7's `distinctValues` scanned every observation once per written researcher. It now reads an index of observations by subject, built once, and counts the same set of values.
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRules.scala  b5cd05b0… -> ec3fbd016f88619943711b66daa6a9c5534c54be3242adb23fc76002edf79b4b
  - Record 374 risk: a private `PassView` per gate pass classifies the decision lines at most once. X-1, `boundDecision`, `binding`, `state` and `boundRuns` now share that one classification.
  - `evaluate` used to decode the lines about 6 times in S4 and now decodes them once. A public `boundRuns` call on its own decodes once, down from 4.
  - Public signatures and results are unchanged, and X-1 still decodes nothing when there are two or more entries.
  - Residual: a driver that calls `evaluate` and then `boundRuns` still decodes twice. I added no new API; if you want it, a combined call returning both is a small additive change.

Unchanged, hashes equal to the baseline taken at the start: ResolutionComputationSpec 9d94f884…, ResolutionRunSpec 6b837154…, every other Resolution*Spec, the fixtures and samples, generator 8046a04c…, outcome vectors 8f07d317…, and ResolutionIds, Records, RunCompletion, RunOutcome and Wire.

COMMANDS RUN (each sbt run used `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`):
- `core/testOnly` and `core212/testOnly` for the new specs, several times, including the probe runs described below.
- Mutation runs on core.
- `python3 -I modules/core/tools/gen_resolution_vectors.py --check`, twice.
- `sbt check`, three times. Only the third passed; see VALIDATION RESULTS.
- `sha256sum` and `git diff --stat`.
- Read-only greps, each with `--exclude-dir=target`.

TEST RESULTS:
- Final `sbt check`: exit 0 (PIPESTATUS=0), 1488 s. Marker written 2026-11-10 00:26:08.
  - contractTests 932 Passed; core 2502 Passed; core212 2502 Passed; hadoop 2161 Passed; sparkAnalytics 173 Passed.
  - entityResolution, rag, services and storage each ran 0 tests (Passed).
  - Format check passed.
- New tests: 87 per variant (core 2419 -> 2502, plus the four that existed before this order elsewhere; the counts are as sbt reported them).
  - ResolutionScaleSpec, 5 tests:
    - `innerDecisions` equals the old per-component filter, order included, over 25 seeded random worlds. The worlds include decisions with an endpoint outside every component and decisions between two components.
    - `researchersByValue` equals the old scan.
    - `sortedByUtf8` equals the `UnsignedUtf8` order, for one key and for three, including U+FF5E against U+1F600, where UTF-16 order differs.
    - A world of 50,000 two-member components, timed. All are MINTED, all 100,000 mentions are MAPPED, and there are 500 ORCID splits, each with exactly its two researchers and two observations. 1,000 REJECTED decisions between components block nothing.
    - Finding 2: a repeated mention line gives S4 with listing [X-7], and `compute` throws.
  - ResolutionOutcomeRefusalSpec, 82 tests:
    - Finding 3: each of the 76 non-decoding outcome vectors whose note names R1 to R10 is refused by exactly that R rule and by no other.
    - Every other non-decoding vector is refused by at least one rule that is not an R rule.
    - The two `outcome-refusals-*` vectors are refused on the `policyRefusals` path. They also break R6, which they cannot avoid.
    - Every rule R1 to R10 has a vector. R9 and R10 are refused on their own paths (`resolutionPublished`, `jobs`).
- Self-checks (mutations), each reverted, with the ResolutionModel hash confirmed restored to 6bb34c45:
  - Bucketing by left endpoint only, the guard disabled, and `String.compareTo` in the sorter: exactly the 4 matching new tests failed.
  - The 18 existing tests in ResolutionComputationSpec and ResolutionScaleSpec run did not detect any of these three, so the new tests add real coverage.
  - The old `mmBetween` put back: the 100k scale test had not finished compute after 590 s, against a budget then of 30 s.
- Timing: 50k compute takes about 4.5 to 5.5 s of thread CPU alone. Inside the passing `sbt check` it took 13.0 s and 14.4 s of thread CPU (52 s and 56 s of wall clock).

VALIDATION RESULTS:
- Generator `--check`: "checked 27 files, 0 differ".
- Every existing test file passes unchanged (the same hashes), which pins that outputs are byte-identical.
- Gate history:
  - First `sbt check` (100k components, 30 s wall-clock budget): exit 1. Only the scale test failed, in both variants, at 33.5 s and 32.6 s; everything else passed.
  - Second (50k components, 60 s wall-clock budget): exit 1. Only the scale test failed again, at 63.7 s and 67.7 s, because wall-clock time in the shared sbt JVM is dominated by contention, not by N.
  - Third (50k components, 30 s thread-CPU budget, wall clock only as a fallback where thread CPU time is unavailable): exit 0.

ASSUMPTIONS:
1. The scale test uses 50,000 components where the order's example says 200,000. The reasons:
   - The core tests run inside the sbt JVM (1 GB heap), with core and core212 running at once beside every other suite.
   - A lean 200k world holds about 475 MB live with its model.
   - At 200k, compute itself was measured at 9.5 s of CPU alone.
   - At 50k the old formulas still need about 5 x 10^9 closure steps.
2. The budget is the computing thread's CPU time, with wall clock as the fallback. Wall-clock time inside `sbt check` was observed at up to 25 times the isolated time.
3. The guard of finding 2 changes behaviour only outside the documented precondition. I did not treat it as needing an ER consult, but it adds a throw inside the resolution computation, so you may want `entity-resolution-engineer` to confirm it.
4. No stable ID formula, schema version, wire format or contract changed, and there is no contract break. Every addition is either `private[domain]` (`innerDecisions`, `researchersByValue`, `sortedByUtf8`) or private (`PassView`).

RISKS:
- The CPU budget has about 2x headroom at the observed loaded 14.4 s against 30 s. A much slower CI host could still fail it; if that happens, raise the budget, which stays far below the old formulas' minutes.
- The three `sbt check` runs took 1207 s, 1313 s and 1488 s, against 518 s in record 389. Hadoop also grew (2088 -> 2161 tests). I can't separate how much the new scale worlds add through heap pressure.
- Hadoop's I3 driver must treat the new `compute` throw as an operational stop, as it already must for `s4Findings`. Record 391 already puts the precondition into the I3 order.
- Process disclosure:
  - The guard against killing processes was not fully kept. My own `timeout 590` wrapper ended the mutation sbt run with SIGTERM (exit 143) when it reached 590 s. No sbt process remained afterwards, and later runs started cleanly.
  - Some `timeout 590 tail --pid` waiters also hit their timeout. Those ended only `tail`.
  - No scratchpad, no redirected output (background task output files are written by the tool harness), and no recursive grep without `--exclude-dir=target`.
  - Nothing was denied. No gold, packet, label or return file was read.

MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none.
BLOCKED-ON EVIDENCE: none.
NEXT GATE: `code-reviewer` re-review of record 391 finding 1 (ResolutionModel, ResolutionInvariants T-7, ResolutionRules PassView, and the two new specs). Optionally, an `entity-resolution-engineer` confirmation of the guard in assumption 3.
