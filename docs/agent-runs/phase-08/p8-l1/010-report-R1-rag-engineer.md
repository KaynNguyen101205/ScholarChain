# Record 010: rag-engineer report for P8-R1, with orchestrator verification

## Orchestrator verification (observed independently)

- Files: `modules/rag/EMBEDDING-RAG-LOCAL.md`; 9 main sources and 8 test sources under
  `modules/rag/src/{main,test}/scala/scholarchain/rag/embedding/`; resources
  `modules/rag/src/main/resources/embedding/{fixtures/p8-l1-fixture-v1.json,provider-config.example.conf}`;
  6 policy documents under `prompts/embedding/`. Nothing outside `modules/rag/**`, `prompts/**`.
- `gates/R1/rag-test.exit` = `exit=0`; `rag-test.log`: `Tests: succeeded 59, failed 0, canceled 0,
  ignored 0, pending 0`, `All tests passed.`
- `gates/R1/smoke-ingest-A.exit` = `exit=0` (smoke state under git-ignored `target/`, not archived).
- `gates/R1/check.exit` = `exit=1`; original `check.log` SHA-256
  `504911217197c61db48a360e1d5d0fdf7a0615b6536806da941bb3e77bcd5bef` (archived as `check.log.gz`).
  markTestRun: contractTests 912, core 1737, core212 1737, entityResolution 0, rag 59, services 0,
  sparkAnalytics 97, storage 54 Passed; **hadoop 1980 Failed**. The single `*** FAILED ***` line:
  `C2: any split size gives byte-identical part files` (hadoop `IdentifierDeterminismSpec`).
- Load: 30.05/31.56/31.63 before (01:25:23), 43.20/46.77/45.04 after (02:05:12); at 02:06:47 sbt
  JVMs were running in `~/ScholarChain-phase06`, `~/ScholarChain-phase07-storage` and
  `~/ScholarChain` (other sessions; not touched).
- Provider example read in full: fake default and the only executable provider; bedrock preserved,
  voyage explicit fallback, both `executable = false` with `PLACEHOLDER-*` values and
  `fingerprintId = "PENDING-APPROVED-CONFIGURATION"`; `executionEnabled = false`;
  `quotaStatus = "UNVERIFIED"`; USD 25 combined-ceiling note; credentials only as a secret-name
  placeholder.

## Hadoop failure pattern across the three P8-L1 check runs

| Run | Time window (CST) | hadoop failures |
|---|---|---|
| B1 | 22:50-23:02 | none (passed) |
| S1 run 1 | 23:32-00:17 | deadline-clock submission test; `C2: a tiny split size ...` |
| S1 run 2 | 00:18-00:55 | `C2: any split size ...`; `C2: a tiny split size ...`; per-job deadline kill states |
| R1 | 01:25-02:05 | `C2: any split size ...` |

The failing set varies run to run and every failing test is deadline-bounded or involves the C2
split-size run, which hits a 120-second job deadline under load. hadoop depends on neither storage
nor rag. Disposition unchanged from record 008: integrated `sbt check` is rerun after test-engineer
work, with load recorded; if the C2 determinism failure reproduces on a quiet machine it is routed
to hadoop-engineer.

## Report (verbatim fields, model output; tables condensed to lines)

```text
STATUS: BLOCKED-ON
OWNER: rag-engineer
WORK ORDER: P8-R1 (record 007 plus record 008 addendum). Build variant rag (Scala 3) on core and storage only; checkScalaBoundary "9 projects, 27 classpaths, clean". No change to modules/core, modules/storage, build.sbt or project/*.
FILES CREATED: modules/rag/EMBEDDING-RAG-LOCAL.md; main package.scala, RenderV1.scala, ChunkV1.scala, FakeEmbedder.scala, ModelConfigurations.scala, FixtureV1.scala (also EmbeddingUnits), SemanticContextV1.scala, ProviderConfig.scala, LocalEmbeddingMain.scala; resources embedding/fixtures/p8-l1-fixture-v1.json, embedding/provider-config.example.conf; tests RagEmbeddingTestSupport.scala, RenderV1Spec.scala, ChunkV1Spec.scala, FakeEmbedderSpec.scala, FixtureAndConfigurationsSpec.scala, SemanticContextV1Spec.scala, ProviderConfigSpec.scala, LocalEmbeddingMainSpec.scala; prompts/embedding/README.md, render-v1.md, chunk-v1.md, fake-embedder-v1.md, semantic-context-v1.md, provider-config-v1.md
FILES MODIFIED: none
COMMANDS RUN: fmt exit 0 (no file changed); rag/test exit 0; smoke `rag/runMain ... LocalEmbeddingMain ingest --state-dir target/p8l1-gates/R1/smoke-state --run-id run-0000000000000000000000000000000a --config A --fixture p8-l1-fixture-v1` exit 0; check once, background, exit 1 after 2345 s. A guard-blocked `rm -rf` of a nonexistent scratch directory was not retried.
TEST RESULTS: rag/test 59/59: FakeEmbedderSpec 15, ChunkV1Spec 9, ProviderConfigSpec 9, FixtureAndConfigurationsSpec 8, RenderV1Spec 8, SemanticContextV1Spec 5, LocalEmbeddingMainSpec 5. check: hadoop 1980 Failed (IdentifierDeterminismSpec C2 any split size, check.log line 39521); all other projects Passed including rag 59 and storage 54.
VALIDATION RESULTS:
  Fixture SHA-256 9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2 (pinned; loader refuses other bytes).
  Fingerprints: fake-hash-a efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384; fake-hash-b efp1-c646434a7880aa71234f7eb636e83a59163974065730e2eb55cf9a5c697ecaa0; fake-hash-c efp1-dc798d2d1992c4eacde824d094405446369a7b5f1db078004a9afee0ad190be3. A: all five a. C: four b, topic a. D: researcher-profile c with WrongDimension(16), others as C. All dim 8, cosine, l2-unit, document, float32, render-v1, chunk-v1.
  Text hashes (independent Python reimplementation agrees): unit 1/6 sha256:ec915d1d...c901; 2 sha256:0134b7e0...763b; 3 sha256:f927b009...a8e7; 4 sha256:275da49a...4439; 5 sha256:f3344245...292b.
  Golden vector fake-hash-a unit 1: [0.5581849813461304, -0.1038791835308075, -0.22399720549583435, -0.010921038687229156, 0.3456842005252838, -0.3836992383003235, -0.5885146856307983, 0.11946719884872437].
  Smoke (A): 6/5/1/0/5/5/0/5/5, exitCode=0; keys unit1/6 chk1:9ba6c95d1d05343487b7d0603f550b04, 2 chk1:495534db059abdbfa0f4765b19247044, 3 chk1:0274d1e7caf098bcaf16f26f4664781d, 4 chk1:a2a9e7f460cf98b2b7f92cfab8dd596f, 5 chk1:643174dcecd7c3a6f8913e1be909f951.
  In-process A-D (LocalEmbeddingMainSpec, temp dir, test evidence only): matches record 002 exactly; D dimension-mismatch permanent 1 attempt; 9 generations after C, 10 after D; query with A after C refused (exit 3), with C top-1 = unit 1.
  Exit propagation observed: `LocalEmbeddingMain bogus` printed exitCode=3 and sbt exited 3 (unforked runMain on sbt 1.13.1 passes System.exit through). No build change needed.
ASSUMPTIONS: unit provenance runId = invoking run (never in text, document ID, revision or key; tested). Fake model version "1" = fake-sha256-v1; normalization l2-unit, input type document, maxBatchSize 16. representative-paper type in paper-abstract-v1. chunk-v1: 2,048 UTF-8 bytes per chunk, max 64 chunks. semantic-context-v1 defaults: 8 items, 1,024 excerpt bytes, 12,288 total bytes. No library added. Storage surface sufficient.
RISKS: repository gate not passed; System.exit ends an interactive sbt shell; large ID lists may exceed the 2 KB filterable-metadata reference limit (no cap yet); fake vectors carry no semantic meaning.
MANUAL ACTION REQUIRED: decide on the hadoop determinism test failing under load; run the authoritative Runs A-D and query check.
BLOCKED-ON OWNER: hadoop-engineer (failing determinism test); orchestrator decides on rerun.
BLOCKED-ON EVIDENCE: target/p8l1-gates/R1/check.log line 39521; markTestRun "hadoop ran 1980 tests: Failed", "rag ran 59 tests: Passed"; check.exit exit=1.
OWNER-SPECIFIC REQUESTS: storage-engineer (optional): query-side input-type field in the fingerprint; typed accessor for list/number metadata. domain-engineer: provider/fingerprint configuration contract; logical index constants; community ID type; confirm ScholarchainDerived SourceType for synthetic fixture provenance (core and core212 compatible). build-engineer: add rag and storage to requiredTestProjects; consider serialising hadoop tests under contention.
PROMPT VERSIONS: render-v1, chunk-v1, fake-sha256-v1, semantic-context-v1, p8l1-provider-config-v1, fixture schema p8l1-render-fixture-v1, entry summary schema p8l1-rag-entry-summary-v1.
RETRIEVAL METRICS: fake-contract only; unit 1 under C top-1 cosine 1.0 (within 1e-6); A-fingerprint query after C refused; no semantic metric claimed.
NEXT GATE: passing sbt check; orchestrator Runs A-D and query check; test-engineer; code-reviewer.
```
