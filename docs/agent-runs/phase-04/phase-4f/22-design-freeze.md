# 4F step 2: frozen design (orchestrator consolidation, for code-reviewer approval)

**Status: PROPOSED FREEZE.** This design binds once code-reviewer approves it. It authorizes no implementation: steps 2c to 6 each need the human's authorization, and `15` stops after this review.

**Authority:** `15`, then H1/H2 as in `next-slice-4f/08` §1, then `08` §3, `06`, `04`, `01` and `02`. The consult reports are `17` (ER), `18` (dataset statistics), `19` (domain), `20` (test) and `21` (hadoop). This file wins over them where they differ.

## 1. Validator exit 3: what it means, and the gate it can support (order `15`, first bullet)

**Documented semantics.** `validate_manifest.py:21-27` and `datasets/schemas/manifest-schema.md:212-219`:

| Code | Meaning |
|---|---|
| 0 | Structural PASS **and all four sources evaluated READY** |
| 1 | Structural FAIL |
| 2 | Usage error, or an unreadable manifest |
| 3 | Structural PASS **and at least one source BLOCKED**. Documented as "not a validation failure" |

**Actual diagnostics** (`gates/d1b-r1/validate-manifest.out.txt`, identical to the 1a baseline apart from blank lines):
- "STRUCTURAL VALIDITY: PASS";
- "ASSIGNMENT FIELDS: 17 of 17 present per source";
- ACQUISITION READINESS: **every source is BLOCKED**.

| Source | Blockers | Kinds (examples) |
|---|---|---|
| dblp | 1 | SP-ACQUISITION-WORK-ORDER, REOPENED: the Phase 3E order is consumed, and a future transfer needs a new human work order |
| openalex | 23 | The same shared prerequisite; SP-EXECUTION-PATH and SP-PERSONAL-DATA-POSITION scoped to DBLP only; license questions; route prerequisites (the DBLP DOI cohort does not exist); the API-key decision; unverified endpoints |
| crossref | 27 | The same shared prerequisites; the DOI-cohort route prerequisite; unverified endpoint and polite-pool mechanics |
| orcid | 30 | The same shared prerequisites; DEC-3 PENDING; route not approved; no iD cohort; unverified endpoints |

**What exit 3 does and does not show.**
- **It shows** that the manifest is structurally valid, and that the new `VERBATIM_RAW_XML_RECORDS_SAMPLE` entry passes the raw-sample rules: verbatim offsets and SHA-256, declarations, sidecar agreement and caps.
- **It does not show** that anything is ready or authorized. The readiness result is BLOCKED for all four sources.
- **It is not "passing", and it is not merely "unchanged from baseline".** Unchanged-from-baseline is a regression property: 4F did not alter readiness. It is not a pass of readiness.

**Reconciliation with the planned exit-0 gate.**
- `next-slice-4f/02` (step 1b) and the orchestrator's order `phase-4f/01` stated "validate_manifest.py exits 0". That was **wrong**.
- Exit 0 needs all four sources READY. That depends on human acquisition decisions and orders outside 4F (SP-ACQUISITION-WORK-ORDER, DEC-3, routes, keys), and no 4F action may change readiness.
- So exit 0 is **not a reachable 4F gate**, and READY would not be authorization anyway (`validate_manifest.py:18-19`).

**The 4F manifest gate, stated precisely.** Exit code **3**, AND:
- "STRUCTURAL VALIDITY: PASS";
- no structural issue line;
- the ACQUISITION READINESS section byte-equal to the baseline output (`gates/d1a/validate-manifest.out.txt`).

It is reported as "**structural PASS; readiness BLOCKED (unchanged); not a readiness pass**".

**Stale text, carried for the human.** Three route prerequisites still say "the compressed DBLP dump … has not been parsed or sampled" (OA-*-DBLP-DOI-COHORT, CR-API-DBLP-DOI-COHORT, OR-*-IDENTIFIER-COHORT). Step 1b has now parsed and sampled the dump. The blockers stay valid in substance, because no DOI list or iD cohort has been derived. The wording is inaccurate, but correcting it is readiness-adjacent manifest text, so it is **not** changed in 4F. Recommended: a later dataset-engineer order, approved by the human.

## 2. H2, confirmed (`15`)

- `data` stays UNSUPPORTED_RECORD_TYPE, counted as `RECORD_TYPE_data`.
- The seven accepted types are unchanged.
- **Evidence scope:** 5 first-in-stream-order `data` samples, showing dataset and software deposit shapes only.
- Version-related pair duplication is a **potential, unmeasured risk** (`publtype="version"`: 0 records in every re-cut, `18`).

## 3. J01 rules (frozen from `21` H1 and H8)

- **Types.**
  - Accepted: article, inproceedings, proceedings, book, incollection, phdthesis, mastersthesis.
  - Rejected, counted: www, person, data.
  - The 10 listed tags are unchanged, so `RECORD_TYPE_<tag>` counts whether a record is accepted or rejected.
  - `recordType = Some(tag)`.
  - The check order (JOBS.md:52-71) is unchanged, and there is no new reject reason.
- **Venue source.**
  - article: `journal`, through the new core `venueIdFromJournalName`, with `venueType = Some("journal")` (§5);
  - inproceedings, incollection, proceedings: `booktitle`, through the existing `venueIdFromName`, venueType None, bytes unchanged apart from the label;
  - book, phdthesis, mastersthesis: none.
  - MULTIPLE_VENUES applies to the type's source element only, and compares raw exact text.
  - A non-source venue element gives UNMAPPED_CHILD_ELEMENT + VENUE_ELEMENT_NOT_SOURCE, never a reject.
- **Editors** are never authors, mentions, team members or pairs.
  - EDITOR_NAMES counts direct `editor` elements of accepted records, as an "of which" count of UNMAPPED_CHILD_ELEMENT.
  - An editor's `orcid` counts as UNMAPPED_ATTRIBUTE.
  - Editors are never validated and never reject.
  - EDITOR_ONLY_WORKS = accepted works with 0 authors and ≥1 editor.
- **`school`, `publisher`, `series`, `crossref`, `rel`:** their own `*_ELEMENTS` counters, which are "of which" counts of UNMAPPED_CHILD_ELEMENT. Their attributes are UNMAPPED_ATTRIBUTE.
- **Direct children only** (depth 2) become author, title or venue. Nested markup text is concatenated with no separator. Text inside an unmapped child is not counted as UNMAPPED_RECORD_TEXT.
- **LINK_VALUES_*** apply to every parsed record of an accepted type.
- **Excerpt:** the first min(len, 256) raw bytes, decoded by the JDK in the document charset. A malformed or truncated tail gives U+FFFD. The independent reference must avoid multibyte cuts, or assert JDK 17 behaviour.
- **Unchanged:** R2, R3, the key, title, year, URL, author and orcid rules, and every ID.
- **Counters:** J01 has 59 of 64; the 8 new names are listed in §8. Per-type accepted counts come from `works.recordType`, not counters. A new `DblpCounterBudgetSpec` pins the total.
- **Zero-author works**, editor-only or neither, are accepted. They are reported separately and **never counted toward the 100,000-work minimum** (README:461). dblpnote placeholder articles fall in this class, which is recorded.
- **ER invariants C1-C5** (`17`) are frozen:
  - C1: editors and the other elements never reach `authors`;
  - C2: the meaning of the work-v1 fields is unchanged;
  - C3: candidate-side-v1 is unchanged;
  - C4: no key or feature reads `recordType`, `venueId` or affiliation;
  - C5: the gate only widens the DBLP label set.

  Breaking any of them needs a new ER label (out of 4F scope). The ER note is recorded: the `candidate-features-v1.md:125` rationale applies to every `dblp-slice-v2` type; the entry's value and allowed status are unchanged. The policy file is not edited.

## 4. The DBLP policy label and the observed-label prescan (frozen from `21` H2; `08` §3 condition 1)

- **Producer:** `PolicyVersion = "dblp-slice-v2"`, `PolicyVersionV1 = "dblp-slice-v1"`, and `AcceptedPolicyVersions = {v1, v2}`. J07 and J08 copy the label; DblpJobs.scala is unchanged.
- **Observed label in the identifier and candidate drivers:**
  - It is derived in the **driver prescan**, inside the single hash-checked read of the DBLP `works` files, by decoding each line with `WorkRecord.read`. Lines are capped by `maxRecordBytes`.
  - This happens after the existing record-limit and line-size refusals, and **before `run-manifest.json` is written**.
  - Outcomes:
    - a decode failure is FAILED INTEGRITY UPSTREAM_DECODE_FAILED;
    - a missing label, more than one distinct label, or a label outside the set is FAILED INTEGRITY UNSUPPORTED_UPSTREAM_POLICY;
    - **zero DBLP `works` lines is REFUSED UPSTREAM_SET_INVALID**, because no label can be observed. This is a new refusal case; the reviewer should accept or reject it.
  - The observed label reaches tasks only as a run-scoped job key (`policyKey(role)`).
  - The completion and manifest record the **observed** label, never a constant.
  - Per-record task checks stay, as a defence: set membership AND equality with the observed label.
- **Candidate driver order:**
  1. gates;
  2. P4;
  3. UPSTREAM_SET_INCONSISTENT on every field except the policy;
  4. bind;
  5. prescan with the label derivation, before any write;
  6. a second UPSTREAM_SET_INCONSISTENT check that compares the identifier completion's recorded upstreams with `identifierRecord(…, own observed label)`.

  A label INTEGRITY failure here is FAILED **before any write**. The reviewer should confirm this is consistent with the 4E refusal-before-write behaviour, deviation 3 in `phase-4e/23`.
- **Coupled sites** (they change together; exact edits in `21` H2):
  - IdentifierPipeline:237 ↔ CandidatePublication:299-311 ↔ CandidatePipeline:837-851 ↔ CandidatePublication:811-830;
  - CandidatePipeline:593 ↔ CandidatePublication:403;
  - IdentifierPipeline:801 and :913 ↔ IdentifierPublication:200;
  - UpstreamContext ↔ IdentifierJobs.context ↔ IdentifierPipeline.newJob;
  - CandidateJobKeys.policyKey ↔ CandidatePipeline:1111 ↔ CandidateSubjectJobs:680/704;
  - DblpFieldAssembly:110 ↔ core ExactIdentifiers.scala:531 (comment).
- **IDs:** observation, group, conflict, cbk1 and mc1 IDs do not hash the DBLP label (StableIds.scala:483-507). No ID changes.

## 5. Journal venue identity, its independent vector, and the gates (frozen from `19` D1-D4 and `20` T2; `08` §3 condition 2)

- **Function** (shared core source, both variants): `StableIds.venueIdFromJournalName(source: SourceType, normalizedName: String): Either[Vector[ValidationError], VenueId]`.
  - Preimage, in IdHash framing `<utf8 byte length>:<utf8 bytes>,`: `scholarchain.venue-journal`, `v1`, `source.wire`, `normalizedName`.
  - ID: `scv1:` + the first 32 lowercase hex characters of SHA-256.
  - Input is hashed as given: the caller passes the `TextNormalization.folded` value.
  - Left at path `normalizedName` for null, an unpaired surrogate or blank input. It never throws for a non-null source.
  - The `scv1` prefix, VenueId grammar, every codec, `venueIdFromName` and every existing ID, golden and vector are unchanged.
  - Comment-only edits: the StableIds header, GraphRecords.scala Venue Scaladoc (about :405), and ExactIdentifiers.scala:531-532 (label set).
- **Domain artifacts (step 2c):**
  - `VenueJournalIdSpec.scala`;
  - `venue-journal-id-vectors.synthetic.json`, generated by `modules/core/tools/gen_venue_journal_vectors.py`, standard-library only, with a `booktitleId` per entry;
  - one additive line in TotalityRepairSpec;
  - a README section appended.
  - Provisional vectors (`19`): `venue-journal-name` → `scv1:eb99fb34a937fbf8cc7669815d3ccf45`, whose booktitle ID is the existing `scv1:e44070ef…`.
- **Independent contract vector (test-engineer, the companion to step 2c):**
  - `tests/contracts/tools/gen_journal_venue_vectors.py`, `journal-venue-vectors.independent.json` and `JournalVenueIdVectorSpec.scala`;
  - written from the D1 text above only;
  - includes a collision probe on the existing `venue-name` inputs, a multibyte name, and a framing probe with `:` and `,`;
  - its SHA-256 is recorded in a gate before test-engineer sees the step 2c implementation;
  - existing contract vectors and `gen_id_vectors.py` are byte-unchanged (`--check`).
- **Gates:**
  - **s2c-core** (domain-engineer): `core/scalafmtCheck`, `core/Test/scalafmtCheck`, `core/test`, `core212/test` in `modules/hadoop/target/4f/s2c/`, hash-bracketed. Pass: exit 0; both variants "All tests passed", at 1451 plus the new tests; an identical bracket; `git diff` touching only the closed list in §7.
  - **s2c-check** (after T2 lands): a full `sbt check`, including contractTests, exit 0, before step 3.
  - core212 is checked by the shared-source spec only, because contractTests depends on `core`. This limit is recorded.

## 6. k (frozen from `18` and `21` H7)

- **Choice: k = 3000.**
  - 18,027 records; 13,865 authored; 2,679 editor-only; 32,074 mentions; 48,322 pairs; max n 37; 8.50 MiB plain.
  - Every unchanged R4 bound holds: input 8.5 of 32 MiB; largest record 1,958 B of 1 MiB; pairs 48,322 of 1,000,000; no team above 100; 65 entities of 4,096.
  - maxGroupValues counts distinct values and is unaffected.
  - Byte model: final run directory about 108 MiB, conservative peak about 182 MiB (219 MiB with +20%), against 256 MiB.
  - **Runtime is an assumption, not a measurement.**
- **Fallback: k = 2000.**
- **Calibration** (step 5, before k=3000): re-cut and run the J01→J08 chain at k=500 and k=1000, and fit a + b·k from `run-outcome.json`. Proceed at 3000 only if the predicted whole run is ≤ 90 s, the predicted peak is ≤ 192 MiB, and the measured k=1000 peak is within 25% of 56.8 MiB. Otherwise use 2000. No R4 bound is raised.
- **Re-cuts:** dataset-engineer runs `recut_dblp_extract.py --execute-recut --k K` under H1 item 3. It reads only the extract, writes untracked output, and defaults to the seven types without `data`. The expected re-cut SHA-256 values are in `18`, for example k=3000 → `7f1d3ae5…cef8f`.
- **No further dump scan or DTD derivation** (`15`).

## 7. Closed edit list (existing tracked files; every other tracked file must stay byte-identical)

| Step | Owner | Existing files that may change |
|---|---|---|
| 2c | domain-engineer | `modules/core/src/main/scala/scholarchain/domain/StableIds.scala` (additive function and header line); `GraphRecords.scala` (Venue Scaladoc); `ExactIdentifiers.scala:531-532` (comment); `modules/core/src/test/scala/.../TotalityRepairSpec.scala` (one line); `modules/core/src/test/resources/domain/README.md` (an appended section) |
| 2c (T2) | test-engineer | none (new files only) |
| 3 | hadoop-engineer | **Main:** `DblpRecordParser`, `DblpFieldAssembly`, `DblpCounters`, `DblpRecordExtractor`, `PipelineDriver`, `IdentifierObservations`, `IdentifierJobs`, `IdentifierPipeline`, `IdentifierPublication`, `CandidatePublication`, `CandidatePipeline`, `CandidateSubjectJobs`, `CandidateCounters`, and `modules/hadoop/JOBS.md` (the J01 sections, :261, :287-293, plus the prescan text in J03 and J05; existing text elsewhere unchanged). **Module specs:** `DblpFieldAssemblySpec`, `PipelineJobsSpec`, `IdentifierObservationSpec`, `IdentifierFinalizationSpec`, `CandidateUpstreamSpec`, `DblpSampleInputsSpec`, `RejectRecordSpec`, `ExternalReferenceSpec`, `PostCommitWithdrawalSpec` (F7 tests). **DblpJobs.scala is NOT edited** |
| 4 | test-engineer | `DblpFramingAdversarialSpec`, `DblpRepeatabilityAdversarialSpec`, `DblpPublicationAdversarialSpec`, `DblpGzipAdversarialSpec`, `DblpTrackedInputsAdversarialSpec`, `DblpFieldRulesAdversarialSpec`, `IdentifierSyntheticAdversarialSpec`, `IdentifierIntegrityAdversarialSpec`; `src/test/resources/expected/identifier-demo.expected.json` (only through `tools/expected_identifier_demo.py`); `tools/expected_identifier_demo.py` (`DBLP_POLICY` and the `--dblp-policy` option); `HadoopTestWiringSpec` (list entries only) |
| 5 | orchestrator | `docs/agent-runs/phase-04/phase-4f/tools/compare-regression-runs-v2.py` (the fixture rule, §8), with a self-test case |
| any | — | **No** `datasets/**` change in steps 2c-6: the dataset tooling and samples are frozen as accepted in 1b. No build file. No `modules/spark`. No `modules/entity-resolution/policy/**` |

**Unchanged by name:**
- `tests/contracts/src/test/resources/contracts/exact-identifier-vectors.independent.json`, `gen_exact_identifier_vectors.py`, `CandidateCorpus.scala:170`;
- every 4E candidate expectation file and config;
- `openalex-demo.expected.json`;
- the existing `id-vectors` files on both the core side and the contract side.

**New files**, each listed in the step reports:
- core: `VenueJournalIdSpec`, the vector JSON, the generator;
- contracts: the T2 trio;
- hadoop: `DblpTypeRulesSpec`, `DblpCounterBudgetSpec`, the label-prescan specs;
- adversarial:
  - `tools/expected_dblp_types.py`;
  - `expected/dblp-types-{raw,fixture,adversarial}.expected.json`;
  - `src/test/resources/dblp-types/adversarial-types.synthetic.xml`;
  - one-case refusal documents;
  - `DblpTypeCoverageAdversarialSpec`;
  - the label-prescan adversarial tests: a consistent v1 upstream accepted and recorded as observed v1; a mixed label giving INTEGRITY; a candidate prescan-label mismatch giving UPSTREAM_SET_INCONSISTENT.

## 8. Preservation and comparison rules (`tools/compare-regression-runs-v2.py`, `00` condition 4)

- **Label normalization** happens only at the 14 enumerated metadata fields (`02-step0-record.md`). There is no global replacement. Hash chains are verified per tree, and `.crc` files are verified per tree.
- **`--allowed-new-counters`**, in ScholarChainDblp: EDITOR_NAMES, EDITOR_ONLY_WORKS, SCHOOL_ELEMENTS, PUBLISHER_ELEMENTS, SERIES_ELEMENTS, CROSSREF_ELEMENTS, REL_ELEMENTS, VENUE_ELEMENT_NOT_SOURCE. None is expected to appear in a P3 run, because counters are touched only when non-zero. Any that appears is reported.
- **Runs that must give 0 problems** with label-only differences: real-r1, real-r2, identifier-r1, identifier-r2, and the candidate demo runs (dblp, source, identifier, candidate-a, candidate-a-r1, candidate-b), the demo in a separate `--runs` invocation over `demo-baseline`/`demo-after`.
- **J02 runs** openalex-r1/r2: byte-identical (`--byte-identical-runs`).
- **Fixture rule** for fixture-r1/r2 (the new tool option; see the §7 step 5 row). After label normalization:
  - every baseline output line is present in the after tree;
  - the extra lines are exactly those that test-engineer's `dblp-types-fixture.expected.json` gives for the two newly accepted article keys;
  - the baseline `rejects` part disappears, and so does its reject counter;
  - every counter delta equals the independent expectation: J01 ACCEPTED 4→6, REJECTED 2→0, MENTIONS 8→12, PUBLISHED_WORKS 4→6; J07/J08 TEAMS 4→6, EMITTED_PAIR 5→7; and the others listed in `21` H6.

  The rule is self-tested before use, including one case where a stray extra line is detected.
- **Reported, not hidden:** any within-group reordering caused by the label byte. The comparator flags line-order changes.

## 9. G1 (kept open, `15`)

G1 stays open until step 5. The closure statement may name **only** shapes that J01 demonstrably parses in committed tests on real raw bytes: the tracked subset with the tracked declarations, in `DblpTypeRulesSpec` and `DblpTypeCoverageAdversarialSpec`, against independent expected values.

| Shape | Evidence today | Closure eligibility |
|---|---|---|
| entity references, title `<i>`/`<sub>`/`<sup>`/`<tt>`, homonym-number names, author `orcid`, several `ee` or `ee type`, `journal`, an authored article with a journal, `editor`, `crossref` | FOUND, in accepted-type records of the subset | Eligible once J01 parses them, with 0 differences |
| `rel` | FOUND in the subset **only inside `data` records**, which are rejected before parsing | **Not eligible**, unless an accepted-type record holding `rel` is parsed in a committed test. Counts from a re-cut run (REL_ELEMENTS) are "counted", not parsed |
| `cdate` | FOUND, **1 record in the whole stream** | Counted as UNMAPPED_ATTRIBUTE only. Eligible as "counted, not mapped", with the one-record caveat |
| `multiline_title` | **NOT FOUND in the whole stream** | Not eligible. It stays under G1 |

## 10. Sequence after approval (each step needs the human's authorization)

1. **2c:** domain-engineer, the journal venue ID and comments; test-engineer, T2. Gates s2c-core, then s2c-check.
2. **T1 authoring:** test-engineer writes `expected_dblp_types.py` and the expected-value files from this frozen text, **before step 3**. The orchestrator records their SHA-256 in a gate.
3. **Step 3:** hadoop-engineer implements §3, §4 and §5 consumption, F7, F8 and the comment, with focused tests and then a full check.
4. **Step 4:** test-engineer adversarial work (§7 row 4 and the new files), then a full check.
5. **Step 5:** orchestrator:
   - the comparator fixture rule with its self-test;
   - dataset-engineer re-cuts at k=500, 1000 and 3000 (or 2000);
   - the calibration and k runs;
   - the P3 after-runs and demonstration after-runs;
   - the G1 closure statement (§9);
   - the archive.
6. **Step 6:** code-reviewer final review.

## 11. Remaining risks and carried items

- **Runtime at k=3000** is unmeasured. Calibration guards it.
- **Version-related pair duplication** in `data` is unmeasured; `data` is rejected anyway.
- **dblpnote placeholder articles** become accepted zero-author works.
- **A journal on a non-article type** is counted, not mapped.
- **The booktitle namespace** stays shared across inproceedings, incollection and proceedings (`06` C-4).
- **core212** coverage of the journal ID rests on the shared-source spec.
- **Stale manifest route-prerequisite text** (§1) is carried for the human.
- **Process issue** for factory-engineer: the consult orders' "scratchpad" instruction conflicts with the guard, which blocks writes outside the project (`18`).
- **Carried from earlier:** G2, G-4E-1, RR-4E-1, R1, R3, L3, the BK §2 wording LOW, the `.gitignore` `__pycache__` LOW, and the whole-run Unicode LOW for the 4E expectation files. The new 4F expectation files carry their own code-point table, asserted against JDK 17 (`20` T4).
