# Record 059: WO-7C-5 acceptance package (orchestrator)

**Status:** not accepted, not staged, not committed.
- **Baseline:** `1581466181be4eac23bd164497bdb3dd8c1800d6`.
- **Authorization:** record 052 §1.

## 1. Changed paths and the reviewed and tested hashes

Source: `gates/check-7c5/pre-check.sha256`.

| Path | Owner | Change | SHA-256 |
|---|---|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBindingTool.scala` | storage-engineer | new | `1c38c879aa414f56012b1903e947c20503f1f791fcb2e2430fe7151f828bd4be` |
| `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala` | storage-engineer | shared `decode` extracted; `parse` behavior unchanged (record 055 baseline diff) | `4312bff474d2444949274b3ed133ad0110f84c26185908b9fb229c0fcd19b634` |
| `modules/storage/src/test/scala/scholarchain/storage/vectors/IndexBindingToolSpec.scala` | storage-engineer | new, 8 tests | `59dcbef39468474257eb33a2fb6de1e4d228bc3b4c8d195752b433f858c14f66` |
| `modules/storage/STORAGE.md` | storage-engineer | new section "Binding render and verify tool" | `484b2078f4efac58ae5a74000596a6fed53b15b5f5902d1a9de8bc9b7f19b9a7` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/IndexBindingToolAdversarialSpec.scala` | test-engineer | new, 2 tests | `c3e8a182d150520ee08b2ab65023ab625c3c5048550d40da3ba47dadc022638c` |

**Evidence files:**
- records 052-059;
- the gate folders `S12`, `T8`, `S13` and `check-7c5`;
- the orchestrator's input file `gates/S12/cli/binding-input.json`.

**Unchanged:** the wire schema, every other source file, and the build.

## 2. Executable commands for P13

- **Class:** `scholarchain.storage.vectors.IndexBindingTool`.
- **Commands:** `render <input.json> <binding.json>` and `verify <binding.json>`.

Run from the worktree root on JDK 17:

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"
java -cp <the last line printed above> scholarchain.storage.vectors.IndexBindingTool render <input.json> <binding.json>
java -cp <the last line printed above> scholarchain.storage.vectors.IndexBindingTool verify <binding.json>
```

**What the classpath contains** (as reported by storage-engineer):
- the `target/scala-3.3.9/classes` directories of `modules/storage` and `modules/core`;
- these coursier jars:
  - scala3-library 3.3.9;
  - scala-library 2.13.18;
  - upickle, ujson, upack, upickle-core and upickle-implicits 4.4.1;
  - geny 1.1.1;
  - config 1.4.9.

**`sbt runMain` is unsupported:** `main` calls `sys.exit` inside sbt's JVM.

**Exit codes:**

| Code | Meaning |
|---|---|
| 0 | OK |
| 2 | Usage error |
| 3 | Invalid binding |
| 4 | I/O error |
| 5 | Output conflict; the existing file is preserved |

**Reports:**
- On success, stdout gets `render: CREATED|UNCHANGED output=… bytes=<n> sha256:<64 hex>` or
  `verify: OK path=… bytes=<n> sha256:<64 hex>`.
- Failures and warnings go to stderr.
- Nothing except the binding bytes is ever written into the output file.

**Output-file handling:**

| Case | Result |
|---|---|
| Output does not exist | Written to a temp file with mode 0644 (rw-r--r--) on POSIX, then hard-linked into place with create-new semantics. Reports CREATED. |
| Output exists with identical bytes | Reports UNCHANGED; the file is left untouched |
| Output exists with different bytes | The existing file is preserved; exit 5 |
| Output directory missing, or no hard-link support | Exit 4 |

- The temp file is removed unless the process is killed. A failed removal prints a warning and keeps
  the exit code.
- The tool does no provisioning or publication.

**How the `java -cp` form was exercised:**
- Through the `java -cp` form itself, only for usage (exit 2) and a missing file (exit 4), by
  storage-engineer during S12.
- The render and verify evidence below comes from the tool's real entry point called in-process
  (`IndexBindingTool.run`), with the same code as `main` minus `sys.exit`.
- The orchestrator's own `java -cp` render and verify run is **NOT RUN**: it was denied by the
  classifier (PD-7C-5, record 053 §3) and awaits the owner's decision.

## 3. Item 1: the valid rendered file

**Fixture input.** Synthetic JSON with shuffled keys, irregular whitespace and a reordered
`generation`, built by `IndexBindingToolAdversarialSpec` with:
- releaseId `adv-release-1`;
- bucket `adv-guarded-vector-bucket`;
- index `adv-tool-topic-v1`, kind topic-institution-summary;
- float32, dimension 8, cosine, CLASSIC;
- the fixture `efp1-` fingerprints;
- **`embeddingModel` `adv-model-"q"\v1`**, which needs JSON escaping. It renders as
  `"adv-model-\"q\"\\v1"` and parses back. It is admitted by `Text.isToken`.

The module spec separately uses `synthetic-"quoted"\model-v1`.

**File path.** `modules/storage/target/adv-index-binding-tool-<n>/binding.json`. Each run creates a
fresh temp directory; the bytes and digest are identical across runs. In the final gate it was
`…-18399511242380520077/binding.json`.

**Results:**

| Step | Exit | Bytes | SHA-256 |
|---|---|---|---|
| `render` | 0 (CREATED) | 898 | `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` |
| `verify` | 0 (OK) | 898 | same |
| Independent check (disk, MessageDigest) | — | 898 | same |

**Complete object locator:**
- bucket: `adv-local-bucket`
- key: `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`
- This is `IndexBinding.ref(zones, "adv-guarded-vector-bucket", "adv-tool-topic-v1")`.

**Setup:**
- The index was provisioned raw with `createIndex`, without writing a binding.
- The exact file bytes were seeded raw at the locator.
- The spy call log was asserted empty before observation.

**`execute` trace:**
1. ledger puts ×5;
2. binding read;
3. TARGETS put;
4. 3 lock acquisitions;
5. guard reads;
6. PLANNED→LOADING;
7. S3 staging;
8. Neptune load;
9. vector stage: binding read, `getIndex`, text writes, `getVectors`, `putVectors`, with **no
   `createIndex` and no binding write**;
10. DynamoDB stage;
11. both presence checks;
12. `_PUBLISHED.json`;
13. 2 lock releases.

**Result:**
- **Published.**
- A split (10,15,1,6), so A=32. B=17, P=0, C=1. stageDispatches=4.
- All 5 captured binding reads returned bytes identical to the file.
- **Stored `run-targets-v2` `bindings[].bindingSha256`:**
  `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`. This equals the
  independent digest.

## 4. Item 2: one extra LF

**File.** `…/adv-index-binding-tool-<n>/binding-extra-lf.json`:
- 899 bytes, `sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea`;
- length is 898 + 1;
- the first 898 bytes equal the valid file, and the last byte is 0x0A.

**`verify`:** exit 3, `INVALID … binding bytes are not the canonical rendering of their content`.

**`execute`:** a fresh run with a fresh fake ledger, the same spy classes, the exact 899 bytes at the
same locator, and the index provisioned.
- **Outcome:** `TargetsRefused(binding of adv-guarded-vector-bucket/adv-tool-topic-v1 is invalid:
  binding bytes are not the canonical rendering of their content)`.
- **Nothing ran:** stageDispatches=0, with no acquire, no guard and no TARGETS write.
- **Counts:** A split (5,0,0,0), so A=5. B=0, P=0, C=0.
- **Read:** the captured binding read returned the exact 899 bytes.
- **State afterwards:** no TARGETS item exists, and the run stays PLANNED.
- **Trace:** ledger put, stage puts ×4, ledger read, binding read.

**Why item 1 matters here:** item 1, run with the same spy classes and capture layer, shows that the
write counters do see real dispatch.

## 5. Gates and review

| Gate | Result |
|---|---|
| S12 | `IndexBindingToolSpec` 6/6; `storage/test` 585/585 |
| T8 | `IndexBindingToolAdversarialSpec` 2/2; `storage/test` 587/587; orchestrator rerun 8/8 |
| S13 | Focused tests 15/15; `storage/test` 589/589 |
| R10 (record 055) | APPROVE, with R10-1 to R10-3 Low and R10-4 Nit. All four were repaired in S13. |
| R11 (record 057) | APPROVE. R10-1 to R10-4 resolved; no new findings. |
| Final `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **exit 0, 7,052 tests** (storage 589). See record 058. |

## 6. Fake-port limits and unresolved findings

**Fake-port limits:**
- All coordinator evidence comes from in-memory fakes.
- The fake object store models neither versionId nor the real service's etag or error behavior.
- AWS was not run.

**Tool limits:**
- On non-POSIX file systems the output mode is platform-defined, and the 0644 test is cancelled there.
- The `private[vectors]` test seam is reachable from any code that declares a package under
  `scholarchain.storage.vectors`.
- The output directory must already exist.
- Creation needs hard-link support; without it the tool exits 4.

**PD-7C-5 (open):** the orchestrator's `java -cp` CLI evidence run was denied by the classifier and
was NOT RUN. It needs an owner decision; see record 053 §3.

**Carried forward from earlier orders:**
- R9-1, R7-1, R7-2, R3-3, R4-1;
- L1 to L4;
- the guard drift risk.

**Process findings:** PD-7C-1 to PD-7C-5 are open. PD-7B-1 to PD-7B-4 are tracked separately.

**D13 read isolation:** remains open.

## 7. Not authorized

- owner acceptance, staging, commit, merge or push;
- cloud or provider execution, or any spending.
