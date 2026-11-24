# Record 050: WO-7C-4 acceptance package (orchestrator)

**Status:**
- Not accepted, not staged, not committed.
- Baseline: `9fb9d5f0a02530a9badc79c62cc2668f0a33b37f`.
- Authorization and amendments: record 041 §1. Plan: record 040.

## 1. Changed paths, as reviewed and tested

The full SHA-256 values are in `gates/check-7c4/pre-check.sha256`.

**storage-engineer, main source:**

| Path | Change | SHA-256 prefix |
|---|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala` | modified | `79a5d099` |
| `modules/storage/src/main/scala/scholarchain/storage/replay/PreWriteGuard.scala` | modified | `85f5ad04` |
| `modules/storage/src/main/scala/scholarchain/storage/replay/CrossStore.scala` | modified | `7d173fb6` |
| `modules/storage/src/main/scala/scholarchain/storage/vectors/VectorLoader.scala` | modified | `b504dbae` |
| `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala` | new | `3391eae6` |

**storage-engineer, test source:**

| Path | Change | SHA-256 prefix |
|---|---|---|
| `modules/storage/src/test/scala/scholarchain/storage/fixture/Provisioning.scala` | new | `0dc8cce3` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/StageHarness.scala` | modified | `a52afca6` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/CrossStorePublisherSpec.scala` | modified | `3ccbbc38` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala` | modified | `c104e69b` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/PreWriteGuardSpec.scala` | modified | `86c3b78c` |
| `modules/storage/src/test/scala/scholarchain/storage/vectors/VectorLoaderSpec.scala` | modified | `4019d413` |
| `modules/storage/src/test/scala/scholarchain/storage/vectors/VectorFilterSpec.scala` | modified | `d37b4f50` |

**storage-engineer, documentation:** `modules/storage/STORAGE.md`, `ecba50cd`.

**test-engineer,** under `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/`:

| File | Change | SHA-256 prefix |
|---|---|---|
| `AdversarialProvisioning.scala` | new | `31af3e53` |
| `ProvisionedReleaseAdversarialSpec.scala` | new | `ddce4b42` |
| `GuardedRunAdversarialSpec.scala` | modified | `beecd3f5` |
| `CrossStoreAdversarialSpec.scala` | modified | `aa7f545e` |
| `PreWriteGuardAdversarialSpec.scala` | modified | `99e56ee9` |
| `RetryAdversarialSpec.scala` | modified | `f5aa894c` |
| `VectorStoreAdversarialSpec.scala` | modified | `dfd6dbb8` |
| `ContentOracleAdversarialSpec.scala` | modified | `0a81c7eb` |

**Evidence:** records 040-050, plus these gate folders: `S9`, `T6`, `S10`, `S11`, `T7`, `check-7c4`.

**Unchanged:**
- `RunLedger.scala` and every port trait (`VectorStore.scala`, `ObjectStore.scala`, `TablePorts.scala`);
- `VectorIndex.scala`;
- `build.sbt` and `project/`;
- `core` and `core212`.

## 2. Binding schema and bytes

**Schema:** `storage-vector-index-binding-v2`, in `vectors/IndexBinding.scala`.

**Fields:**
- `schemaVersion`;
- `releaseId`, supplied by the caller (E4);
- `logicalIndex`, `bucket`, `indexName`;
- the index definition: `dataType`, `dimension`, `distanceMetric`, `nonFilterableMetadataKeys`;
- `metadataSchema`;
- `embeddingModel`, `embeddingConfigRevision`;
- `generation {logicalIndex, fingerprintId}`;
- a separate `modelFingerprint`;
- `declaredMode`.

**Encoding and reader:**
- Bytes are `CanonicalJson.pretty`: keys sorted, two-space indent, a final LF.
- The reader is strict. It requires the exact field set and valid values. Fingerprints are checked
  for the `efp1-` + 64 hex format only and are never recomputed. The bytes must equal their own
  canonical re-rendering.
- v1 bindings and unknown schemas are refused on the release path.

**Location:** `semantic-context/vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json`.
A different physical index therefore never shares a binding object. V0 and V1 are distinct.

**Provisional representation (E5):** generation and fingerprint follow P8's
`GenerationId(logicalIndex, fingerprintId)` and its `efp1-` fingerprint ID, at
`phase-08-embedding-local 3fba7b0` (reference data only). They are pending the shared contract.

**Example of the canonical bytes** (the fixture profile binding; also in STORAGE.md):

```json
{
  "bucket": "local-vector-bucket",
  "dataType": "float32",
  "declaredMode": "CLASSIC",
  "dimension": 8,
  "distanceMetric": "cosine",
  "embeddingConfigRevision": "synthetic-embedding-config-v1",
  "embeddingModel": "synthetic-embedding-model-v1",
  "generation": {
    "fingerprintId": "efp1-d30bc8ffe50f4a081074babb64e453dc01e6a451cffc6910f2bf967647cf99e1",
    "logicalIndex": "researcher-profile-v1"
  },
  "indexName": "researcher-profile-v1",
  "logicalIndex": "researcher-profile-v1",
  "metadataSchema": "storage-vector-metadata-v1",
  "modelFingerprint": "efp1-d30bc8ffe50f4a081074babb64e453dc01e6a451cffc6910f2bf967647cf99e1",
  "nonFilterableMetadataKeys": [ "chunkId", "embeddingConfigRevision", "embeddingModel", "metadataSchema", "runId", "textHash", "textS3Uri" ],
  "releaseId": "fixture-release-1",
  "schemaVersion": "storage-vector-index-binding-v2"
}
```

In the real bytes, `nonFilterableMetadataKeys` is printed one key per line.

## 3. Durable pins: `run-targets-v2`

**Item:** key `RUN#<runId>/TARGETS`.

**Fields:**
- `recordType`, `runId`, `releaseId`;
- `resources`: the lock keys;
- `bindings`: a list of `{bucket, indexName, bindingKey, bindingSha256, etag}`;
- `contentHash` = SHA-256 of the canonical form, **excluding etags**.

**Writing (PLANNED only):** after `pinBindings` reads each binding, the item is written create-only,
before any lock is acquired.

**The pin (E1):**
- It is the SHA-256 of the binding bytes actually read.
- The etag is diagnostic only; an etag-only change passes.
- versionId is not supported by the port, and this is documented.

**Checking (`checkRecorded`):** used by LOADING, FAILED and VALIDATING. It refuses:
- an absent item;
- an item it cannot read (reported as a read failure);
- an invalid item;
- a v1 item, which carries no binding pins (E6);
- any change in resources, release (E4) or pin identity.

**Unchanged from WO-7C-3:**
- Terminal PUBLISHED or ABANDONED cleanup releases only the recorded v1 or v2 resources.
- The missing-TARGETS rules and R7-1 are unchanged.

## 4. Call path and guarantees

`execute(entry, stages, attemptToken, releaseId)`:
1. Validate, with no store call.
2. Ledger `create`, then `read`.
3. Prepare targets: PLANNED runs `pinBindings` and creates `run-targets-v2`; LOADING and FAILED run
   `checkRecorded`.
4. Acquire every lock.
5. `PreWriteGuard.checkProvisioned`, the strict guard:
   - `getIndex` runs first.
   - None → TARGET_UNAVAILABLE.
   - Left → READ_FAILURE.
   - A binding that is absent, malformed or conflicting is refused.
   - The observed definition is compared with both the plan and the binding.
   - Then the existing ownership and collision checks.
6. `verifiedStagesPresent`.
7. `publish`:
   1. `loadAndVerify` for each stage not yet VERIFIED;
   2. `verifyPresent` for **every** stage, then LOADING→VALIDATING;
   3. `verifyPresent` for every stage again, then VALIDATING→PUBLISHED;
   4. the pointer.
8. Release, once the ledger confirms PUBLISHED.

The other states:
- VALIDATING: `checkRecorded`, acquire, then `publish` with the presence check before PUBLISHED.
- PUBLISHED: complete the pointer, then release the recorded resources.
- ABANDONED: release only.

**Release loader:** `VectorLoader.load` only consumes. It never writes a binding and never calls
`createIndex`. Its `ensureIndex` was removed. It fails, and never falls back to creation, when the
target is missing or has changed. There is no provisioner in main source; fixture provisioning lives
in test source (E2).

**Presence failure:**
- Inside `publish`: LOADING→FAILED or VALIDATING→FAILED, both supported transitions. No PUBLISHED, no
  pointer, and the locks stay held.
- Before dispatch: the outcome is `NotPresent`, and the ledger is unchanged.

**What `verifyPresent` reads, per stage** (read-only, using each stage's original inputs and ports):

| Stage | Reads |
|---|---|
| GraphStage (production) | Every planned node and relationship, which must equal its load row |
| VectorStage (production) | `getIndex`; the binding v2, which must equal the expected one; every key through `getVectors`, with content hash; each text object |
| S3 stage (test) | `_COMPLETE.json`, the manifest, then every artifact against its checksum |
| DynamoDB stage (test) | Every expected item, read back |

## 5. Operation traces and counts

**Counting groups** (all counted at method entry, per `execute`):
- **A:** coordination. Split as (ledger puts, ledger updates, TARGETS, locks).
- **B:** stage data writes.
- **P:** provisioning, meaning binding writes plus `createIndex`.
- **C:** pointer writes.

### Case 1: invalid final target or binding

Run as a fresh load and as a FAILED resume with recorded v2 targets. There are 17 breaks in each loop.

| Break on the final target | Fresh: outcome | Fresh: A split | Resume: outcome | Resume: A split | B/P/C |
|---|---|---|---|---|---|
| Index absent | GuardStopped, TARGET_UNAVAILABLE | (5,0,1,6) | GuardStopped | (5,0,0,3) | 0/0/0 |
| `getIndex` Left (4 failure classes) | GuardStopped, READ_FAILURE | (5,0,1,6) | GuardStopped, READ_FAILURE | (5,0,0,3) | 0/0/0 |
| Index of another definition | GuardStopped, INDEX_DEFINITION_INCOMPATIBLE, no `getVectors` | (5,0,1,6) | GuardStopped, same | (5,0,0,3) | 0/0/0 |
| Binding Left | TargetReadFailed | (5,0,0,0) | GuardStopped, READ_FAILURE | (5,0,0,3) | 0/0/0 |
| Binding absent, malformed, non-canonical, wrong definition, wrong model or generation fingerprint, wrong bucket, wrong index, wrong release, legacy v1 | TargetsRefused | (5,0,0,0) | GuardStopped, refused | (5,0,0,3) | 0/0/0 |

**Positive control,** through the same driver and spies:
- Fresh run: Published, counts 35/21/1, P=0. The pins equal the SHA-256 of the actual bytes.
- Resume: Published, counts 22/2/1, P=0.

**Example trace (fresh run, index absent):** ledger puts ×5 → binding reads ×2 → TARGETS put → lock
put and update ×3 → guard reads (graph node ×3, relationship ×2, topic getIndex, topic binding, topic
getVectors, profile getIndex, profile binding) → stop. Counts: A=12, B=0, P=0, C=0.

### Case 2: target lost after partial writes

V1 = `adv-guarded-topic-v1` and V0 = `adv-guarded-topic-v0` are distinct physical indexes that share
one fingerprint.

**I1 — loss at entry to the S3_VECTORS stage**

| Step | Result | A/B/C |
|---|---|---|
| Before the loss | S3 and Neptune data written | 23/9/0 |
| Vector stage | `getIndex` returns None; the stage and the run go to FAILED; no pointer, locks held | 2/0/0, P=0 |
| Resume while the index is missing | GuardStopped, TARGET_UNAVAILABLE | 7/0/0 |
| Resume after a same-name empty recreation (the stage was FAILED, not VERIFIED) | Reloads and publishes, as a restoration (E3) | 23/8/1, P=0 |

**I2 — loss after the vector stage is VERIFIED**

| Step | Result | A/B/C |
|---|---|---|
| Before the loss | Data written | 26/15/0 |
| Run continues | The DynamoDB stage writes; the presence check before VALIDATING fails; LOADING→FAILED; no pointer, locks held | 3/2/0 |
| Resume while the index is missing | GuardStopped | 7/0/0 |
| Resume declaring V0 | TargetsRefused | 5/0/0 |
| Empty V1 recreated | **NotPresent**, so the old VERIFIED stage is not satisfied | 7/0/0 |
| Identical restoration | Published; the documented E3 limit | 17/0/1 |

**I3 — VALIDATING recovery**

| Step | Result | A/B/C |
|---|---|---|
| Setup: crash at the VALIDATING→PUBLISHED update | Run left in VALIDATING | 30/17/0 |
| Recovery, with V1 lost | The presence check before PUBLISHED fails; VALIDATING→FAILED; no pointer | 6+7/0/0 |
| Resume while the index is missing | GuardStopped | 7/0/0 |
| Empty recreation | NotPresent | 7/0/0 |
| Identical restoration | Published | 17/0/1 |

Across all of Case 2, P=0.

### Other checks

**E7, direct `VectorLoader.load`:** with nothing provisioned, with only the binding, or with only the
index, every vector is rejected, with 0 `createIndex`, 0 binding writes and 0 `putVectors`. With both
provisioned: Created, with P=0.

**E1, E4, E6:**
- E1: an etag-only change → the resume publishes.
- E4: a substituted release or digest → TargetsRefused, with 0 B/P/C.
- E6: a nonterminal run with a v1 item → TargetsRefused, no lock touched. A terminal run with a v1 item
  releases only the recorded resources.

**R7 compatibility, contention and terminal regressions:** kept, and passing.

## 6. Gate results

| Gate | Result |
|---|---|
| S9 compile | main compiles; the expected adversarial breaks were fixed in T6 |
| T6 | focused 44/44; storage/test 578/579 (one module fixture-baseline failure) |
| S10 | the fixture-baseline failure is repaired; storage/test 579/579, confirmed by the orchestrator's rerun |
| S11 + T7 | doc golden + PreWriteGuardSpec 32/32; ProvisionedRelease 12/12; storage/test 579/579 |
| Final `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **exit 0, 7,042 tests** (storage 579) |

## 7. Review verdict

| Review | Verdict | Findings |
|---|---|---|
| R8 (record 045) | APPROVE | No correctness, data-loss or security defect. Low findings R8-1 to R8-4. |
| R9 (record 048) | APPROVE | R8-1 to R8-4 resolved. One new Low finding, R9-1. |

R8 also accepted that the VALIDATING branch does not rerun the strict guard. That branch makes no data
write; `checkRecorded` and `verifyPresent` cover it.

## 8. Remaining limitations and open points

**Guarantee scope.**
- The zero-write and zero-provisioning guarantee holds at `execute` only.
- `VectorLoader.load`, `GraphStage`, `VectorStage` and `NeptuneGraphLoader.load` remain directly
  callable. The release loader no longer provisions, but those direct calls are not guarded.

**Physical identity (E3).**
- Content verification is not proof of physical incarnation.
- A same-name recreation is indistinguishable through these ports:
  - with identical content it publishes;
  - under a non-VERIFIED stage it is treated as a restoration and reloaded.
- `getIndex` exposes no identity or ARN.

**Ports.** There is no versionId support and no graph-target existence check in the port.

**Dependencies.**
- Target stability between verification and publication depends on P12 and P14. The publication
  check is a local observation only.
- Provisioning and restoring targets belong to P12 and P14, under separate authorization.
- Switching to another physical index requires a new run.
- No destructive cleanup is authorized.

**Provisional contracts.** The generation and fingerprint representation is provisional, pending the
shared P8 contract.

**Design points for the owner.**
- One physical index serves exactly one release, because the binding key is bucket plus index.
- The standalone `PreWriteGuard.check` still reads the legacy v1 binding location, as a diagnostic.
- A `NotPresent` result before dispatch leaves a LOADING run unchanged. The operator route
  LOADING→FAILED→ABANDONED applies.

**Carried forward.**
- R9-1 (Low): `STORAGE.md:1788` still shows the three-argument `execute` signature. The correct
  signature appears at `:1793` and `:1822`.
- From earlier orders: R7-1, R7-2, R3-3, R4-1, L1-L4, and the guard drift risk.
- R5-1 is resolved here, since the `PreWriteGuard` scaladoc was corrected.

**Verification gaps.**
- Every result comes from fakes. Real AWS error mapping, `getIndex` identity, versioning and
  cross-service races are unverified.
- Index loss, recreation and restoration are modeled by test layers, because the fake cannot delete an
  index.

**Process.**
- WO-7C-4 had no guard or classifier denial.
- PD-7C-1 to PD-7C-4 remain open.
- PD-7B-1 to PD-7B-4 are tracked separately.

## 9. Not authorized

- Acceptance, staging, commit, merge or push.
- Terraform, target provisioning, restoration, promotion or retirement.
- AWS or provider calls, or spending.
