# Record 023: review P8-CR11 (REQUEST_CHANGES) and orchestrator decision on provenance versions

## 1. P8-CR11 (code-reviewer), verdict REQUEST_CHANGES

Received 2026-11-13. Read-only review of the P8-S11 repair (record 021) and the P8-T6 tests (record 020),
using the input in `gates/CR11-input/`.

### F1, MEDIUM (blocking): provenance version fields are classed model-specific

`compose` (`EmbeddingIngestion.scala:714-724`) builds the reconciled provenance from two sources:
- from the selected generation: `producer`, `sources`, `sourcesPointer`, `runId`;
- from the target: `policyVersion`, `modelVersion`, `promptVersion`.

`MetadataRecords.scala:193` puts those versions in `ModelSpecificProvenance`, and
`sourceDocumentDigest` (`:136-149`) leaves them out of the comparison. Storage's own document
(`EMBEDDING-LOCAL.md:691-694`) says they are the producer's transformation versions, not bound to the
fingerprint. Core `Provenance` is one claim: producer, run, versions (`SourceRecords.scala:15-20`).

Failure scenario:
1. run1 fpA: R2 has provenance runId Ra and `policyVersion` ctx-v1.
2. run2 fpB: R2 with the same text has runId Rb and ctx-v2.
3. run3 fpA {R1}: R2 is carried.

Result: SELECTED, exit 0, with served provenance (runId Rb, `policyVersion` ctx-v1). No run produced
that combination.

A version-only difference silently serves A's obsolete (Ra, ctx-v1). No test can catch either case,
because every fixture uses one version on both sides.

### Everything else: verified as sound

The reviewer verified the following:
- The authority rule for the metadata keys.
- No silent obsolete-key path: resume after a crash, in-place update, leftover, missing or altered
  target record, selected generation without a record.
- No wholesale copy. Metadata model keys always come from the target.
- No vector write and no re-embedding. Records are create-only, and the composed record is validated.
- PB3, including the forged reconciled record and `manifest-mismatch`. PB5 precedence.
- Selection kept on every failure. Isolation of unrelated indexes. A pre-check that is never stricter
  than the commit.
- Metadata `runId` follows the PB1 precedent, and no run-field contract is invented.
- The frozen rows are asserted exactly, and only the listed assertions changed.
- No overclaim in the document. Ownership held.

### INFO (non-blocking)

- **I1.** A crash at `generation-validated` precedes the `carried-metadata-reconciled` event. The
  resumed run therefore reports `metadataUpdated` 0, and no event is logged (the same holds for PB1).
- **I2.** After `select-refused`, the count and the event are still reported.
- **I3.** "Blocks exactly when it would block after" is imprecise when input rejections exist. The
  pre-check is still never stricter.
- **I4.** A corrupted selected generation can block a switch away from it (disclosed).
- **I5.** `EMBEDDING-LOCAL.md:804` is a long line.
- **I6.** A final `sbt check` after S11 is still needed.
- **I7.** Only CM-4 tests unreconcilability independently.

## 2. Orchestrator decision (supersedes record 016 section 2's provenance classification)

Record 016 is left unchanged; its provenance row was wrong. Successor classification:

| Class | Provenance fields |
|---|---|
| Identity | `textHash` |
| Source-document provenance: one producer claim | `producer`, `sources`, `sourcesPointer`, `runId`, `policyVersion`, `modelVersion`, `promptVersion` |

The metadata-key classes of record 016 section 2 are unchanged. That includes `renderPolicyVersion`
and `chunkPolicyVersion`, which are model-specific because they are fingerprint fields.

Successor rule (reviewer's option 1, which is record 015's "reject explicitly"):

1. If the carried chunk's provenance `policyVersion`, `modelVersion` or `promptVersion` differ between
   the selected effective record and the target effective record, the switch is blocked with
   `carried-metadata-unreconcilable`. The block happens before any provider call and before any
   write except the target's `lastValidation`. The selection is unchanged. This applies even when
   every other source field is equal.
2. Otherwise a reconciled record takes the selected generation's provenance whole. The version
   fields are then equal, and `textHash` is equal by identity.
3. Provenance `runId` is still never compared. If only the run differs (sources, versions and
   metadata source keys all equal), nothing is reconciled, and the target's own record is served
   with its run ID. That is a run/audit field and is out of scope (record 015).

## 3. Successor frozen rows (added to record 016 section 4)

| ID | Steps | Before fix | After fix |
|---|---|---|---|
| CM-6 | 1 run1 fpA {R1, R2: sp p0, provenance runId Ra, policyVersion ctx-v1}; 2 run2 fpB {R1, R2 same text: sp p1, runId Rb, ctx-v2}; 3 run3 fpA {R1} (R2 carried) | step 3 SELECTED A; served (Rb, ctx-v1) | step 3 BLOCKED `carried-metadata-unreconcilable`, **calls 0**, selection fpB unchanged, A files unchanged except `generation.json` `lastValidation`, exit 2 |
| CM-6b | as CM-6, but R2 identical in fpB except provenance ctx-v2 (sp, sources, ID lists equal) | step 3 SELECTED A, serves A's (Ra, ctx-v1) | step 3 BLOCKED `carried-metadata-unreconcilable`, calls 0, exit 2 |
| CM-6c | as CM-6b, but only provenance `runId` differs (versions equal) | SELECTED A | SELECTED A, calls 0, `metadataUpdated` 0, A's own record served (run field not compared) |
| CM-3 extension | unchanged | — | served provenance equals fpB's effective provenance exactly (all fields, since the versions are equal) |

## 4. Orders

- **P8-T7 (test-engineer):** independent rows CM-6, CM-6b and CM-6c, plus the CM-3-extension
  whole-provenance assertion. Run them before the fix.
- **P8-S12 (storage-engineer):**
  - code;
  - module tests;
  - `EMBEDDING-LOCAL.md`: the class table, the rule and the residual text. Also correct I3's
    wording, and optionally I1 and I5.

Then: focused gates, Runs A-D replay, one final `sbt check`, and a delta review P8-CR12.

The P8-S11 replay of Runs A-D ran on the pre-fix code and was superseded. Its output in
`runs/abcd-l2-s11/` is kept as history. The full check started after it was stopped before
completion: no marker was written, and the marker is still 13:19:36.
