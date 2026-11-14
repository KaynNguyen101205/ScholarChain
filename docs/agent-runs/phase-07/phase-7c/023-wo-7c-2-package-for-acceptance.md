# Record 023: WO-7C-2 acceptance package (orchestrator)

**Status:** not accepted, not staged, not committed.
- Baseline: HEAD `47c79145031883a05dde1c192923395282ed194c`.
- Authorization: record 016.

## 1. Exact changed paths and the reviewed and tested hashes

| Path | Owner | Change | SHA-256 |
|---|---|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/replay/PreWriteGuard.scala` | storage-engineer | new | `0b382d0e480fccca90743ae3d7b2d018bd8a2ffae1298e6d9b928b9627b06da5` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/PreWriteGuardSpec.scala` | storage-engineer | new | `2dcf5f6f3620f86cdee5ec78e4dadf04dc8d0b66629aa7df6c17c9ed9ccbad1e` |
| `modules/storage/STORAGE.md` | storage-engineer | modified: new "Pre-write collision guard" section only (95 insertions, 0 deletions) | `1465f4e3f9517b0c979bcc35303345e82ae8103b69a87e862a433c2963e1038e` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/PreWriteGuardAdversarialSpec.scala` | test-engineer | new | `a39f294093a8df65a4bb2c1c0500185da9f6ac2431fee70f16aa9c12b968ce75` |
| `docs/agent-runs/phase-07/phase-7c/016`-`023`, `gates/S3`, `gates/T3`, `gates/S4`, `gates/check-7c2` | orchestrator | evidence | — |

These are the same hashes that R3 and R4 reviewed and the final `check` tested (records 019, 021 and
022).

**Untouched:**
- every existing source, test and golden file;
- `HANDOFFS.md`;
- `build.sbt` and `project/`;
- `core` and `core212`;
- hooks and settings;
- other worktrees.

## 2. Tests, commands, counts and exit codes

| Gate | Command (JDK 17) | Result |
|---|---|---|
| S3 focused | `storage/scalafmtCheckAll`, `storage/Test/scalafmtCheckAll`, `storage/testOnly scholarchain.storage.replay.PreWriteGuardSpec` | exit 0, 25/25 |
| T3 focused | the same format checks, then both guard suites | exit 0, 56/56 |
| S4 focused | the same | exit 0, 58/58 (27 + 31) |
| R3 review | read-only | APPROVE. Findings: R3-1 Low and R3-2 Low, both repaired; R3-3 Info, carried forward |
| R4 refresh review | read-only | APPROVE. R3-1 and R3-2 RESOLVED; R4-1 Info, carried forward |
| Final | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **exit 0**, 6,978 tests (storage 515) |

**Test names:**
- **PreWriteGuardSpec (27).** The names are listed in records 017 and 020. They include:
  - the T1-T5-style module cases;
  - the graph and R8-1 rule cases;
  - plan validation;
  - "R3-2 the guard returns InvalidPlan exactly when NeptuneGraphLoader.prepare is Left";
  - "R3-2 the guard refuses a stored record exactly when VectorLoader.load would not accept it".
- **PreWriteGuardAdversarialSpec (31).** The full mapping is in record 018:
  - T1 "late collision: a later-batch topicId key of another run is refused with zero writes";
  - T2: 3 tests;
  - T3: 12 tests;
  - T4: 14 tests;
  - T5 "positive control: a clean mixed plan reaches the write step once, after the last read".

## 3. Call traces (adversarial suite, as reported by test-engineer)

Runs of identical calls are collapsed. R means a read, W means a write.

**T1, late collision.** Outcome Refused, with one FOREIGN_OWNERSHIP finding. No STEP and no W.
```text
R graph.node x3 | R graph.relationship x2
| R vectors.getIndex adv-researcher-profile-v1 | R s3.get binding adv-researcher-profile-v1
| R vectors.getIndex adv-topic-summary-v1 | R s3.get binding adv-topic-summary-v1
| R vectors.getVectors adv-topic-summary-v1 [100 keys]
| R vectors.getVectors adv-topic-summary-v1 [50 keys]
```

**T2.** Outcome ReadFailed in each case. No STEP and no W.
- The trace is the same sequence as T1.
- (a) The second `getVectors` [50] is recorded at entry and fails, for each of the 4 FailureClasses.
- (b) The third `graph.node` read fails with THROTTLED after the earlier node reads succeeded.
- (c) One `graph.relationship` read fails after the node reads succeeded.
- The guard collects every reason, so the later reads still run in (b) and (c).

**T5, positive control.** STEP occurs exactly once, immediately after the last guard read. The writes
after STEP show that the spies observe mutations.
```text
[same 10 reads as T1] | STEP write-step
| W s3.putIfAbsent csv x3 | W s3.putIfAbsent manifest | W neptune.startLoad | R neptune.jobStatus | R graph.node x3 | R graph.relationship x2
| W s3.putIfAbsent binding profile | W vectors.createIndex profile | W s3.putIfAbsent text x3 | R getVectors profile [3] | W putVectors profile [3]
| W s3.putIfAbsent binding topic | R s3.get binding topic | W vectors.createIndex topic | R getIndex topic | (W/R text) ... | R getVectors topic [100] | R getVectors topic [50] | W putVectors topic [145]
| W ddb.putItem | W ddb.batchPut
```

**The module suite's own driver** (record 017) gives the same pattern:
- late collision: Refused with zero mutator calls;
- late `getVectors` and graph failures: ReadFailed with zero mutator calls;
- clean plan: 40 reads, then the MARKER at call #41, then the mutations.

## 4. Guard behavior, summarized

- **Read-only.** The guard calls only:
  - `GraphReadPort.node` and `GraphReadPort.relationship`;
  - `VectorStorePort.getIndex` and `VectorStorePort.getVectors`;
  - `ObjectStorePort.get` (for the binding object).
- **No early stop.** It collects every reason and does not retry.
- **Outcome precedence:** ReadFailed, then Refused, then Passed.
- **Invalid plan:** InvalidPlan is returned before any read.
- **Graph:**
  - Every planned ID is read, and an absent element clears the check.
  - A run-owned element needs a stored `runId` that is a string RunId equal to the load run.
  - The same-run content rule is the loader's `verify` rule.
  - DatasetSnapshot is the only run-less class, and needs a full label and property match.
  - Unknown classifications are refused, whether planned or stored.
- **Vectors, R8-1:**
  - `getIndex` is called first. `None` skips that index's `getVectors`, and checking continues.
  - Any `Left` is a read failure.
  - An incompatible definition is refused with no `createIndex` and no `getVectors`.
  - The binding object's checksum is compared with the loader's.
  - Keys are read in batches of at most 100.
  - Foreign, missing or malformed ownership is refused, and so are model-revision mismatches,
    same-run conflicts and unrequested records.
- **Boundary:**
  - There is no complete-plan production entry point. The guard is standalone, and ordering is shown
    only by local test drivers.
  - **Production orchestration remains PENDING.**
  - The locks are not wired, so loads stay serialized.

## 5. Fake-only limitations

- **Fakes only.** All evidence comes from in-memory fakes and scripted failure layers, with
  same-thread interleavings. The following are NOT RUN:
  - real Neptune read behavior;
  - real S3 Vectors `getIndex`, missing-index and `getVectors` responses and their error classes;
  - real S3 behavior.
- **Check-then-act.** The guard is advisory against concurrent loads until the locks (WO-7C-1) are
  wired to the loaders.
- **Graph coverage.** The adversarial graph fixture covers works only. The module suite covers a full
  graph of 14 nodes and 17 relationships.
- **Planned unknown classes.** These are tested only through the public helper functions, because
  `NeptuneLoadInput` cannot build a pending class.
- **R3-3 (Info).** The guard holds a full `VectorLoader` wired to live ports, only to reuse its pure
  builders. Moving those builders into a port-free object would change an existing file.
- **R4-1 (Info).** The graph equivalence test does not assert that the six invalid inputs fail for
  distinct causes.
- **Drift.** The guard copies `prepare` and `classify` rather than calling them. The equivalence tests
  catch drift only for the causes they exercise.

## 6. Remaining producer and consumer dependencies

- **Production orchestration (storage-engineer, a new work order):**
  - Call the guard before the first staging write, with a plan built from every stage input (R3-1).
  - Decide whether a run must include a graph part.
  - Wire the WO-7C-1 locks before the guard runs.
- **D-2 (human):** if `runId` is renamed to `loadRunId`, `GuardClassification.OwnerProperty` and the
  vector metadata check must change.
- **D-1 item 6 (human):** the stage-run rule that every vector document belongs to the load run. The
  guard already enforces it locally.
- **spark-engineer (P6-7):** Venue, Institution and Topic, and PUBLISHED_IN, AFFILIATED_WITH and
  HAS_TOPIC, are unclassified and are refused. Each new class needs a classification entry and tests.
- **rag-engineer (P8-6, P8-7):**
  - the model and configuration pin that the binding object carries;
  - the `runId` metadata field and its filterability (D-4).
- **infra-engineer, and an approved AWS suite:**
  - the real missing-index response (R8-1);
  - the real error classes.

## 7. Process

- In WO-7C-2, every authored edit by every agent used Edit or Write, and every orchestrator record
  used Write.
- There were no guard or classifier denials, no writes outside the project, and no git writes.
- Harness background-task output files were created under the session `/tmp` tasks directory by the
  agents' runs and by the final check run. No agent tool call wrote them.
- PD-7C-1, PD-7C-2 and PD-7C-3 remain open. PD-7B-1 to PD-7B-4 are tracked separately.

## 8. Not authorized

- owner acceptance;
- staging or commit;
- loader-lock wiring and production orchestration;
- merge, rebase or push;
- cleanup;
- AWS execution, external provider calls or spending.
