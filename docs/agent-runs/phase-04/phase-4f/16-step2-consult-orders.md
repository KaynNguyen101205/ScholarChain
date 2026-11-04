# 4F step 2: owner design consult orders (orchestrator)

**Authority:** `15` (the human's H2 confirmation and step 2 authorization), governed by H1 and H2, then `next-slice-4f/08`, `06`, `04`, `01` and `02`.

Every consult is **READ ONLY**:
- no repository write;
- no sbt, no tests, no jobs;
- no read of `datasets/cache/dblp/**` (the dump or the DTD);
- no network.

Each agent ends with the docs/agents.md report contract plus a section `DESIGN ANSWERS`, numbered as below.

**Retained evidence available to every consult:**
- `datasets/samples/dblp-raw/` (40 verbatim records; declarations file `dblp-2023-06-28.char-entities.dtd`; sidecar);
- the measurement (copy at `docs/agent-runs/phase-04/phase-4f/raw/d1b/dblp-raw-shape-pass-v1.measurement.json`);
- records `11`, `12` and `14`.

Only the dataset-engineer consult (C-DS) may read the derived extract, and only as H1 item 3 allows (derived output only).

## C-H: hadoop-engineer (modules/hadoop, Scala 3 against core)

Answer, against the current code:

**H1. J01 per-type field rules** for `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis` and `mastersthesis`. `data`, `www` and `person` stay UNSUPPORTED_RECORD_TYPE and are counted (H2, `15`). Use the raw subset's real shapes. Cover:
- the venue source per type (`journal` for `article`; `booktitle` for `inproceedings`, `incollection` and `proceedings`; none for `book`, `phdthesis` and `mastersthesis`);
- `MULTIPLE_VENUES`;
- editors never becoming mentions, teams or pairs, with a counter named by you;
- `school`, `publisher`, `series`, `crossref` and `rel` counted, not mapped;
- zero-author works;
- how the existing R2/R3 rules apply unchanged.

State each reject and counter change, and the counter budget (≤ 64 per job).

**H2. The observed-label prescan** (`06` C-3; `08` §3 condition 1).
- The DBLP label becomes `dblp-slice-v2` for a v2 run, at the producer sites (DblpFieldAssembly.scala:110, PipelineDriver.scala:988, DblpJobs.scala:282, :446).
- The identifier and candidate drivers derive the observed DBLP label in their **prescan** from the hash-bound J01 `works` lines, before `run-manifest.json` is written (IdentifierPipeline.scala:405-419, :902-913, :801).
- The candidate driver's `UPSTREAM_SET_INCONSISTENT` rebuild (CandidatePipeline.scala:837-851) uses its own prescan label.
- The per-record checks become an accepted set {v1, v2} (IdentifierObservations.scala:57-64, :128-133; IdentifierPublication.scala:200; CandidatePublication.scala:176-181, :309, :403; CandidatePipeline.scala:593; CandidateSubjectJobs.scala:680, :704).
- A run with two labels, or a label outside the set, is INTEGRITY.

Give the exact edit per site and the coupled pairs.

**H3. Journal venue.** Where J01 calls the new core journal-venue ID function. Confirm that `booktitle` venues are byte-unchanged apart from the label.

**H4. F7, F8 and the `executeGuarded` comment** (`04` B-8): the exact fix and test for F7.

**H5. The closed edit list** for modules/hadoop: every existing file that must change, and why. Existing specs that hold the literal `dblp-slice-v1` (grep them).

**H6. Preservation.**
- Which existing runs change, and how, under the v2 label: real-r1/r2 (inproceedings only), fixture-r1/r2 (2 synthetic articles become accepted), the identifier runs and the candidate demo runs.
- The exact counter-catalog additions for `--allowed-new-counters`.
- Any other expected difference that the comparator v2 (`docs/agent-runs/phase-04/phase-4f/tools/compare-regression-runs-v2.py`) must allow.

**H7. Choosing k.** Given the dataset-engineer statistics (C-DS) and the unchanged R4 bounds (JOBS.md:170-190):
- `maxInputBytes` 32 MiB;
- `maxRecordBytes` 1 MiB;
- `maxGroupValues` 1024;
- `maxPairsTotal` and `maxPairsPerTask` 1,000,000;
- `maxWorkDirBytes` 256 MiB;
- 180 s per job, and the 600 s harness limit.

Give the work-directory bytes and runtime prediction method you will apply once C-DS reports. The orchestrator gives you the numbers in a follow-up.

## C-D: domain-engineer (modules/core, shared source for core Scala 3 and core212 Scala 2.12)

**D1. Journal venue identity** (`06` C-4). Specify:
- the additive StableIds function, for example `venueIdFromJournalName`;
- its separately tagged preimage (tag, version, fields);
- that the `booktitle` formula and every existing ID are unchanged;
- the spec;
- the ID vector;
- the domain README note.

Both variants.

**D2.** The one-line Scaladoc update at ExactIdentifiers.scala:531 for the label set.

**D3.** Confirm that no other core change is needed for the H2 types: `WorkRecord.recordType` is free text; check `venueType` and the venue-v1 contract.

**D4.** The gates you require: `core/test` and `core212/test` in a unique gate directory.

## C-T: test-engineer (tests/**, Scala 3 test code and standard-library Python)

**T1. The independent J01 expected-value approach** for the H2 types. It is written from JOBS.md and the frozen design, never from J01 code, over:
- the 40 raw records with the tracked declarations file;
- the synthetic fixture;
- adversarial cases: an editor-only proceedings record; an article with both `journal` and `booktitle`; two different journals; nested title markup; an entity in an author name; a type tag inside another record; a `www` record; a `journal` and a `booktitle` with the same folded name.

**T2. The independent contract vector** for the journal venue ID (C-D D1), from the documented preimage only.

**T3. Regeneration of `identifier-demo.expected.json`** through `expected_identifier_demo.py`, under the label change. Which other expectation files or literal-label specs change.

**T4.** The Python, `unicodedata` and JDK versions you will record.

## C-ER: entity-resolution-engineer (read-only confirmation, `04` B-11)

**E1.** Does widening J05/J06 input to the seven H2 types, through the candidate gate accepting `dblp-slice-v2`, change any key or feature semantics of `blocking-key-v1` or `candidate-features-v1`? `candidate-features-v1.md:125` reasons from "DBLP `inproceedings` mentions". Either:
- confirm the policy holds for the seven types (editors are not mentions; zero-author works have no mentions; article venues are not a v1 input, G-4E-1); or
- name the v2 label needed.

## C-DS: dataset-engineer (read-only statistics from the retained extract, within H1)

**S1.** From `datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/dblp-raw-shape-pass-v1.extract.xml`, only after verifying its SHA-256 `fd2db14c…` against the measurement:
- compute, for k ∈ {500, 1000, 2000, 3000, 4000, 5000, 10000}, the deterministic re-cut (the first k records per H2-accepted type, in extract order, `data` excluded; the recut_dblp_extract.py rule) **without writing it**;
- report: total plain bytes including the extract prolog; records per type; authored records; total direct `<author>` elements (mentions); the sum of n(n−1)/2 over records with n direct authors; the maximum n; records with n > 100; editor-only records; distinct `journal` and `booktitle` values; and the largest record in bytes.

Scripts go in the session scratchpad only. Write nothing in the repository. No dump or DTD read.
