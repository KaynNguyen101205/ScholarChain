# Record 032: P8-T8 report (test-engineer) and work order P8-S14 (storage-engineer, documentation only)

## 1. P8-T8 report (STATUS: COMPLETE)

Items marked **verified** were checked by the orchestrator.

- **Modified file:** `tests/adversarial/embedding/.../CarriedMetadataSpec.scala`.
  - Hash: `ba2b6cf3...` -> `175b4be8094adeaedf2f85c4d451b241c1a35cd88536fdfbe0a38e333b7d4405` (**verified**).
  - Additions only: 7 tests, +548 lines. Existing tests, including CM-6c, are byte-identical (diff
    against a baseline copy, as reported).
- **Production code unchanged:** every other 028a path verifies (**verified**), and the 21
  semantic-context v1 files verify (**verified**).
- **Gates** (`gates/T8/`, **verified**):
  - `rag/testOnly ...CarriedMetadataSpec`: 25/25.
  - `rag/testOnly scholarchain.adversarial.embedding.*`: 226/226 (21 suites).
- **Interruption:** the same event-clock seam as `Pb3CommitSelectCrashSpec` (`generation-validated`,
  after `store.commit` and before `select`). The test throws in-process instead of halting a child
  JVM. Owner's reasoning: the only `finally` is the OS file lock. Not compared against a child-JVM
  run.

### CM-7 observed (matches record 031 in every field)

| Item | Observed |
|---|---|
| Outcome | SELECTED A, exit 0, **0 calls**, `metadataUpdated` 1, 1 `carried-metadata-reconciled` event |
| Served metadata | `sourcePointer` p1; source keys = B's; identity keys = A's; model keys = fpA's; metadata `runId` = c7-4, the reconciling run |
| Served provenance | equals B's in every field: `runId` = **Rb**, `policyVersion` render-v1 on both sides |
| Files | vector key and A's vector bytes unchanged; B unchanged; exactly 1 new file (A's metadata record) |

### CM-8 observed (matches record 031 in every field)

| Step | Attribution | Observed |
|---|---|---|
| c8-4 interrupted | selection | `selected.json` = B, `selectedByRunId` c8-2, bytes unchanged |
| c8-4 interrupted | commit | A's manifest `committedByRunId` = c8-4; `verify(A).ok` |
| c8-4 interrupted | record writer | A's R2 references record R: metadata `runId` c8-4, sp p1, fpA model keys, provenance Rb |
| c8-5 (different run) | — | SELECTED A, exit 0, **0 calls**, `metadataUpdated` 0, no reconcile event; no file created |
| c8-5 (different run) | **record writer = c8-4** | served metadata and provenance = R exactly |
| c8-5 (different run) | **selection = c8-5** | `selectedByRunId` c8-5 |
| c8-5 (different run) | **commit = c8-5** | A's manifest `committedByRunId` c8-5 |

**Conclusion:** the documented local contract is satisfied. One served record carries three run
attributions: writer c8-4, committer c8-5 and selector c8-5. No violation was found, so nothing was
routed to storage-engineer as a defect.

The decision on which run a served record should claim is deferred to D-2/D-4 (record 031).

## 2. Work order P8-S14 (storage-engineer): documentation only, `modules/storage/EMBEDDING-LOCAL.md`

Verify every statement against the code. Change nothing else, and do not run sbt.

1. **Malformed `metadataRecord`: unresolved integrity limitation.**
   - State the behaviour: in `live.json`, a `metadataRecord` value that is present but not a JSON
     string is read as absent (`LocalFiles.optStr`, `LocalGenerationStore.scala:376`). The query then
     silently serves the vector file's own metadata, which may be older.
   - State what catches it: `select` and `verify` detect it through the membership digest. The query
     path does not read the manifest.
   - Mark it as **unresolved and untested**.
   - State explicitly which query-time integrity checks are implemented (record hash, identity
     agreement, missing vector) and that not all are. Do not claim complete query-time integrity.
2. **Run attribution after recovery by a different run.** In the interrupted-switch section, branch 3,
   say what CM-8 observed:
   - a record keeps its writer's metadata `runId`;
   - the re-commit records the committing run in `committedByRunId`;
   - the selection records the selecting run in `selectedByRunId`;
   - so the served record's writer can differ from the committing and selecting run.

   Add CM-7 and CM-8 to the "Pinned by" lists.
3. **CM-6c exception.** State that it is preserved unchanged (record 023 s2 rule 3).
4. **Deferred decisions.** State that these are deferred to D-2/D-4, with no redesign here:
   - which run a served record should claim;
   - whether the serving set may span writer runs;
   - the run vocabulary;
   - pre-top-K run gating.

Report the before/after text and the new SHA-256, using the `docs/agents.md` report contract.
