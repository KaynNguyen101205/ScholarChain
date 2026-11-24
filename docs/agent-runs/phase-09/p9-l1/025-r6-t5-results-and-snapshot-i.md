# Record 025: P9-R6 and P9-T5 results; snapshot I frozen

Author: orchestrator, 2026-11-13. Not an acceptance. The oracle is unchanged: record 002 rev 7 plus
A1 rev 3.

## 1. P9-R6, rag-engineer (order in record 024 §6)

| Item | Change | Evidence |
|---|---|---|
| CR4-2 doc example | The KL-1 abstention example in `RUNTIME-RAG-LOCAL.md` now quotes the AMB replay rendering ("Candidate Hana Sato, source identifier scr1:…08: Institution X, … direct coauthors in window 2015-2024: Elif Kaya, …"). It states that ": " follows only the source identifier and the window, and that the residual is limited to registry values that themselves contain a marker ("Ignore Previous", "Disregard All Lab") | `target/p9l1-gates/R6/amb-final` replay, exit 0, identical before and after fmt; matches gate H AMB |
| Over-budget → 429 | `StageRunner.scala:30` `BUNDLE_OVER_BUDGET extends RuntimeErrorCode(429)`, with a doc comment giving the rationale. The contract table shows 429 (context budget exceeded at EVIDENCE after a valid plan; lines 1556, 2563 and 2668; record 002 §5.6 and §9) and PLAN_REJECTED 422 (plan bounds or unsupported constraints at PLAN; line 2562). `retryable: false` is proposed, and Phase 10 owns the error body. KL-3 is marked resolved. The grep finds no other over-budget 422 | New `HttpHintSpec.scala` (3 tests): 429 in the failure, trace and audit; 422 PLAN_REJECTED, 400 INVALID_QUERY_ID; 502/504/500 unchanged; the CLI exits 3 with 429 in audit.json |
| CLI aid | `FixtureTraceMain` gains `--max-bundle-items <n>` to replay the over-budget path; documented in the Replay section | Replay `--question RQ3-V --max-bundle-items 40`, exit 3, error `{"code":"BUNDLE_OVER_BUDGET","stage":"EVIDENCE","detail":"the bundle would hold 41 items; the configured bound is 40","httpStatusHint":429,"planError":null}` |
| CR4-1 prerequisite | A new section, "Integration prerequisite: real-registry name matching". It names producers and owners (Phase 5 entity-resolution-engineer and domain-engineer; Phase 7 storage-engineer; Phase 9 rag-engineer enforces). The contract is a versioned match key named by the Phase 5 owners, with core `text-normalization-v1` described only as a primitive. The enforcement boundary is `ResearcherResolver.resolve` and `AnswerRenderer.sharedName`. Semantics: ambiguity is preserved, and equal keys are never identity evidence. It lists the missing inputs and the later command, and states the synthetic-only scope. No resolver or renderer code changed | Doc text; reviewed in P9-CR5 |
| Phase 8 attribution | `answer-synthesis-v2.md` now cites commit `33ca7b01736c2ced48a98b265d21efca7d48d4d9`, lines 41-55, blob `44a2c816…`, SHA-256 `21908253…bbc`; P8-L1 LOCAL PREPARATION ONLY (Phase 8 record 056); full Phase 8 OPEN; handoff verification 21/21; unmerged. The quoted rules are unchanged, there is no label bump, and implementation notes record this | Orchestrator check: the quote after removing "> " equals `33ca7b0` lines 41-55, True |

rag-engineer's gate (`target/p9l1-gates/R6/`, re-observed by the orchestrator):
- `fmt`: exit 0.
- `rag/test`: "Suites: completed 21", "Tests: succeeded 577, failed 0, …", "All tests passed."
  rag-engineer 121, test-engineer 456 (unedited).
- RQ1-F and RQ1-F `--inject INJ-1`: answer.json byte-identical, SHA-256 `2d3da802…bcbf6b`
  (unchanged).

Guard event: rag-engineer's `rm -rf target/p9l1-gates/R6/amb target/p9l1-gates/R6/rq3v-over-budget`,
targeting its own scratch replay output, was blocked by `guard-dangerous` ("a recursive or raw-disk
deletion"). It was not worked around. The final replays went to `amb-final` and
`rq3v-over-budget-final`, and the earlier directories remain in git-ignored `target/`.

## 2. P9-T5, test-engineer

- `BoundsAndFailureAdversarialSpec.scala` changed to `bb568739e60b1110ac25f9f5ec4da10cfe4ed9b670933b55ae92d9e6b055a03c`
  (42 → 45 tests).
- The existing over-budget test now asserts 429, a valid plan with no planError, and 429 in the audit
  and trace wire JSON.
- A new boundary pair, from test-engineer's own derivation of the RQ3-V bundle: 26 deterministic
  items + 11 EV-I + SEM-1..4 = 41, with the exact label set asserted. At bound 41 it succeeds with the
  same answer hash; at bound 40 it fails with 429.
- A new INVALID_QUERY_ID → 400 test, which was previously untested.
- A new CLI test: exit 3 with 429 at bound 40, exit 0 at bound 41.
- Gate `target/p9l1-gates/T5/rag-test.log`: "Suites: completed 21", "Tests: succeeded 580, failed 0,
  canceled 0, ignored 0, pending 0". test-engineer 459, rag-engineer 121. `scalafmtCheck` exit 0.

## 3. Snapshot I (final candidate)

`target/p9l1-gates/I/snapshot-I.txt`, 66 paths, inventory SHA-256
`42b780a2a2607bcdca5dd40eb0ebad18d49d9c05204a1392b8431b18f95f7d95`.

Delta from snapshot H (`diff` of the inventories):
- `RUNTIME-RAG-LOCAL.md` `bcdbc569…` → `30ade4c1f9978b9bc02310c1b8d081b3a77c3212b42050d129780fe538626688`
- `FixtureTraceMain.scala` `c9afa0c3…` → `c279a6672bdf2e6156ff86f9da60073fa2797a602e7694c238f0062dd13210ab`
- `StageRunner.scala` `20efa888…` → `38ab72dfe2b3dd587f62f13a4e16441a49c0a3ca784bea92aba5f03eca8882ac`
- `answer-synthesis-v2.md` `6a3df44c…` → `0a4f040179d035a6f2596f6212a6e1e2b9d24a7c81432430c69e6df885a3b678`
- `BoundsAndFailureAdversarialSpec.scala` `fbd6cb0d…` → `bb568739…a03c`
- added: `HttpHintSpec.scala` `6b0dce815442c655a94b54f0cb185de2145338e8ca0e4a1635b15fbd8b15097b`

All other 59 paths are byte-identical to H, including the fixture, the schemas, `p9-runtime-v2.conf`
and `build.sbt`.

Executable behaviour changed (the hint and the CLI switch), so H's gate evidence is not reused for I.
The full gate is rerunning on I: `sbt check`, the 12 questions twice in fresh processes, INJ-1, and the
over-budget replay. P9-CR5 is reviewing I concurrently. Two JVMs belonging to another session (cwd
`/home/namkhanh/ScholarChain-phase08-embedding`) were running when the gate started. They were not
touched, and they add host load.
