# Record 041: human approval of WO-7C-4 with amendments, and the work order

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2 and 3 are the orchestrator's work order.
- Record 040 is the archived plan. Where the two differ, this record governs.

## 1. The human's decision (verbatim, received 2026-11-14)

> I approve local implementation, testing and review of WO-7C-4 with the amendments below. Use baseline 9fb9d5f0a02530a9badc79c62cc2668f0a33b37f. Archive the plan as record 040 and record these amendments separately before editing.
>
> E1: Pin the binding's actual bytes by SHA-256. Keep etag as diagnostic metadata. A changed etag alone must not override a successful comparison against the pinned byte digest. Document the missing versionId support.
>
> E2: Put fixture provisioning helpers in test source, shared within the existing test/build boundaries where practical. Avoid adding a main-source VectorIndexProvisioner for future tooling. P12 owns physical provisioning, P13 packaging, and P14 authorized binding publication.
>
> E3: Accept the current port limitation. Verify required data before publication and on resume of VERIFIED stages. Explicitly distinguish content verification from proof of physical incarnation. A recreated index with identical contents is indistinguishable through these ports.
>
> E4: Use an explicit caller-supplied releaseId, pinned durably to the load run. Do not require releaseId == ledger runId. Validate that every target binding in the plan agrees with this pinned release and that resumes cannot substitute the release or its binding digests.
>
> E5: Keep generation and modelFingerprint distinct. Reuse the P8 representation GenerationId(logicalIndex, fingerprint) and its existing fingerprint value as reference data. Do not invent another fingerprint algorithm or require a cross-branch production dependency. State any local representation as provisional pending the shared contract.
>
> E6: Approve TARGETS v2 with immutable binding pins. Nonterminal v1 runs must refuse guarded resume because their binding pins are unavailable. Preserve terminal lock cleanup from recorded v1 resources, without adopting caller-supplied targets. Keep legacy missing-TARGETS handling and R7-1 separate.
>
> E7: Approve the listed test adaptations within each owner's scope. In addition to the entry-point scenarios, test direct VectorLoader.load to establish that it never writes a binding or creates an index.
>
> Preserve Left/read-failure outcomes for binding and target reads. Missing or incompatible resources are refusals. All prevent dispatch.
>
> Implement the planned read-only verifyPresent checks using each stage's original inputs and ports. Cover pre-publication checks and VALIDATING recovery. Demonstrate with spies that the checks actually read required data, including S3 and DynamoDB stages. Report precisely what each stage verifies.
>
> Execute Case 1 for fresh loads and FAILED resumes, including the final target/binding failures, with zero data writes, zero provisioning calls and zero publication pointers. Count coordination separately.
>
> Execute Case 2 at I1–I3. Show failed publication, retained locks, refusal while the target is missing, refusal for a recreated empty index when the old stage is VERIFIED, and the documented limits of an identical-data restoration. Use distinct V0/V1 physical indexes even with the same fingerprint.
>
> Preserve the R7 compatibility, contention and terminal regressions. Obtain independent review and run the final Java 17 sbt check on the stabilized snapshot. Keep all authored edits within the existing Edit/Write ownership rules.
>
> Return an English acceptance package with exact changed paths, binding bytes/schema, durable pins, operation traces, gate results, review verdict and remaining limitations. Stop before acceptance, staging or commit. Cloud operations and spending remain separately authorized.

## 2. Reference data for E5 (orchestrator, read-only)

The orchestrator read P8's types with `git show` from the shared object store. No other worktree was
opened.

**Source:** `phase-08-embedding-local` at `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36`.

**`GenerationId`** is defined in `modules/storage/src/main/scala/scholarchain/storage/embedding/LocalGenerationStore.scala:11`:
- It is `final case class GenerationId(logicalIndex: LogicalIndex, fingerprintId: String)`.
- Its `value` is `logicalIndex.name + "/" + fingerprintId`.
- The file is marked "LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration
  contract".

**`EmbeddingFingerprint.id`** is defined in `.../embedding/EmbeddingModel.scala:107-175`:
- The ID is `efp1-` followed by 64 lowercase hex characters.
- The hex is the SHA-256 of `IdHash.preimage` with tag `scholarchain.p8l1.embedding-fingerprint`
  and scheme `v1`.
- The hashed fields, in order: provider, modelId, modelVersion, dimension, distanceMetric wire,
  normalization, inputType, dataType wire, renderPolicyVersion, chunkPolicyVersion.

**How storage uses this:**
- Storage does not depend on that branch.
- A provisional local representation mirrors the P8 one. Storage treats the fingerprint ID as an
  opaque value with a syntactic check of `efp1-` plus 64 hex characters, and does not recompute it.
- The binding keeps the generation as `{logicalIndex, fingerprintId}`. It keeps the model
  fingerprint as a separate field.
- Both are pending the shared contract.

## 3. Work order WO-7C-4

Build variant: storage only (Scala 3). There is no cross-branch production dependency.

### S9: storage-engineer

**Paths:**
- **Main code:**
  - `replay/GuardedRun.scala`
  - `replay/PreWriteGuard.scala`, including the R5-1 scaladoc fix
  - `replay/CrossStore.scala`
  - `vectors/VectorLoader.scala`
  - new `vectors/IndexBinding.scala`, the v2 schema and reader
  - `vectors/VectorIndex.scala`, only if needed
- **Test fixture:** a test-source provisioning helper under
  `modules/storage/src/test/scala/scholarchain/storage/...`.
- **Module tests:**
  - `GuardedRunSpec`
  - `PreWriteGuardSpec`
  - `PublishedRunGateSpec`
  - `StageHarness`
  - `VectorFilterSpec`
  - `VectorLoaderSpec`
  - `VectorValidationSpec`
  - `CrossStorePublisherSpec` and `FourStoreReplaySpec`, as affected
- **Documentation:** `STORAGE.md`.

Any other existing file: stop and report. There is no `RunLedger.scala` change and no port-trait
change.

**Specification:** record 040 §3 as amended by §1 above.

1. **Binding v2** (`storage-vector-index-binding-v2`):
   - It holds:
     - `releaseId`, supplied by the caller;
     - `logicalIndex`, `bucket`, `indexName`;
     - the definition fields;
     - `metadataSchema`, `embeddingModel`, `embeddingConfigRevision`;
     - `generation {logicalIndex, fingerprintId}`, and a separate `modelFingerprint`, both as
       provisional representations;
     - `declaredMode`.
   - It uses canonical JSON.
   - The reader validates every field and refuses v1 or unknown bytes on the release path.
   - The binding object location must distinguish physical indexes, so that V0 and V1 never share
     one.
2. **Release declaration:**
   - Each `VectorStage` declares its expected binding: release, bucket and index, generation and
     model fingerprint.
   - `execute` takes an explicit `releaseId`.
   - Every vector target's binding must agree with that release.
3. **`run-targets-v2`:**
   - It is created create-only only in PLANNED, before any lock.
   - It records:
     - the lock resources;
     - `releaseId`;
     - per vector target: bucket, index, binding reference, binding SHA-256 (the authoritative
       pin) and etag (diagnostic only).
   - LOADING, FAILED and VALIDATING require an exact match on everything except the etag.
   - A changed etag with an equal digest passes.
   - A v1 item on a nonterminal run is refused on guarded resume.
   - Terminal PUBLISHED and ABANDONED cleanup uses the v1 or v2 recorded resources. It never uses
     caller input.
   - Missing-TARGETS handling and R7-1 are unchanged.
4. **Strict guard mode for `execute`:**
   - `getIndex` → None is a refusal (target unavailable).
   - Any `Left` from a target or binding read is a read failure.
   - A binding that is absent, unreadable, malformed, or mismatched on digest, definition,
     fingerprint, physical identity or release is a refusal.
   - The observed definition is compared with both the plan and the binding.
   - The existing ownership and collision checks stay.
   - An empty provisioned index passes.
   - The standalone default mode is unchanged.
5. **Consume-only `VectorLoader.load`:**
   - It never writes a binding and never calls `createIndex`.
   - It checks existence and definition through `getIndex`, and the binding through a read.
   - A disappearance gives a failure, never a fallback to creation.
   - It has no main-source provisioner (E2).
6. **`verifyPresent()` on every `PlannedStageLoader`:**
   - It is read-only and uses the stage's original inputs and ports.
   - S3: open the run and verify the manifest and checksums.
   - Graph: read every planned element and check it is equal.
   - Vectors: `getIndex`, the binding digest, then every key and its content hash.
   - DynamoDB: read back every expected item.
   - The internal `publish` calls it for all stages, including VERIFIED ones:
     - before LOADING→VALIDATING;
     - before VALIDATING→PUBLISHED, which also covers VALIDATING recovery.
   - On failure: LOADING or VALIDATING moves to FAILED (both supported transitions), with no
     PUBLISHED and no pointer. The locks stay held, and the affected stages and targets are reported.
   - A resume runs the strict guard plus `verifyPresent` on the VERIFIED stages before any new data
     write.
7. **Documentation:**
   - API boundary: `execute` versus the direct APIs.
   - Content verification versus proof of physical incarnation.
   - The versionId gap.
   - The provisional generation and fingerprint representation.
   - The dependency on P12/P14 for target stability.
   - Recovery: restore through P12/P14 under separate authorization, or abandon and start a new run.
   - That this order authorizes no destructive cleanup.

**Gates:**
- `scalafmtOnly` on the changed files.
- The format checks.
- `storage/compile`.
- `storage/Test/compile`. Expected adversarial compile breaks are reported, not edited.
- The focused module suites, if the test tree compiles.

### T6: test-engineer

**Scope:** `tests/adversarial/storage/**`, including a shared test-side provisioning helper where
practical.

- Adapt these fixtures to provision through the test helper: ContentOracle, GuardedRun, PreWriteGuard,
  Retry, VectorStore and CrossStore.
- Add `ProvisionedReleaseAdversarialSpec`:
  - Case 1, fresh and FAILED resume;
  - Case 2 at I1-I3, with V0 and V1 as distinct physical indexes on the same fingerprint;
  - a direct `VectorLoader.load` test showing zero binding writes and zero `createIndex` calls;
  - spies showing that `verifyPresent` reads the S3, graph, vector and DynamoDB data;
  - A/B/P/C counts at method entry.
- Keep the R7 compatibility, contention and terminal regressions.

### Then

1. R8, a read-only code-reviewer review.
2. Repairs and refresh, as needed.
3. The final JDK 17 `check`.
4. The acceptance package.

There is no acceptance, staging or commit.

### Process rules (carried forward)

- Edit or Write only. No Bash or python writers. No Scala source text in Bash commands.
- Stop on any denial.
- No writes outside the project.
- No log files.
- No git writes.
- One sbt process at a time.
