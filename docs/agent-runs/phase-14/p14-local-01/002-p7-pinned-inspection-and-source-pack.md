# Record 002 — Pinned P7 inspection (addendum §1) and the source pack for deploy-engineer

- **Author:** main orchestrator, 2026-11-14.
- **Method:** read-only inspection through Git objects (`git show`, `git grep`, `git rev-parse`) in the shared repository. The Phase 5 checkout was not switched, and nothing was merged, cherry-picked or imported. **No test was executed.** Tests were read by name only, and the gate results cited are the exit files committed at the pin.

## 1. Pin

| Item | Value |
|---|---|
| Commit | `1581466181be4eac23bd164497bdb3dd8c1800d6`. Resolves locally, and its branch `phase-07-storage-local` is checked out at `/home/namkhanh/ScholarChain-phase07-storage` |
| Subject | "phase-07 storage-engineer: require provisioned release targets" (WO-7C-4), 44 paths |
| Acceptance | Record 051 §1 at the pin, the human's verbatim decision: local acceptance of WO-7C-4 and one local commit. "Merge, push, Terraform, provisioning, restoration, promotion, retirement, AWS/provider execution and spending remain separately authorized." |
| Committed gate exits | `gates/check-7c4/check.exit` = `0`; `gates/S10/storage-test.exit` = `0`. Record 051 cites a 7,042-test Java 17 gate. **Read from committed files, not re-run here.** |
| Data mode | STORAGE.md L2088-2090 at the pin: "LOCAL FIXTURE RESULTS over fakes, AWS RESULTS: NOT RUN. Real error mapping, identity, versioning and race behavior are unverified." |

## 2. Source pack (verbatim copies for roles that cannot run `git show`)

- **Directory:** `sources/` next to this record. `sources/MANIFEST.sha256` lists 17 files, and the manifest's own SHA-256 is `75e85735711219c3068e536fc80bae522fbac70438743b68f0df63880189dbde`.
- **Verification:** every full-file copy was checked with `git hash-object --no-filters` against `git rev-parse <commit>:<path>`. The result was 14 OK, 0 different.

| Copy | Source | Blob |
|---|---|---|
| `p7-1581466/IndexBinding.scala.txt` | `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala` | `e1abb1e3…` |
| `p7-1581466/GuardedRun.scala.txt` | `…/storage/replay/GuardedRun.scala` | `14dabc53…` |
| `p7-1581466/PreWriteGuard.scala.txt` | `…/storage/replay/PreWriteGuard.scala` | `e6e0b53d…` |
| `p7-1581466/VectorLoader.scala.txt` | `…/storage/vectors/VectorLoader.scala` | `57f7b9ec…` |
| `p7-1581466/ObjectStore.scala.txt` | `…/storage/s3/ObjectStore.scala` | `f77e1f31…` |
| `p7-1581466/VectorStore.scala.txt` | `…/storage/vectors/VectorStore.scala` | `b94e3cd3…` |
| `p7-1581466/051-wo-7c-4-acceptance-and-commit.md.txt` | `docs/agent-runs/phase-07/phase-7c/051-…md` | `aec1a8b6…` |
| `p7-1581466/STORAGE.md-L1925-2093.txt` | `modules/storage/STORAGE.md`, the "Provisioned release targets" section | excerpt by line range (`sed -n 1925,2093p`) |
| `p7-1581466/committed-gate-exits.txt` | the two `.exit` files above | derived |
| `p7-1581466/test-name-index.txt` | `test("…")` lines of `ProvisionedReleaseAdversarialSpec`, `GuardedRunSpec` and `VectorLoaderSpec` | derived; names only |
| `p10-632801a/*.json` (6 files) | `modules/services/src/test/resources/p10-examples/` at `632801a` | e.g. `query-response-sync.json` `d5aa94b7…` |
| `p10-632801a/027-…md.txt` | P10 handoff record 027 | `0f86c61a…` |

## 3. Facts at the pin (symbols, schema versions, behavior)

### 3.1 Binding v2

- **Symbols:** `IndexBinding.SchemaVersion = "storage-vector-index-binding-v2"` (IndexBinding.scala:79); `LegacySchemaVersion = "…-v1"`, refused on the release path (L225-226).
- **Fields (exact set, L83-99):**
  - `schemaVersion`, `releaseId`, `logicalIndex`, `bucket`, `indexName`;
  - `dataType`, `dimension`, `distanceMetric`, `nonFilterableMetadataKeys`;
  - `metadataSchema`, `embeddingModel`, `embeddingConfigRevision`;
  - `generation{logicalIndex,fingerprintId}`, `modelFingerprint`, `declaredMode`.
- **Reader `IndexBinding.parse` (L216-303)** checks, in order:
  1. UTF-8 and JSON object;
  2. a v1 schema is refused;
  3. the key set equals the field set exactly;
  4. typed decoding;
  5. `problems`:
     - `releaseId` and `bucket` name grammar: 1-63 characters of `[a-z0-9][a-z0-9._-]*`;
     - `logicalIndex` is a known `VectorIndexKind`;
     - `nonFilterableMetadataKeys` equals `MetadataSchema.NonFilterableKeys`;
     - `metadataSchema` equals `MetadataSchema.Version`;
     - `generation.logicalIndex` equals `logicalIndex`;
     - both fingerprints match `efp1-` + 64 lowercase hex characters, syntax only and never recomputed;
     - `IndexDefinition.problems`;
     - `EmbeddingPin.problems`;
  6. **the bytes equal the canonical rendering** (pretty canonical JSON, sorted keys, two-space indent, one final LF; L72-73, L296-297).
- **Location:** semantic-context zone, `vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json` (L103-104). There is one object per physical index.
- **Producer boundary:** IndexBinding.scala L25-27 says "P12 provisions the index, P13 packages and P14 publishes the binding; storage only reads and checks it". STORAGE.md says there is no main-source provisioner; tests use `scholarchain.storage.fixture.Provisioning` (test source only).

### 3.2 `run-targets-v2`

- **Symbols:** `GuardedRunCoordinator.TargetsRecordTypeV2 = "run-targets-v2"`, sort key `TARGETS`, built by `targetsItemV2` (GuardedRun.scala:368-396). It is decoded by `decodeTargets`; each pin must be exactly `{bucket, indexName, bindingKey, bindingSha256, etag}`, the digest must be valid, the key must equal `relativeKey(bucket, indexName)`, and pins must be in order.
- **Write:** only a PLANNED run writes it, after `pinBindings` reads every binding. A missing binding gives `TargetsRefused` "…the target is not provisioned". A read `Left` gives `TargetReadFailed`. An invalid or different binding gives `TargetsRefused`. The digest pinned is the SHA-256 of the **actual bytes read** (`o.content.checksum`). The item is written create-only.
- **Hash:** `contentHash` over runId, releaseId, resources and each pin's `bucket/indexName/bindingKey/bindingSha256`. The **etag is excluded and never compared** (E1).
- **Resume:** LOADING, FAILED and VALIDATING require an equal v2 item, etag aside (`checkRecorded`). A v1 item refuses a guarded resume. A resume cannot substitute the release or a binding digest.

### 3.3 Ports

- **`ObjectStorePort`** (ObjectStore.scala):
  - `putIfAbsent`, create-only; `PutOutcome.Written(etag)` or `PreconditionFailed` (412 model). It does not compare existing bytes.
  - `get` returns `StoredObject(content, etag)`.
  - `list`.
  - **There is no overwrite, no delete and no versionId.**
- **`VectorStorePort`** (VectorStore.scala):
  - `createIndex`;
  - `getIndex` returns `Option[IndexDefinition]` only (**no ARN, creation identity or versionId**);
  - `putVectors` (an existing key is overwritten completely);
  - `getVectors`;
  - `queryVectors`;
  - no delete.
- A search for `versionId|VersionId` in `modules/storage/src/main` at the pin returned no match.

### 3.4 Loader, guard and coordinator

- **`VectorLoader.checkIndex` (L218-232) and `checkBinding` (L237-277):** read-only. An absent index gives `Rejected` "the loader never creates an index". An absent binding gives `Rejected` "the loader never writes one".
- **`VectorLoader.load` (L374-):** checks the binding, then the index, before writing any vector.
- **`PreWriteGuard.checkProvisioned` (L323-355, `strictPart` L388-):**
  - an absent index is `TARGET_UNAVAILABLE`;
  - an absent binding is `BINDING_MISSING`;
  - a digest different from the pin is `BINDING_CONFLICT`;
  - an invalid binding is `BINDING_MALFORMED`;
  - a field difference is `BINDING_CONFLICT`;
  - an observed definition different from the binding's is `IndexDefinitionIncompatible`;
  - every `Left` is a read failure;
  - the guard does not retry and collects every reason.
- **`GuardedRunCoordinator.execute` (GuardedRun.scala:654-):** the guard runs under the load locks before the first data write. `VectorStage.verifyPresent` runs before LOADING→VALIDATING and before VALIDATING→PUBLISHED.
- **STORAGE.md "Content, not physical incarnation (E3)" (excerpt L≈2058-2068):**
  - An index deleted and recreated with identical contents, or a binding rewritten with identical bytes, is indistinguishable through these ports.
  - A recreated empty index is detected only for an already VERIFIED vector stage.
  - For a PENDING, LOADING or FAILED vector stage, a same-name recreation with identical binding bytes "is treated as restoration: the stage reloads its documents, and the run publishes after both presence checks pass".
- **STORAGE.md "Target stability and recovery":**
  - "Stability between verification and publication depends on P12/P14 not changing the targets. Storage cannot enforce it."
  - A lost or changed target means restoring through P12/P14 under separate authorization, or abandoning the run.
- **API boundary:** the guarantees hold only at `GuardedRunCoordinator.execute`. `VectorLoader.load` is public, consume-only, unguarded and unlocked.

### 3.5 Test names read (not executed)

From `test-name-index.txt`:
- `ProvisionedReleaseAdversarialSpec`:
  - "Case 1 positive control…";
  - "Case 2 I1: V1 lost after earlier stages wrote data, before the vector stage";
  - "Case 2 I2: V1 lost after vector verification, before publication";
  - "Case 2 I3: V1 lost during VALIDATING recovery";
  - "E1: an etag-only change with an equal binding digest passes the resume";
  - "E4: a resume cannot substitute the release or the binding digests";
  - "E6: terminal v1 cleanup…".
- `GuardedRunSpec`:
  - "S9 Case 1 FAILED resume: a removed or replaced binding is refused; identical bytes pass";
  - "S9 I1/I2 a binding lost before VALIDATING fails publication; refused while missing";
  - "S9 a recreated empty index does not satisfy a VERIFIED vector stage on resume";
  - "S9 I3 VALIDATING recovery with a lost target moves the run to FAILED, no pointer".

## 4. Verification of the five HQ statements

| HQ statement | Verdict at pin | Source |
|---|---|---|
| Each physical vector index belongs to one release | **MATCHED (by binding content and location)**. The binding names one `releaseId` and lives at a per-bucket/per-index key, so "one physical index therefore serves one release" (STORAGE.md). The human accepted "release-exclusive physical indexes" in record 051. **Limit:** exclusivity rests on binding immutability. Storage writes no binding, so who may write that key is a P12/P13/P14 control, not a P7 one. | IndexBinding.scala:103-104; STORAGE.md excerpt; 051 §1 |
| The loader consumes an already published binding | **MATCHED.** `checkBinding` and `checkIndex` are read-only, and the loader never writes a binding or calls `createIndex`. | VectorLoader.scala:216-277 |
| run-targets-v2 pins the SHA-256 of each binding | **MATCHED.** It pins the SHA-256 of the actual bytes read at PLANNED. The etag is diagnostic and excluded from the hash. | GuardedRun.scala:253-264, 368-396, 766-809 |
| Current ports can establish equivalent content after restoration | **MATCHED, with a caveat.** Content equivalence is checked (binding digest and fields, index definition, and for VERIFIED stages, vector keys and hashes). For non-VERIFIED stages, an empty recreated index plus identical binding bytes is accepted as restoration and reloaded. | STORAGE.md E3 |
| versionId is not supported | **MATCHED.** No versionId exists in any port or in `src/main`. | ObjectStore.scala; VectorStore.scala; grep |

None of these verdicts is evidence that P12, P13 or P14 integration exists. **AWS behavior is NOT RUN at the pin.**
