# 4C design reconciliation: provisional rulings by the orchestrator

These reconcile `03`, the domain design, with `04`, the Hadoop design. All are routine details inside B1 to B3; none widens scope. They are **provisional until the code-reviewer design check (`06`, `07`)**. After that, `08` freezes the design.

## Accepted as designed

- **Contracts**: `03` sections 0 to 8.
  - Two records: `source-identifier-assertion-v1` and `source-association-v1`.
  - Supporting types: `IdentifierNamespace`, `SourceSubjectKind`, `SourceAssociationKind`, `SourcePath`, `ScoreText`, `SourceIdentifierNormalization`.
  - `OpenAlexEntityId`, and the `StableIds` functions `openAlexWorkId`, `openAlexInstitutionId`, `openAlexTopicId`, `sourceIdentifierAssertionId` and `sourceAssociationId`.
  - New ID kinds `SourceAssertionId` (`sia1:`) and `SourceAssociationId` (`sas1:`).
- **Job**: `04` sections 1 to 9.
  - Framing, bounds, keys, the bundle unit, `conflicts` holding bundles, the source completion, `openSource`, and the guard on `open`.
  - The G1 to G11 re-proof, the determinism classes C1 to C5, the DBLP proof, and the file layout.
- **Plan corrections**: domain P1 to P9 and Hadoop findings 1 to 9 are accepted. `next-slice-4c/03` is superseded where they differ.

## Mapping of C2, C3 and C4

| Gap | Record and field | Codec and API |
|---|---|---|
| C2: several IDs per work | `SourceIdentifierAssertion`, subject `WORK`. Namespaces `openalex-work`, `doi`, `mag`, `pmid`, `pmcid` and `openalex-ids-other` (R1). `sourcePath` is one of `id`, `ids.openalex`, `doi`, `ids.<key>` | `SourceIdentifierAssertion` `WireCodec`; `derive(...)`; `StableIds.sourceIdentifierAssertionId`; `SourceIdentifierNormalization.normalize` |
| C3: mention→institution, work→topic | `SourceAssociation`. Kinds `MENTION_INSTITUTION` (no score), `WORK_TOPIC` and `WORK_PRIMARY_TOPIC` (exact score text, `sourceIndex`). Targets: `openalex:I…` and `openalex:T…` IDs from `StableIds.openAlexInstitutionId` and `openAlexTopicId`; `institution-v1` and `topic-v1` records unchanged | `SourceAssociation` `WireCodec`; `derive(...)`; `StableIds.sourceAssociationId`; `ScoreText` |
| C4: the source path of each author ID | `SourceIdentifierAssertion`, subject `MENTION`. Namespaces `openalex-author` and `orcid`, one per path (`author.id`, `author.orcid`, `author.observed_orcids[k]`, `raw_orcid`). `author-mention-v1` unchanged | As C2 |

An asserted ORCID or DOI only fills `normalizedValue` lexically. It is never a verified identity, an anchor or a match, and no winner is chosen among candidates.

## Rulings where the two designs differ

| ID | Point | `03` (domain) | `04` (Hadoop) | Ruling |
|---|---|---|---|---|
| R1 | Unknown `ids.<key>` | Counted only (closed set, no bucket) | Bucket `openalex-ids-other` | **Add the `openalex-ids-other` namespace now**: subject `WORK`, `normalizedValue` always None, key kept in `sourcePath`. "Without losing source-specific IDs" requires it, and adding a member later would force a v2 |
| R2 | `AuthorMention.sourceAuthorIds` for OpenAlex | Empty | `[bare A]` | **Empty.** The assertions are the single place author IDs live. JOBS.md states this, and J01 is unchanged |
| R3 | ROR on `institution-v1` | Assertions only; `externalIds` empty | Also in `externalIds` | **Assertions only; `externalIds` empty** (P5). That avoids a winner or conflict across works |
| R4 | A well-formed string that fails the provider grammar at a **non-anchor** ID field (`ids.openalex`, `author.id`, institution `id`, topic `id`, ORCID, DOI) | Kept as an assertion with `normalizedValue` None; counted `_NOT_NORMALIZED` | Rejects the work (`INVALID_AUTHOR_ID`, `INVALID_INSTITUTION_ID`, `INVALID_TOPIC_ID`, `INVALID_ANCHOR` for `ids.openalex`) | **Keep and count, never reject the work.** No entity record and no association is made from an unnormalized institution or topic ID; the raw text stays on the fallback subject. Only the work anchor `id` rejects (`INVALID_ANCHOR`). Fixture-namespace IDs therefore never become anchors, entities or associations. Reasons `INVALID_AUTHOR_ID`, `INVALID_INSTITUTION_ID` and `INVALID_TOPIC_ID` are dropped |
| R5 | Wrong JSON type at a selected field (for example a numeric `ids.mag`, or `authorships` that is not an array) | Counted `_NOT_STRING`; no assertion | Rejects the work `MALFORMED_FIELD` | **Reject the work as `MALFORMED_FIELD`.** A shape the slice cannot represent is made visible, not silently dropped. Real evidence for non-string IDs is absent: the 5-record sample has only `openalex` and `doi` under `ids` |
| R6 | A string value with a control character, an unpaired surrogate, or more than 512 units at a selected ID field | Counted `_MALFORMED` / `_TOO_LONG`; no assertion | Rejects the work `INVALID_TEXT` | **Reject the work as `INVALID_TEXT`**, for the same reason as R5 |
| R7 | Blank string ID | Counted; no assertion | Counted; no assertion | Agreed |
| R8 | Primary-topic index | `sourceIndex` None | Rank None or 0 | **`sourceIndex` None** (P2) |
| R9 | Reject schema (Hadoop D-R) | — | Hadoop-local `source-reject-v1`; `reject-v1` untouched | **`source-reject-v1`**, as B2 requires |
| R10 | Driver integration (Hadoop D-A) | — | A new `SourcePipeline.scala`; `PipelineDriver.scala` byte-identical | **As recommended.** Re-prove G1 to G10, as the human's order requires |

## Carried observation, not repaired in this slice

**F7 (Low, DBLP, from Hadoop finding 11).**
- **Scenario:** a `run-completion.json` that the run did not write appears before the DBLP commit.
- **Effect:** the run ends FAILED with `pairsPublished=false`, while `openPairs` may still accept the foreign file.
- **Why it is not repaired:** reported per the order, with no new repair cycle. The source protocol checks for this case (Hadoop G6).

## DBLP preservation evidence (orchestrator, before any `modules/hadoop` edit)

Baseline DBLP runs are captured at base `71ed4a3` with a fixed RunId, for the byte comparison in Hadoop section 6.3. See `raw/dblp-baseline/`.
