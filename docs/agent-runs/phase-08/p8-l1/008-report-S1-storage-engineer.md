# Record 008: storage-engineer report for P8-S1, with orchestrator verification and gate decision

## Orchestrator verification (observed independently)

- Files: `modules/storage/EMBEDDING-LOCAL.md`, 11 main sources and 11 test sources under
  `modules/storage/src/{main,test}/scala/scholarchain/storage/embedding/`. `git status` shows no
  change outside `modules/storage/**`, `build.sbt` (B1 only) and `docs/agent-runs/phase-08/`.
- `gates/S1/storage-test.exit` = `exit=0`; `storage-test.log`: `Tests: succeeded 54, failed 0,
  canceled 0, ignored 0, pending 0`, `All tests passed.`
- `gates/S1/check-run1.exit` and `check-run2.exit` = `exit=1`. In both logs every pre-test step
  succeeded, `checkScalaBoundary` clean, `markTestRun: storage ran 54 tests: Passed`, and the only
  failing project is `hadoop ran 1980 tests: Failed`:
  - run 1 (23:32-00:17, 2,717 s): `the deadline clock includes submission: a slow submission plus a
    short job times out`; `C2: a tiny split size gives byte-identical part files`.
  - run 2 (00:18-00:55): `C2: any split size gives byte-identical part files`; `C2: a tiny split
    size gives byte-identical part files`; `the per-job deadline: TIMED_OUT or
    TIMED_OUT_KILL_UNCONFIRMED, with kill states`.
  Marker not written in either run (still 23:02:16 from B1).
- Logs archived gzip-compressed (`gzip -n -9`); originals SHA-256 `0f6d2b8b...4338d` (run 1) and
  `5ca87b57...0299a` (run 2); full hashes in `gates/S1/`.

## Contention evidence (observed 2026-11-13 00:57 CST)

`uptime`: load average 18.27, 36.82, 46.67 on 16 CPUs. Concurrent sbt JVMs from other sessions:
pid 3080157 cwd `/home/namkhanh/ScholarChain-phase07-storage` (running 27 min, ~200% CPU) and pid
1397623/1403866 cwd `/home/namkhanh/ScholarChain-phase06` (`sparkAnalytics/test`). Those worktrees
were not touched. The S1 `check` runs took 45 and 36 minutes against 11.5 minutes for B1's passing
run at 23:02, which ran the same hadoop suites green.

## Gate decision (orchestrator, not a human acceptance)

The failing tests are hadoop deadline/timing tests; `hadoop` has no dependency on `storage`, and
they passed on the same tree minus storage sources at 23:02. Attributed provisionally to machine
contention from parallel sessions, not to P8-S1. Not attributed to a hadoop defect either: no
hadoop-engineer order is issued unless the failures recur on a quiet machine. The repository gate
for P8-S1 is **NOT PASSED** until an integrated `sbt check` passes; it is rerun after rag work,
with machine load recorded before the run. rag work proceeds meanwhile (it does not depend on the
marker). Owner-specific requests from the report are carried into the dependency table.

## Report (verbatim, model output; abridged only where it repeats EMBEDDING-LOCAL.md's API listing)

```text
STATUS: BLOCKED-ON
OWNER: storage-engineer
WORK ORDER: P8-S1. Build variant storage (Scala 3) on core only. checkScalaBoundary "9 projects, 27 classpaths, clean" in both check runs. No change to modules/core, build.sbt or project/*.
FILES CREATED: modules/storage/EMBEDDING-LOCAL.md; main: package.scala, EmbeddingModel.scala, EmbeddingProvider.scala, LocalFiles.scala, LocalDocumentStore.scala, VectorMetadata.scala, LocalGenerationStore.scala, ManifestQueue.scala, LocalEventLog.scala, EmbeddingIngestion.scala, LocalVectorQuery.scala; test: EmbeddingTestSupport.scala, FingerprintAndUnitSpec.scala, DocumentStoreSpec.scala, VectorWriteValidationSpec.scala, FixtureRunsSpec.scala, DeterminismSpec.scala, RevisionAndConflictSpec.scala, RetryAndResumeSpec.scala, QuerySpec.scala, QueueEventsAndBoundsSpec.scala, LocalLoadSpec.scala
FILES MODIFIED: none
COMMANDS RUN: fmt exit 0; storage/test exit 0; check run 1 exit 1 (45 min 17 s); check run 2 exit 1 (36 min 11 s). Also a mutation check (fingerprint encoding without modelId): 9 tests failed, including the A-D fixture and query-mismatch tests; source restored and confirmed byte-identical with cmp.
TEST RESULTS: storage/test 54 succeeded, 0 failed: DeterminismSpec 3, DocumentStoreSpec 3, FingerprintAndUnitSpec 9, FixtureRunsSpec 1, LocalLoadSpec 1, QuerySpec 4, QueueEventsAndBoundsSpec 10, RetryAndResumeSpec 8, RevisionAndConflictSpec 6, VectorWriteValidationSpec 9.
  check: hadoop failures only (see orchestrator verification); storage 54 Passed in both.
  Load test (standalone storage/test): run 1 new state, 5,000 units (1,000 per index, dimension 64, batch 64): 5,000 embedding calls, 5,000 vectors written, 12,650 ms; run 2 same input new run ID: 0 calls, 0 written, 5,000 already current, 1,745 ms. 5,000 vector files, 5,000 document files, verify passed on every selected generation. Inside check run 2: 77,290 ms and 6,351 ms.
VALIDATION RESULTS: FixtureRunsSpec (storage-local mirror of the fixture shape and storage's own fake provider, not rag's) reproduces record 002 exactly: A 6/5/1/0/5/5/0/5/5 exit 0; B 6/5/1/5/0/0/0/0/0 exit 0; C 6/5/1/1/4/4/0/4/4 exit 0; D 6/5/1/4/1/0/1/1/0 exit 2 (order: input, unique, duplicate, already current, embedding calls, vectors written, rejected, generations created, selected changed). D rejection dimension-mismatch, permanent, 1 attempt. 9 generations after C, 10 after D. Topic index kept its Run A generation; Run A live.json files byte-identical. fake-hash-c generation not selectable; researcher-profile stays on fake-hash-b. After C, an A-fingerprint query is refused FingerprintMismatch; a B-fingerprint query returns unit 1's key top-1 (fake-contract evidence only).
PUBLIC API: as listed in modules/storage/EMBEDDING-LOCAL.md "Public surface for rag"; ExitCodes.Success = 0, CompletedWithRejections = 2, Refused = 3; supplementary counts reusedVectors, revisionsRetired, absentFromInput.
ASSUMPTIONS: vector key = core chk1 (entityId = logical document ID, sourceVersion = logical index name, documentType, ordinal, textHash = content revision). Any rejection attributed to an index blocks its commit. Resume = same run ID and same input (order-independent digest). A permanent failure is not retried within the run; a new run ID retries it. inputType names the document-side input type. Provider declares maxBatchSize; storage sends min(provider, bound). S3 Vectors limits are reference data only, not re-verified.
RISKS: repository gate not passed (hadoop timing/deadline tests, different sets each run; hadoop does not depend on storage; cannot rule out that new storage I/O adds contention). Single-writer OS lock, no fsync, no retry backoff, validation reads every live vector.
MANUAL ACTION REQUIRED: decide on the check gate: rerun on a quiet machine, route the hadoop timing tests to hadoop-engineer, or ask build-engineer about serialising storage and hadoop tests. No hadoop or build file modified.
BLOCKED-ON OWNER: hadoop-engineer (flaky deadline and determinism tests); rerun decision belongs to the orchestrator.
BLOCKED-ON EVIDENCE: target/p8l1-gates/S1/check-run1.log (failures near lines 41034, 41358), check-run2.log (near 37593, 37742, 37802); marker not written because "hadoop: tests finished with result Failed"; storage ran 54 Passed.
OWNER-SPECIFIC REQUESTS:
  domain-engineer: (1) embedding provider/fingerprint configuration contract (ModelsConfig has only embeddingModelId); (2) logical index name constants (VectorIndexes holds physical names only); (3) a community ID type; (4) confirm chk1 with sourceVersion = logical index name is an acceptable vector-key use. Each needs Scala 3 and 2.12 compatibility if adopted.
  build-engineer: storage is not in requiredTestProjects; consider adding it; consider serialising storage and hadoop test execution if contention is confirmed.
  rag-engineer: implement EmbeddingProvider with maxBatchSize; unit render/chunk policy versions equal the fingerprint's; use IngestionReport.exitCode and IngestionRefusal.exitCode (3); Run D fault returns 16 values for declared 8.
  Phase 7: this seam is replaced when vector, object and RunLedger ports are published (NOT YET PUBLISHED).
NEXT GATE: a passing sbt check that refreshes the marker, then the rag work order, then Runs A-D and code-reviewer.
```
