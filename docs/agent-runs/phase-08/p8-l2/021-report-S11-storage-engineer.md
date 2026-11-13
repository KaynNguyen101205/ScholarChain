# Record 021: P8-S11 report (storage-engineer), carried-metadata reconciliation, with verification

Report received 2026-11-13 (STATUS: COMPLETE). Condensed by the orchestrator; items marked **verified**
were re-checked.

## Files (SHA-256 after; **verified**)

| Change | Path | Before -> after |
|---|---|---|
| modified | `modules/storage/src/main/.../EmbeddingIngestion.scala` | `95cf0935...` -> `efb35b48a10eb3a82a16ed20a546441e21f1de2e3a44c3bb5f4c960632cc8588` |
| modified | `.../LocalGenerationStore.scala` | `75ec54ac...` -> `54f9c8167a4389c5afbc62dab73ac281fb14c0855baecd81f3b73a2ea4c85122` |
| modified | `.../MetadataRecords.scala` | `c868f189...` -> `78e59693c00ab23f4d6e6e757af6fd53388755e3591971e433c3ca6644545483` |
| modified | `modules/storage/src/test/.../CarriedIdentitySpec.scala` | `4852bbb2...` (HEAD) -> `bd0e24be0e80c552afb0cdccc84de9e5ed7c22ac6d36780598e9550267a66f16` |
| created | `modules/storage/src/test/.../CarriedMetadataReconciliationSpec.scala` (15 tests) | `63c73062564d999d6675fa3ac01c2b9327a1688bd843281024d415dfd1cdc651` |
| modified | `modules/storage/EMBEDDING-LOCAL.md` | `b7fb4cbe...` -> `7da106084d2bf93b7fa85759d1f01fc7a7a5ffb90024cee0e81780e3fcfd864b` |

`LocalDocumentStore.scala`, `EmbeddingModel.scala` and all 21 semantic-context v1 files unchanged
(`sha256sum -c 005a`: OK, **verified**). test-engineer's files unchanged since record 020 (**verified**).

## Gates (`gates/S11/`, **verified** from logs)

| Gate | Result |
|---|---|
| `storage/test` | 114 run, 114 succeeded (99 + 15); exit 0 |
| `rag/testOnly scholarchain.adversarial.embedding.*` | 21 suites, 217 run, 217 succeeded, 0 `*** FAILED ***` (before: 208/9); exit 0. This re-runs every PB1, PB2 and switch case of P8-T5 against the final code |
| `storage/scalafmtCheckAll scalafmtCheckAll scalafmtSbtCheck` | exit 0 (first attempt failed on 2 unformatted files; `storage/scalafmt storage/Test/scalafmt` applied; logs `*.attempt1*` kept) |

## Field classes and authority rule (final)

Record 016 section 2 confirmed, coded as `MetadataFieldClasses` (partition of the 21 metadata keys and 8
`Provenance` fields, tested). Authority: source-document values are those the index **serves**; a chunk in
the input takes the unit's values (PB1); a carried chunk keeps the values the selected generation serves at
the start of the run; a switch changes only model-specific fields and the vector. Provenance version fields
(`policyVersion`, `modelVersion`, `promptVersion`) stay the target's.

## Design (as reported)

- `reconcileCarried`/`reconcileOne` read both effective records with `readLiveChecked`, require identity
  agreement and a schema-valid selected record, compare `MetadataComparison.sourceDocumentDigest`
  (source-document fields only), and compose: metadata = target identity + model keys, selected source
  keys, `runId` = reconciling run; provenance = selected `producer`, `sources`, `sourcesPointer`, `runId`,
  target versions and `textHash`. `metadataRecordProblem` validates the composed record without writing.
- Pre-check in `processIndex` after coverage, writing nothing; failure ->
  `blockBeforeEmbedding` with `carried-metadata-unreconcilable`. Commit repeats it as defence in depth;
  records written create-only; reconciled entries replace carried entries and join the expected set for
  `validateLiveSet`; PB3 membership digest covers the reference; event after `generation-validated`.

## Observed per row (independent and module tests)

CM-1: no reconciliation, p1 served, calls 0. CM-2 step 4: SELECTED A, **calls 0**, `metadataUpdated` 1,
p1 served, `runId` run 4, fpA model fields, A's vector file byte-identical, exactly one file created (A's
record). CM-2 replay: UNCHANGED, calls 0. Back to B: calls 0, p1. CM-3 (+ extension): p1 and every source
field from B, calls 0. CM-4: BLOCKED `carried-metadata-unreconcilable`, exit 2, **calls 0**, B stays
selected, only A's `generation.json` (`lastValidation`) changes. CM-5: other index identical to control.
D1: v2 persisted, blocked, v1 served; then 0 calls, v2 served. Module-only: three more unreconcilable kinds
(selected vector missing, target record altered, composed record over the 2 KB filterable limit), PB3
manifest covers the reconciled reference, crash between commit and select then resume serves p1 with 0 calls;
PB5 precedence (a carried chunk under another key is still `incomplete-relative-to-selected`).

## Changed existing assertions

`CarriedIdentitySpec` "PB1 control": from "accepted with fa's stored metadata" to reconciliation; earlier
assertions kept; added calls 0, `metadataUpdated` 1, vector file byte-identical, served `sourcePointer` =
fb's, `documentType`, fpA model fields, `runId` = run 3.

Unpinned behaviour change: a switch whose carried chunk's target record cannot be read was blocked
`validation-failed` at commit; it is now blocked `carried-metadata-unreconcilable` before embedding
(documented).

## Risks reported

Provenance `runId` of a reconciled record is copied from the selected generation (copied, never compared;
not frozen by record 016). A corrupted selected generation can block a switch away from it. A provenance
difference only in version fields is not reconciled. Only CM-4 (forged record) tests unreconcilability
independently.
