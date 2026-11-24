# Record 027: test-engineer report for P8-T2 and the final integrated check

## Orchestrator verification (observed independently)

- `gates/T2/check.exit` = `exit=0`; 0 `*** FAILED ***` lines; `checkScalaBoundary: 9 projects, 27
  classpaths, clean`; original `check.log` SHA-256
  `795684770b3625fbb6ecb4616eafd358e2ca4079af8be6045aebec975ae0ccd7` (archived gzip-compressed).

```text
[info] markTestRun: contractTests ran 912 tests: Passed
[info] markTestRun: core ran 1737 tests: Passed
[info] markTestRun: core212 ran 1737 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 1980 tests: Passed
[info] markTestRun: rag ran 217 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 97 tests: Passed
[info] markTestRun: storage ran 64 tests: Passed
[success] Total time: 1885 s (0:31:25.0), completed Nov 13, 2026, 7:35:20 AM
```

- Marker written by `markTestRun`: mtime 2026-11-13 07:35:20.674. After the run,
  `find ... -newer .claude/.last-test-run -name '*.scala' -o -name '*.sbt'` (excluding `target/`)
  returned nothing: the marker covers the final source state.
- `/tmp/p8t1-*` count 768 before and 768 after the gate (none added, none deleted).
- This is the **final integrated repository check for P8-L1**.

## Report (verbatim fields, model output; condensed)

```text
STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: P8-T2 (record 022). rag (Scala 3) Test classpath via tests/adversarial/embedding. No Scala 2.12 involvement.
FILES CREATED: TempDirs.scala (suite trait; temp state under <module>/target/p8-embedding-test-tmp/<suite>-<random>/; throws instead of falling back to /tmp; afterAll deletes own root in finally; no symlink following); TestHygieneSpec.scala (4 tests: hung child destroyed after 15 s with pid gone; 1 MiB child output completes; passing suite deletes its root, outer directory kept, no p8t1-* in java.io.tmpdir; root deleted on failure).
FILES MODIFIED: ChildProcess.scala (N2: drain on daemon thread, waitFor(timeout) default 300 s, destroyForcibly + 30 s reap + 5 s join, AssertionError with pid/timeout/output, streams always closed; scala.io.Source removed; test-only child modes hang and flood-<n>); EmbeddingTestSupport.scala (Emb.tempDir removed; Emb.fakeSha256V1 independent implementation from prompts/embedding/fake-embedder-v1.md); FixtureRunsSpec.scala (N4: self-comparison replaced by independent-implementation comparison over 4 texts x 3 models via embed and vectorOf; title no longer claims a query path); SemanticContextAdversarialSpec.scala (N4: +3 tests: envelope 797 at (32, 4096) and 796 at (8, 1024); 0-5 hits fit with exact sizes, 6-12 refused context-over-budget; oracle over 4 hit sets x 7 budgets x 4 maxItems); 11 suites mix in TempDirs. No assertion removed or weakened.
COMMANDS RUN: fmt x2 exit 0 (sha256 snapshot of 9,379 files outside tests/adversarial/embedding unchanged after both fmt runs and after check); rag/test first run exit 1, 215/216 (own new test assumed 797 bytes at default bounds; actual 796); two diagnostic testOnly runs (second 15/15); rag/test gate exit 0; check once in background exit 0 (uptime 07:03:44 load 4.09/5.10/13.20; 07:35:21 load 6.45/12.79/14.48; 1885 s).
TEST RESULTS: rag/test 21 suites, 217/217: ChunkV1Spec 9, DeterminismSpec 6, FailedRebuildSpec 3, FakeEmbedderSpec 15, FixtureAndConfigurationsSpec 8, FixtureRunsSpec 14, InterruptResumeSpec 6, KeysAndHashingSpec 9, LocalEmbeddingMainSpec 7, ModelChangeSpec 7, PointerIntegritySpec 6, ProviderConfigAdversarialSpec 23, ProviderConfigSpec 9, QueryCompatibilitySpec 13, RenderV1Spec 8, RetryBoundsSpec 10, RevisionCollisionSpec 9, SemanticContextAdversarialSpec 15, SemanticContextV1Spec 10, TestHygieneSpec 4, VectorValidationSpec 26. check exit 0, markTestRun lines as above.
VALIDATION RESULTS: /tmp/p8t1-* 768 before, 768 after; modules/rag/target/p8-embedding-test-tmp/ empty after the gate, including after the failing first rag/test run.
RISKS: INFO for rag-engineer: semantic-context-v1.md:101-111 measures the envelope "at maxTotalBytes 1,024" without naming maxItems/maxExcerptBytes (796 at default maxItems 8, not 797); the 5-fit / 6-refused claims hold. Hang test adds ~15 s and could false-fail under extreme load (never hang). A JVM crash before afterAll can leave roots under target (sbt clean removes them). 768 earlier /tmp/p8t1-* left for the human.
MANUAL ACTION REQUIRED: human decides whether to delete the 768 /tmp/p8t1-* directories.
NEXT GATE: code-reviewer reviews P8-T2 (done: record 025, APPROVE); optional rag-engineer doc clarification.
```
