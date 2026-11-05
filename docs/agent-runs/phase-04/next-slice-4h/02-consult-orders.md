# 4H planning: owner consult orders (orchestrator)

**Authority:** `00`. **Every consult is read-only:**
- no repository write and no scratch file inside the repository;
- no sbt, tests or jobs;
- no read under `datasets/cache/**`;
- no network.

Use tracked files, plus the retained 4G run trees under `modules/hadoop/target/4g/` where named. End with the `docs/agents.md` report contract plus `CONSULT ANSWERS`, numbered as below. Cite file:line for every repository claim. **Make no coverage, match-rate or linkage claim beyond the 28-record, non-representative cohort.**

## Shared context

- **Records:**
  - `next-slice-4h/00` (the order) and `01` (baseline, the one-work trace, refusal sites R1 to R5);
  - `phase-4g/38` §3 (the coverage table; J1 to J5 left open; join key = normalized DOI);
  - `phase-4g/16` (the Crossref J02 design);
  - `modules/hadoop/JOBS.md` (J03 and J04 at :734-923; Crossref at :665-733);
  - the 4F decision `phase-4f/39` R-3c (REAL_RAW_EXTRACT is J01-only).
- **The pinned assignment** `~/cs441-reference/course-project/README.md` (a139f4a):
  - :435-451, the portfolio and Crossref's role;
  - :516-530, the linkage hierarchy;
  - :2192-2245, J03 and J04.
- **The cohort:**
  - 28 kept Crossref records, all DOIs of accepted DBLP works: 24 in S1 (`datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`, read as REAL_RAW_EXTRACT) and 4 in S2 (`datasets/samples/dblp-real/dblp-real-sample.xml`, REAL_RESERIALIZED);
  - the pilot DOI work in S2 has no Crossref record;
  - 5 NO_MATCH DOIs are on rejected S1 `data` records, which have no workId.

**Orchestrator draft, for you to challenge:**
1. **The narrowest join change.** J03 accepts exactly one SOURCE_NORMALIZE upstream whose source is OPENALEX or CROSSREF, with the policy paired to the source (`openalex-slice-v1` or `crossref-slice-v1`). This changes R1 to R3. Keep R5. Optionally (a human decision) accept a REAL_RAW_EXTRACT DBLP upstream **for identifier runs only** (R4). The candidate run keeps refusing Crossref.
2. **Two identifier runs**, so that no upstream rule changes beyond that:
   - IR-S2: S2 J01 run plus the Crossref J02 run;
   - IR-S1: S1 J01 run plus the Crossref J02 run.
   - The DBLP works are disjoint (0 overlap), so the union of DBLP workIds across the runs counts each work once.
3. **A measurement step** reads J04 DOI groups, J01 works and J02 works, and classifies each DOI-joined DBLP work, per field, as exactly one of: `NEW` (Crossref only), `REPEATED` (both, equal under the field rule), `CONFLICTING` (both, different), `DBLP_ONLY`, `BOTH_ABSENT`, or `NOT_COMPARABLE` (no frozen rule).
   - Totals are distinct DBLP workIds with at least one value in a class, as set unions, never sums of the per-field counts.
   - A DBLP work in more than one DOI group, or whose group holds more than one Crossref subject, is J5 and is not classified.
   - **Placement is a human decision:** (A) a Hadoop job with a core contract, or (B) an `experiments/**` tool owned by experiment-engineer that reads gated run outputs and writes only IDs and classes.
4. **Field rules (draft):**
   - `year`: integer equality.
   - `title`: `normalizedTitle` with trailing `.` and spaces removed.
   - `venue`: `venueId`s hash different source strings, so presence only; both present is `NOT_COMPARABLE`.
   - `recordType`: a frozen mapping table; unmapped pairs are `NOT_COMPARABLE`.
   - author count: integer equality.
   - ORCID: a work-level **set** comparison of normalized ORCIDs (Crossref-only values are `NEW`; values in both are `REPEATED`; no `CONFLICTING` at work level).
   - Author-level name or ORCID comparison needs **author alignment**, which is deferred.

## C-H: hadoop-engineer

1. **Confirm or correct R1 to R5.** List every code site a CROSSREF J02 upstream hits in J03 and J04: the gate, outcome, policy, observation mapping, namespaces (doi, orcid, ror?), the run completion and manifest fields, `identifier-run-completion-v1`, the identifier policy label and evidence-class derivation.
2. **The narrowest change set** (files and hunks) to let J03 and J04 accept one Crossref source run. Answer:
   - Does any core contract change?
   - Does the identifier policy label (`exact-identifier-v1`) need a bump?
   - Do OpenAlex identifier outputs stay byte-identical?
   - How does the candidate run keep refusing Crossref if `openSourceEvidence` is generalized (shared code)?
3. **R4 (REAL_RAW_EXTRACT as DBLP upstream).**
   - What exactly changes if it is accepted for identifier runs only?
   - What does the S1 J01 to J07 to J08 run need (declarations, the k bounds)?
   - What risks did 4F `39` R-3c guard against?
   - Could S1 instead be re-run as another class without a decision? Answer yes or no, with the reason.
4. **The two-run plan.** Run parameters, snapshot labels, RunId prefix (`run-4a…`, valid hex) and bounds. The expected J04 output shape for this cohort: DOI groups, `SINGLE_SUBJECT_KEYS`, conflicts, and the ORCID keys across DBLP and Crossref.
5. **Measurement placement (A against B).**
   - For A: job contract, inputs and gates, output record, counters, and whether a new core record (domain-engineer) is needed.
   - For B: the gate checks a tool must re-implement in order to read only committed, verified outputs.
   - Recommend one.
6. **Tests and preservation.**
   - Which module specs change: T-R1, T-R3 and T-R4 re-targeted, and T-R2 kept.
   - What strict preservation must show unchanged: J01, J02, OpenAlex identifier runs, the candidate demo and the identifier demo expected files.

## C-ER: entity-resolution-engineer (policy and consult only; no code)

1. **Are the draft field rules** (year, title, venue, recordType, author count, work-level ORCID sets) **work-level record comparisons**, outside match policy? Or do any of them need a match-policy decision?
   - Use the trace in `01` §3 (the title period, the venue hash, the type vocabulary, the homonym suffix).
2. **Title comparison.**
   - Is "remove trailing `.` and whitespace from `normalizedTitle`" sufficient and safe?
   - What else differs between DBLP and Crossref normalized titles in these 28 (read the tracked inputs or the retained outputs)?
   - Propose a frozen rule, and say whether "equal only after folding" should be reported separately.
3. **`recordType` mapping.** Propose the DBLP-to-Crossref mapping table for the types present: DBLP `book`, `incollection`, `proceedings`, `inproceedings`, `article`, `phdthesis`; Crossref `reference-book`, `book-chapter`, `book`, `proceedings-article`, `journal-article`. Mark pairs that should be `NOT_COMPARABLE`.
4. **Venue.**
   - Can venue be compared without a venue-matching policy?
   - Is "presence only" the right 4H rule?
5. **Author alignment.**
   - Which comparisons truly need it: per-author ORCID conflict, name agreement, order?
   - What minimal, explicitly non-identity alignment rule could a later slice use?
   - Confirm that work-level ORCID **set** comparison needs no alignment and makes no identity claim.
   - Confirm that the J04 ORCID groups across DBLP and Crossref mentions are provider-asserted agreement only.
6. **Separation.** What keeps this measurement separate from candidate matching (J05/J06) and from ORCID acquisition (H-OR)? Name the rules the plan must state.

## C-T: test-engineer (independent expectations and preservation)

1. **Independent expected values.**
   - Design a generator under `tests/**` that computes, from tracked inputs only (S1 XML or the 4F `dblp-types-raw.expected.json`, S2 XML, Crossref `part-01`), without reading any 4H implementation:
     - the expected J03 and J04 DOI groups for IR-S1 and IR-S2;
     - J1, the J5 cases;
     - the per-field class counts under the frozen rules.
   - Include when it must be recorded (hash) relative to the implementation.
2. **Hand-checkable vectors.** Small synthetic cases for each class (NEW, REPEATED, CONFLICTING, DBLP_ONLY, BOTH_ABSENT, NOT_COMPARABLE), the J5 exclusions, and the no-double-count total.
3. **Preservation.**
   - Which existing expected files and adversarial specs assert J03 refuses CROSSREF (`SourcePublicationAdversarialSpec`, `HadoopTestWiringSpec`, and the 4G adversarial specs), and how each must be re-targeted without weakening it.
   - The strict-comparator runs required, reusing `phase-4g/tools/compare-strict.py`: the DBLP, OpenAlex, identifier and candidate demo runs.
4. **Negative tests** that must fail before the change and pass after; and refusal tests that must keep passing:
   - candidate refusal;
   - a policy and source mismatch, for example OPENALEX policy over CROSSREF records;
   - a second source upstream;
   - a REAL_RAW_EXTRACT upstream in a candidate run.
