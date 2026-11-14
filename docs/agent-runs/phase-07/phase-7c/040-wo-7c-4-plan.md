# Record 040: WO-7C-4 plan (orchestrator), as presented to the owner 2026-11-14

- This record archives the plan as presented, read-only, at baseline
  `9fb9d5f0a02530a9badc79c62cc2668f0a33b37f`.
- When it was presented, the tree was clean and no agent had been dispatched.
- The owner's amendments are in record 041. Where the two disagree, record 041 governs.

## 1. Release path at the baseline

The release call path is `GuardedRunCoordinator.execute`, then `CrossStorePublisher.publish`
(`private[storage]`), then `VectorStage.loadAndVerify` (`GuardedRun.scala:87`), then
`VectorLoader.load` (`VectorLoader.scala:314`). Inside `load`, two provisioning mutations happen in
this order:

1. **Binding write** at `:340`: `writer.write(bindingRef(spec), bindingBytes(spec))`, create-only.
   It runs before the index step and before any vector write.
2. **`ensureIndex`** at `:360` (defined at `:201-225`): it calls `createIndex` first. Only on a 409
   Conflict does it call `getIndex` and compare the definitions.

Paths that reach these mutations:

- **Inside `execute`:** `VectorStage` via `publish`.
  - Before dispatch, `PreWriteGuard` treats `getIndex → Right(None)` as "absent, pass"
    (`PreWriteGuard.scala:337`), and a missing binding as "pass" (`:354`).
  - So a fresh run against an unprovisioned target reaches the loader, and the loader creates both
    the binding and the index.
- **Outside `execute`:** direct calls to `VectorLoader.load`, which is public. Twelve test files use
  it as a provisioning fixture:
  - module tests: GuardedRunSpec, PreWriteGuardSpec, PublishedRunGateSpec, StageHarness,
    VectorFilterSpec, VectorLoaderSpec, VectorValidationSpec;
  - adversarial tests: ContentOracle, GuardedRun, PreWriteGuard, Retry, VectorStore.
- **No other main-source caller** writes a binding or calls `createIndex`. `PreWriteGuard` builds a
  `VectorLoader` but uses only its pure helpers.

## 2. Schema and pinning gaps

| Gap | Required pin | Baseline |
|---|---|---|
| G1 | Release identity | No release concept in storage. The ledger knows only the load `runId`, and the D-4 release descriptor is design-only. |
| G2 | Physical bucket and index name | The binding holds `indexName` and `logicalIndex` but no bucket. The binding key is `vector-index-bindings/index=<name>/binding.json`: no release, no bucket. |
| G3 | Expected definition, as P12 states it | The binding holds `dataType`, `dimension`, `distanceMetric` and `nonFilterableMetadataKeys`. `getIndex` exposes only those four fields: no index ARN, creation identity or mode. A recreated index with the same name is indistinguishable at the port. |
| — | Metadata-schema revision | Present. |
| G4 | Generation and model fingerprint, as P8 states them | Only `EmbeddingPin(model, configRevision)`. No generation fingerprint field. |
| G5 | Binding object reference with SHA-256 and versionId | `ObjectStorePort.get` returns `StoredObject(content, etag)`. There is no versionId. |
| G6 | Durable per-run pin | `run-targets-v1` records lock keys only. No binding digest is pinned, so a resume could substitute different binding bytes under the same names. |
| G7 | Who writes the binding | Today the loader writes it. Under P12-D5-01, P13 and P14 it is produced and published externally. Storage must therefore own a reader for a binding schema that P13 packages. |

**Ledger constraint:** `StageState.Verified` is terminal (`RunLedger.scala:64`), and `publish` skips
VERIFIED stages. A VERIFIED stage whose data has been lost therefore cannot be reloaded within the
same run without a ledger change, and this order excludes ledger changes.

## 3. Proposed implementation

- **A. Binding v2 reader.** A new `vectors/IndexBinding.scala` holds the
  `storage-vector-index-binding-v2` codec and a validating reader. Its fields:
  - `releaseId`, `logicalIndex`, `bucket`, `indexName`;
  - the definition: dataType, dimension, metric, non-filterable keys;
  - `metadataSchema`, embedding model and configuration revision, `generationFingerprint`,
    `declaredMode`.

  The v1 binding bytes are refused on the release path.
- **B. Durable pins.** PLANNED writes `run-targets-v2` create-only, before any lock. It holds the
  lock resources plus, per vector target, `(bucket, index, bindingRef, binding SHA-256, etag)`.
  - LOADING, FAILED and VALIDATING require exact equality with it, including the digests.
  - A run that has only a v1 item is refused on resume.
- **C. Consume-only release loader.** `load` no longer writes a binding or calls `createIndex`.
  - It calls `getIndex` and requires the index to exist with a compatible definition.
  - It reads the binding and checks its digest.
  - A later disappearance fails the load; it never falls back to creation.
  - Provisioning moves to a separate `VectorIndexProvisioner`. Decision E2 asks where it lives.
- **D. Strict pre-dispatch guard** (`PreWriteGuard`, mode `requireProvisioned`, used by `execute`):
  - an absent index (`getIndex → None`) is refused as `TARGET_UNAVAILABLE`;
  - a `Left` is a read failure;
  - a binding that is absent, unreadable, malformed, carries a wrong digest, or mismatches the
    definition, bucket or index, fingerprint, or release is refused;
  - the existing ownership and collision checks stay;
  - an empty provisioned index passes;
  - the standalone default is unchanged;
  - R5-1 is fixed.
- **E. Readiness check at the publication boundary.**
  - `PlannedStageLoader.verifyPresent()` is read-only and runs for every stage, including VERIFIED
    ones, before LOADING→VALIDATING and before VALIDATING→PUBLISHED. VALIDATING recovery therefore
    goes through it too.
  - On failure: the run moves to FAILED, there is no PUBLISHED transition and no pointer write, the
    locks stay held, and the affected targets and stages are reported.
  - Data re-verification proves content only. It cannot prove which physical incarnation of an
    index holds the data (G3).
- **F. Recovery.**
  - A resume is allowed only if both the strict guard and `verifyPresent` pass for the VERIFIED
    stages.
  - Otherwise it is refused, with this guidance: restore through P12/P14 under separate
    authorization, or abandon and start a new run.
  - Switching to another physical index requires a new run.

## 4. Test plan, through `execute`

**Counting groups** (counted at method entry):

| Group | What it counts |
|---|---|
| A | Coordination writes: ledger, TARGETS and locks, recorded separately |
| B | Stage data writes |
| P | Provisioning: binding writes and `createIndex` |
| C | The publication pointer |
| R | Reads, recorded in the trace |

**Case 1: the final target or binding is invalid.**
- Run each variant both as a fresh load and as a FAILED resume.
- Expected: B=0, P=0, C=0.
- Positive control: a provisioned run that publishes with P=0.

**Case 2: injection points.**
- **I1:** the target is lost after the S3 and Neptune stages are VERIFIED, before the vector stage.
- **I2:** the target is lost after the vector stage is VERIFIED, before VALIDATING.
- **I3:** the target is lost during VALIDATING recovery.

Case 2 also covers:
- a resume while the target is missing is refused;
- an empty recreated index does not satisfy a VERIFIED stage;
- the limits of restoring identical data.

## 5. Decisions put to the owner

- **E1:** pin the binding by versionId or by SHA-256.
- **E2:** where the provisioner lives.
- **E3:** how to handle physical identity, given G3.
- **E4:** release identity.
- **E5:** the fingerprint representation.
- **E6:** TARGETS v2, and refusing resume for runs with only v1.
- **E7:** test adaptation scope.

## 6. Remaining limitations

- The zero-write guarantee holds only at `execute`. The direct APIs stay callable.
- Target stability between verification and publication depends on P12/P14.
- There is no graph-target existence check in the port.
- Real AWS error mapping, identity, versioning and race behavior are unverified.
