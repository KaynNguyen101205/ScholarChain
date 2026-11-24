# Record 043: T6 report (test-engineer, WO-7C-4) and orchestrator verification

## 1. T6 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE. The agent states it did not open any S9-changed module test or record 042.

**New files:**
- `AdversarialProvisioning.scala`: the shared test-side helper (E2). It provides:
  - a synthetic `efp1-…` fingerprint;
  - binding declarations;
  - `IndexBinding.expected`;
  - `provision`, which calls `createIndex` and publishes the v2 binding through the raw fakes. Either
    half can be left out.
- `ProvisionedReleaseAdversarialSpec.scala`: 11 tests.

**Adapted files and why:**
- **`GuardedRunAdversarialSpec`:**
  - New write group P (binding writes and `createIndex`).
  - Backends that provision at construction.
  - Incarnation and etag layers placed below the spies.
  - `verifyPresent` added on the S3, DynamoDB and counting test stages.
  - Calls go through `exec` with the release.
  - `assertGuardBeforeData` changed from "the window equals the guard reads" to "the window starts with
    the guard reads". On resume, the presence reads for VERIFIED stages follow the guard in the same
    write-free window.
  - T1b/T1c adjusted because the indexes are now provisioned.
  - Four new rejection cases.
  - The T5 control now seeds a v2 TARGETS item.
  - The R7 regressions are kept and pass.
- **`CrossStoreAdversarialSpec`:**
  - Calls go through `exec`.
  - The crash count subtracts the provisioning persists.
  - The order marker moved from `createIndex` to `putVectors`, and the test asserts P=0.
- **`PreWriteGuardAdversarialSpec`:** fixtures seed the raw state the old loader left behind (index,
  legacy v1 binding, v2 binding). T5 now asserts no `createIndex` call.
- **`RetryAdversarialSpec`, `VectorStoreAdversarialSpec`, `ContentOracleAdversarialSpec`:** they
  provision before calling `load`.

**Results:**
- Focused suites: 44/44 (ProvisionedRelease 11, GuardedRunAdversarial 21, CrossStoreAdversarial 12).
- `storage/test`: **578/579**. The one failure is a module test owned by storage-engineer:
  - Test: `GuardedRunSpec`, "missing, mismatched or ambiguous declarations are rejected with no store
    call".
  - Assertion at `:541`: "4 did not equal 0 missing vector stage".
  - The agent's own adversarial case for a missing S3_VECTORS stage passes, with Rejected, an empty
    trace and `WriteTally(0,0,0)`.

**Case 1, fresh load. The final target is the profile index.**

| Break | Outcome | A split | B / P / C |
|---|---|---|---|
| Index absent | GuardStopped, TARGET_UNAVAILABLE | (5,0,1,6) | 0 / 0 / 0 |
| Binding read Left | TargetReadFailed | (5,0,0,0) | 0 / 0 / 0 |
| Binding absent, malformed, non-canonical, wrong definition, wrong model fingerprint, wrong generation, wrong bucket, wrong index, wrong release, legacy v1 | TargetsRefused | (5,0,0,0) | 0 / 0 / 0 |

**Case 1, FAILED resume with matching v2 targets.**
- All 12 breaks end GuardStopped: Left gives a read failure, and the rest are refusals on the profile
  index.
- A split is (5,0,0,3) and B/P/C is 0/0/0. `verifyPresent` never ran.

**Positive controls:**
- Fresh run: Published, 35/21/1 with P=0. The pins equal the SHA-256 of the actual binding bytes.
- Resume: Published, 22/2/1 with P=0. No TARGETS write.

**Case 2. V0 and V1 are distinct physical indexes with the same fingerprints.**

*I1: the index is lost after the S3 and Neptune stages wrote, before the vector stage.*

| Step | Result | Counts | Notes |
|---|---|---|---|
| Before the loss | Earlier stages wrote | 23/9/0 | |
| Vector stage after the loss | FAILED | 2/0/0 | P=0, no pointer, locks held |
| Resume while the index is missing | GuardStopped | 7/0/0 | |
| Resume into an empty recreated index (stage was FAILED, not VERIFIED) | Reloads and publishes | 23/8/1 | P=0 |

*I2: the index is lost after the vector stage is VERIFIED.*

| Step | Result | Counts |
|---|---|---|
| Presence check before VALIDATING | Fails, run goes FAILED, no pointer, locks held | 3/2/0 |
| Resume while the index is missing | GuardStopped | 7/0/0 |
| Resume declaring V0 | TargetsRefused | 5/0/0 |
| Empty recreated V1 | NotPresent | 7/0/0 |
| Identical restoration | Published (the E3 limit) | 17/0/1 |

*I3: the index is lost during VALIDATING recovery.*

| Step | Result | Counts |
|---|---|---|
| Presence check before PUBLISHED | Fails, VALIDATING→FAILED, no PUBLISHED, no pointer | 6+7/0/0 |
| Resume while the index is missing | GuardStopped | 7/0/0 |
| Empty recreated index | NotPresent | 7/0/0 |
| Identical restoration | Published | 17/0/1 |

Across all of Case 2, P=0: no binding write and no `createIndex` fallback.

**E7, direct `VectorLoader.load`.**
- With nothing provisioned, with only the binding, or with only the index: 0 `createIndex`, 0 binding
  writes, 0 `putVectors`, and every vector rejected.
- With both provisioned: Created, P=0.

**What `verifyPresent` reads, per stage.** It runs twice, before VALIDATING and before PUBLISHED, and
each call is read-only.

| Stage | What it reads |
|---|---|
| S3 (test stage) | `_COMPLETE.json`, the manifest, then every artifact against its checksum |
| NEPTUNE (production) | Every planned node and relationship, compared with its load row |
| S3_VECTORS (production) | Per index: `getIndex`, the binding v2, every key, and each text object |
| DYNAMODB (test stage) | The ArtifactRegistry items |

**E1, E4, E6.**
- E1: an etag-only change lets the resume publish (22/2/1).
- E4: a substituted release, or substituted binding digests, gives TargetsRefused with B/P/C 0/0/0.
- E6:
  - a nonterminal run with a v1 record gives TargetsRefused, and no lock is touched;
  - a terminal PUBLISHED or ABANDONED run with a v1 record releases exactly the recorded resources. A
    different set supplied by the caller stays held.

**Observation the agent flagged for the reviewer.**
- In I1, a vector stage that is FAILED (not VERIFIED) reloads into a recreated empty index with the
  same definition and binding, and the run publishes.
- The agent considers this consistent with E3's content-only verification and asks the reviewer to
  confirm it is intended.

## 2. Orchestrator verification

- **Hashes.** `gates/T6/t6-files.sha256` holds 8 adversarial paths. Every S9 path is byte-identical
  to `gates/S9/s9-files.sha256`.
- **The one module failure.** The test runs every rejection case on a `new World`. S9 changed that
  World to provision its fixture indexes at construction, through the raw backends. That is likely
  why the raw counters `w.b.objects.putCallCount` and `tables.writeCallCount` are no longer 0 before
  `exec`.
  - This is the orchestrator's reading of the code. It has not been verified by a run.
  - The failure is routed to storage-engineer as **S10**.
- **The I1 observation** is routed to R8 for review.
