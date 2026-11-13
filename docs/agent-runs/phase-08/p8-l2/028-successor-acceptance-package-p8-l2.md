# Record 028: P8-L2 successor acceptance package (PROPOSAL; supersedes record 014 as the package)

Author: orchestrator, 2026-11-13. This is a proposal. It records no acceptance and authorizes no
staging, commit, push or merge. Record 014 and its manifest `014a` stay unchanged as history, and record
028 is the current package. Full Phase 8 remains OPEN.

## 1. Snapshot and exact file list

- Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`.
- HEAD `eed8da8ec816e5393cdbf1f3a089a803eecc8c29`, unchanged. Nothing is staged.
- `git diff --stat eed8da8`: 10 files changed, +1372/-158. There are 8 new source and test files and no
  deletions.

### 1.1 Implementation, test and documentation paths (18)

Manifest `028a-successor-code-snapshot.SHA256SUMS`, SHA-256
`fccaff41c0a19e6ada68bebe604f8317f4702b9417ae5adeae027bcfd1f7f698`.

| SHA-256 | Path | Owner | Status |
|---|---|---|---|
| `8d8069a9a31cd4cb0072255ff9147c77492ab81ed44c79db72397e4815848cb3` | `modules/storage/EMBEDDING-LOCAL.md` | storage-engineer | M |
| `93736766b39e3e8e7b1167dfae7619ec1fa60618fc4bdd78d913056cc35d2b22` | `modules/storage/src/main/scala/scholarchain/storage/embedding/EmbeddingIngestion.scala` | storage-engineer | M |
| `793e3b02ae4fa1cb8e7779720635faa092146043e5c55558291bc160ef2e316c` | `modules/storage/src/main/scala/scholarchain/storage/embedding/EmbeddingProvider.scala` | storage-engineer | M |
| `54f9c8167a4389c5afbc62dab73ac281fb14c0855baecd81f3b73a2ea4c85122` | `modules/storage/src/main/scala/scholarchain/storage/embedding/LocalGenerationStore.scala` | storage-engineer | M |
| `560daa9dab9bbaf8062dacb701949a16c5a32e88e459ca9db58049698290c12a` | `modules/storage/src/main/scala/scholarchain/storage/embedding/LocalVectorQuery.scala` | storage-engineer | M |
| `fe1693a4b4cc945cd485585e11cbd9c6c287aa1e445233a10cc22a853deb8d55` | `modules/storage/src/main/scala/scholarchain/storage/embedding/ManifestQueue.scala` | storage-engineer | M |
| `c507f35104b4a43ab97374013840dfcf52b7f5c9645811abd1b5e66a27fba39f` | `modules/storage/src/main/scala/scholarchain/storage/embedding/MetadataRecords.scala` | storage-engineer | A |
| `bd0e24be0e80c552afb0cdccc84de9e5ed7c22ac6d36780598e9550267a66f16` | `modules/storage/src/test/scala/scholarchain/storage/embedding/CarriedIdentitySpec.scala` | storage-engineer | M |
| `9202fbf4fda603de90368613603004b2a68c830ff816a9ddc6074096beb44db7` | `modules/storage/src/test/scala/scholarchain/storage/embedding/CarriedMetadataReconciliationSpec.scala` | storage-engineer | A |
| `28e4a87fb34804e24448c70fec4c80bd37d16ad6415a1872013e52d4a782723a` | `modules/storage/src/test/scala/scholarchain/storage/embedding/P8l2PoliciesSpec.scala` | storage-engineer | A |
| `54606784660e8baa9d1ccded06805d70b21f82a927d1beacd2f1fdda17936eb2` | `modules/storage/src/test/scala/scholarchain/storage/embedding/ReviewRepairsSpec.scala` | storage-engineer | M |
| `ba2b6cf3ebc80ba347ebf844484282189058d164b0bafea8bbeffed912f43985` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/CarriedMetadataSpec.scala` | test-engineer | A |
| `0a3ff951061b9df77a6fea8d4d1c7b938a954dafb052f46e607b76275c8e448b` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/P8l2Support.scala` | test-engineer | A |
| `11557d6a81a4cf7e771c357686de53123243930254bfc769e98d6dd7049e26b8` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/Pb1MetadataUpdateSpec.scala` | test-engineer | A |
| `a10ae9d6e79dec73baf04e9538a935334661e5dd9b533fa43f024ab250785b55` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/Pb2FailureIsolationSpec.scala` | test-engineer | A |
| `76609db74c5f089cdfcb93040a879df857d267a3686cb48b2438ba73dc9f17b9` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/Pb5CarriedIdentitySpec.scala` | test-engineer | M |
| `0a72297a0d0be772e0a5b940b44ca4501dc1ddb0497f87c95e1b046568ca443b` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/RetryBoundsSpec.scala` | test-engineer | M |
| `14b015b68ca1c9a55651024493b42e654414404011cac09fae8b85c6f5341d82` | `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/SwitchPrecheckSpec.scala` | test-engineer | A |

### 1.2 Evidence (orchestrator-assembled, human-owned)

- Location: `docs/agent-runs/phase-08/p8-l2/**`, holding records 000-028 plus `gates/` and `runs/`.
- Manifest: `028b-successor-evidence.SHA256SUMS`, covering every file except 028 and 028b themselves.

These files were not touched (verified):
- `modules/core`/`core212`, `build.sbt`, `project/*`, `modules/rag/**`, `prompts/**`;
- the constitution and other worktrees;
- the 21 semantic-context v1 binding files (`005a`, `sha256sum -c` OK after the final check).

## 2. Carried-metadata finding and chosen local rule

### Finding (records 016, 020)

Verified independently before any change. On a switch to an older target generation, a chunk carried
from the selected generation silently served the target's **obsolete source-document metadata**.

Example, CM-2: the metadata was updated to p1 while B was selected. After the switch to A, A served
p0 under the same key, with 0 calls and exit 0. CM-3 and CM-4 (a forged authoritative record) behaved
the same way.

The human's literal sequence, CM-1 (update while A is selected, switch to B, back to A), does **not**
roll back. Model-specific fields were always the target's.

A second defect was found in review (CR11 F1, record 023). The first repair mixed the selected run's
`runId` with the target's provenance versions. Confirmed independently (record 024).

### Rule (records 016 s2-3, 021, 023 s2, 025)

**Field classes:**

| Class | Fields | Authority |
|---|---|---|
| Identity | `logicalIndex`, `documentType`, `logicalDocumentId`, `chunkOrdinal`, `contentRevision`, `textPointer`; provenance `textHash` | the `chk1` key and revision |
| Source-document | `sourcePointer`, `sourceDatasets`, ID lists, `startYear`/`endYear`; provenance `producer`, `sources`, `sourcesPointer`, `runId`, `policyVersion`, `modelVersion`, `promptVersion` | the values the index serves (selected generation); input chunks take the unit's values (PB1) |
| Model-specific | `modelId`, `modelVersion`, `fingerprintId`, `renderPolicyVersion`, `chunkPolicyVersion` | the generation's own record |
| Run/audit | metadata `runId` | never compared |

**Switch behaviour:** a carried chunk whose compared source-document fields differ from the selected
generation's is reconciled by a create-only metadata record in the target. Its contents are:
- the selected generation's source-document keys and the selected provenance whole;
- the target's identity and model keys;
- metadata `runId` = the reconciling run.

The repair makes no provider call, writes no vector, makes no wholesale copy across models, and adds no
run-field contract.

**Rejection:** the switch is blocked as `carried-metadata-unreconcilable` before any provider call when
either of these holds:
- reconciliation is unsafe: an unreadable, altered or invalid record, a selected `textHash` that does
  not match the revision, or a composed record that fails validation;
- the provenance versions differ.

On rejection the selection is unchanged, and only the target's `lastValidation` is written.

PB3 manifest and membership, PB5 key precedence, unrelated indexes and the pre-check guarantee are
preserved.

**Disclosed:** the provenance `runId` is never compared. If it is the only difference (CM-6c), the
target's own record is served with its run ID.

## 3. Expected versus observed

### Carried metadata (frozen in records 016 s4 and 023 s3; observed by the independent `CarriedMetadataSpec` and the module `CarriedMetadataReconciliationSpec`)

| Row | Expected after repair | Observed | Embedder calls |
|---|---|---|---|
| CM-1 | SELECTED A, p1, `metadataUpdated` 0 | same | 0 |
| CM-2 step 4 | SELECTED A, p1, fpA model fields, key and vector file unchanged, `runId` run 4, `metadataUpdated` 1, event | same; exactly 1 file created (A's record) | 0 |
| CM-2 replay / back to B | unchanged / SELECTED B, p1 | same | 0 / 0 |
| CM-3 (+ extension) | p1 and every source field from B; provenance = B's whole | same | 0 |
| CM-4 | BLOCKED `carried-metadata-unreconcilable`, B stays selected, exit 2 | same | 0 |
| CM-5 | other index unaffected | same | control: 1 for the other index |
| CM-6 / CM-6b | BLOCKED `carried-metadata-unreconcilable`, exit 2, fpB serves (Rb, ctx-v2) | same | 0 / 0 |
| CM-6c | SELECTED A, A's own (Ra, ctx-v1), `metadataUpdated` 0 | same | 0 |
| D1 (disposition 1) | v2 vector persisted, blocked, **v1 served**; next run reuses and serves v2 | same | 3 (`[2,1,1]`), then 0 |
| PB5 precedence, PB3 after crash | blocked `incomplete-relative-to-selected`; resume serves p1 | same (module) | 0 |

### PB1, PB2 and switch (record 001, unchanged; re-run on the final code inside the 220-test independent suite and the full check)

| Case | Expected (record 001) | Observed (final code) |
|---|---|---|
| PB1 steps 1-4 | calls 1, 0, 0, 0; new value readable; vector reused; replay identical | same |
| PB2 steps 1, 2, 3, 3', 4 | calls 4 `[3,1,1,1]`, 0, 0, 1, 1; W2 rejected with key, ID and reason, attempts 2 | same |
| Switch: blocked / replay / permitted | calls 0 / 0 / 1; active generation preserved | same |

### Runs A-D (record 027)

- Counts are identical to records 002/051.
- Original expectation (record 001: state byte-identical to L1): **not met for the 4 `report.json`
  files, and not claimed.**
- Successor expectation (record 016 s6): removing exactly the 6 additive `"metadataUpdated":0` entries
  per report reproduces record 051's hashes. **Met** for A, B, C and D.
- Every other non-event file is byte-identical to L1.

## 4. Gates and review (all on the final code unless noted)

| Gate | Result | Record |
|---|---|---|
| Independent tests before the carried-metadata repair | 217 run: 208 pass, 9 fail (all new or updated rows, by design) | 020 |
| Independent tests before the provenance fix | 220 run: 218 pass, 2 fail (CM-6, CM-6b) | 024 |
| `storage/test` | 122/122 | 025 |
| `rag/testOnly scholarchain.adversarial.embedding.*` | 220/220 | 025 |
| Format | pass | 025 |
| Runs A-D replay | counts identical; successor byte expectation met | 027 |
| **Final `sbt check` (JDK 17)** | **exit 0, 0 `*** FAILED ***`; contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 293, services 0, sparkAnalytics 97, storage 122, all Passed; `checkScalaBoundary` clean; marker 15:17:28 CST**; log `0bb4dd8e...b181` (`gates/O-check-final/check.log.gz`) | this record |
| Check coverage | No executable input under `build.sbt`, `project`, `modules`, `prompts` or `tests` is newer than the check's start (14:40:50). The only later file is `EMBEDDING-LOCAL.md` (doc-only P8-S13 at 15:09), which no test reads. | this record |
| P8-CR11 | REQUEST_CHANGES (F1 provenance versions); fixed in P8-S12 | 023 |
| P8-CR12 | **APPROVE**; LOW documentation wording, fixed in P8-S13 (Markdown) | 026 |
| P8-CR13 | **APPROVE** (documentation delta) | 026a |
| Earlier P8-CR9 and CR10 | APPROVE (PB1, PB2, pre-check) | 010, 013 |

Superseded and stopped: replay `runs/abcd-l2-s11/` (pre-S12 code) and one full check started after it.
That check was stopped before completion and wrote no marker (record 023 s4).

## 5. Dispositions of record 015

1. **Partial batch failure.** Valid vectors persist, and an incomplete generation or candidate is never
   committed or served. Pinned by D1 and PB2.
2. **Attempt bound.** The bound is per run: `maxAttempts` (3 with the defaults). Cross-run quarantine
   is not implemented, and this is documented. The imprecise "one attempt" wording is corrected in
   records 016 s5 and 013 and in `EMBEDDING-LOCAL.md`. Record 001 is not rewritten.
3. **Carried metadata rollback.** Resolved locally, as in section 2.
4. **Real-adapter mutation and versioning.** Deferred to the D-1..D-6/D13 coordination. No cloud policy
   is implemented. Record 018 notes the D-3 Option A conflict.

## 6. Handoffs

- **P7 -> P8 (successor).** Record 018 covers `9dd4f11`. All five `scholarchain.storage.vectors`
  blobs are identical to `e0fb89f`. `s3`, `RunLedger` and `common` are unchanged. Changes are confined
  to documentation and proposals: `HANDOFFS.md` 7B notes, the new `UPSTREAM-VALIDATION.md` section 3,
  and revision-6 D-1..D-6. Record 004 is preserved.
- **P8 -> P9.** Record 005 and `005a` are unchanged. The 21 files at `33ca7b0` re-verified after the
  final check.

## 7. Not done in this order (stated explicitly)

- **The D-1..D-6 consultation was not performed.** Record 018 section 4 holds only the Phase 8 impact
  notes. It is not the consultation's requested trace or six-row table, and neither is claimed.
- No acceptance, staging, commit, merge, push, cleanup, provider call, AWS operation or spending took
  place.

## 8. Open items for the owner

1. Accept, edit or reject the rule in section 2, including the disclosed `runId`-only behaviour
   (CM-6c), and the dispositions in section 5.
2. Deferred, LOW: the scaladoc `MetadataRecords.scala:175-176` repeats the claim that the CR12
   finding corrected in the Markdown. Changing it would invalidate the final check's coverage, so it
   is left as a follow-up for storage-engineer. Non-blocking INFO notes are in records 010, 013, 023,
   026 and 026a.
3. Still open: PB3-real and PB5-real; D-6/D13 before any merge; D-1..D-6 PENDING; dependencies D1-D9
   (P8-L1 record 019); Bedrock quota UNVERIFIED; `/tmp/p8t1-*` cleanup (P8-L1 record 031).
4. Commit authorization, if wanted: the 18 paths of `028a` plus `docs/agent-runs/phase-08/p8-l2/**`.
