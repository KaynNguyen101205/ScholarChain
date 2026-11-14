# Record 042: S9 report (storage-engineer, WO-7C-4) and orchestrator verification

## 1. S9 report (condensed by the orchestrator, not verbatim)

**Status.** COMPLETE for the authored scope, but tests are unverified.
- Format checks pass, and `storage/compile` passes with no warnings.
- `storage/Test/compile` fails with 36 errors, all in test-engineer's adversarial files:
  - 1 in `CrossStoreAdversarialSpec.scala:43`;
  - 35 in `GuardedRunAdversarialSpec.scala`.
- The errors are missing `releaseId` arguments to `execute`, the new `VectorStage` constructor, and
  knock-on errors from those.
- More errors are expected once these are fixed. Adversarial stages must implement `verifyPresent`.
  Direct `VectorLoader.load` calls in tests will now fail at run time unless the test provisions
  first.
- **No S9 module test has been executed.**

**Files.**
- New: `vectors/IndexBinding.scala` and test-only `fixture/Provisioning.scala` (E2).
- Modified, main source: `GuardedRun.scala`, `PreWriteGuard.scala`, `CrossStore.scala`,
  `VectorLoader.scala`.
- Modified, tests: `StageHarness`, `CrossStorePublisherSpec`, `GuardedRunSpec`, `PreWriteGuardSpec`,
  `VectorLoaderSpec`, `VectorFilterSpec`.
- Modified, docs: `STORAGE.md`.
- Unchanged: `VectorIndex.scala`, `RunLedger.scala`, the port traits, `FourStoreReplaySpec`,
  `PublishedRunGateSpec`, `VectorValidationSpec`, and everything under `tests/**`.
- All edits were made with Edit or Write, and nothing was denied.

**Binding v2** (`storage-vector-index-binding-v2`).
- Fields:
  - `releaseId`, `logicalIndex`, `bucket`, `indexName`;
  - `dataType`, `dimension`, `distanceMetric`, `nonFilterableMetadataKeys`;
  - `metadataSchema`, `embeddingModel`, `embeddingConfigRevision`;
  - `generation {logicalIndex, fingerprintId}`;
  - a separate `modelFingerprint`;
  - `declaredMode`.
- Encoding is canonical JSON with sorted keys and a pretty layout.
- The reader is strict: exact fields, every field valid, fingerprints that match `efp1-` plus 64 hex
  characters (syntax only), and bytes equal to their canonical re-rendering. It refuses v1 and any
  unknown schema.
- Location: `vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json`. Different
  physical indexes, such as V0 and V1, never share a binding object.
- An example of the canonical bytes is in STORAGE.md and in the agent's report.

**`run-targets-v2`.**
- Key `RUN#<runId>/TARGETS`.
- Fields:
  - `releaseId`;
  - `resources`;
  - `bindings` as a list of `{bucket, indexName, bindingKey, bindingSha256, etag}`;
  - `contentHash`, computed over everything except the etags.
- Only a PLANNED run writes it. It is create-only and written before any lock, after `pinBindings`
  reads every binding.
- `checkRecorded`, for LOADING, FAILED and VALIDATING, refuses all of these:
  - absent;
  - read failure (`TargetReadFailed`);
  - invalid;
  - a v1 item, because v1 has no binding pins;
  - a different resource set, release or pin identity.
- A changed etag alone passes.
- Terminal cleanup releases only the recorded v1 or v2 resources.

**Call path.**
1. `execute(entry, stages, token, releaseId)`.
2. `validate`.
3. Ledger.
4. By state:
   - PLANNED: pin the bindings, write `createOnly(v2)`, then `proceedWith`.
   - LOADING or FAILED: `checkRecorded`, then `proceedWith`.
   - VALIDATING: `checkRecorded`, then acquire, then `publish`.
   - PUBLISHED: complete the pointer, then release.
   - ABANDONED: release.

`proceedWith` acquires the locks, then runs `checkProvisioned` (the strict guard), then
`verifiedStagesPresent`, then `publish`. Inside `publish`:
1. `loadAndVerify` for each stage that is not yet VERIFIED.
2. `verifyPresent` for every stage, then LOADING→VALIDATING.
3. `verifyPresent` for every stage again, then VALIDATING→PUBLISHED.
4. The pointer.

A presence failure inside `publish` moves the run to FAILED, with no PUBLISHED transition and no
pointer, and the locks stay held. A presence failure before dispatch gives `NotPresent` and leaves
the ledger unchanged.

**Strict guard.**
- `getIndex` None gives TARGET_UNAVAILABLE. A `Left` is a read failure.
- A binding that is absent gives BINDING_MISSING; one that is invalid gives BINDING_MALFORMED; a
  different digest or field gives BINDING_CONFLICT.
- The observed index definition is compared with both the plan and the binding.
- The existing ownership and collision checks stay.
- The standalone `check` is unchanged.
- R5-1 is fixed.

**Consume-only loader.**
- `load(spec, docs, expected)` runs `checkBinding` and `checkIndex`.
- `ensureIndex` is removed. The loader never writes a binding and never calls `createIndex`.
- `bindingRef` and `bindingBytes` remain as the legacy v1 rendering, used only by the standalone
  default.

**What `verifyPresent` reads.**

| Stage | Reads |
|---|---|
| GraphStage | Every planned node and relationship, which must equal its load row. |
| VectorStage | `getIndex`, the binding (strict, equal), then every key and its content hash, and resolves the text. |
| S3 test stage | Opens the run through `S3RunReader.open` and gets every manifest artifact, checking its checksum. |
| DynamoDB test stage | Reads every expected item back. |

**Module tests, adapted plus 10 new, all unexecuted.**
- E7 direct-load tests (3 in `VectorLoaderSpec`).
- In `GuardedRunSpec`:
  - Case 1 fresh, 9 variants;
  - Case 1 FAILED resume;
  - release and digest substitution;
  - I1/I2 with refusal while the target is missing, then identical restoration;
  - a recreated empty index giving NotPresent;
  - I3 at VALIDATING;
  - a nonterminal v1 run refused, and ABANDONED cleanup over v1.

**Open design points the agent listed.**
1. The binding is keyed by bucket and index only, so one physical index serves exactly one release.
2. The fingerprints are equal in fixtures, but equality is not required.
3. `ProvisionedTarget` accepts an empty pin.
4. The standalone guard still checks the v1 binding location. Should it be retired?
5. The VALIDATING branch does not rerun the strict guard. It relies on `checkRecorded`, then
   acquire, then the presence check in `publish`.
6. `NotPresent` before dispatch leaves a LOADING run unchanged; the operator route applies.
7. Binding pin reads are not counted.
8. There is no graph-target existence check.
9. A restoration with identical content is indistinguishable from the original (E3).

## 2. Orchestrator verification

- `git status` shows exactly the 11 modified files, the 2 new files, and records 040 and 041.
- Hashes are recorded in `gates/S9/s9-files.sha256` (13 paths).
- **Tests have not been run.** The test tree does not compile until T6.
