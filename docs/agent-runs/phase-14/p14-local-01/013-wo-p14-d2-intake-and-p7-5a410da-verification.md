# Record 013 — WO-P14-D2 intake, local verification of P7 `5a410da`, and source-pack addendum 02 (orchestrator)

- **Order:** WO-P14-D2, "Clarify reviewed preparation and refresh dependencies". It was received 2026-11-14 in this worktree session as the user's pasted work order; the full text is in the session transcript.
- **Scope:** local documentation and read-only comparison only.
- **Not authorized:** execution, commit, staging, push, cloud calls or spending.
- **Preserved:** the historical comparison at P7 `1581466181be4eac23bd164497bdb3dd8c1800d6`.

## 1. P7 `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`, verified locally

Method: read-only `git` against objects already in the shared repository. Nothing was fetched or merged, and no other checkout was changed.

| Check | Observed |
|---|---|
| `git cat-file -t` | `commit` |
| Parent | `1581466181be4eac23bd164497bdb3dd8c1800d6`; `git merge-base --is-ancestor` exit 0 |
| Date, author, subject | 2026-11-14T12:02:13-06:00, KaynNguyen101205, "phase-07 storage-engineer: add binding render and verify tool" |
| Branch containing it | `phase-07-storage-local`; its worktree HEAD is `5a410da…` and `git status --porcelain=v1` shows 0 lines |
| Diff vs pin | 39 files, +48,585/−5 |
| Main source changed | `IndexBinding.scala` (adds `decode`; `parse` = `decode` + canonical-bytes rule) and new `IndexBindingTool.scala`. `STORAGE.md` gains "Binding render and verify tool". |
| Tests added | `IndexBindingToolSpec`, `IndexBindingToolAdversarialSpec` |
| Unchanged | `LoadLocks.scala` and `GuardedRun.scala` (empty diff stat) |
| Committed gate exits (historical, not re-run) | `gates/check-7c5/check.exit` = 0; `gates/T8/testOnly.exit` = 0; `cli-7c5/render.exit` = 0, `verify.exit` = 0, `verify-extra-lf.exit` = 3. The `check.log` tail reads "storage ran 589 tests: Passed … [success] Total time: 1164 s". |

### Acceptance evidence

Record 061 §1 at `5a410da` holds the human's verbatim decision: "I accept WO-7C-5 locally at the five-file snapshot identified in record 059, with the external-JVM evidence in record 060 … one local commit on phase-07-storage-local".

The acceptance covers four things:
- the local tool;
- the binding-v2 schema, which is unchanged;
- external-JVM render/verify behavior;
- coordinator tests over fake ports.

It states: "PD-7C-5 remains open … Merge, push, binding publication, AWS/provider execution and spending remain separately authorized."

### Interface facts

These were read from the sources and are listed for the delta note; they are not adopted into the pinned comparison.

- **Class.** `scholarchain.storage.vectors.IndexBindingTool`.
- **Commands.** `render <input.json> <output.json>` and `verify <binding.json>`.
- **Exit codes.** 0 = OK, 2 = usage, 3 = invalid, 4 = I/O, 5 = conflict (existing file preserved).
- **Render behavior.**
  - It writes `IndexBindingV2.bytes` create-only, using a temporary file plus a hard link. The created file has mode 0644 on POSIX file systems.
  - If the output exists with identical bytes it reports `UNCHANGED`; with other bytes it reports `CONFLICT`.
- **Report format.** `bytes=<n> sha256:<64 hex>`.
- **Scope.** The tool never touches an object store and never creates an index.
- **Archived fixture.**
  - `binding.json` is 898 bytes, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` (re-hashed here: `wc -c` = 898, digest equal).
  - `binding-extra-lf.json` is 899 bytes, `sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea`. `cmp` shows it is the 898 bytes plus one byte.
- **Fake-port locator.** Record 059 L113-116: bucket `adv-local-bucket`, key `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`.
- **Invocation.** The documented form is `java -cp <classpath from sbt "export storage/Runtime/fullClasspath">`. `sbt runMain` is unsupported.

## 2. P13

P13 was not re-observed under D2, as the order requires. Its present status is **not inferred** from record 005 §5 (candidate v2, an older observation) and stays PENDING.

## 3. Source-pack addendum 02

- **Files.** `sources/MANIFEST-addendum-02.sha256` lists 22 files. Its SHA-256 is `65e9eabe849079b331670cb140b5cbba2096391f3969fa6b59f4415a71a3bd86`, and `sha256sum -c` gives 22 OK.
- **Earlier manifests.** `MANIFEST.sha256` (17 OK) and addendum 01 (1 OK) are unchanged.
- **Blob check.** Each copy is `git show`-extracted and checked with `git hash-object --no-filters` against `git rev-parse <commit>:<path>`.

| Copy | Commit:path | Full blob |
|---|---|---|
| `p7-1581466/LoadLocks.scala.txt` | `1581466…:modules/storage/src/main/scala/scholarchain/storage/dynamodb/LoadLocks.scala` | `3a5682e514a198012ff031e16a64740c4e966ec7` |
| `p7-5a410da/IndexBindingTool.scala.txt` | `5a410da…:…/storage/vectors/IndexBindingTool.scala` | `42515f89e81308d579d600de410cb90d0bb63d0d` |
| `p7-5a410da/IndexBinding.scala.txt` | `5a410da…:…/storage/vectors/IndexBinding.scala` | `3f794065b338732f3ba5c8d0467a36718101a44a` |
| `p7-5a410da/059-…md.txt`, `060-…md.txt`, `061-…md.txt` | `5a410da…:docs/agent-runs/phase-07/phase-7c/…` | `199ed311…5f05`, `d7e63cfa…55e0f9`, `c1b7dd25…cea47d` |
| `p7-5a410da/cli-7c5/*` (13 files) | `5a410da…:docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/*` | all OK (e.g. `binding.json` `343fc599a9e2b7d281397b76b03546106563ae0c`) |
| `p7-5a410da/STORAGE.md-L2094-2166.txt` | `sed -n 2094,2166p` of STORAGE.md at `5a410da` | re-derived byte-identical. In this excerpt, file line n = source line n+2093. |
| `p7-5a410da/committed-gate-exits.txt`, `commit.txt` | derived | — |

## 4. Lock source (for item 1)

`LoadLocks.scala` at the pin is now in the pack. The orchestrator read L200-245, L415-480 and L600-660:
- `acquire` orders the resources and stops at the first one it does not hold. On a stop it rolls back, in reverse, the locks classified NewlyAcquired or Uncertain, through `rollbackOne`. A rollback result may be `RetainedUncertain`.
- `heldByRun` includes HeldOnEntry and Adopted locks, among others.
- `release` frees locks only when the ledger state is PUBLISHED or ABANDONED.

deploy-engineer is asked to state precisely what this proves; these notes are not conclusions.

## 5. DP-13, read from the report (`phase-14-local-report.md` L48 at `f9a4742a…`)

> DP-13 P8: `rag-engineer` by path per record 003. **Ownership question for the human:** `docs/agents.md` lifecycle routing lists "Storage and loading, vector population" phases 7 and 8 under `storage-engineer`. Not resolved here | Generation and model fingerprint provenance, shared contract | Published shared contract | `3fba7b0` (local): fixture fingerprints only | Binding `generation`, `modelFingerprint` | NOT READY; owner unresolved | COMMAND PENDING — producer must publish it

Supporting facts, read-only:
- At `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` the fingerprint code is in `modules/rag/src/main/scala/scholarchain/rag/embedding/{FakeEmbedder,ModelConfigurations,SemanticContextV1,…}.scala`.
- `modules/storage/EMBEDDING-LOCAL.md` also mentions fingerprints.
- Course README L1447: Phase 8 uses "the storage-engineer and rag-engineer in separate delegated work orders". L1460 assigns "Define embedding model versioning" to rag-engineer.
- `docs/agents.md`: `domain-engineer` owns `modules/core/**`, including "shared domain records, stable identifiers, serialization contracts".
