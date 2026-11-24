# Record 016: carried-chunk metadata, code inspection, proposed rule and frozen expectations

Author: orchestrator, 2026-11-13, after record 015 and **before any code change** for it. Records 001
and 014 are not rewritten. This record adds successor expectations. Category: synthetic fixtures and
fakes only.

## 1. Inspection of the current code (snapshot `014a-final-snapshot.SHA256SUMS`, unchanged)

- When the target generation is not the selected one, the candidate carries every chunk that is live
  in the selected generation and absent from the input. The carried entry comes from the target's own
  committed live set:
  - pre-check: `EmbeddingIngestion.scala:614`, `absent.flatMap(targetLive.get)`;
  - commit: `EmbeddingIngestion.scala:1051-1053`, `absent.flatMap(prevByChunk.get)`.
- The carried entry keeps its `metadataRecord` reference, if it has one. The query therefore serves
  the target's effective metadata (`LocalGenerationStore.readLive`/`effective`, `:535-560`). It does
  this even when the selected generation serves different, newer source metadata.
- `coverageProblems` compares only chunk, vector key and revision (PB5). The PB1 digest
  (`MetadataRecords.scala:112-120`) includes model-specific keys (`modelId`, `modelVersion`,
  `fingerprintId`), so it cannot compare records across generations as written.
- Pinned today as "PB1 control (not PB5)": `CarriedIdentitySpec` (storage) and
  `Pb5CarriedIdentitySpec` (test-engineer) assert that the carried chunk keeps the target's stored
  metadata.

**Expected finding (to be established independently by P8-T6):** a switch back to an older target
generation silently restores obsolete source metadata. Example: metadata updated while the other
generation was selected, then a switch back with that chunk carried. When the update happened while
the target itself was selected (the human's literal sequence), no rollback is expected, because the
target already holds the new record.

## 2. Field classes (from `VectorMetadataSchema.forUnit` and core `Provenance`)

| Class | Metadata keys | Provenance fields |
|---|---|---|
| Identity (bound by the `chk1` key) | `logicalIndex`, `documentType`, `logicalDocumentId`, `chunkOrdinal`, `contentRevision`, `textPointer` | `textHash` |
| Source-document (model-independent, locally mutable) | `sourcePointer`, `sourceDatasets`, `researcherIds`, `communityIds`, `workIds`, `topicIds`, `institutionIds`, `startYear`, `endYear` | `producer`, `sources`, `sourcesPointer` |
| Model-specific configuration | `modelId`, `modelVersion`, `fingerprintId`, `renderPolicyVersion`, `chunkPolicyVersion` | `policyVersion`, `modelVersion`, `promptVersion` |
| Run/audit | `runId` | `runId` |

storage-engineer confirms or corrects this table against the code and documents the final version.

## 3. Proposed local rule (for P8-S11; storage-engineer may refine it with reasons)

1. **Authority.** For the source-document class, the authoritative values are the effective values
   served by the index's **selected** generation at the start of the run. Every metadata change that
   reaches serving is committed into the selected generation, or into a target that becomes
   selected.
2. **Reconcile, do not copy.** On a switch, compare each carried chunk's source-document fields
   (target effective versus selected effective).
   - If they differ, commit a new create-only metadata record in the target. It takes the
     source-document fields from the selected generation, and the identity and model-specific fields
     from the target's own effective record (target fingerprint unchanged).
   - The metadata `runId` is the reconciling run's ID, as for a PB1 update record.
   - Run/audit fields are never compared, and no new run-field contract is introduced.
   - The vector file is not touched and nothing is embedded.
3. **Validation unchanged.** PB3 manifest and membership digest, PB5 key comparison, record integrity
   and schema/limit checks all apply. A failure blocks with the previous selection kept. Unrelated
   indexes are untouched.
4. **Explicit rejection.** If reconciliation is not safely possible, block the index before any
   provider call. Examples: the selected generation's effective record cannot be read or verified,
   or the composed record fails validation. The block code is `carried-metadata-unreconcilable`, the
   selection is unchanged, and nothing is created for the index.
5. **Counting.** A reconciled carried chunk counts in the existing `metadataUpdated` (no new report
   field), and emits the event `carried-metadata-reconciled`.

## 4. Frozen expectations (X = `researcher-profile-v1`; fpA, fpB same dimension; sp = `sourcePointer`)

| ID | Steps | Before repair (expected) | After repair (expected) |
|---|---|---|---|
| CM-1 (human's sequence) | 1 run1 fpA {R1, R2 sp=p0}; 2 run2 fpA {R1, R2 sp=p1} (PB1 update in A); 3 run3 fpB {R1, R2 sp=p1}; 4 run4 fpA {R1} (R2 carried) | step 4: SELECTED A, calls 0, R2 served sp=p1 (no rollback) | same; `metadataUpdated` 0 at step 4 |
| CM-2 (update while B selected) | 1 run1 fpA {R1, R2 p0}; 2 run2 fpB {R1, R2 p0}; 3 run3 fpB {R1, R2 p1} (PB1 update in B, calls 0); 4 run4 fpA {R1} (R2 carried) | step 4: SELECTED A, calls 0, **R2 served sp=p0 (rollback)** | step 4: SELECTED A, **calls 0**, R2 served sp=p1; `modelId`/`modelVersion`/`fingerprintId` = fpA's; vector key unchanged; A's R2 vector file bytes unchanged; metadata `runId` = run4; provenance source fields = B's effective; `metadataUpdated` 1; event `carried-metadata-reconciled`; exit 0 |
| CM-2 replay | run4 again (same run ID) | — | calls 0, state outside per-run files unchanged |
| CM-2 back to B | 5 run5 fpB {R1} (R2 carried) | — | SELECTED B, calls 0, R2 sp=p1, `metadataUpdated` 0 |
| CM-3 (fresh B with different metadata) | 1 run1 fpA {R1, R2 p0}; 2 run2 fpB {R1, R2 p1}; 3 run3 fpA {R1} | step 3: R2 served p0 (rollback) | step 3: R2 served p1, fpA model fields, calls 0 |
| CM-4 (unreconcilable) | CM-2 steps 1-3, then corrupt B's R2 metadata record bytes; 4 run4 fpA {R1} | step 4: SELECTED A (serves p0) | step 4: BLOCKED `carried-metadata-unreconcilable`, **calls 0**, selection B unchanged, A's live set and files unchanged except `lastValidation`, exit 2 |
| CM-5 (isolation) | CM-2 with a second index that has input in run4 | — | the other index's outcome and files are unaffected |
| PB5/PB3 | existing suites | pass | pass; a carried chunk under another key is still blocked `incomplete-relative-to-selected` |
| D1 (disposition 1) | 1 run1 fpA {R1 v1} SELECTED; 2 run2 fpA {R1 v2 (new text), R3 (permanent failure)} | step 2: R1 v2 vector persisted; BLOCKED `incomplete`; query serves R1 **v1**; 3 run3 fpA {R1 v2}: calls 0 (reused), LIVE_SET_UPDATED, serves v2 | same |

The pinned PB1 controls change from "stale metadata accepted" to "reconciled to the selected
metadata". Their owners list the changes.

## 5. Dispositions 1, 2 and 4 of record 015

1. Already the implemented behaviour: valid vectors are stored, and an incomplete candidate is never
   committed or selected. Row D1 pins it independently.
2. Bounded per-run `maxAttempts` is kept, and there is no cross-run quarantine. **Erratum to record
   001 section 6 item 2** (record 001 unchanged): "today one attempt per new run ID" is imprecise. A
   permanently failing text costs up to `maxAttempts` attempts per new run ID: one when it is alone in
   its call (row 3'), two when it shares a call without transient failures, and up to `maxAttempts`
   with transient failures or interruptions.
4. Deferred to D-1..D-6/D13. No cloud policy is implemented.

## 6. Successor expectation for reports (records 001/008 unchanged)

Record 001's regression row expected L1-identical state. Successor expectation: every
`runs/<rid>/report.json` gains `"metadataUpdated":0` (or the observed count) in each counts object.
Removing exactly those additions must reproduce the record 051 report hashes. No original byte
identity is claimed for those files.
