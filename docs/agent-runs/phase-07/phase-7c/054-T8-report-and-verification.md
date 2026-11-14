# Record 054: T8 report (test-engineer, WO-7C-5) and orchestrator verification

## 1. T8 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE.
- New file: `IndexBindingToolAdversarialSpec.scala`, with 2 tests. No other file changed.
- The spec reuses `AdversarialProvisioning` and `GuardedRunFixtures` unchanged. It adds a local
  `CaptureBindingReads` layer below a `SpyObjects` spy so that the binding bytes returned to the
  coordinator can be inspected.
- The agent states it did not open `IndexBindingToolSpec.scala` or record 053.

**Method:**
- The tool runs in-process, through `IndexBindingTool.run(Vector("render", in, out))` and then
  `run(Vector("verify", file))`.
- Files are written to a fresh `modules/storage/target/adv-index-binding-tool-*` directory. That is
  build output, not a source tree.
- File length and digest are computed independently from the bytes on disk, using `MessageDigest`.

**Render input:**
- synthetic JSON with shuffled keys, irregular whitespace, and a reordered `generation`;
- `releaseId` `adv-release-1`;
- bucket `adv-guarded-vector-bucket`;
- index `adv-tool-topic-v1`, topic kind;
- float32, dimension 8, cosine, CLASSIC;
- fixture fingerprints;
- `embeddingModel` `adv-model-"q"\v1`.

**Fixture setup, done before observation began:**
- the index is provisioned raw with `createIndex`, and no binding write;
- the exact file bytes are seeded raw at `IndexBinding.ref(zones, bucket, indexName)`;
- the call log is then asserted empty.

**Counts.** All counts are taken at method entry, in four groups:
- **A:** split into (ledger puts, ledger updates, TARGETS, locks);
- **B:** stage data;
- **P:** binding writes plus `createIndex`;
- **C:** the pointer.

### Item 1: the valid file

**Render, verify and digest:**

| Check | Result |
|---|---|
| `render` | exit 0, `CREATED`, bytes=898, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` |
| `verify` | exit 0, `OK`, same length and digest |
| Independent computation from disk | 898 bytes, same digest |
| Escaping | the file contains `"embeddingModel": "adv-model-\"q\"\\v1"`, which parses back to the original value |
| Canonical form | the file equals `IndexBinding.expected(...).bytes` and ends with a single LF |

**Locator:**
- bucket: `adv-local-bucket`
- key: `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`

**`execute`:**
- Outcome: Published, with stageDispatches=4.
- A=32, split (10,15,1,6). B=17, P=0, C=1. B>0 shows the spies count real dispatch.
- 5 binding reads were captured. Each was at the locator and returned bytes identical to the file.
- **The stored `run-targets-v2` `bindings[].bindingSha256` is
  `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`**, which equals the
  independent digest.

**Trace:**
1. ledger;
2. binding read;
3. TARGETS;
4. 3 locks;
5. guard reads;
6. PLANNED→LOADING;
7. S3 staging;
8. Neptune load;
9. vector stage: binding read, `getIndex`, text, `getVectors`, `putVectors`, with no `createIndex` and
   no binding write;
10. DynamoDB stage;
11. presence checks ×2;
12. `_PUBLISHED.json`;
13. 2 releases.

### Item 2: one extra LF

**Files:**

| File | Bytes | SHA-256 |
|---|---|---|
| valid | 898 | `9e8b2779…0f99` |
| extra LF | 899 | `af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` |

- The extra-LF file has length 898 + 1. Its first 898 bytes equal the valid file, and its last byte
  is 0x0A.

**`verify` on the extra-LF file:**
- exit 3;
- stderr: `INVALID … binding bytes are not the canonical rendering of their content`.

**`execute`,** on a fresh run with a fresh ledger and the same 899 bytes at the same locator:
- **Outcome:** `TargetsRefused(binding … is invalid: binding bytes are not the canonical rendering of
  their content)`.
- **No work started:** stageDispatches=0, with no acquire, guard or TARGETS write.
- **Counts:** A=5, split (5,0,0,0). B=0, P=0, C=0.
- **Binding read:** the captured read returned exactly the 899 bytes.
- **State afterwards:** no TARGETS item exists, the run stays PLANNED, and nothing is published.
- **Trace:** ledger put, 4 stage puts, ledger read, binding read.

**Gates:**
- `IndexBindingToolAdversarialSpec`: 2/2.
- `storage/test`: 587/587 in 47 suites.

## 2. Orchestrator verification

**Hashes:** in `gates/T8/t8-files.sha256`.
- `IndexBindingToolAdversarialSpec.scala`: `c3e8a182d150520ee08b2ab65023ab625c3c5048550d40da3ba47dadc022638c`.
- The four S12 paths are byte-identical to `gates/S12/s12-files.sha256`.

**Orchestrator rerun:**
- Commands: the two format checks, then `storage/testOnly` on `IndexBindingToolSpec` and
  `IndexBindingToolAdversarialSpec`.
- Result: exit 0, 8 tests run, 8 succeeded. See `gates/T8/testOnly.log`.
- The rerun printed the same lengths and digests: render and verify exit 0, 898 bytes,
  `sha256:9e8b2779…0f99`, and the stored `bindingSha256` equal to it. The extra-LF file was 899 bytes
  with verify exit 3, and its `execute` counts were 5/0/0/0.
