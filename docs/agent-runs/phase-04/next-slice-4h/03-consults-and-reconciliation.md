# 4H planning: consult results and reconciliation (orchestrator)

Orders: `02`.
- **Every consult was read-only.** No repository write, sbt run, job, cache read or network call. Each agent's scratch files are outside the repository.
- **The counts below are the agents' own reads** of tracked inputs and retained 4G outputs. They are **planning observations, not gates and not expected values**. The independent generator (`04` §5) produces the expected values, and the rules are **not** tuned to these figures.

## C-H, hadoop-engineer (STATUS COMPLETE)

**R1 to R5 confirmed; two more sites added:**
- R1b: the in-run identifier check and `openIdentifier` reopen every upstream through `openUpstream` by role (`PublicationGate.scala:937-947`, `:992-1006`).
- R3 is used in six places: `checkOrigin` `IdentifierObservations.scala:117-121`, `:137-147`; `IdentifierJobs.scala:59-68`; `IdentifierPipeline.scala:366-379`, `:639-643`; the completion codec `IdentifierPublication.scala:196`, `:204`.

**The narrowest change: identifier-only functions; no shared set is widened and no candidate file is edited.**
- `IdentifierObservations`:
  - new `acceptedSources(SN)` = {OPENALEX, CROSSREF};
  - new `policiesFor(role, source)` = OPENALEX↔`openalex-slice-v1`, CROSSREF↔`crossref-slice-v1`;
  - `checkOrigin` compares against `context.sourceType`.
- `IdentifierJobs` gets a source job key.
- `IdentifierPipeline` gets the parameter `sourceType`, default OPENALEX.
- `PublicationGate` gets `openSourceEvidenceOf(…, source)` and `openIdentifierUpstream(…)`, used by the in-run check. `openUpstream` and `openSourceEvidence` are unchanged.
- `IdentifierPublication`:
  - `RunOutcomeReader.source` gets a `source` parameter, default OPENALEX;
  - the codec checks `acceptedSources` and `policiesFor`.
- `LocalIdentifierRunner` (test classpath) gets `--source-type`, default OPENALEX.
- JOBS.md: the J03/J04 section.

**What stays unchanged:**
- **No core contract change**, so `core` and `core212` are unaffected. CROSSREF already has the work namespace `crossref` (`WireEnums.scala:64`, `ExactIdentifiers.scala:205-213`, `:1445-1449`), and `fromAssertion` has no source rule (`:506-528`).
- **The labels are kept:** `exact-identifier-v1` and `identifier-run-completion-v1`. The field set is unchanged; only the allowed upstream values widen.
- **OpenAlex identifier outputs stay byte-identical by design.**

**The candidate run keeps refusing Crossref through four untouched barriers:**
- `openUpstream` gives WRONG_SOURCE.
- `identifierRecord` uses `expectedSource` = OPENALEX, so the binding gives UPSTREAM_SET_INCONSISTENT (`CandidatePipeline.scala:859-874`).
- The gate and codec pins (`CandidatePublication.scala:411`, `:793-843`).
- The task check (`CandidateSubjectJobs.scala:680`).

**R4 (REAL_RAW_EXTRACT):**
- If approved, add `UpstreamRoles.identifierEvidenceClasses(DBLP)`. Do **not** edit `IdentifierPublication.scala:89-97`, because the candidate run delegates to it (`CandidatePublication.scala:189`).
- The S1 run needs J01, J07 and J08 with the declarations DTD and `--evidence-class REAL_RAW_EXTRACT`.
- **Re-running S1 under another class without a decision is false provenance (`phase-4f/39`:45). No.**
- J03 reads only `sourceUrls` and `sourceAuthorIds`, so the exposure 4F guarded against is small for J03 and stays large for candidates.

**Expected shape (C-T to verify independently):**
- **IR-S2:** J04 GROUPS 4, all cross-source DOI groups with 2 members; SINGLE_SUBJECT_KEYS 28; CONFLICT 0.
- **IR-S1:** GROUPS 26: 24 DOI groups and 2 ORCID groups on `10.3390/s18020464` and its DBLP work. CONFLICT 0.
- **Union:** J1 = 28.

**Measurement placement:** recommends B (a tool) over A (a new job). A would need a run protocol about the size of `IdentifierPipeline.scala`, plus a new core record. Either way:
- the join is keyed on J04 DOI groups, never on `work.doi`;
- Crossref ORCIDs are read from assertions or J03 observations, because J02 `sourceAuthorIds` are always empty (JOBS.md:707);
- a multi-DOI DBLP work is J5.

## C-ER, entity-resolution-engineer (STATUS COMPLETE)

**The pairing is tier-1 DOI equality.** The field rules compare records that carry one DOI; they are not linkage or match policy.
- **`recordType`** touches reserved Phase 5 policy (`candidate-features-v1.md:198`). The 4H table must be **measurement-only**, ER-owned and human-ratified under its own label, and matching never consumes it.
- **Title:**
  - remove **at most one** final U+002E, then trailing whitespace, on **both** sides;
  - exact code-point equality, with no other folding;
  - split REPEATED into REPEATED_EXACT and REPEATED_AFTER_FOLD.
  - The 7 remaining differences come from subtitles, inline markup and a Crossref entity kept verbatim. They are source rendering differences, not errors.
- **Venue:** presence only. IDs are hashed per source (`StableIds.scala:21-22`), and `venue.equal` is NOT_APPLICABLE (`candidate-features-v1.md:191`).
  - **All 4 NEW venues are series names that DBLP holds in `<series>` but J01 does not store as a venue.**
  - So venue presence should be **reported separately and excluded from the overall J2 total** (a human decision).
- **The `recordType` table:** a closed 6×5 table (`04` §3.4), with book↔reference-book as REPEATED (a human decision). Any unlisted pair is NOT_COMPARABLE.
- **Author alignment:** per-author ORCID agreement or conflict, name agreement and order all need it. A work-level ORCID **set** comparison needs none and makes no identity claim, but cannot see per-author conflicts.
  - A later, non-identity positional rule is sketched. **Not for 4H.**
- **Separation rules S1 to S7** are adopted in `04` §6.
- **Correction R-ER-5:** the kept Crossref `DOI` is lowercase. Fixed in `01`.

## C-T, test-engineer (STATUS COMPLETE)

**The generator** is `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`, standard library only, with a hash-bound `ALLOWED_INPUTS` list. Its inputs:
- `dblp-types-raw.expected.json` for S1;
- the S2 XML, with titles re-derived by copying the tracked folding generator;
- Crossref `part-01`, cross-checked against `crossref-demo.expected.json`;
- the frozen ER rule record.

**Forbidden:** `modules/**`, `experiments/**`, any 4H diff and every run tree.

It outputs, per identifier run, the J03 and J04 expectations, then the measurement. It is recorded after the rules are frozen and **before any 4H implementation**.

**Supporting tests:**
- 20 hand-checkable vectors (V1 to V20), including the no-double-count case V17, the J5 cases V11 to V16, and fail-closed cases.
- **Preservation:**
  - every existing expected file and generator byte-unchanged, and each `--check` exits 0;
  - `LabelPrescanAdversarialSpec.scala:307-335` re-targeted only if R4 is approved, with an explicit candidate pin added;
  - a new `tests/contracts` vector characterizing a CROSSREF exact-identifier observation, to show there is no core change.
- **The strict comparator** is reused unchanged, with 4H copies of the run tools (BASE `cd53f45`, `run-4a…`). A new self-test case n7 covers a Crossref tree.

**Hazard:** the candidate run shares `openUpstream` and `UpstreamRoles`, so widening either would open the candidate run silently. Tests must assert that the candidate is refused **before any write**.

**Correction to the `02` draft:** "exactly one class per field" holds for **scalar** fields only. The ORCID-set comparison can put one work in several classes.

**Decisions raised:**
- D-T1: zero authors as absent;
- D-T2: a multi-DOI work excluded;
- D-T3: overlap between identifier runs refused;
- D-T4: J1 counted after the J5 exclusions.

**Risk R-1:** a tool outside sbt projects is not covered by `sbt check`.

## Reconciliation

| Topic | Consults | Plan (`04`) |
|---|---|---|
| Join change | C-H's identifier-only functions; C-T's hazard | adopted, plus explicit before-any-write candidate refusal tests |
| R4 (raw S1) | a human decision; no class relabel | **H-2**, recommended approve (identifier runs only) |
| Measurement placement | C-H: B (tool); C-T R-1: B is outside `sbt check` | **H-5**, recommended **C**: a hadoop-owned report on the module **test** classpath. It reuses the public gates and runs inside `sbt check`. No production run protocol and no core record |
| Field rules | C-ER rules; C-T vectors | frozen in an ER policy record **before** expectations (**H-6**) |
| Venue in the total | C-ER: exclude | **H-6a**, recommended exclude; reported separately |
| Zero authors | C-ER H-ER-3, C-T D-T1 | recommended: 0 means absent |
| Multi-DOI, overlap, J1 timing | C-T D-T2 to D-T4 | recommended: exclude, refuse, and count J1 after the exclusions (J5 reported separately) |
| Expected-file content | C-T: per-work values | **changed:** IDs, classes and non-text scalars only. Title keys and ORCIDs appear as SHA-256, so no Crossref text is repeated in Git, consistent with the human's 4G retention ruling (**H-7**) |
