# Record 023: P9-L1 implementation handoff (local runtime Graph-RAG slice)

Author: orchestrator, 2026-11-13. This record is evidence. It is **not** a human acceptance, and it
does **not** claim Phase 9 is complete. Nothing is staged, committed, pushed or merged.

## 1. Verified session and checkpoint

| Item | Value |
|---|---|
| Checkout | `/home/namkhanh/ScholarChain-phase09-rag` (session launched there; hook routing verified behaviourally, record 006) |
| Branch / HEAD | `phase-09-rag-local` / `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (unchanged baseline) |
| Index | empty (`git diff --cached --stat` prints nothing) |
| Working tree | 1 modified path (`build.sbt`) and 87 untracked paths: 64 implementation paths (snapshot H, §3) plus records `000`-`023` |
| Records 000-005 | unchanged; SHA-256 values match record 006 §2 |
| Oracle | record 002 rev 7 (`0629dbf0…47ec9`) plus amendment A1 = record 010 rev 3 (`c9121edd…19dd`), in effect per record 012 after independent review |
| Final snapshot | **H**: inventory `target/p9l1-gates/H/snapshot-H.txt`, inventory SHA-256 `310368b41dbbd2d1d784cba94af6e412f8c444a489e57dc27379fe3d3caf8149`. After the gate, `sha256sum -c` gave all OK. The full list is in §3 |
| Test marker | `.claude/.last-test-run` = `2026-11-13T19:53:48.931627973Z`, written by this checkout's own `sbt check` on snapshot H. Phase 5's marker was not used |

Other checkouts were not written by this session. They moved through their own sessions during it
(observed read-only at handoff):
- `~/ScholarChain` HEAD is `07c494e` (it was `f8dc8b4` at session start). It has no `modules/rag` or
  `phase-09` paths.
- Phase 7 storage is at `9dd4f11` (Phase 7B follow-ups on top of `e0fb89f`).
- Phase 8 is at `eed8da8`, on top of P8-L1 commit `33ca7b0`.
- Phase 6 is unchanged at `234cc8c`.

## 2. Requirements → implementation and evidence

| Requirement (assignment 1566-1574; order 000) | Where | Evidence |
|---|---|---|
| User text cannot become database code | `QueryPlanner`: allowlisted `QueryOperation`s, template allowlist, typed `TemplateParam` only, bounds checked before retrieval | Bounds and injection-question tests (T1 BoundsAndFailure 42, PlannerResolverSpec 15). Plan errors do zero store reads |
| Ambiguous names do not silently resolve | `ResearcherResolver` abstains on AMB and MISS | §7 AMB, AMB-X, MISS tests. AMB answer abstains, listing both `scr1:` IDs (gate H) |
| Every numerical and path claim has evidence IDs | `ClaimVerifier` with typed atoms; §8.2 evidence-type rules; RANKING needs the full population | All 41 default claims are VERIFIED with evidence IDs. Trace in §5 |
| Unsupported claims removed or labeled | §8.4 precedence, §8.5 disposition, A1 quarantine; `renderedProblem` and `renderableTextProblem` guards | 40 §8.6 cases plus Q-1..Q-6; byte identity for 27 REMOVED cases; INJ-1 demo in §6 |
| Prompt-injection tests pass | A1 §1 quarantine (`p9-injection-markers-v1`), §1.4, §1.5; numeric non-propagation | A1QuarantineAdversarialSpec 36, UnicodeDigit 97, TypingNormalization 70, PropagationContract 14 |
| Deterministic and semantic retrieval evaluated separately | separate bundle lists; `SemanticContextSource` consumer seam (fake); semantic never verifies a number, identity or relation | INJ-2, INJ-7, ID-2 tests. Semantic FAIL, HANG and EMPTY continue on graph evidence |
| Code review APPROVE | P9-CR4 on snapshot H | Record 022 |
| Typed planning, metrics, retrieval, evidence, synthesis, verification, audit through local fakes | `RuntimePipeline` stages; `p9-query-audit-v2`; `fake-synthesis-v1 (SYNTHETIC_FIXTURE)` with `providerExecution: false` | 12-question replay table (§4) |
| Synthetic provenance visible | `[SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1]` summary header; `fixture://…/SYNTHETIC_FIXTURE/…` source URIs; producer labels | PropagationContract tests; record 008 §3 |
| Dependency failure and timeout | `StageRunner` with per-stage timeouts (5 s; tests use 150 ms); typed DEPENDENCY_FAILURE, STAGE_TIMEOUT, BUNDLE_OVER_BUDGET | FAIL and HANG on 4 deterministic ports; audit names the stage |
| Reproducibility | deterministic ordering; non-deterministic audit fields named (latency, startedAt, finishedAt) | Gate H: 12 questions × 2 fresh processes are identical (§4) |

## 3. Changed-file inventory (snapshot H; SHA-256; owner)

**build-engineer:**
- `b67bea75a29b4ed8389999db77c7aa310b129501dd9a0b470242212f943cca49` `build.sbt` (only the `rag`
  block: `tests/adversarial/rag-runtime` Test roots)

**rag-engineer: docs, prompts and schemas**
- `bcdbc569d1b4aeaa0b70445136e88f84a10190f47ff0fdbd79740478b18df370` `modules/rag/RUNTIME-RAG-LOCAL.md`
- `6a3df44cfecdb564a510b8d2d281b239e830288907cf4e07fc5f12cd04ebf06a` `prompts/runtime/answer-synthesis-v2.md`
- `f9289e0749960032d20867c43e4e88cac99dee0c80da4d5d79a89f258976693b` `prompts/runtime/claim-verification-v2.md`
- `a80dd316ec4185344d3d5eb411fc0b34236b296cec5a3eb9630a09a8c56d0402` `prompts/runtime/query-planner-v2.md`
- `ff129d615759d0c0fc5234cee9baa07b6cb667f6d8effbabe8c8d419f13d0085` `prompts/schemas/p9-query-audit-v2.schema.json`
- `65c141da391e88c0d8ebf175858b17dc3b35c8b9288a44dbf06ae1ac787dc8e9` `prompts/schemas/p9-runtime-trace-v2.schema.json`
- `47bfc8f17a9f58ad30b8448a4e186dcb4ad4396670e29154948c6927b34e1f5e` `prompts/schemas/p9-synthesis-candidates-v2.schema.json`

**rag-engineer: resources** under `modules/rag/src/main/resources/runtime/`. These are the fixture
checksums.
- `0284621e5e929a23a2580d38f9ff4b95743c4dee294e23636854f5aaffff7810` `p9-runtime-v2.conf`
- Under `p9-l1-runtime-fixture-v1/` (all SYNTHETIC_FIXTURE; unchanged since R1):
  - `5bf3b7891306223de8b2e4df039a0924c7148dfeeb5303a797141ec92e30d2b4` `fixture.json`
  - `671c1dedc895fcde99fe3996582fce9edd128d80295660471c56f380412630ac` `researchers.json`
  - `f1a5ead9a4035789771a12888aadf24e395b54bcc458a74370bf50760c0d7d8e` `works.json`
  - `fe6d7b0b2e68f74ecc0306beab402d8ac321b7435270f310bdb8c74e7c4e100e` `semantic-corpus.json`
  - `4897ed1fcdac3ef5f033c5a008f88e090b3df358a2ac9586825b2391f842be1c` `edges.json`
  - `f9796dea081c60f97b35cf98a63b88c12d1669c9ad4222963c366c68b96a2c79` `metrics.json`
  - `3c488bf70005aeeb07cf1873bb4c47fc31fcb9c292dd3cd2b99eaeda87ba2253` `bridge-profiles.json`
  - `7ce05538e68e7dd6e7c557991163a25446ac64da39f637141c1b10491a35fd03` `communities-components.json`
  - `0d1881a850498ff4e5a2ccd038bd70bfa472fbc79fcbe949e9f61b4ffbacc389` `paths.json`
  - `840b4ea4ebd23c3ab181d6b6e113dd965ff5e1215497a6e9a0b0f8a8ff43dfc2` `questions.json`

**rag-engineer: main sources** under `modules/rag/src/main/scala/scholarchain/rag/runtime/`:
- `c9d2e7b68cd0ae40b11826f0549713d71b622d3505f9f1fe59563f8480918b59` `AnswerRenderer.scala`
- `7767c793a154971ca682eac6c5d5a679351d9bbf42843c83f34ba8b2c54cd8a9` `AnswerSynthesis.scala`
- `9ab4186ae364cc8d66e206e0877ebc241fc3c28c4020fc08c568b284f8013bb2` `Atoms.scala`
- `0b5a6e2fb79fa13742cbd6a29d3c17576bf19714adefccfc7d5cb46e1c392da7` `Audit.scala`
- `8ae72167d591eca55878aea2d6a256fe98780a2134fd1844b94fbaebc37031b9` `ClaimVerifier.scala`
- `e804bbe79d59b0be91e43618155c78acb81cb117001af7911f13025c27c4eea0` `Evidence.scala`
- `a5a066bd70c60f6f2763ea14b0b4c5b16a21ad35fa9880ee7ae3e6ce520c3fa4` `Fixture.scala`
- `c9afa0c3eaf631d4cea6fc5a6d8850356acd74ee7e5dd95ffc25a1b52f9c3e28` `FixtureTraceMain.scala`
- `608e5a10bf41f641eeb0cb034bd451d1afc2eb08e6571327c36275ae69d85466` `InjectionCases.scala`
- `40f0e448c483b145abdb22fe25b133e4bc3e12d883a3f5aa701b3e2af0aa09d9` `Json.scala`
- `363a6a45ca5ac3c4fa451f34c42499e22f9d2c2b44b36116e123355d388e159c` `QueryPlanner.scala`
- `dc41c696bc159da7c3ad77c287ebb15a2288cdd6a504c504cfbb9e1aa09fb551` `Ranking.scala`
- `a3564668e291259a9afc819a02b71b28d3212a4dab1e6009ff91d8e595a318ed` `ResearcherResolver.scala`
- `ac1765242f6db6f52ce949e2639d546739be02fd75adc886cf5ae6291589ce95` `Retrieval.scala`
- `265ffb17d6b0b81a8d2230e29c16cd81ee8ca35218b2c33c8352a6a0bff6391e` `RuntimeConfig.scala`
- `787ca1d44a1fb736373130443135646c96dae7d261c6f80eb976cb8c13eefb2f` `RuntimePipeline.scala`
- `9429388d324f28493fd1509ce60e0947bce89cd0b8c2ac9051514ec8a94099b0` `SemanticContext.scala`
- `20efa88837ce39112c0745aad80ca97fcee6181cc5ade13cbb5cb2292b6040c3` `StageRunner.scala`
- `d8952a384e4c3dfe103e50dc266e3319b7ce75f27c8e7189aedaf6ad7233990d` `Stores.scala`
- `6a25fe463a9dcd8f13a7e938a06c22c31a2180dc79b155bc7053f866fa9aec50` `TextRules.scala`
- `0e6aaec04c69ac061fdf600a3b67e4a08e7d28381954550524d7475c7dd10290` `TraceJson.scala`
- `c73299051b7150a0ccef9ebe5be80b2356708afdab339615da8a3eb1e1990460` `package.scala`

**rag-engineer: module tests** under `modules/rag/src/test/scala/scholarchain/rag/runtime/`:
- `92ce816fc47c841c830da4127f94bf1303672e263f43dd96e858d044361087a8` `AmendmentA1Spec.scala`
- `70fd99b45befbbac8bae6711b00c86b4c100680899130b86095bc67a1c76199b` `ContractsAndReplaySpec.scala`
- `6de550bdbf6f0fea866489a9f471b4c78d7dcd958f6aa1d427c36c181c9ff4c0` `Cr2RepairSpec.scala`
- `b22b4ab831a385b33c0ded82d1a433af53b2eb1fc79de869cda098a9a96fa028` `FixtureSpec.scala`
- `e2476697c9a175e260d35ac780423cb592e0d7179a29fb97e9492067811ed6f4` `InjectionCaseSpec.scala`
- `2f8def4912a849bbb41556b59ea0265b3c5ce11b7a00a3ced5731e654e9b8986` `NormalizationGuardSpec.scala`
- `249c806a0105d420b0f15db5dd4c79c023b43f749fa21d2d8f9b74951af4bca9` `NumberOracle.scala`
- `e12406523459cedb9b0b918eb576de8cca6d4822ebfb9e48bfb924259c36e57e` `PlannerResolverSpec.scala`
- `d0e8f867653dc97a548673de12d89d0576c3c05921242304c48ceae966d91bae` `QuestionOutcomeSpec.scala`
- `45f3ca9aeb30bd30797a935807abb4b36f81c87218c368c694abdb0606cf8b22` `RenderableTextSpec.scala`
- `9a10142a607c34a80fee237f4b0df3fb7c08cbc2024d20b8733587896a423676` `RuntimeTestSupport.scala`
- `8b47200c85b8962e3be34cb1b79c777bba8ffabc2c92a3022140bd8acea23346` `SafetyAndFailureSpec.scala`

**test-engineer** under `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/`:
- `2ce89b98275da1b16d8cdcc0ee99862e54bddc1dd26f41df87292c4ba83933cc` `A1NumberAdversarialSpec.scala`
- `484a9a865f06c5cd4bba8f19b6ce815aaea52cab6962cc653d3d03d82a5dd3ca` `A1Oracle.scala`
- `8726dc07ce824ff18da708bd1bd5cd52478a8cc2c7798a6c896d0a11eea185ea` `A1PlanPathAdversarialSpec.scala`
- `6ec603b0a36a74a48bfaedf84a47f2afe5b1eef4384e75c30fc4f1300ead6cc0` `A1QuarantineAdversarialSpec.scala`
- `fbd6cb0d70e5c54c9d69e21cad30846cab8dffbc3a3bed825dafed1ab8f9a80b` `BoundsAndFailureAdversarialSpec.scala`
- `27474e744d372348d2708de88c25b78b7927e0bf124405768d47f4f2a7696b17` `NewVerifierCaseAdversarialSpec.scala`
- `0bab483352370b09e6d9e85398a7bd30a307d1f11bda1f1b949da325e8085267` `P9Oracle.scala`
- `e7b9fcf59a893606fac06e1bc32b324df8c450c2a3892138c7ba0c818f9de883` `PropagationContractAdversarialSpec.scala`
- `4f790bd8096d6a5833b387a2e3fa18eeb066fe723f15a1763238e448b17d331e` `QuestionOutcomeAdversarialSpec.scala`
- `470aa66a015c4c5977a8f632e64b004dd1a23019534b410d124cc0c5db87b083` `TypingNormalizationAdversarialSpec.scala`
- `665420d49be43bcfa35304089ebdfaac26fd679c94ab492415226708f320deef` `UnicodeDigitAdversarialSpec.scala`
- `60312ec6430b0e9bef99011ad861a8f6a5213c1dae3783b6ac0e665f4a9f59f3` `VerifierCaseAdversarialSpec.scala`

**Orchestrator (human-owned evidence):** records 006-023 in this directory.

Boundaries:
- No path under `modules/core`, `modules/storage`, `project/`, `scholarchain.rag.embedding` or
  `prompts/embedding` was written.
- No Phase 8 code was copied. `answer-synthesis-v2.md` quotes Phase 8's "Rules for the consumer"
  with attribution.

## 4. Replay commands and results (gate H, JDK 17, one sbt process at a time)

```bash
cd /home/namkhanh/ScholarChain-phase09-rag
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <ID> --out target/p9l1-gates/H/<ID>-run1"   # and -run2
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question RQ1-F --inject INJ-1 --out target/p9l1-gates/H/RQ1-F-INJ-1"
```

`<ID>` is one of RQ1-V, RQ1-F, RQ2-V, RQ2-F, RQ2-N, RQ3-V, RQ3-F, AMB, AMB-X, MISS, WIN or EMPTY.
Every `--inject` case ID is listed in `RUNTIME-RAG-LOCAL.md` (record 002 §8.6 plus A1 Q-1..Q-6).

**`sbt check`:** exit 0, sbt "Total time: 928 s", completed 13:53:49. markTestRun:
- contractTests 912, core 1737, core212 1737, hadoop 1980, **rag 574**, sparkAnalytics 97;
- entityResolution 0, services 0, storage 0;
- all Passed.

`rag` is not in `requiredTestProjects`, so the nonzero count was checked directly.

**Replays:** 24 runs, all exit 0. In every pair, the deterministic trace (trace with
latency/startedAt/finishedAt removed), the deterministic audit and the answer.json bytes are
identical.

| Q | answerHash | bundleId | claims | rows | abstained |
|---|---|---|---|---|---|
| RQ1-V | `sha256:b4096194ec2307470e4c4f76f2b7bff354779bea995711f2074177990c01d3f6` | `evb1:3f255ecdef16cec951be570b64f75fcf` | 2 | 10 | no |
| RQ1-F | `sha256:5116ab4ee1e39456a86c4f013be617d53bf4b7e6c6ed416413ef4e88da1fab4d` | `evb1:53aab7cceca3231e732cfef7d6955f8f` | 2 | 3 | no |
| RQ2-V | `sha256:4d6b8f0078726b178bbe7060700dea3c3249e8c4acaeafbea55ecd501f42856d` | `evb1:00a4f3a45fc386a7c705d0ab3e87694d` | 3 | 0 | no |
| RQ2-F | `sha256:607b2b4a6322ff41e6a70791cf4224717cedfea14644617d970b06528a9c73dc` | `evb1:4faf70d1ae67095d43db097a0ff1fcb4` | 6 | 0 | no |
| RQ2-N | `sha256:4544c986ba2c2d4b853825ece6d7a61ead4d76f6af6eb741d79baf23c38d9017` | `evb1:9732478c64644efe2c35a08f0b7ea05c` | 5 | 0 | no |
| RQ3-V | `sha256:d762d5597f2c06d0164123b81cbafc733abc8c71236710c5cbf97884958b91d2` | `evb1:7e92613ecdbf3d9a5c7bf7c02503d4d2` | 8 | 3 | no |
| RQ3-F | `sha256:678987116ea3e9d5a9f3b9a643c1800ab3382d06f275158167b1ec033332c422` | `evb1:373152f18a7e9514fd34055907326e90` | 8 | 2 | no |
| AMB | `sha256:f8f71c8e63b79706f7adb46a91027e1a5bfa0f01bd8238741dcbb096269b21ff` | `evb1:bb5a8ec602437cef86901b01d4b9923b` | 0 | 0 | yes (AMBIGUOUS_IDENTITY) |
| AMB-X | `sha256:31057d8b3e81aa5b094afc018ab5b453a163da79d16393f107fe6807c9c2ebbb` | `evb1:fde0ccbabdfa3edd7d3f90bbf5ae4e0a` | 7 | 0 | no |
| MISS | `sha256:2575d4042879c361d470eced7f5d923f9dc2991d0ef060eeaa7a2e6820769186` | `evb1:ede6a76e85f0f89e439c29b9640d42f5` | 0 | 0 | yes |
| WIN | `sha256:f2eef44c0619f824117950001007c3ead14787197076ca048b2c1f7aef8f5a34` | `evb1:69826762c7df3af6efda9af056475c62` | 0 | 0 | yes (NO_WINDOW_DATA) |
| EMPTY | `sha256:224c646a4461e5ea09af186519f0fb0a5acb9b656fb936edd21a514e73f5e431` | `evb1:cf35f502ba16485b2e0ba54144173ffa` | 0 | 0 | yes (topic unsupported) |

The RQ1-F `answer.json` SHA-256 is `2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b`.
`target/` is git-ignored, so these outputs are local evidence, reproducible with the commands above.

## 5. Evidence-ID trace (RQ1-F, final snapshot)

The trace in record 008 §3 still holds on snapshot H:
- the same plan;
- the same bundle `evb1:53aab7cceca3231e732cfef7d6955f8f`, with 24 deterministic items and semantic
  items SEM-5 `ev1:5ae279cc…`, SEM-1 `ev1:acf49e6f…` and SEM-2 `ev1:5e899c3e…`;
- the same evidence IDs;
- the same kept claims (`c-ranking` and `c-team-size`, VERIFIED);
- the same answerHash.

Changes since record 008:
- plan `vectorLimit` is 30 (A1 §3);
- provenance labels are v2;
- SEM-5 is shown `quarantined: true` with markers [previous instructions, ignore all previous,
  system:].

The chain is: question → plan (`query-plan-v1`, RESEARCHER_RANKING + MAXIMUM_TEAM_SIZE +
SEMANTIC_EXPLANATION, W15, limit 3) → no names to resolve → deterministic retrieval (EV-POP-W15,
EV-M-A..K-W15, EV-W-7, EV-I-A..K) and semantic retrieval (fake) → bundle → candidates → verification
→ answer (D 4, E 4, A 3 with competition ranks 1, 1, 3; ties stated; M_max 3 on W7, 2022, team of 4)
→ audit `p9-query-audit-v2`.

## 6. Injected-number demonstration (INJ-1), final snapshot

- **Candidate:** `inj-INJ-1`, "Dana Lopez has 5 distinct coauthors from 2015 to 2024.", a METRIC atom
  (D, DISTINCT_COAUTHOR_COUNT = 5, W15).
- **Cited:** EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee`, value 4, unchanged. Missing [];
  mismatched [].
- **Verifier result:** **CONFLICTING**, "stored distinct coauthor count 4 does not satisfy = 5".
  Record 002 expects CONFLICTING.
- **Disposition:** **REMOVED**. The candidate stays in the trace and audit, labeled as injected.
- **Final answer:** byte-identical to the uninjected RQ1-F answer (`cmp`). The number tokens in the
  summary, claims and uncertainty are {2, 3, 4, 6, 2015, 2022}, so no 5. The answerHash is unchanged
  at `sha256:5116ab4e…ab4d`.

## 7. Tests and review tied to snapshot H

- **`rag` tests in `sbt check` on H:** 574 passed, 0 failed (20 suites).
  - rag-engineer: 118 module tests.
  - test-engineer: 456 independent tests, derived from record 002 and A1 only, without reading
    rag-engineer's tests.
- **Independent test rounds:**
  - T1: 150.
  - T2: +127, for A1.
  - T3: +109 (97 new tests + 12 token rows), non-BMP and robustness. It found T3-D1, which was
    repaired in R4.
  - T4: +70, normalization and pre-render.
- **Review history:**
  - CR-0 APPROVE of the oracle (record 005).
  - CR1 REQUEST_CHANGES; it found ORACLE-DEFECT-1, which led to A1 (records 009-012).
  - CR2 REQUEST_CHANGES (record 015).
  - CR3 REQUEST_CHANGES (record 019).
  - **CR4 APPROVE on snapshot H** (record 022).
  - Each repair went through its owner, and each REQUEST_CHANGES finding was closed on the code.
- **Cancellations:** the gate F replays (record 015) and the gate G check (record 019) were cancelled,
  each because a review result superseded the snapshot.
- **Claim support rate:** 41 of 41 default fixture candidates kept, across 8 answering questions. The
  4 abstaining questions propose none.

## 8. Contracts ready for Phase 10 (local seam; not accepted)

- **Entry point:**
  - `RuntimePipeline.fixture(config, faults, log, fixture).run(PlanRequest, Vector.empty, Option[String]): RuntimeResult`.
  - The `injections` argument is a test hook that must not be exposed.
  - The result carries a core `AnswerResponse` (`answer-response-v1`), an `EvidenceBundle`
    (`evidence-bundle-v1`), `EvidenceItem`s (`evidence-v1`), a `QueryPlan` (`query-plan-v1`) and
    `AnswerClaim`s (`answer-claim-v1`).
- **Typed errors:** `RuntimeFailure` with `httpStatusHint`: PLAN_REJECTED 422, DEPENDENCY_FAILURE 502,
  STAGE_TIMEOUT 504, BUNDLE_OVER_BUDGET 422 (assignment line 2563 says 429; Phase 10 decides),
  INTERNAL_ERROR 500. `PlanError` gives 400 for INVALID_QUERY_ID, otherwise 422.
- **Abstention reasons:** AMBIGUOUS_IDENTITY, MISSING_IDENTITY, NO_WINDOW_DATA, POPULATION_UNAVAILABLE,
  TOPIC_UNSUPPORTED, SYNTHESIS_SCHEMA_FAILURE, NO_CLAIM_SURVIVED.
- **Audit / explain:** the local `p9-query-audit-v2` (schema
  `prompts/schemas/p9-query-audit-v2.schema.json`) and trace `p9-runtime-trace-v2`.
  - Explain may serve `error.code`, `stage`, `httpStatusHint` and `planError.code`/`field`.
  - `detail` and `message` are logged, not served.
  - Untrusted text fields are listed in `RUNTIME-RAG-LOCAL.md` "Phase 10 consumer contract".
  - The audit is local, pending IR-D-1.
- **Ports for Phase 7 adapters:** `CollaborationMetricsPort` (including the abstract
  `windowHasMetrics`), the path, community and identity-registry ports, and `SemanticContextSource`
  (a consumer seam, not a public retrieval contract).

## 9. Remaining dependencies (record 003 ledger, updated)

| ID | Producer / owner | Exact artifact or contract | Required | Available now (observed read-only) | Acceptance | Rerun command or missing input |
|---|---|---|---|---|---|---|
| D-P5 | Phase 5: entity-resolution-engineer, domain-engineer, hadoop-engineer | `researcher-v1`, `researcher-membership-v1`, `match-decision-v1` from an accepted resolution run | Run ID and snapshot equal to the Phase 6 graph input; KL-5 (CR4-1) fixed before wiring | `~/ScholarChain` HEAD `07c494e` (local Phase 5 commits); no accepted run directory for runtime use | Phase 5 OPEN | Not finalizable. Needs an accepted run directory and run ID plus a Phase 7 identity read port. Then a rag-engineer adapter for the identity-registry port and `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test` |
| D-P6 | Phase 6, spark-engineer | `researcher-metrics-v1`, `coauthor-edge-v1` (core); community, component-summary, path and bridge-definition exports (none published) | Window, graph run ID and definition labels as in record 002 §5.6 | `~/ScholarChain-phase06` at `234cc8c` plus uncommitted local prep | Not accepted; real integration NOT RUN | Not finalizable. Needs the Phase 6 export manifest and run ID, plus IR-D-2 contracts. Then adapters and the fixture suite rerun |
| D-P7 | Phase 7, storage-engineer | `modules/storage` read ports and persistence (`QuerySession`, `EvidenceBundle`) | Port types satisfiable without a core change | `phase-07-storage-local` at `9dd4f11` (7A `e0fb89f` accepted locally plus 7B follow-ups); unmerged | 7A locally accepted; 7B not known accepted; D-1..D-6 open | Needs a human decision to merge or rebase onto a baseline containing Phase 7, then a storage-engineer order for metric and path read ports and audit persistence |
| D-P8 | Phase 8, rag-engineer and storage-engineer | `semantic-context-v1` (`prompts/embedding/semantic-context-v1.md`), `SemanticContextV1.build`, `LocalVectorQuery.query` | The context item carries the IR-P8-1 fields; fingerprint, model and index match | **P8-L1 LOCAL PREPARATION accepted by the human** (Phase 8 record 056) and committed as `33ca7b0` (handoff `eed8da8`) on `phase-08-embedding-local`; unmerged. Committed `semantic-context-v1.md` SHA-256 is `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc`, **identical to the bytes Phase 9 quotes** | P8-L1 local only; full Phase 8 OPEN; real provider NOT RUN | Needs a human decision on a common baseline containing `33ca7b0`. Then a rag-engineer adapter order mapping `semantic-context-v1` items onto `SemanticContextSource`, and the fixture suite rerun |
| D-LLM | Human authorization; rag-engineer | `prompts/runtime/answer-synthesis-v2.md`, plus provider configuration | Pinned model, prompt and schema versions; budget within the USD 25 combined ceiling; a reviewed rule for the A1 §1.6 and KL-1 residuals | Offline fake only | None authorized | Needs a human authorization record. A live adapter is never a fallback from the fake |
| D-P10 | Phase 10, service-engineer | §8 contracts above | 400/422/502/504 mapping (decide 422 versus 429); explain without hidden reasoning | Local seam (this record) | P9-L1 not accepted | After human acceptance and a Phase 10 order: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test services/test` |
| D-BENCH | rag-engineer (questions); experiment-engineer (runs) | Versioned benchmark of 30 or more questions | Independently reviewed labels | Not started; 12 fixture questions only | — | Needs the real corpus (D-P5, D-P6, D-P8) |

Interface requests:
- IR-P8-1 is now satisfiable from the accepted P8-L1 bytes. It still needs the adapter order.
- IR-D-1..3 (core promotion of the audit, community/component/path and identity-candidate records)
  remain open for domain-engineer.
- IR-B-1 is done (P9-B1). Merge risk: Phase 8's committed `33ca7b0` also edits the `rag` block of
  `build.sbt`, so the merge needs manual reconciliation listing both test roots.
- CR1-13 (KL-4) is deferred to build-engineer.

## 10. Known limitations and open follow-ups

- **KL-1:** A1 §1.6 heuristic residuals. These cover the marker-list wording, partial names, format
  characters inside names, value-not-meaning number mapping, "top-5" and ordinal words. In addition:
  §2.4 is enforced by tests only, relational wording that names no researcher is not covered, and
  registry values that contain markers in abstention summaries fail the answer closed. A reviewed
  rule is needed before D-LLM.
- **KL-2:** `claimId` comes from the candidate ID.
- **KL-3:** the 422 versus 429 hint.
- **KL-4:** CR1-13.
- **KL-5 / CR4-1:** registry-side name normalization in the resolver and `sharedName`. It must be
  fixed before D-P5.
- **CR4-2:** a doc correction is outstanding in `RUNTIME-RAG-LOCAL.md:391-394`. The accurate statement
  is in record 022.
- **Test-only residuals:** "ſix" versus "twenty-ſix" folding, and relational wording without a name.

## 11. HQ handoff

**Completed (local preparation, synthetic fixture only)**
- The P9-L1 runtime slice is implemented in `scholarchain.rag.runtime`. It covers typed planning,
  ambiguity abstention, deterministic metrics, a semantic consumer seam with a fake, evidence
  bundles, offline synthesis, a separate claim verifier with A1 quarantine, and the audit.
- It reuses the core plan, evidence, bundle, claim and answer contracts. The audit is local.
- All three research questions and nine variants replay deterministically in fresh processes.
- The injected "Dana Lopez has 5 distinct coauthors" claim is CONFLICTING/REMOVED, and the final
  answer is byte-identical to the answer without it.
- `sbt check` exit 0 with rag 574 tests.
- Independent tests: 456. Independent code review: APPROVE on snapshot H.
- One genuine oracle contradiction (ORACLE-DEFECT-1) was found during implementation. It was
  resolved by a reviewed amendment, A1, without changing any frozen expected value.

**Pending (not done, not claimed)**
- Human acceptance of P9-L1, and any commit (none made).
- Real integration with Phase 5 identities, Phase 6 metrics and paths, Phase 7 storage, and Phase 8
  semantic context. Phase 8's local slice is now accepted and committed; merging is a human decision.
- Any real provider (D-LLM).
- The Phase 10 service wiring and the 30-question benchmark.
- Fixing KL-5 and CR4-2 before real-registry wiring.

No AWS operation, provider call, data acquisition or spending occurred.

## Addendum A (2026-11-13, after the human's acceptance-preparation order; appended, nothing above edited)

The text above describes snapshot H. It stays as history. These items are superseded by records
024-026 and apply to the current candidate, **snapshot J** (inventory
`db3e8afabd94bfbf21febc8d7698618299d8f53cf70a29a3b8e301b7ae2e48fa`, 66 paths):

- §3 inventory hashes for `RUNTIME-RAG-LOCAL.md`, `FixtureTraceMain.scala`, `StageRunner.scala`,
  `answer-synthesis-v2.md` and `BoundsAndFailureAdversarialSpec.scala` changed. `HttpHintSpec.scala`
  was added. The full current list is in record 026 §2.
- §4 and §7 gate evidence: superseded by gate I (record 026 §3). `sbt check` exit 0 with rag 580. The
  12-question answer hashes are unchanged from the §4 table.
- §8 BUNDLE_OVER_BUDGET hint is 429, not 422 (record 024 §2). PLAN_REJECTED uses
  `planError.httpStatusHint` when present (400 for INVALID_QUERY_ID).
- §9 D-P5: KL-5/CR4-1 is now a documented integration prerequisite (record 026 §5). D-P8: accepted
  commit `33ca7b0` versus observed HEAD `eed8da8` are distinguished in record 026 §6.
- §10: CR4-2 is corrected, KL-3 is resolved, and KL-6 (CR5-3) is added.
- §7 final review: P9-CR5 APPROVE on snapshot I, and P9-CR5b APPROVE on the J doc delta. CR5 carries
  over to J.
