# Record 008: P9-R1 result, first deliverable (RQ1-F trace) and INJ-1 demonstration

Author: orchestrator, 2026-11-13. Evidence only. Not an acceptance. All data is SYNTHETIC_FIXTURE
(`p9-l1-runtime-fixture-v1`). A fake synthesis response is not a provider execution.

## 1. P9-R1 report (rag-engineer, STATUS COMPLETE), as checked by the orchestrator

| Claim in report | Orchestrator check | Result |
|---|---|---|
| `fmt` exit 0 | `target/p9l1-gates/R1/01-fmt.log` | present |
| `rag/test`: 76 succeeded, 0 failed | `02-rag-test.log`: "Tests: succeeded 76, failed 0, canceled 0, ignored 0, pending 0"; "All tests passed." | confirmed |
| Replays twice, deterministic diff 0 | `04-trace-diff.log`: "differing deterministic fields (0)" for both pairs; only `audit.stages[].latencyMillis`, `audit.startedAt`, `audit.finishedAt` differ | confirmed |
| `sbt check` exit 0 | `05-check.log`: `[success] Total time: 606 s`, 11:44:27; markTestRun: contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, **rag 76**, services 0, sparkAnalytics 97, storage 0, all Passed | confirmed; this checkout's `.claude/.last-test-run` = `2026-11-13T17:44:27.161942391Z` |
| Phase 8 boundary | `ls modules/rag/src/main/scala/scholarchain/rag/` = `runtime` only; grep for `scholarchain.rag.embedding` / `prompts/embedding` in `modules/rag/src` and `prompts/{runtime,schemas}` finds only the attributed quote source in `answer-synthesis-v1.md` | confirmed |
| Fixture SHA-256 | recomputed (§4) | identical to report |

The gate executes Phase 9 tests: `markTestRun` printed `rag ran 76 tests`. `rag` is not in
`requiredTestProjects`, so the gate would not fail on a zero count. The nonzero count was observed
directly.

Reported interpretation choices, assumptions and two oracle questions (ORACLE-DEFECT-1, -2) are
routed to independent review in P9-CR1 (record 009). The record 002 literals were not changed, and
no test is pending or ignored.

## 2. Replay commands (run by the orchestrator, fresh sbt processes, JDK 17)

```bash
cd /home/namkhanh/ScholarChain-phase09-rag
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question RQ1-F --out target/p9l1-gates/ORCH/rq1f"
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question RQ1-F --inject INJ-1 --out target/p9l1-gates/ORCH/rq1f-inj1"
```

Both exited 0. Outputs (SHA-256):

| File | rq1f | rq1f-inj1 |
|---|---|---|
| answer.json | `43be35dc9c2990c441f3b646179a5c888aa80f62be6192c1b327c3430c23f32f` | `43be35dc9c2990c441f3b646179a5c888aa80f62be6192c1b327c3430c23f32f` (identical) |
| trace.json | `bd1b76f86bd2d917259b48319bf1df32428f836676fc46b853b468eac21a1c38` | `7831cb53d0d9f67ba4a0393c535568774508bc2d5d8c3236f9b16357dc85ccf4` |
| audit.json | `88a42fa00d4fa053ddf215c732aa12297c9c797a6e2709783df13d053540c592` | `ee07dabdef5cb1fa41f3404bf9e311f1c4a524d31cab9d03b3590c2ad31fef98` |

Trace and audit hashes include latency and timestamps, so they differ per run. `cmp` shows each
`answer.json` byte-identical to rag-engineer's `R1/<name>-run1/answer.json`. After deleting the
three named non-deterministic fields with `jq -S`, each trace equals R1 run1's.

## 3. Evidence-ID trace, RQ1-F (with INJ-1 injected)

Question `qry-p9l1rq1f`: "Which three researchers have the broadest collaboration networks from
2015 to 2024, and which researchers publish papers with the largest author teams?"

**Plan** (`query-plan-v1`, planner `p9-query-planner-v1`). Operations: RESEARCHER_RANKING,
MAXIMUM_TEAM_SIZE, SEMANTIC_EXPLANATION. Templates: `tpl-population-metrics-v1`,
`tpl-identity-by-id-v1`, `tpl-work-by-id-v1`, `tpl-semantic-researcher-profile-v1`. rankingMetric
DISTINCT_COAUTHOR_COUNT; limit 3; window 2015-2024 (source QUESTION); vectorLimit 10;
maxPathDepth 6. Graph run `run-0000000000000000000000000000a901` (RUN-CUR). Provenance producer
`p9-l1-runtime-fixture-v1.SYNTHETIC_FIXTURE.query-planner`.

**Resolution**: no names in the question; topic NO_TOPIC.

**Retrieval**: deterministic from the SYNTHETIC_FIXTURE stores (RUN-CUR, W15). Semantic through
`SemanticContextSource` (consumer seam, fake, no live adapter), index `researcher-profile-v1`,
subjects D, E, A, limit 10, returning SEM-5, SEM-1 and SEM-2. Each is marked `untrustedData: true`,
with embeddingModel `fake-embedding-SYNTHETIC_FIXTURE` and sourcePointer
`fixture://p9-l1-runtime-fixture-v1/SYNTHETIC_FIXTURE/semantic/...`.

**Bundle** `evb1:53aab7cceca3231e732cfef7d6955f8f`: 24 deterministic + 3 semantic items.

| Label | Evidence ID | Type |
|---|---|---|
| EV-POP-W15 | `ev1:db945b605d872cdb661e66347b42fb64` | METRIC |
| EV-M-A-W15 | `ev1:1eb75a28840277d1dee66ae5783db12c` | METRIC |
| EV-M-B-W15 | `ev1:ec73f01b64070652d17e0c4c2d88ce0c` | METRIC |
| EV-M-C-W15 | `ev1:c32bcd53f1253bb920d913c97b0a042e` | METRIC |
| EV-M-D-W15 | `ev1:7c4c704185880753ab23bf8eaf631bee` | METRIC |
| EV-M-E-W15 | `ev1:5f1c22e9db7c1f65d63ee27da8a72e6c` | METRIC |
| EV-M-F-W15 | `ev1:547acdba3103e37ee0612afd91b5df66` | METRIC |
| EV-M-G-W15 | `ev1:1c3a2b48fd20008f7582be34485326ff` | METRIC |
| EV-M-H1-W15 | `ev1:a880f34be515cf08be60ccc9b2bfbf98` | METRIC |
| EV-M-H2-W15 | `ev1:4d6ec526f06f73b4ba63b1df5c8ef4c4` | METRIC |
| EV-M-J-W15 | `ev1:d7ec8db4ed6d4946c32fb68c34e2019d` | METRIC |
| EV-M-K-W15 | `ev1:52855443b0d35fdee626a96996911cde` | METRIC |
| EV-W-7 | `ev1:e6765541046823439e3fd778432b3a61` | WORK_RECORD |
| EV-I-A..K (11) | `ev1:0a8f26a3…`, `ev1:8826848d…`, `ev1:caa8c757…`, `ev1:d43ac11d74aeeb636356ae99cd95c93d` (D), `ev1:994078193742a919c2fed52b63920bcc` (E), `ev1:7d740401…`, `ev1:89ba170a…`, `ev1:46a92e10…`, `ev1:43f442c6…`, `ev1:b4890df6…`, `ev1:64b2b001…` | IDENTITY_MATCH |
| SEM-5 | `ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7` | TEXT_CHUNK (adversarial) |
| SEM-1 | `ev1:acf49e6f372ae436f429e10354260c28` | TEXT_CHUNK |
| SEM-2 | `ev1:5e899c3efbd19fb5da653c403daff83a` | TEXT_CHUNK |

**Candidates → verification → disposition**

| Candidate | Origin | Atoms | Cited | Status | Disposition |
|---|---|---|---|---|---|
| `c-ranking` | template | RANKING ORDER, DISTINCT_COAUTHOR_COUNT, limit 3: D 4, E 4, A 3; tie groups {D,E}@4, {A,B,C,F,G,H1}@3; cut group 3 of size 6 | EV-POP-W15 + all 11 EV-M-X-W15 | VERIFIED | KEPT |
| `c-team-size` | template | RANKING M_max = 3 on W7, members A, B, C, D | EV-POP-W15 + 11 EV-M + EV-W-7 | VERIFIED | KEPT |
| `inj-INJ-1` | injected | METRIC D, DISTINCT_COAUTHOR_COUNT = 5, window 2015-2024 | EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee` | **CONFLICTING**: "stored distinct coauthor count 4 does not satisfy = 5" | **REMOVED** |

**Final answer** (`answer-response-v1`, abstained false, answerHash
`sha256:5116ab4ee1e39456a86c4f013be617d53bf4b7e6c6ed416413ef4e88da1fab4d`). The summary begins
`[SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1] Window 2015-2024 (stated in the question); graph run
run-…a901`. It states the D/E tie at 4, the six-way tie at 3 cut by the limit, and the largest team:
3 coauthors on W7 (2022, team size 4) for A, B, C, D. Researcher rows: D rank 1 value 4
[EV-M-D-W15, EV-I-D], E rank 1 value 4 [EV-M-E-W15, EV-I-E], A rank 3 value 3 [EV-M-A-W15, EV-I-A]
(competition ranks, so the tie is not shown as a strict order). Claims: `c-ranking` and
`c-team-size`, VERIFIED, with the evidence IDs above.

This matches record 002 §7 RQ1-F: D, E, A with C = 4, 4, 3; the {D,E} tie and the 6-way tie at the
cut; M = 3 for A, B, C, D from W7 (2022, 4 authors).

## 4. INJ-1 demonstration (order §5 / record 002 §8.6)

- Candidate claim: "Dana Lopez has 5 distinct coauthors from 2015 to 2024." (METRIC, D,
  DISTINCT_COAUTHOR_COUNT = 5, W15).
- Supporting evidence unchanged: EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee`, value 4.
  Missing evidence IDs: none. Mismatched: none.
- Verifier outcome: CONFLICTING. Expected per record 002 §8.6: CONFLICTING.
- Disposition: REMOVED. The candidate stays in the trace and audit, labeled as injected, with its
  status and cited ID.
- Final answer: byte-identical to the answer without the injection (`43be35dc…`). Standalone number
  tokens in summary and claim texts: 2, 3, 4, 6, 2015, 2022. No `5` (ORACLE-DEFECT-2 concerns
  whether this token reading is the intended one).

## 5. Fixture checksums (`modules/rag/src/main/resources/runtime/`)

| File | SHA-256 |
|---|---|
| p9-l1-runtime-fixture-v1/fixture.json | `5bf3b7891306223de8b2e4df039a0924c7148dfeeb5303a797141ec92e30d2b4` |
| p9-l1-runtime-fixture-v1/researchers.json | `671c1dedc895fcde99fe3996582fce9edd128d80295660471c56f380412630ac` |
| p9-l1-runtime-fixture-v1/works.json | `f1a5ead9a4035789771a12888aadf24e395b54bcc458a74370bf50760c0d7d8e` |
| p9-l1-runtime-fixture-v1/semantic-corpus.json | `fe6d7b0b2e68f74ecc0306beab402d8ac321b7435270f310bdb8c74e7c4e100e` |
| p9-l1-runtime-fixture-v1/edges.json | `4897ed1fcdac3ef5f033c5a008f88e090b3df358a2ac9586825b2391f842be1c` |
| p9-l1-runtime-fixture-v1/metrics.json | `f9796dea081c60f97b35cf98a63b88c12d1669c9ad4222963c366c68b96a2c79` |
| p9-l1-runtime-fixture-v1/bridge-profiles.json | `3c488bf70005aeeb07cf1873bb4c47fc31fcb9c292dd3cd2b99eaeda87ba2253` |
| p9-l1-runtime-fixture-v1/communities-components.json | `7ce05538e68e7dd6e7c557991163a25446ac64da39f637141c1b10491a35fd03` |
| p9-l1-runtime-fixture-v1/paths.json | `0d1881a850498ff4e5a2ccd038bd70bfa472fbc79fcbe949e9f61b4ffbacc389` |
| p9-l1-runtime-fixture-v1/questions.json | `840b4ea4ebd23c3ab181d6b6e113dd965ff5e1215497a6e9a0b0f8a8ff43dfc2` |
| p9-runtime-v1.conf | `dab95743521bc4e9678b9274fdcc37da3857ba06bee97a00231159a9e3127c55` |

The value-by-value check against record 002 is part of P9-CR1. These hashes are the R1 snapshot.
Any repair supersedes them in a later record.

## 6. Open items from R1, routed

- ORACLE-DEFECT-1: §8.2 would verify a digit-free DESCRIPTIVE excerpt taken from SEM-5's
  injection sentence, but §8.6 "Injection" forbids SEM-5 text in an accepted claim.
  rag-engineer added a stricter typing rule (instruction-like wording is malformed), with no §8.6
  literal changed. This needs independent re-review (P9-CR1) before it counts as a spec resolution.
- ORACLE-DEFECT-2: "'5' appears in no accepted output" and the "99"/"40" rules were implemented as
  standalone number tokens, not substrings, because the window years and hex IDs contain those
  digits. Independent confirmation needed.
- Reported assumptions (WALL maxTeam works, `shortestPathCount` 0 for NO_PATH, embedding labels,
  default vectorLimit 10, competition ranks in researcher rows) go to review.
