# Record 026: P9-L1 repair summary and local acceptance and commit proposal

Author: orchestrator, 2026-11-13. This is a **proposal** for the project owner. It does **not**
record acceptance, and nothing has been staged or committed. Full Phase 9 and all real integration
remain open.

## 1. What this order changed (records 024-025, plus P9-R6b below)

| Item | Decision | Change and owner |
|---|---|---|
| CR4-2 doc example | Corrected, not left in place to preserve snapshot H | rag-engineer, `RUNTIME-RAG-LOCAL.md` KL-1: the example now quotes the actual AMB rendering, and the residual is limited to registry values that themselves contain a marker. Checked against the AMB replays (gate H, R6 `amb-final`, gate I): the identical summary is "Candidate Hana Sato, source identifier scr1:…08: Institution X, identity confidence 0.97, direct coauthors in window 2015-2024: Elif Kaya, Farah Haddad, Goran Petrov. …" |
| Over-budget HTTP contract | **429**: the same condition as assignment line 2563 "Rate or budget limit exceeded" (context budget, lines 1556 and 2668; record 002 §5.6). It is not line 2562's "unsupported constraints or retrieval plan": the plan was valid, and the limit is hit at EVIDENCE. Record 002 §9 assigned no HTTP code, so no oracle value changed. Independently agreed by P9-CR5 | rag-engineer: `StageRunner.scala` BUNDLE_OVER_BUDGET hint 429; docs contract table with distinct triggers; KL-3 resolved; `retryable: false` proposed (Phase 10 owns the error body); `FixtureTraceMain --max-bundle-items`; `HttpHintSpec` (3 tests). test-engineer: 429 assertions, a 41/40 boundary pair, INVALID_QUERY_ID 400 test, CLI test. No existing test encoded 422 for this condition. There is no Phase 10 checkout; the change reaches service-engineer through D-P10 |
| PLAN_REJECTED status (P9-CR5 CR5-1) | When `planError` is present, `planError.httpStatusHint` governs (400 for INVALID_QUERY_ID, otherwise 422), and explain may serve it | rag-engineer, docs only (P9-R6b) |
| Replay switches (CR5-2) | `--max-bundle-items` (0-9999) and `--timeout-ms` are documented as local replay and test aids only: not recorded in the audit, not evidence of the shipped configuration, not to be exposed by Phase 10 | rag-engineer, docs only (P9-R6b) |
| Prompt bytes without a label bump (CR5-3) | KL-6, a D-LLM prerequisite: before any model use, pin the prompt content hash in the audit or bump the label | rag-engineer, docs only (P9-R6b) |
| CR4-1 registry name matching | An integration prerequisite with no code change and no invented policy (§5) | rag-engineer, docs |
| Phase 8 attribution | Corrected from "uncommitted, not accepted, lines 41-56" to the accepted commit `33ca7b0`, lines 41-55, blob and SHA-256, scope, 21/21 verification, unmerged. The quoted rules are byte-identical to `33ca7b0` lines 41-55 (orchestrator check). No label bump (non-normative; see KL-6) | rag-engineer, `answer-synthesis-v2.md` |

P9-R6b (docs only, after P9-CR5): `RUNTIME-RAG-LOCAL.md` `30ade4c1…` → `3484e97d…`. No other file
changed. `diff` of the snapshot I and J inventories shows exactly this one line.

## 2. Final candidate: snapshot J

`target/p9l1-gates/J/snapshot-J.txt`, inventory SHA-256
`db3e8afabd94bfbf21febc8d7698618299d8f53cf70a29a3b8e301b7ae2e48fa`. After gate I,
`sha256sum -c` gave all 66 OK.

| Path | SHA-256 | Owner | Git |
|---|---|---|---|
| `build.sbt` | `b67bea75a29b4ed8389999db77c7aa310b129501dd9a0b470242212f943cca49` | build-engineer | modified |
| `modules/rag/RUNTIME-RAG-LOCAL.md` | `3484e97d7645020405c8211e617a83559bc307a3cfafe0544ab22953c7f1b119` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/bridge-profiles.json` | `3c488bf70005aeeb07cf1873bb4c47fc31fcb9c292dd3cd2b99eaeda87ba2253` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/communities-components.json` | `7ce05538e68e7dd6e7c557991163a25446ac64da39f637141c1b10491a35fd03` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/edges.json` | `4897ed1fcdac3ef5f033c5a008f88e090b3df358a2ac9586825b2391f842be1c` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/fixture.json` | `5bf3b7891306223de8b2e4df039a0924c7148dfeeb5303a797141ec92e30d2b4` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/metrics.json` | `f9796dea081c60f97b35cf98a63b88c12d1669c9ad4222963c366c68b96a2c79` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/paths.json` | `0d1881a850498ff4e5a2ccd038bd70bfa472fbc79fcbe949e9f61b4ffbacc389` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/questions.json` | `840b4ea4ebd23c3ab181d6b6e113dd965ff5e1215497a6e9a0b0f8a8ff43dfc2` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/researchers.json` | `671c1dedc895fcde99fe3996582fce9edd128d80295660471c56f380412630ac` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/semantic-corpus.json` | `fe6d7b0b2e68f74ecc0306beab402d8ac321b7435270f310bdb8c74e7c4e100e` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/works.json` | `f1a5ead9a4035789771a12888aadf24e395b54bcc458a74370bf50760c0d7d8e` | rag-engineer | new |
| `modules/rag/src/main/resources/runtime/p9-runtime-v2.conf` | `0284621e5e929a23a2580d38f9ff4b95743c4dee294e23636854f5aaffff7810` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/AnswerRenderer.scala` | `c9d2e7b68cd0ae40b11826f0549713d71b622d3505f9f1fe59563f8480918b59` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/AnswerSynthesis.scala` | `7767c793a154971ca682eac6c5d5a679351d9bbf42843c83f34ba8b2c54cd8a9` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Atoms.scala` | `9ab4186ae364cc8d66e206e0877ebc241fc3c28c4020fc08c568b284f8013bb2` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Audit.scala` | `0b5a6e2fb79fa13742cbd6a29d3c17576bf19714adefccfc7d5cb46e1c392da7` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/ClaimVerifier.scala` | `8ae72167d591eca55878aea2d6a256fe98780a2134fd1844b94fbaebc37031b9` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Evidence.scala` | `e804bbe79d59b0be91e43618155c78acb81cb117001af7911f13025c27c4eea0` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Fixture.scala` | `a5a066bd70c60f6f2763ea14b0b4c5b16a21ad35fa9880ee7ae3e6ce520c3fa4` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/FixtureTraceMain.scala` | `c279a6672bdf2e6156ff86f9da60073fa2797a602e7694c238f0062dd13210ab` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/InjectionCases.scala` | `608e5a10bf41f641eeb0cb034bd451d1afc2eb08e6571327c36275ae69d85466` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Json.scala` | `40f0e448c483b145abdb22fe25b133e4bc3e12d883a3f5aa701b3e2af0aa09d9` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/QueryPlanner.scala` | `363a6a45ca5ac3c4fa451f34c42499e22f9d2c2b44b36116e123355d388e159c` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Ranking.scala` | `dc41c696bc159da7c3ad77c287ebb15a2288cdd6a504c504cfbb9e1aa09fb551` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/ResearcherResolver.scala` | `a3564668e291259a9afc819a02b71b28d3212a4dab1e6009ff91d8e595a318ed` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Retrieval.scala` | `ac1765242f6db6f52ce949e2639d546739be02fd75adc886cf5ae6291589ce95` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/RuntimeConfig.scala` | `265ffb17d6b0b81a8d2230e29c16cd81ee8ca35218b2c33c8352a6a0bff6391e` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/RuntimePipeline.scala` | `787ca1d44a1fb736373130443135646c96dae7d261c6f80eb976cb8c13eefb2f` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/SemanticContext.scala` | `9429388d324f28493fd1509ce60e0947bce89cd0b8c2ac9051514ec8a94099b0` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/StageRunner.scala` | `38ab72dfe2b3dd587f62f13a4e16441a49c0a3ca784bea92aba5f03eca8882ac` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/Stores.scala` | `d8952a384e4c3dfe103e50dc266e3319b7ce75f27c8e7189aedaf6ad7233990d` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/TextRules.scala` | `6a25fe463a9dcd8f13a7e938a06c22c31a2180dc79b155bc7053f866fa9aec50` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/TraceJson.scala` | `0e6aaec04c69ac061fdf600a3b67e4a08e7d28381954550524d7475c7dd10290` | rag-engineer | new |
| `modules/rag/src/main/scala/scholarchain/rag/runtime/package.scala` | `c73299051b7150a0ccef9ebe5be80b2356708afdab339615da8a3eb1e1990460` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/AmendmentA1Spec.scala` | `92ce816fc47c841c830da4127f94bf1303672e263f43dd96e858d044361087a8` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/ContractsAndReplaySpec.scala` | `70fd99b45befbbac8bae6711b00c86b4c100680899130b86095bc67a1c76199b` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/Cr2RepairSpec.scala` | `6de550bdbf6f0fea866489a9f471b4c78d7dcd958f6aa1d427c36c181c9ff4c0` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/FixtureSpec.scala` | `b22b4ab831a385b33c0ded82d1a433af53b2eb1fc79de869cda098a9a96fa028` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/HttpHintSpec.scala` | `6b0dce815442c655a94b54f0cb185de2145338e8ca0e4a1635b15fbd8b15097b` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/InjectionCaseSpec.scala` | `e2476697c9a175e260d35ac780423cb592e0d7179a29fb97e9492067811ed6f4` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/NormalizationGuardSpec.scala` | `2f8def4912a849bbb41556b59ea0265b3c5ce11b7a00a3ced5731e654e9b8986` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/NumberOracle.scala` | `249c806a0105d420b0f15db5dd4c79c023b43f749fa21d2d8f9b74951af4bca9` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/PlannerResolverSpec.scala` | `e12406523459cedb9b0b918eb576de8cca6d4822ebfb9e48bfb924259c36e57e` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/QuestionOutcomeSpec.scala` | `d0e8f867653dc97a548673de12d89d0576c3c05921242304c48ceae966d91bae` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/RenderableTextSpec.scala` | `45f3ca9aeb30bd30797a935807abb4b36f81c87218c368c694abdb0606cf8b22` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/RuntimeTestSupport.scala` | `9a10142a607c34a80fee237f4b0df3fb7c08cbc2024d20b8733587896a423676` | rag-engineer | new |
| `modules/rag/src/test/scala/scholarchain/rag/runtime/SafetyAndFailureSpec.scala` | `8b47200c85b8962e3be34cb1b79c777bba8ffabc2c92a3022140bd8acea23346` | rag-engineer | new |
| `prompts/runtime/answer-synthesis-v2.md` | `0a4f040179d035a6f2596f6212a6e1e2b9d24a7c81432430c69e6df885a3b678` | rag-engineer | new |
| `prompts/runtime/claim-verification-v2.md` | `f9289e0749960032d20867c43e4e88cac99dee0c80da4d5d79a89f258976693b` | rag-engineer | new |
| `prompts/runtime/query-planner-v2.md` | `a80dd316ec4185344d3d5eb411fc0b34236b296cec5a3eb9630a09a8c56d0402` | rag-engineer | new |
| `prompts/schemas/p9-query-audit-v2.schema.json` | `ff129d615759d0c0fc5234cee9baa07b6cb667f6d8effbabe8c8d419f13d0085` | rag-engineer | new |
| `prompts/schemas/p9-runtime-trace-v2.schema.json` | `65c141da391e88c0d8ebf175858b17dc3b35c8b9288a44dbf06ae1ac787dc8e9` | rag-engineer | new |
| `prompts/schemas/p9-synthesis-candidates-v2.schema.json` | `47bfc8f17a9f58ad30b8448a4e186dcb4ad4396670e29154948c6927b34e1f5e` | rag-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1NumberAdversarialSpec.scala` | `2ce89b98275da1b16d8cdcc0ee99862e54bddc1dd26f41df87292c4ba83933cc` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1Oracle.scala` | `484a9a865f06c5cd4bba8f19b6ce815aaea52cab6962cc653d3d03d82a5dd3ca` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1PlanPathAdversarialSpec.scala` | `8726dc07ce824ff18da708bd1bd5cd52478a8cc2c7798a6c896d0a11eea185ea` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1QuarantineAdversarialSpec.scala` | `6ec603b0a36a74a48bfaedf84a47f2afe5b1eef4384e75c30fc4f1300ead6cc0` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/BoundsAndFailureAdversarialSpec.scala` | `bb568739e60b1110ac25f9f5ec4da10cfe4ed9b670933b55ae92d9e6b055a03c` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/NewVerifierCaseAdversarialSpec.scala` | `27474e744d372348d2708de88c25b78b7927e0bf124405768d47f4f2a7696b17` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/P9Oracle.scala` | `0bab483352370b09e6d9e85398a7bd30a307d1f11bda1f1b949da325e8085267` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/PropagationContractAdversarialSpec.scala` | `e7b9fcf59a893606fac06e1bc32b324df8c450c2a3892138c7ba0c818f9de883` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/QuestionOutcomeAdversarialSpec.scala` | `4f790bd8096d6a5833b387a2e3fa18eeb066fe723f15a1763238e448b17d331e` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/TypingNormalizationAdversarialSpec.scala` | `470aa66a015c4c5977a8f632e64b004dd1a23019534b410d124cc0c5db87b083` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/UnicodeDigitAdversarialSpec.scala` | `665420d49be43bcfa35304089ebdfaac26fd679c94ab492415226708f320deef` | test-engineer | new |
| `tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/VerifierCaseAdversarialSpec.scala` | `60312ec6430b0e9bef99011ad861a8f6a5213c1dae3783b6ac0e665f4a9f59f3` | test-engineer | new |

## 3. Verification evidence for the final bytes

Gate I ran on snapshot I. It was run by the orchestrator with JDK 17, one sbt process at a time, a
script in the session scratchpad, and logs in `target/p9l1-gates/I/`:

| Command | Result |
|---|---|
| `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **exit 0**, "Total time: 788 s", completed 15:18:01 -0600. markTestRun: contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, **rag 580**, services 0, sparkAnalytics 97, storage 0, all Passed. Marker `2026-11-13T21:18:01.296843444Z` |
| `rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <Q> --out target/p9l1-gates/I/<Q>-run{1,2}` for the 12 questions of record 002 §7 | 24 runs, all exit 0. In every pair the deterministic trace, deterministic audit and answer.json are identical. Every answerHash equals the snapshot H value in record 023 §4. RQ1-V, RQ1-F and AMB answer.json bytes equal H's |
| `… --question RQ1-F --inject INJ-1 --out …/RQ1-F-INJ-1` | exit 0. answer.json byte-identical to RQ1-F's (SHA-256 `2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b`). INJ-1 is CONFLICTING/REMOVED, citing EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee` |
| `… --question RQ3-V --max-bundle-items 40 --out …/RQ3-V-over-budget` | exit 3 (typed failure). Error `{"code":"BUNDLE_OVER_BUDGET","stage":"EVIDENCE","detail":"the bundle would hold 41 items; the configured bound is 40","httpStatusHint":429,"planError":null}` |

Applicability to J: J differs from I only in `modules/rag/RUNTIME-RAG-LOCAL.md`. No compile, test,
fixture or replay step reads that file; the orchestrator's grep finds only a code comment in
`P9Oracle.scala`. All 65 other paths, including every source, test, prompt, schema, configuration and
fixture file and `build.sbt`, are byte-identical between I and J. Gate I therefore covers J's
executable bytes. The doc delta was reviewed separately (§4).

Preserved history:
- gates F (check passed, replays cancelled; record 015), G (check cancelled; record 019) and H (full
  pass; records 021-023) are kept unchanged in `target/p9l1-gates/`;
- the records of every cancellation stay as written.

## 4. Independent review verdicts

- **P9-CR5: APPROVE on snapshot I.** The verdict explicitly covers the R6 and T5 repairs (the CR4-2
  example, the 429 decision and its consistency, the CR4-1 prerequisite section, the Phase 8
  attribution, the CLI switch, and no regression) and the open local-scope limitations (KL-1, KL-2,
  KL-4, KL-5; KL-3 resolved). It judges them honestly documented and acceptable for a local,
  synthetic-only slice. Minor findings CR5-1..3 were fixed in P9-R6b.
- **P9-CR5b: APPROVE on snapshot J**, scoped to the R6b doc delta. CR5-1..3 are closed against the
  code, with no regression elsewhere in the file. "My CR5 APPROVE of snapshot I carries over to J
  unchanged."
- Earlier chain: CR-0 APPROVE (oracle), CR1, CR2 and CR3 REQUEST_CHANGES with all findings closed,
  CR4 APPROVE (H), CR1b/c/d (A1 APPROVE).
- Limits of the reviewer: read-only, no Bash. It recomputed no hashes and executed nothing.

## 5. Real-registry name matching: integration prerequisite (CR4-1 / KL-5)

| Field | Value |
|---|---|
| Producer and owner | Phase 5: entity-resolution-engineer (match-key policy), domain-engineer (record contract). Phase 7: storage-engineer (identity read port). Enforcer: Phase 9 rag-engineer |
| Required contract | A versioned, published name-match-key definition named by the Phase 5 owners. Core `text-normalization-v1` (`TextNormalization.folded`) is an available primitive that "decide[s] nothing about identity"; whether to adopt it is the owners' decision. Phase 9 does not choose it |
| Enforcement boundary | `ResearcherResolver.resolve` (query name and institution qualifier against registry entries) and `AnswerRenderer.sharedName` (ID disambiguation). Both must use the same key |
| Semantics | Equal keys return **all** matching entries as candidates, so ambiguity is preserved and the answer abstains. An equal key is never evidence that two entries are one person. Identity comes only from the registry ID, and nothing is merged. `sharedName` appends IDs for every key collision |
| Verification | Not finalizable now. Missing: the accepted match-key contract label, an accepted Phase 5 registry snapshot or run ID, and the Phase 7 identity read port. Then a rag-engineer adapter, plus tests that registry entries with equal keys but different bytes give AMBIGUOUS_IDENTITY and ID-disambiguated rendering, run with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test` |
| Scope of P9-L1 | Synthetic only. The resolver uses record 002 §1 trim plus case-fold over a fixture whose shared name is byte-identical. No resolver or renderer code changed. The deliverable claims no real-registry support (confirmed by P9-CR5) |

## 6. Producer revisions: accepted, observed, consumed (read-only observations at proposal time)

| Producer | Accepted producer commit | Latest observed producer HEAD | Artifact revision consumed or quoted by Phase 9 |
|---|---|---|---|
| Phase 8 | `33ca7b01736c2ced48a98b265d21efca7d48d4d9` (parent `234cc8c`, 392 paths). The human accepted P8-L1 LOCAL PREPARATION ONLY and authorized exactly that one commit (Phase 8 record 056). Scope: the synthetic local pipeline, Runs A-D, PB3/PB4/PB5, `semantic-context-v1`, and the tests and review of records 040-053. PB1, PB2 and other items are follow-ups. Full Phase 8 OPEN; real provider and AWS NOT RUN | `eed8da8ec816e5393cdbf1f3a089a803eecc8c29`, a direct child of `33ca7b0` that adds only records 056 and 057. Record 057 itself says no second commit was authorized. Phase 9 found no authorization record for `eed8da8`; the P8-L2 human order starts from "HEAD eed8da8". The worktree also has 19 uncommitted P8-L2 paths. **Flag for HQ:** the authorization status of `eed8da8` is Phase 8's to confirm | Quoted only: `prompts/embedding/semantic-context-v1.md` lines 41-55, blob `44a2c816b9b8842a65de6390f7be3289df0b1777` (identical in `33ca7b0` and `eed8da8`), SHA-256 `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc`. P8-L2 handoff (record 005, uncommitted) verification: `SEMANTIC-CONTEXT-V1 VERIFIED: 21/21`. No Phase 8 code consumed; nothing imported or merged |
| Phase 7 | `e0fb89f71a22ee55f487a171bea2d64b4f332aff` (Phase 7A, locally accepted, record `phase-7a/031`) | `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114` (7B follow-ups on top of 7A; acceptance not observed), 0 uncommitted paths | None. Phase 9 uses its own port traits and fixture stores |
| Phase 6 | None | `234cc8c` plus 8 uncommitted paths (local prep) | None. Fixture transcriptions of record 002 §4-§5 |
| Phase 5 | None (OPEN) | `~/ScholarChain` HEAD `07c494e1ddca884ed3bda0e6e3519d1d912d2e53` on branch `publication/phase5-sanitized`, 238 uncommitted paths | None. A fixture registry |

## 7. Remaining integration prerequisites and open items

- **D-P5 (§5 / KL-5)**, **D-P6**, **D-P7**, **D-P8 adapter**, **D-LLM** (plus the KL-1 residuals and
  KL-6), **D-P10** (429 for BUNDLE_OVER_BUDGET, `planError` status rule, explain field list) and
  **D-BENCH**: as in record 023 §9, with the revisions in §6 above. All are NOT RUN.
- Merge risk: Phase 8 commit `33ca7b0` also edits the `rag` block of `build.sbt`. A future merge must
  list both test roots by hand.
- KL-1 (A1 §1.6 heuristic residuals), KL-2 (`claimId` from the candidate ID), KL-4 (CR1-13, deferred
  to build-engineer) and KL-6 (prompt hash pin before D-LLM) are open and documented. KL-3 is
  resolved.

## 8. Local acceptance proposal (text for the project owner; not recorded as given)

Proposed statement: "I accept P9-L1 LOCAL PREPARATION ONLY: the synthetic runtime Graph-RAG slice of
snapshot J (inventory `db3e8afa…48fa`), with the gate I evidence and the P9-CR5/CR5b APPROVE verdicts
in record 026. Real Phase 5-8 integration, providers, AWS and full Phase 9 remain open. KL-1, KL-2,
KL-4, KL-5 and KL-6 are accepted as documented local limitations."

## 9. Commit proposal (not executed)

Branch `phase-09-rag-local`, parent `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. **93 paths**:
- the 66 snapshot J paths (§2): 65 added, 1 modified (`build.sbt`);
- records 000-025 (hashes below);
- this record 026. Its SHA-256 is reported in the orchestrator's return message and must be pinned
  by the owner.

Excluded: `target/**` (git-ignored gate evidence) and `.claude/.last-test-run` (generated marker).
Records written after acceptance (an acceptance record and a commit handoff) stay uncommitted unless
separately authorized.

| Record | SHA-256 |
|---|---|
| `docs/agent-runs/phase-09/p9-l1/000-order.txt` | `16d4bf42273ed185e0e4c9f5ca3dc0cd58565e68458fe49aa11a68344662413f` |
| `docs/agent-runs/phase-09/p9-l1/001-preflight-and-checkpoint.md` | `7c0f7e6dfed24c50f4db48ad379e988fbcc82a2bd994bd41f0e916ed71d8f7ec` |
| `docs/agent-runs/phase-09/p9-l1/002-expected-values.md` | `0629dbf02164daa53e0065ed3023244b599a1c66c6f0c6d1b95b4d6534e47ec9` |
| `docs/agent-runs/phase-09/p9-l1/003-integration-dependencies.md` | `4605cb37206b9f7e4d75acfcbef87bb9406e669b25f2a780821d4bb532a02e93` |
| `docs/agent-runs/phase-09/p9-l1/004-continuation-order-for-worktree-session.md` | `dcd107b85380440667e88decedbb1e940d698512e6193a8f345b6464901abd55` |
| `docs/agent-runs/phase-09/p9-l1/005-review-cr0-expected-values.md` | `98c6a3c076d9ed8cba6661ba44bb7f4e34c03944cdf820b9d3f75f814d382108` |
| `docs/agent-runs/phase-09/p9-l1/006-session-verification.md` | `155bee6929dfd30456b853e655822781e9db5b690afd6c30b9dacfbaac423b21` |
| `docs/agent-runs/phase-09/p9-l1/007-orders-b1-and-r1.md` | `c189db611700ceb399795885aa3b2113caab7bb89cfb0ca39fc77133e4606754` |
| `docs/agent-runs/phase-09/p9-l1/008-r1-result-and-first-deliverable.md` | `c806471a2fb05a3f558857fde7dd68422703ec56913e316d962a7e6f52e02a2e` |
| `docs/agent-runs/phase-09/p9-l1/009-review-cr1.md` | `92156ab7da056ac2366f9c8248a32e62865cc126024e926cbb199202cc3b1939` |
| `docs/agent-runs/phase-09/p9-l1/010-oracle-amendment-a1.md` | `c9121edddaef57ebac68a5bea8bebf2640a90156ae6ea7e99d2e92c8ecf719dd` |
| `docs/agent-runs/phase-09/p9-l1/011-t1-independent-tests.md` | `142b551102a5719176f9717aef192d44838e9b3f88f0e2d546451e0bf62c6c87` |
| `docs/agent-runs/phase-09/p9-l1/012-a1-review-approval.md` | `729743da787dc12914dd2c64109cafb025765290fb868fd62158bf2fdca476b8` |
| `docs/agent-runs/phase-09/p9-l1/013-r2-repair-result.md` | `696f31807ca5f0710396859ecaea46a828bccbe5be0284a356bca7e24905548b` |
| `docs/agent-runs/phase-09/p9-l1/014-r2b-and-t2.md` | `cdf23246b903b4b828f7f2d4bde4f8b8695642c0a2d404f9c25bb7a9ea3064de` |
| `docs/agent-runs/phase-09/p9-l1/015-cr2-and-gate-f.md` | `3e00c2330d6ca0c47aa96aea03f991147735e56e7d56953da1ccc7b5d19bc2a3` |
| `docs/agent-runs/phase-09/p9-l1/016-r3-repair-result.md` | `069ed414aa872d8da229c207f1b0dbb0a3fcd6f97418a2c26735c88da632ae00` |
| `docs/agent-runs/phase-09/p9-l1/017-t3-and-r4-order.md` | `6ee35d0197ad7dd4e24ed0b8ee5cfc4d1f8bb982230b67b01dd41bcbc9ea7d59` |
| `docs/agent-runs/phase-09/p9-l1/018-r4-result-and-snapshot-g.md` | `06d704b98b5d87dda53df6c5d84b4049ac492569c845f4302ccab7045a8f667a` |
| `docs/agent-runs/phase-09/p9-l1/019-cr3-and-gate-g-cancelled.md` | `420411fd484e3dee5639090ade3e3ad45902b692ff89330fdabec7deb36062e7` |
| `docs/agent-runs/phase-09/p9-l1/020-r5-result.md` | `af9e31bae44325388f75fcf7645c82d57807821e1694a1eeab7efa81abaca25b` |
| `docs/agent-runs/phase-09/p9-l1/021-t4-and-snapshot-h.md` | `4754ef6456f62e280bb4e4c03d015d116c9b339001b89c29ace37a96a59bb9f0` |
| `docs/agent-runs/phase-09/p9-l1/022-review-cr4-approve.md` | `35b07294701192c3ae16786be5fea72172950ba48e027426d302c14a6ac0961d` |
| `docs/agent-runs/phase-09/p9-l1/023-implementation-handoff.md` | `e379531114c230a471d7a17f46d62b20b8ccc08d946891a65c44693996d697b2` |
| `docs/agent-runs/phase-09/p9-l1/024-acceptance-prep-analysis-and-r6-order.md` | `3edd61227620ca6da983c8c8fe8d558d6434f22950d010c199f5654acf546f85` |
| `docs/agent-runs/phase-09/p9-l1/025-r6-t5-results-and-snapshot-i.md` | `174840fdf72ac48094623f27404121eaabc43ce3222d968d64be8f6dcc911427` |
| `docs/agent-runs/phase-09/p9-l1/026-acceptance-proposal.md` | reported in the orchestrator's return message |

Pre-staging checks:

```bash
cd /home/namkhanh/ScholarChain-phase09-rag
git rev-parse HEAD                                   # 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git branch --show-current                            # phase-09-rag-local
git diff --cached --name-only | wc -l                # 0
sha256sum -c target/p9l1-gates/J/snapshot-J.txt      # 66 x OK
```

Staging, literal paths only:

```bash
git add -- 'build.sbt'
git add -- 'modules/rag/RUNTIME-RAG-LOCAL.md'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/bridge-profiles.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/communities-components.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/edges.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/fixture.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/metrics.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/paths.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/questions.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/researchers.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/semantic-corpus.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/works.json'
git add -- 'modules/rag/src/main/resources/runtime/p9-runtime-v2.conf'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/AnswerRenderer.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/AnswerSynthesis.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Atoms.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Audit.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/ClaimVerifier.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Evidence.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Fixture.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/FixtureTraceMain.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/InjectionCases.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Json.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/QueryPlanner.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Ranking.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/ResearcherResolver.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Retrieval.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/RuntimeConfig.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/RuntimePipeline.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/SemanticContext.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/StageRunner.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/Stores.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/TextRules.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/TraceJson.scala'
git add -- 'modules/rag/src/main/scala/scholarchain/rag/runtime/package.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/AmendmentA1Spec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/ContractsAndReplaySpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/Cr2RepairSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/FixtureSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/HttpHintSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/InjectionCaseSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/NormalizationGuardSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/NumberOracle.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/PlannerResolverSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/QuestionOutcomeSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/RenderableTextSpec.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/RuntimeTestSupport.scala'
git add -- 'modules/rag/src/test/scala/scholarchain/rag/runtime/SafetyAndFailureSpec.scala'
git add -- 'prompts/runtime/answer-synthesis-v2.md'
git add -- 'prompts/runtime/claim-verification-v2.md'
git add -- 'prompts/runtime/query-planner-v2.md'
git add -- 'prompts/schemas/p9-query-audit-v2.schema.json'
git add -- 'prompts/schemas/p9-runtime-trace-v2.schema.json'
git add -- 'prompts/schemas/p9-synthesis-candidates-v2.schema.json'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1NumberAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1Oracle.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1PlanPathAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/A1QuarantineAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/BoundsAndFailureAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/NewVerifierCaseAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/P9Oracle.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/PropagationContractAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/QuestionOutcomeAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/TypingNormalizationAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/UnicodeDigitAdversarialSpec.scala'
git add -- 'tests/adversarial/rag-runtime/src/test/scala/scholarchain/rag/runtime/adversarial/VerifierCaseAdversarialSpec.scala'
git add -- 'docs/agent-runs/phase-09/p9-l1/000-order.txt'
git add -- 'docs/agent-runs/phase-09/p9-l1/001-preflight-and-checkpoint.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/002-expected-values.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/003-integration-dependencies.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/004-continuation-order-for-worktree-session.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/005-review-cr0-expected-values.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/006-session-verification.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/007-orders-b1-and-r1.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/008-r1-result-and-first-deliverable.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/009-review-cr1.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/010-oracle-amendment-a1.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/011-t1-independent-tests.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/012-a1-review-approval.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/013-r2-repair-result.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/014-r2b-and-t2.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/015-cr2-and-gate-f.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/016-r3-repair-result.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/017-t3-and-r4-order.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/018-r4-result-and-snapshot-g.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/019-cr3-and-gate-g-cancelled.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/020-r5-result.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/021-t4-and-snapshot-h.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/022-review-cr4-approve.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/023-implementation-handoff.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/024-acceptance-prep-analysis-and-r6-order.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/025-r6-t5-results-and-snapshot-i.md'
git add -- 'docs/agent-runs/phase-09/p9-l1/026-acceptance-proposal.md'
```

Post-staging verification (expect 93 names, one `M build.sbt`, 92 `A`, no `D`, and blobs equal to
the inventory):

```bash
git diff --cached --name-only | wc -l
git diff --cached --name-status | awk '{print $1}' | sort | uniq -c
git diff --cached --name-only --diff-filter=D | wc -l    # 0
git diff --cached --name-only | while read -r p; do printf '%s  %s\n' "$(git show ":$p" | sha256sum | cut -c1-64)" "$p"; done | sort -k2 > /tmp/p9-staged.txt
git diff --cached --check                                # report any whitespace findings; do not invent exceptions
```

Compare `/tmp/p9-staged.txt` with the §2 and §9 tables, plus the reported 026 hash.

Proposed commit message:

```text
feat(rag): add verified local runtime Graph-RAG slice (P9-L1)

P9-L1 local preparation only, proposed for acceptance as LOCAL PREPARATION ONLY
(record 026; snapshot J db3e8afa). Synthetic fixture p9-l1-runtime-fixture-v1.
Not an accepted integration contract. Full Phase 9 remains open.

- rag: scholarchain.rag.runtime typed planner (allowlisted operations and
  templates, validated bounds), ambiguity-preserving resolver, fixture metric,
  path and community ports pinned to one run and window, SemanticContextSource
  consumer seam with a SYNTHETIC_FIXTURE fake, evidence bundles on core
  evidence-v1 and evidence-bundle-v1 IDs, offline synthesis fake, separate
  claim verifier (record 002 rules plus amendment A1 quarantine and number
  tokens), local p9-query-audit-v2, typed failures (422, 429, 502, 504, 500).
- prompts: answer-synthesis-v2 (quotes semantic-context-v1 consumer rules from
  33ca7b0), claim-verification-v2, query-planner-v2; schemas
  p9-synthesis-candidates-v2, p9-query-audit-v2, p9-runtime-trace-v2.
- tests: 121 rag module tests; 459 independent adversarial tests under
  tests/adversarial/rag-runtime; build.sbt wires them into rag's Test classpath.
- evidence: docs/agent-runs/phase-09/p9-l1 records 000-026 (oracle record 002
  rev 7 and amendment A1 rev 3).

sbt check exit 0 (rag 580; contractTests 912, core 1737, core212 1737,
hadoop 1980, sparkAnalytics 97). Twelve fixture questions reproduce in fresh
processes; injected "5 distinct coauthors" claim removed as CONFLICTING.
code-reviewer APPROVE (CR5 on snapshot I, CR5b on J). NOT RUN: real Phase 5-8
inputs, providers, AWS, spending. Open: KL-1, KL-2, KL-4, KL-5 (real-registry
name matching prerequisite), KL-6.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
```

Not authorized and not done: acceptance, staging, commit, merge, push, rebase, cloud, provider calls,
data acquisition, spending.
