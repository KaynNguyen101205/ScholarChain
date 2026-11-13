# Record 025: P8-S12 report (storage-engineer) and work order P8-CR12 (code-reviewer)

## 1. P8-S12 report (STATUS: COMPLETE)

Items marked **verified** were checked by the orchestrator.

### Files

All hashes in this table are **verified**.

| Path | Before -> after |
|---|---|
| `modules/storage/src/main/.../EmbeddingIngestion.scala` | `efb35b48...` -> `93736766b39e3e8e7b1167dfae7619ec1fa60618fc4bdd78d913056cc35d2b22` |
| `.../MetadataRecords.scala` | `78e59693...` -> `c507f35104b4a43ab97374013840dfcf52b7f5c9645811abd1b5e66a27fba39f` |
| `modules/storage/src/test/.../CarriedMetadataReconciliationSpec.scala` | `63c73062...` -> `9202fbf4fda603de90368613603004b2a68c830ff816a9ddc6074096beb44db7` |
| `modules/storage/EMBEDDING-LOCAL.md` | `7da10608...` -> `64690a10b098721cce6c06ad47beb308c103418eeb4923cfff02e5bca3b0dfbc` |

These files are unchanged (**verified**):
- `LocalGenerationStore.scala` (`54f9c816...`);
- `CarriedMetadataSpec.scala` (`ba2b6cf3...`);
- the 21 semantic-context v1 files (`005a` OK).

### Gates

The logs are in `gates/S12/`, and these results were **verified** from them:

| Gate | Result |
|---|---|
| `storage/test` | 122/122 (114 + 8), 0 failed |
| `rag/testOnly scholarchain.adversarial.embedding.*` | 220/220, 0 `*** FAILED ***`. Before the fix: 218 passed, 2 failed (CM-6, CM-6b) |
| `storage/scalafmtCheckAll scalafmtCheckAll scalafmtSbtCheck` | 3 x success |

### Design (as reported)

**Field classes.** `MetadataFieldClasses` sorts the provenance fields as follows:
- `IdentityProvenance` = {`textHash`}.
- `SourceDocumentProvenance` = {`producer`, `sources`, `sourcesPointer`, `runId`, `policyVersion`,
  `modelVersion`, `promptVersion`}.
- `ProvenanceVersionFields` (compared) and `UncomparedProvenance` = {`runId`} are subsets of the
  source-document set.

**Version rule.** The rule is in `reconcileOne`. A difference in the three version fields, including
a value present on only one side, gives Left(`carried-metadata-unreconcilable: ...`). The same
`reconcileCarried` is used by the pre-check (0 calls, only `lastValidation` written) and by the
commit.

**Composed provenance.** It is now `sel.provenance` whole. The metadata composition is unchanged.

**Additions beyond the order** (flagged by the owner):
- A guard: a selected `textHash` that differs from the content revision is unreconcilable.
- `sourceDocumentDigest` now also covers the version fields. Its preimage label is `v2`. The digest is
  never stored.

### Observed results

| Row | Result |
|---|---|
| CM-6 | BLOCKED `carried-metadata-unreconcilable`, exit 2, 0 calls; fpB stays selected, serving (Rb, ctx-v2) |
| CM-6b | BLOCKED, exit 2, 0 calls |
| CM-6c | SELECTED A, 0 calls, `metadataUpdated` 0; serves A's own (Ra, ctx-v1) |

Module-only results:
- a difference in `modelVersion` alone blocks;
- a difference in `promptVersion` alone blocks;
- a version present on one side only blocks;
- the `textHash` guard blocks;
- commit-time defence in depth: B's version is changed during embedding, giving 1 call (R3) and a block
  at commit.

### Changed assertions

All are in `CarriedMetadataReconciliationSpec`:
1. The field-class partition.
2. The digest test: the versions must now change the digest.
3. CM-2: provenance equals B's whole.
4. CM-3: the reconciled record now serves B's `textHash` (`Some(revision)`) where A's was `None`. This
   is a deliberate change in served data.

## 2. Work order P8-CR12 (code-reviewer)

Read-only delta review.

**Input:**
- `gates/CR12-input/tracked-vs-eed8da8.diff` and `untracked-files.txt`.
- The delta since P8-CR11:
  - `EmbeddingIngestion.scala`, `MetadataRecords.scala`, `CarriedMetadataReconciliationSpec.scala` and
    `EMBEDDING-LOCAL.md` (storage-engineer);
  - `CarriedMetadataSpec.scala` (test-engineer, P8-T7, record 024).
- Specification: record 023, sections 2 and 3.

**Questions:**
1. Is F1 resolved? Check that the served provenance can never mix the selected run with the target's
   versions, and that a version-only difference never silently serves obsolete provenance.
2. Are the textHash guard and the digest v2 sound and necessary?
3. Do the CR11 I1 and I3 corrections match the code?
4. Is any earlier guarantee regressed? CR11's verified points cover PB3, PB5, the pre-check, isolation,
   create-only writes and no re-embedding.
5. Do the tests assert CM-6, CM-6b and CM-6c exactly, and are the changed assertions only those listed
   above?
6. Is there any overclaim, and is ownership respected?

**Output:** APPROVE or REQUEST_CHANGES, with file:line evidence and failure scenarios. Put INFO notes
separately.
