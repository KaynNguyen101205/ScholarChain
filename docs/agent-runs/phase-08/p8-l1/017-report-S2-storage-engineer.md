# Record 017: storage-engineer report for P8-S2 (review repairs), with orchestrator verification

## Orchestrator verification (observed independently)

- Changes confined to `modules/storage/**` (one new test file `ReviewRepairsSpec.scala`; edits to
  `EmbeddingIngestion.scala`, `LocalGenerationStore.scala`, `LocalFiles.scala`, `LocalEventLog.scala`,
  `EMBEDDING-LOCAL.md`).
- `gates/S2/storage-test.exit` = `0`: `Tests: succeeded 64, failed 0`.
- `gates/S2/rag-test.exit` = `1`: `Tests: succeeded 202, failed 1`; the single failure is the known
  rag-owned `SemanticContextAdversarialSpec` budget test (routed in P8-R2). No other independent
  test changed state.
- Full `check` not run, per the orchestrator's amendment recorded in record 014.
- Load at 05:25:47: 3.42/8.52/19.83 (falling).

## Disposition per finding

| Finding | Severity | Outcome |
|---|---|---|
| F1 | HIGH | Fixed: coverage check against the selected live set before switching selection; blocker code `incomplete-relative-to-selected`, exit 2; tests for both reviewer scenarios plus two positive switches |
| F2 | LOW | Documented limitation with a pinning test (a metadata-only revision would need an overwrite or a change to core `chk1`, owned by domain-engineer) |
| F3 | LOW | Documented decision with a pinning test; multi-unit batch rejection detail now states the batch-level scope (isolation would break "permanent = 1 attempt" and test-engineer's RetryBoundsSpec) |
| F4 | LOW | Fixed: `select` refuses a generation whose last validation failed; documentation made exact |
| F7 | LOW | Fixed: newline written before appending after a torn line; sequence numbers never repeat |

F2 and F3 are accepted by the orchestrator as documented limitations for the local seam, pending
code-reviewer re-review. F2 is carried into the dependency table as a domain-engineer question
(metadata revisions vs `chk1`).

## Report (verbatim fields, model output; tables condensed)

```text
STATUS: COMPLETE (all five findings repaired or explicitly documented; storage/test 64/64; rag/test one known failure; check not run per amendment)
OWNER: storage-engineer
WORK ORDER: P8-S2 (record 014). Build variant storage (Scala 3) on core only. No new dependencies.
FILES CREATED: modules/storage/src/test/scala/scholarchain/storage/embedding/ReviewRepairsSpec.scala (10 tests)
FILES MODIFIED: modules/storage/src/main/scala/scholarchain/storage/embedding/{EmbeddingIngestion,LocalGenerationStore,LocalFiles,LocalEventLog}.scala; modules/storage/EMBEDDING-LOCAL.md. Nothing under tests/adversarial/**, modules/rag/**, build.sbt, project/*, modules/core or docs/**. Marker not touched.
F1: EmbeddingIngestion.scala:861-873 coverage check before validation/commit when target != selected; :1034 coverageProblems (every chunk live in the selected generation present; chunks absent from input at the selected revision); failure blocks with incomplete-relative-to-selected, exit 2, previous selection and committed live sets unchanged, target lastValidation.passed=false, not selected. :125 CommitOutcome.Blocked(problems, code); :131 BlockCode = incomplete | validation-failed | incomplete-relative-to-selected | select-refused; :204 report JSON outcomeCode (wire value stays BLOCKED); :968 block(...) takes the code. Tests F1(a), F1(b), two positive switches. Runs A-D unchanged (storage FixtureRunsSpec and adversarial FixtureRunsSpec 14/14 pass). Doc EMBEDDING-LOCAL.md:139.
F2: documented limitation (EMBEDDING-LOCAL.md:251) + pinning test (changed sourcePointer -> alreadyCurrent 1, 0 calls, exit 0, stored metadata keeps old sourcePointer and runId).
F3: documented decision (EMBEDDING-LOCAL.md:192); EmbeddingIngestion.scala:789-797 detail prefix "batch-level failure applied to all <N> units of the batch: "; pinning test (3 units, 1 call, 3 permanent rejections at 1 attempt, block code incomplete).
F4: LocalGenerationStore.scala:217-226 select refuses lastValidation.passed=false and missing/never-committed; docs :51, :319, EMBEDDING-LOCAL.md:279; test F4.
F7: LocalFiles.scala:50, :63 endsTorn; LocalEventLog.scala:55, :111 nextSequenceOnDisk = max(largest parsed + 1, non-empty lines); EMBEDDING-LOCAL.md:324; three F7 tests.
COMMANDS RUN: uptime before 0.75/11.55/22.76; fmt exit 0; storage/test exit 0; rag/test exit 1; uptime after 5.58/9.84/20.92; check not run.
TEST RESULTS: storage/test 64/64 in 11 suites (QueueEventsAndBoundsSpec 10, FixtureRunsSpec 1, FingerprintAndUnitSpec 9, DeterminismSpec 3, DocumentStoreSpec 3, RetryAndResumeSpec 8, RevisionAndConflictSpec 6, QuerySpec 4, ReviewRepairsSpec 10, VectorWriteValidationSpec 9, LocalLoadSpec 1). rag/test 203 run, 202 passed, 1 failed (SemanticContextAdversarialSpec 12/1; all other 19 suites 0 failures).
VALIDATION RESULTS: LocalLoadSpec "units=5000 run1.embeddingCalls=5000 run1.vectorsWritten=5000 run1.wallMs=8305 run2.alreadyCurrent=5000 run2.embeddingCalls=0 run2.vectorsWritten=0 run2.wallMs=1143 vectorFiles=5000 documentFiles=5000". DeterminismSpec storage 3/3, adversarial 6/6.
ASSUMPTIONS: a chunk in the target's live set that was never live in the selected generation is kept by the coverage check. When the selected generation's own update is blocked, its committed live set keeps being served and lastValidation stays failed until its next passing commit.
RISKS: Blocked has a second (defaulted) parameter; report JSON gains outcomeCode; validation-failure event detail starts with the block code; F2 and F3 are documented limitations, not fixes.
MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none (rag SemanticContextAdversarialSpec belongs to rag-engineer, P8-R2).
NEXT GATE: integrated sbt check after P8-R2; code-reviewer re-review of F1-F4 and F7.
```
