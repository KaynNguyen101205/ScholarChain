# P7 binding render and verify tool — DELTA NOTE against `5a410da` (WO-P14-D2, repaired under WO-P14-D2R1; deploy-engineer)

- **Status: DRAFT delta note.** Local documentation only. Reviewed with the D2 set by WO-P14-T2 and WO-P14-CR4 (record 015); the §9 wording CR4 O3 asked for was applied under WO-P14-D2R1, and re-check of that line is PENDING. Not accepted for P14. Nothing was executed for it. No approval of any kind is recorded or implied here. Actual deployment status: PENDING. Phase 14 completion: NOT CLAIMED.
- **Subject.** P7 commit `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`, subject "phase-07 storage-engineer: add binding render and verify tool", parent `1581466181be4eac23bd164497bdb3dd8c1800d6` (`sources/p7-5a410da/commit.txt:1-2`; command C16 in `local-rehearsal.md` §(i)).
- **Relation to the pinned comparison.** `vector-binding-publication-design.md` stays pinned to P7 `1581466181be4eac23bd164497bdb3dd8c1800d6`. This note does not re-baseline it and does not change any of its facts (F1-F30), comparison rows (R1-R13) or verdicts. Where `5a410da` closes or narrows a P14 gap, that is stated here (§9) by DP, X, Q or R id.
- **Citations.** `sources/p7-5a410da/...` paths are relative to `docs/agent-runs/phase-14/p14-local-01/`. The orchestrator blob-verified these copies (record 013 §3; `sources/MANIFEST-addendum-02.sha256`). For `sources/p7-5a410da/STORAGE.md-L2094-2166.txt` ("STORAGE excerpt" below), excerpt line n is `modules/storage/STORAGE.md` line n+2093 at `5a410da`.
- **Labels.**
  - **EXISTING (5a410da)**: read in the cited `5a410da` source or P7 record. Evidence is local-file or fake-port only. AWS NOT RUN.
  - **UNVERIFIED**: not established by inspected source.
  - **PROPOSED**: P14 operator policy, never a P7 requirement.
  - **DEPENDENCY**: owed by the named owner.

## 1. What changed between the pin and `5a410da`

- `git diff --name-only` between the two commits lists 39 paths (C17). The main-source changes are `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala` and the new `IndexBindingTool.scala`. `modules/storage/STORAGE.md` changed. Two test files were added: `IndexBindingToolSpec.scala` and `IndexBindingToolAdversarialSpec.scala`. The remaining paths are P7 records 052-061 and gate evidence under `docs/agent-runs/phase-07/phase-7c/`.
- `LoadLocks.scala`, `GuardedRun.scala`, `PreWriteGuard.scala`, `ObjectStore.scala`, `VectorStore.scala`, `VectorLoader.scala` and `CanonicalJson.scala` are not in that list (C17). Their pinned copies in `sources/p7-1581466/` therefore also describe `5a410da`. This agrees with record 013 §1.
- `IndexBinding.scala`: "shared `decode` extracted; `parse` behavior unchanged (record 055 baseline diff)" (`sources/p7-5a410da/059-wo-7c-5-package-for-acceptance.md.txt:14`). Record 061 states "The binding-v2 schema, unchanged" (`sources/p7-5a410da/061-wo-7c-5-acceptance-and-commit.md.txt:92`). Record 055 is not in the pack, and `deploy-engineer` did not diff the two `IndexBinding` copies line by line. "`parse` unchanged" therefore rests on records 059 and 061 (UNVERIFIED by `deploy-engineer`).

## 2. Acceptance and its scope

- **Acceptance reference: record 061 §1** at `5a410da`, the human's verbatim decision: "I accept WO-7C-5 locally at the five-file snapshot identified in record 059, with the external-JVM evidence in record 060. I authorize evidence archival and one local commit on phase-07-storage-local" (`sources/p7-5a410da/061-wo-7c-5-acceptance-and-commit.md.txt:11-14`).
- It "covers the local tool, unchanged binding-v2 schema, external-JVM render/verify behavior, and the coordinator tests over fake ports. PD-7C-5 remains open" (061 L25-27).
- "Merge, push, binding publication, AWS/provider execution and spending remain separately authorized" (061 L54-55).
- Carried forward: PD-7C-5 open; R9-1, R7-1, R7-2, R3-3, R4-1, L1-L4, the guard drift risk; PD-7C-1 to PD-7C-4; D13 read isolation; "the coordinator evidence is fake-only, and AWS was not run" (061 L102-107).

**Two different facts.**
- "P7 tool available (accepted locally, committed `5a410da`)" is established by the records above.
- "P13 packaging integrated and reviewed" is a different fact, and it is **PENDING**. P13 was not re-observed under WO-P14-D2 (record 013 §2). `deploy-engineer` knows of no P13 review verdict or human acceptance that covers use of this tool.

## 3. Interface (EXISTING at `5a410da`)

| Item | Fact | Citation |
|---|---|---|
| Class | `scholarchain.storage.vectors.IndexBindingTool` | `sources/p7-5a410da/IndexBindingTool.scala.txt:39`; STORAGE excerpt L3 |
| Argument forms | `render <input.json> <output.json>` and `verify <binding.json>`. Any other argument list prints the usage line and exits 2 | `IndexBindingTool.scala.txt:51-52,57-64` |
| Exit codes | 0 success; 2 usage; 3 invalid binding (render input fails the decoder, or verify fails `parse`); 4 I/O error; 5 output conflict, existing file preserved | `IndexBindingTool.scala.txt:36-37,41-45`; STORAGE excerpt L36-42 |
| `render` | Reads the input, decodes it with `IndexBinding.decode` (key order and whitespace free, but exactly the v2 fields, including `schemaVersion`), renders `binding.bytes`, checks those bytes with `IndexBinding.parse`, then places them | `IndexBindingTool.scala.txt:101-121`; STORAGE excerpt L9 |
| Create-only placement | If the output exists, it is read and compared: identical bytes print `UNCHANGED`, exit 0, and the file is untouched; other bytes print `CONFLICT`, exit 5, and the existing file is preserved; a read failure exits 4. If the output does not exist: a temporary file in the output's directory, mode set explicitly to 0644 on POSIX, then a hard link to the output name, which fails if the name exists (that case falls back to the comparison). A failed temporary-file removal is a stderr warning and keeps the exit code | `IndexBindingTool.scala.txt:132-181`; STORAGE excerpt L12-29 |
| Placement preconditions | The output directory must already exist, and the file system must support hard links; otherwise exit 4 | STORAGE excerpt L28-29 |
| `verify` | Reads the raw bytes and runs `IndexBinding.parse`, with no normalization or repair. Exit 0 only if `parse` succeeds; otherwise `INVALID` with the reasons, exit 3; a read failure exits 4 | `IndexBindingTool.scala.txt:28-29,73-88`; STORAGE excerpt L10 |
| Report format | stdout: `render: CREATED\|UNCHANGED output=<path> bytes=<n> sha256:<64 hex>` and `verify: OK path=<path> bytes=<n> sha256:<64 hex>`. stderr: `INVALID`, `CONFLICT` and `IO_ERROR` reports with reasons. Length and digest come from the actual bytes: `describe` is `"bytes=" + content.size + " " + content.checksum`, the P7 digest form (pinned design F25, DP-17) | STORAGE excerpt L31-34; `IndexBindingTool.scala.txt:31-32,66-67` |
| Scope | "The tool never touches an object store and never creates an index: provisioning (P12) and binding publication (P14) stay outside it." Nothing but the binding bytes is written into the output file | `IndexBindingTool.scala.txt:32-34`; STORAGE excerpt L4-5,34 |
| Classpath form | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"`, then `java -cp <the printed classpath> scholarchain.storage.vectors.IndexBindingTool ...`, from the worktree root on JDK 17. The classpath is the last line `export` prints: the compiled `storage` and `core` classes plus the Scala 3 library, uPickle/ujson and Typesafe Config jars from the local coursier cache. A resolved classpath is specific to one machine and one compiled snapshot | STORAGE excerpt L44-53 (STORAGE.md L2137-2146); `059-…md.txt:33-46`; `cli-7c5/commands.md:13-17`; `060-…md.txt:109-110` |
| `sbt runMain` | Unsupported: `main` calls `sys.exit` inside sbt's JVM; use the `java -cp` form | STORAGE excerpt L54-56; `059-…md.txt:48`; `IndexBindingTool.scala.txt:54` |

**Not approved for `deploy-engineer`.** Neither `sbt` nor `java` is one of the five approved scripts or a read-only Git form (`.claude/agents/deploy-engineer.md:13`; `.claude/hooks/guard-dangerous.sh:305`). The commands above are P7's documented local commands. They are recorded here as reference and were not run under WO-P14-D2.

## 4. Canonical bytes: `decode` versus `parse` (EXISTING at `5a410da`)

- **`decode`** (`sources/p7-5a410da/IndexBinding.scala.txt:223-312`) applies every rule of the strict reader except the canonical-bytes rule:
  - UTF-8 JSON object;
  - schema `storage-vector-index-binding-v2` (v1 is "not accepted on the release path", an unknown schema is refused);
  - exactly the 15 v2 fields;
  - typed decode;
  - every `problems` check: name grammar, known logicalIndex, fixed non-filterable keys, metadata schema, `generation.logicalIndex == logicalIndex`, fingerprint syntax, definition and embedding pin (L159-181).
  - Key order and whitespace are free.
- **`parse`** (`IndexBinding.scala.txt:212-221`) is `decode` followed by the canonical-bytes rule. It re-renders the decoded binding as `bytes` = `ByteContent.utf8(CanonicalJson.pretty(wire))` (L72-73) and requires those bytes to equal the input. Otherwise it fails with "binding bytes are not the canonical rendering of their content".
- **Canonical-bytes rule, in effect.** A file passes `verify` only when it is byte-identical to the canonical rendering of its own content. One extra LF, reformatted bytes or a v1 binding all exit 3 (STORAGE excerpt L40). The rendering rule itself is pinned design F26; `CanonicalJson.scala` is unchanged at `5a410da` (C17).
- Only `render` normalizes. `verify` never repairs.
- P7's coordinator reads bindings with the same `IndexBinding.parse` (`sources/p7-1581466/GuardedRun.scala.txt:782`; `GuardedRun.scala` unchanged at `5a410da`, C17). The fake-port coordinator test in §6 shows the result: a non-canonical file is refused before any lock.

## 5. Archived fixture (EXISTING evidence over local files)

| File | Bytes | Digest | Tool result | Citation |
|---|---|---|---|---|
| `cli-7c5/binding.json` | 898 | `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` | `render` exit 0, `CREATED`; `verify` exit 0, `OK` | `cli-7c5/render.stdout:1`; `cli-7c5/render.exit:1`; `cli-7c5/verify.stdout:1`; `cli-7c5/verify.exit:1`; `061-…md.txt:72`; `060-…md.txt:42-43,64-67`; `MANIFEST-addendum-02.sha256:9` |
| `cli-7c5/binding-extra-lf.json` | 899 | `sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` | `verify` exit 3, `INVALID`, reason "binding bytes are not the canonical rendering of their content" | `cli-7c5/verify-extra-lf.exit:1`; `cli-7c5/verify-extra-lf.stderr:1-2`; `061-…md.txt:73`; `060-…md.txt:44,71-77`; `MANIFEST-addendum-02.sha256:8` |

- **Extra-LF rejection.** The 899-byte file is the valid 898-byte file followed by one 0x0A byte: `cmp -n 898` shows the first 898 bytes equal, and the last byte is `0a` (`060-…md.txt:71-77`; `cli-7c5/commands.md:44`).
- **External JVM.** The evidence comes from three separate `java` processes on `openjdk version "17.0.21.0.3"`. Each process's own exit status was captured. The wrapper shell's exit 0 belongs to its final `echo`, not to any Java process (`060-…md.txt:28-29,33-44`).
- **Fixture content.** The fixture (`cli-7c5/binding.json:1-28`) is synthetic: releaseId `adv-release-1`, bucket `adv-guarded-vector-bucket`, index `adv-tool-topic-v1`, fixture `efp1-` fingerprints, and `embeddingModel` `adv-model-"q"\v1`, which needs escaping. It is not a release binding, and nothing here proposes publishing it.
- **Who measured.** `deploy-engineer` measured no length and computed no digest: no hashing command is in the operator forms. The values are those of records 060 and 061 and the orchestrator's re-hash (record 013 §1).

## 6. P7's independently stored `bindingSha256` (fake-port coordinator test; EXISTING, fake ports only, AWS NOT RUN)

- **Item 1, valid file** (`059-…md.txt:113-145`):
  - Setup: the index was provisioned raw with `createIndex`, without writing a binding; the exact file bytes were seeded raw at the locator (§7).
  - Result: `execute` reached **Published**. The trace includes the binding read, the TARGETS put, "3 lock acquisitions", "no `createIndex` and no binding write", and "2 lock releases".
  - P7 stored `run-targets-v2` `bindings[].bindingSha256` = `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`, "equal to the independent digest".
- **Item 2, extra-LF file** (`059-…md.txt:147-164`):
  - Result: `TargetsRefused(... binding bytes are not the canonical rendering of their content)`, with no acquire, no guard and no TARGETS write.
  - The run stays PLANNED.
- **Equality across the two kinds of evidence.** `cmp` shows the CLI-generated `binding.json` is byte-identical to the files the coordinator tests used. The coordinator evidence (records 054 and 058, not in the pack) was reused unchanged, and no integration case was rerun (`060-…md.txt:80-94`; `061-…md.txt:97-100`).
- **Meaning.** P7 stores the digest of the bytes it actually read (pinned design F8, F25), independently of the tool's own report. On this fixture the two agree.

## 7. Fake-port locator — FIXTURE ONLY

- Bucket `adv-local-bucket`; key `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`, described as `IndexBinding.ref(zones, "adv-guarded-vector-bucket", "adv-tool-topic-v1")` (`059-…md.txt:113-116`).
- The relative key follows the binding key pattern (`IndexBinding.scala.txt:103-104`; pinned design F3).
- The zone bucket and the `adv-semantic-context/` prefix come from the test's zone map. They name no real bucket and no P12 output. No template value may be taken from this locator; template §7 stays UNKNOWN.

## 8. What this gives P13 and P14, and what it does not

**Gives (EXISTING at `5a410da`, local):**
- To P13 (`infra-engineer`): a P7-owned renderer that produces exactly the bytes P7's strict reader accepts, plus a strict verifier, each with a documented interface, exit codes and report form. Integration into P13 packaging is a DEPENDENCY and is PENDING.
- To P14: a digest and report form equal to the pinned P7 form (DP-17); a reference fixture with recorded bytes and digest; and fake-port evidence that P7's stored pin equals the digest of the bytes read.

**Does not give:**
- No object-store write, no publication, no publication receipt, and no read-back of a published object. The tool never touches an object store (`IndexBindingTool.scala.txt:32-34`). Its create-only behavior is local-file placement, not `ObjectStorePort.putIfAbsent`.
- No comparison with the binding a release expects (`IndexBinding.differences`), with the P12 definition, or with the binding key. `verify` judges the file on its own (`IndexBindingTool.scala.txt:73-88`).
- No generation or model-fingerprint provenance. `GenerationRef` remains "PROVISIONAL … checks only its syntax. Pending the shared contract", and `fingerprintProblem` is "Syntax only" (`IndexBinding.scala.txt:8-14,123-131`).
- No operator entry point. The tool is not an approved script (§3).
- PD-7C-5 remains open (061 L27, L103).
- **Evidence kind.** The external-JVM evidence runs over local files (record 060). The coordinator evidence runs in process over fake ports (record 059 §3-§4). The fake object store "models neither versionId nor the real service's etag or error behavior" (`059-…md.txt:180-185`). AWS NOT RUN (061 L107; `060-…md.txt:118`).
- Not merged or pushed; binding publication, AWS execution and spending remain separately authorized (061 L54-55).

## 9. Gap disposition (the pinned verdicts are unchanged)

| P14 id | Status in the pinned report and design | Effect of `5a410da` | Remaining owner / dependency |
|---|---|---|---|
| DP-08 (packaging part) | NOT READY | **NARROWED.** A P7 renderer and verifier exist for exact canonical bytes and the `sha256:<hex>` digest. P13 integration and review: PENDING. The publication-entry-point part of DP-08 is not addressed | P13 `infra-engineer`; DP-19, DP-20 |
| DP-17, X-3 | RESOLVED AT PIN | **CONSISTENT.** The tool reports `content.checksum`, the same form | None for P7. The P13 package form stays with DP-08 |
| Q-P13-2, digest-form bullet | Open | **NARROWED** only if P13 adopts the tool's report. Not answered | P13 `infra-engineer` |
| Design step b, "No reviewed operator tool exists to run the P7 reader" | DEPENDENCY | **NARROWED** for check (1), the strict reader on a local file, as a P7 command; P13 integration PENDING. Checks (2)-(5) are not covered. It is not an operator tool for `deploy-engineer` | DP-18, DP-19, DP-20 |
| X-5, R6 (create-only publication; read-back after `PreconditionFailed` or unknown outcome) | unverified | **NOT ADDRESSED** | P13 `infra-engineer` |
| DP-18 (operator read path) | NOT READY | **NOT ADDRESSED** | P13 `infra-engineer` with `storage-engineer` |
| DP-12 | READY-FIXTURE (design comparison) | Additional local artifact at `5a410da`. The comparison stays at the pin | `storage-engineer` |
| DP-13, R10 | NOT READY; unverified | **NOT ADDRESSED** (syntax only, PROVISIONAL) | Owner question (report §2b) |
| X-9, R13, DP-19, DP-20 | gap; NOT READY / NOT GRANTED | **NOT ADDRESSED** | Per report DP-19, DP-20 |
| F28a-F28e (locks) | EXISTING at the pin | `LoadLocks.scala` and `GuardedRun.scala` are unchanged at `5a410da` (C17), so these statements also describe `5a410da` | `storage-engineer` for UNVERIFIED parts |
| R12 (AWS behavior) | unverified | **NOT ADDRESSED.** AWS NOT RUN | `storage-engineer`; human (spend) |

## 10. Rerun reference (P7's documented local command; NOT approved for `deploy-engineer`; not run under WO-P14-D2)

From the P7 worktree root, on JDK 17 (STORAGE excerpt L44-50 = STORAGE.md L2137-2143; `059-…md.txt:33-37`):

```text
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"
java -cp <the printed classpath> scholarchain.storage.vectors.IndexBindingTool render <input.json> <binding.json>
java -cp <the printed classpath> scholarchain.storage.vectors.IndexBindingTool verify <binding.json>
```
