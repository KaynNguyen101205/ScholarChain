# Phase 4 next slice (4F): reconciliation and plan (orchestrator, read-only)

**Status: PROPOSAL.** Nothing is implemented, run, staged or committed. No `datasets/cache/**` file was read, and nothing was fetched.

## 1. Checkpoint and sources

| Check | Observed |
|---|---|
| Branch, HEAD, parent | `main`, `0bd448ce672f10fbc9d10fda92fd6f8ec089eac8`, `b3af39054eea619a438d4ba203d97ebb9cf3e14a` |
| `git status -sb` | `## main...origin/main`. The local ref equals HEAD; not fetched |
| Index, tracked changes, untracked | 0, 0, 0 before this directory. The stale `.pyc` is gone |
| Assignment | `~/cs441-reference/course-project` at `a139f4a5bbd1a4b434bc017454526fd2482836a4`, clean |

**Read:**
- Assignment `README.md`:
  - 435-467, the dataset portfolio and required scope;
  - 469-515, the manifest;
  - 516-530, the linkage policy;
  - 1107-1199, Phase 4;
  - 2192-2245, "Detailed Hadoop requirements" and J01-J09.
- `CLAUDE.md` and `docs/agents.md`.
- `phase-03/human-gate.md:31, 55`, which define G1 and G2.
- `next-slice-4c/01`, `05` and `06`: the Phase 4A decisions, the G1 outline, and B1-B3.
- Handoffs and gates: `phase-4b2/21`, `phase-4c/28`, `phase-4d/27` and `30`, `phase-4e/36` and `39`.
- `modules/hadoop/JOBS.md`.
- `datasets/dataset-manifest.yaml`, `datasets/schemas/dblp.md`, and `datasets/sampling-policy/dblp-prefix-sample-v2.json`.
- `DblpFieldAssembly.scala:110`, `CandidatePublication.scala:178-180`, `IdentifierJobs.scala:550-622` and `SourceRecords.scala:255`.

The Phase 4A plan exists only in an earlier session transcript (`next-slice-4c/01`). The assignment is the authoritative job list.

## 2. Reconciliation against the assignment (Phase 4, README 1107-1199)

### 2.1 Required functionality that is not implemented

| # | Assignment item | Current state (verified) | Blocks the next slice? |
|---|---|---|---|
| N1 | **Step 1, "Support the selected DBLP record types present in the chosen snapshot"** | **J01 accepts `inproceedings` only** (4B2 order R1, JOBS.md:44-46). `article`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis`, `www`, `person` and `data` are rejected as `UNSUPPORTED_RECORD_TYPE`. The DBLP **selected subset is the complete pinned release** (manifest `selected_subset_rule`, DECIDED, Phase 3E order). Journal articles therefore never become works, teams or coauthor pairs. R1 narrowed the Phase 4A decision D6 for the 4B2 order only (`next-slice-4c/01:50`); it is not a permanent scope ruling | It **is** the recommended slice |
| N2 | **Step 2, "one normalizer per selected dataset"**, and "at least three additional datasets … in the implemented workflow" (README 176, 437, 2846) | Only OpenAlex is normalized (4C ruling B3). The candidate portfolio is DBLP, OpenAlex, Crossref and ORCID (manifest DEC-1). **Crossref:** 1 real API record plus a synthetic fixture, and B3 judged that too thin to specify a parser. **ORCID:** G2 and DEC-3 (route BLOCKED). A third additional dataset is not even in the candidate portfolio | No. It needs new acquisition orders (network, human) |
| N3 | Step 2: preserve abstracts "when available" | Counted (`ABSTRACT_NOT_PROCESSED`) and not stored (`next-slice-4c/06`). OpenAlex `primary_location` (venue) is not processed | No |
| N4 | Step 3: arXiv and Semantic Scholar identifiers | No source and no namespace (4D) | No. Needs a source |
| N5 | Step 4, venue and affiliation blocking inputs | **G-4E-1**, partial: no cross-source venue or affiliation value exists. It needs a cross-source venue normalization first | No |
| N6 | **Step 7, graph export preparation (J09)** | Not implemented. The README's J09 consumes "normalized records, **match decisions**, authorship, and pair candidates", so its researcher-level form depends on Phase 5. Step 7 itself asks only for partitioned work, author-mention, team, pair-candidate, topic and institution files for Spark, which current outputs could feed at mention level. Its real prerequisites are a Spark input contract (spark-engineer and domain-engineer), a partition layout, and **complete DBLP coverage (N1)** | Not blocked, but N1 should come first: an export without journal articles would be rebuilt anyway |
| N7 | The bounded EMR smoke-run script | Owned by infra-engineer under the infrastructure workflow (README 1169; Phases 12-13). Not a hadoop-engineer deliverable | No |

### 2.2 Implemented functionality with limited evidence

| # | Item | Evidence today |
|---|---|---|
| E1 | **G1**: raw DBLP fidelity and non-`inproceedings` shapes | The only real DBLP evidence is 10 `inproceedings` records, **re-serialized**: entities expanded, markup removed. The parser's entity table, title markup, multiline titles, `orcid` attributes, multi-`ee`, `crossref`, `rel` and editors were never exercised on raw DBLP bytes. G1 blocks any claim of support for unrepresented raw shapes (`phase-03/human-gate.md:55`). Its minimum scope needs **no network**: the full dump is already in the local cache. It needs a human order (D5) for a bounded cache read (`next-slice-4c/05`) |
| E2 | The Phase 4 report items "maximum observed team size, largest pair expansion, largest observed blocking group" (README 1172), and the Required-dataset-scope minimums | Real numbers exist only for 10 + 5 records. No run has touched more than the tracked samples |
| E3 | J02, J03/J04 and J05/J06 on real data | 5 OpenAlex records. Candidate oversize and P2 shown on synthetic data only (`phase-4e/39` §3) |
| E4 | Determinism | C1 byte identity on synthetic input only. C3 compares output multisets with the run ID masked (`phase-4e/39` §3) |

### 2.3 Defects or risks affecting correctness (carried, status verified)

| ID | Finding | Owner | Relevant to 4F? |
|---|---|---|---|
| F7 (LOW) | A foreign `run-completion.json` placed before the DBLP commit leaves the run FAILED while `openPairs` may still accept it (`phase-4c/05:44`) | hadoop-engineer | Yes: same DBLP driver. Include |
| R1 (4B2) | A commit rename that reports failure after the target exists withdraws nothing | hadoop-engineer | Optional: same driver, but a different failure path |
| R3 (4B2) | Withdrawal after a late breach is not exercised end to end | hadoop-engineer, test-engineer | Optional |
| L3 (4D) | `openIdentifier` does not re-derive the evidence class from its upstreams | hadoop-engineer | No |
| RR-4E-1 | Candidate `blockIds`, `exactGroupIds`, and link family and level are not re-resolved at rest | hadoop-engineer | No |
| Unicode LOW (`phase-4e/39`) | The whole-run expectation files have no maintained Unicode-table validation | test-engineer | **Yes, if** 4F changes the DBLP policy label and so regenerates the 4E expectation files (§4.4). Then the repair goes in the same step |
| BK §2 wording LOW | The reference and harness obligations differ for rootKeyText inputs | entity-resolution-engineer | No |
| G11, RR1-RR18, F2 | Documented by design: post-commit exposure, rename races, binding at rest | — | No |

### 2.4 Optional hardening and documentation cleanup

- **F8:** JOBS.md:261, the DBLP peak wording (hadoop-engineer). Include, because 4F edits the J01 section.
- **4C L1:** two J02 JOBS.md cells. **4C L3:** polling waits.
- **F5:** sub-second deadline tests.
- The `.gitignore` `__pycache__` rule (build-engineer).
- The five interpreted catalog counters, and core helpers that are not null-total.

None of these is a reason for a slice of its own.

### 2.5 What "open" does not block

- **G2** blocks only ORCID record and works ingestion.
- **G-4E-1** blocks only venue and affiliation keys.
- **D1 and D4** are ruled (`next-slice-4e/19`).
- **SP-RAW-BUCKET** blocks only S3 destinations.
- **None of these blocks 4F.**

## 3. Recommendation: slice 4F, "DBLP record-type coverage on raw evidence (G1, N1)"

### 3.1 Why it comes next

1. **It closes a required Phase 4 gap in the mandatory seed dataset.** Step 1 requires the selected record types, and the selection is the whole release. Today journal articles never reach J07/J08. So the coauthor graph that Phases 6 and 7 build would leave out a large share of DBLP collaborations, whatever later slices add.
2. **It is the only remaining Phase 4 work that needs no network and no new data source.** The dump is held locally. Crossref and ORCID need new human acquisition orders and route decisions (N2). J09 (N6) is better done after DBLP coverage is complete.
3. **It retires G1 for the evidenced shapes,** and replaces re-serialized evidence with raw bytes for the parser's riskiest paths: entities, title markup, multiline titles, editors, multi-`ee`.
4. **It produces the first real-volume Phase 4 numbers (E2)** from a bounded local prefix: counters by type, rejects, maximum team size and largest pair expansion. These are labelled as a prefix, not as representative of the corpus.
5. **It is not cleanup, and it is not Phase 5.** It extends J01 behavior and its downstream acceptance.

### 3.2 Prerequisites

| Prerequisite | Status |
|---|---|
| Full pinned DBLP dump and DTD in the local cache, with manifest SHA-256 values | Held (Phase 3E, run `dblp-run-f3c69bf9…`) |
| A human order for a bounded **read** of that cache (Phase 4A D5) | **Missing: decision H1** |
| The accepted record-type set (lifting R1) | **Missing: decision H2** |
| A sampler pattern | Exists: `sample_dblp_v2.py` and policy v2 (stream-only, bounded, create-exclusive) |
| Core contract | `WorkRecord.recordType` is a free `Option[String]` (`SourceRecords.scala:255`), so **no core change is expected**. domain-engineer confirms this at the design consult |

### 3.3 Scope

**In scope:**
- A bounded raw-shape sample of the held dump: verbatim record bytes, stratified by type, with targeted shapes (per `next-slice-4c/05`).
- A bounded **complete-record prefix extract** for one local evidence run.
- J01 accepting the H2 types, with documented per-type field rules (venue source per type, editors, `school`, `crossref`, `rel` counted).
- The DBLP policy label and its downstream acceptance in J03 and in the candidate gate (§4.4).
- Independent expected values for every tracked raw record.
- Adversarial cases. P3 preservation. The F7 repair and the F8 wording.
- The Unicode LOW repair, if expectation files are regenerated.

**Out of scope:**
- Crossref, ORCID and any other source.
- J09.
- `www`/`person` identity use. These person pages are evidence for Phase 5 and need an ER consult.
- Venue and affiliation keys (G-4E-1).
- Abstracts.
- Any network, EMR, S3 or AWS work.
- A full-dump run.
- Any match decision.

### 3.4 Measurable acceptance criteria

1. **Sample.**
   - A new policy, `dblp-raw-shape-sample-v1`, is approved by code-reviewer before its single run.
   - The run reads only the held dump and DTD after verifying their SHA-256, within the H1 bounds, and exits with a bounded stop.
   - A tracked subset of at most 40 records and at most 128 KiB holds verbatim bytes, with per-record SHA-256, byte offset, type and key.
   - Counts per type cover the scanned prefix only.
   - Every targeted shape is marked found or not found, and "not found" is never read as absent.
   - `validate_manifest.py` exits 0.
2. **J01.**
   - Every H2 type is accepted, with field rules in JOBS.md.
   - Every non-H2 type stays `UNSUPPORTED_RECORD_TYPE` with its counter.
   - Every tracked raw record gives the exact work, mentions, venue and reject that test-engineer's independent script derives: **0 differences**.
   - Editors never become authors, mentions, team members or pair members, and are counted.
3. **G1.** A closure statement lists exactly the shapes evidenced and parsed. Everything else stays under G1.
4. **Prefix evidence run.**
   - J01, J07 and J08 over the H1 prefix extract exit 0 at R=1 and R=2.
   - Their output multisets are equal (C3, run ID masked).
   - The record reports: counters per type, reject reasons, maximum team size, largest pair expansion, the `oversize-teams` count, and the J01 venue group sizes.
   - Every number is labelled "bounded source-order prefix, NOT representative".
5. **Preservation (P3).** With a baseline taken before any edit, these show **0 differences** except for a documented label mask, if the label changes:
   - J02, byte-identical;
   - DBLP real-r1 and real-r2;
   - the identifier runs;
   - the 4E candidate demonstration runs.

   The DBLP fixture runs differ only in the newly accepted records and their counters, and that difference matches the independent expected values.
6. **Correctness items.** F7 has a fix with a test. F8's wording is corrected.
7. **Unicode LOW.** If the 4E expectation files are regenerated, a maintained test asserts their recorded code-point tables against JDK 17.
8. **Gates.**
   - The final `sbt check` exits 0, in unique hash-bracketed gates.
   - Counters stay at or below 64 per job.
   - Edits to accepted files stay within the closed list frozen at the design review.
   - code-reviewer APPROVE at design and at final review.

## 4. Design outline (to be frozen by the owner consults; §5 of `02`)

### 4.1 Sampling and prefix extract (dataset-engineer, `datasets/**`)

- **Reuse the v2 safety pattern:**
  - stream only;
  - the expat entity table, with the DTD supplying character entities only;
  - RLIMIT_AS;
  - a wall clock;
  - create-exclusive outputs;
  - refusal to write inside the acquisition cache.
- **Raw-shape sample (`dblp-raw-shape-sample-v1`):**
  - up to 5 records per type for `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis`, `mastersthesis`, `www` and `data`;
  - plus targeted shapes where the prefix holds them: an entity reference, `<i>`, `<sub>`, `<sup>`, `<tt>` in titles, a multiline title, a homonym suffix, `orcid`, several `ee` or an `ee type`, `crossref`, `journal`, `rel`, `cdate`, `editor`.
  - The record bytes are retained **verbatim**.
- **Prefix extract (`dblp-prefix-extract-v1`):**
  - the first N complete top-level records within the H1 byte bounds, copied byte for byte;
  - wrapped in the original XML declaration, DOCTYPE and `<dblp>` root, so J01's framing reads it as a normal file;
  - written to the ignored `datasets/cache/derived/`, with its SHA-256 recorded.
  - Note: v1 attempt evidence shows the prefix begins with more than 20,000 `incollection`, `book` and `proceedings` records (`sample_dblp_v2.py:4-6`). The extract is therefore deliberately non-representative.
- Tracked: the policies, the scripts, the ≤40-record subset and its sidecar, and the manifest registration. The bundle and the extract stay untracked.

### 4.2 J01 type rules (hadoop-engineer; frozen at the consult)

The proposed defaults are:
- `recordType` is the tag.
- Venue:
  - from `journal` for `article`;
  - from `booktitle` for `inproceedings`, `incollection` and `proceedings`;
  - none for `book`, `phdthesis` and `mastersthesis`. `school`, `publisher` and `series` are counted, not mapped.
  - `MULTIPLE_VENUES` applies to the chosen element.
- `editor` is never an author: counted as `EDITOR_NAMES` and kept out of mentions, teams and pairs. A record with editors only is a zero-author work.
- `crossref` and `rel` are counted, not resolved.
- Every other field keeps the R2/R3 rules unchanged.
- Counter growth stays within 64: one `RECORD_TYPE_<tag>` per accepted type replaces its rejection counter.

### 4.3 What stays out

`www`, `person` and `data` remain `UNSUPPORTED_RECORD_TYPE`, with counters. `www` homepage records are DBLP's own name-disambiguation evidence, and using them is an identity question for a later slice with an ER consult.

### 4.4 Policy label and downstream acceptance (decided at the consult; a recommendation, not a human decision)

Changing which records J01 accepts changes its policy. The recommendation:
- A new label, `dblp-slice-v2`, applies to every v2 J01 output record.
- J03's upstream policy check and the candidate gate's role-to-policy map (`CandidatePublication.scala:178`) accept `dblp-slice-v1` **or** `dblp-slice-v2`. That is an additive allowlist edit in accepted 4D and 4E files, on a closed list.
- P3 compares v1 and v2 outputs for `inproceedings` input with exactly one mask: the policy label. Every other byte must be equal.

The alternative is to keep `dblp-slice-v1` for `inproceedings` and label only the new types `-v2`. That avoids the mask, at the cost of mixed labels in one run. The consult chooses, and code-reviewer reviews the choice.

If the label changes, the 4E candidate expectation files are regenerated by test-engineer's script only, and the Unicode LOW repair (§2.3) is done in that same step.

### 4.5 Independent expected values (test-engineer)

- A standard-library Python reference for the H2 field rules, written from JOBS.md and the frozen design, not from J01 code.
- It runs over the tracked raw subset and the fixtures, and it records each record's expected outcome.
- Adversarial cases:
  - an editor-only `proceedings` record;
  - an `article` with both `journal` and `booktitle`;
  - multiple different journals;
  - nested markup in a title;
  - an entity in an author name;
  - a type tag inside another record;
  - a `www` record.
- Plus the 4F prefix-run expectations for counters per type, computed independently from the extract.

## 5. Decisions for the human

| ID | Decision | Recommendation | Effect |
|---|---|---|---|
| **H1** | Authorize a bounded **read** of the held DBLP dump and DTD by dataset-engineer (the Phase 4A decision D5). No network, no new transfer | **Yes.** Caps:<br>• raw-shape sample: at most 64 MiB compressed and 512 MiB decompressed scanned, 300 s, 512 MiB address space; tracked subset at most 40 records and 128 KiB;<br>• prefix extract: complete records within at most 64 MiB decompressed, written to the ignored `datasets/cache/derived/`;<br>• one execution of each, after code-reviewer approves the policies | Enables G1 evidence and the prefix evidence run. **Without it**, 4F could only add types on synthetic fixtures, G1 could not close, and §3.4 items 1, 3 and 4 fall away |
| **H2** | The accepted DBLP record-type set, lifting the 4B2 narrowing R1 | **Accept** `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis` and `mastersthesis`. **Keep rejecting** `www`, `person` and `data` (counted). **Editors are never authors** | Journal articles and the other publication types become works, teams and coauthor pairs. Editor-only volumes become zero-author works and produce no pairs. Person pages stay reserved for a Phase 5 identity consult |

Engineering choices that do not need the human:
- the label scheme (§4.4);
- per-type venue sources (§4.2);
- bounds;
- counter names.

They are frozen by the owners and reviewed by code-reviewer.

## 6. Remaining Phase 4 requirements after 4F

1. **Crossref normalizer (N2).** It needs a new Crossref acquisition order: route, caps, and DOI subset from the DBLP DOIs (manifest `selected_subset_rule` PROPOSED). That is a human decision with network. Then a J02 extension.
2. **ORCID (N2).** It needs DEC-3 (the route), then G2 (record and works shape), before ingestion.
3. **A third additional dataset (N2).** The portfolio decision DEC-1 lists only three additional sources, and ORCID is blocked. The project must confirm that Crossref and ORCID can both be realized, or add one more source, to reach "at least three additional datasets".
4. **J09 graph export preparation (N6).** After 4F. It needs a Spark input contract (spark-engineer and domain-engineer) and the partition layout. The researcher-level export waits for Phase 5 match decisions.
5. **Remaining items:**
   - abstracts storage (N3);
   - OpenAlex venue (N3);
   - G-4E-1 (N5);
   - arXiv and S2 (N4, only with a source).
6. **Carried defects and documentation items** not taken by 4F (§2.3, §2.4).
7. **Phase 4 gate items** still to evidence at the end of Phase 4: the integrated run of at least 100,000 DBLP works, the EMR smoke script (infra), and a final Phase 4 code-reviewer APPROVE across all jobs.

## 7. Real blockers

- **4F:** only H1 and H2.
- **Completing Phase 4:** a Crossref acquisition order, the ORCID route DEC-3 and G2, and the third-dataset portfolio question. All are human decisions with network or data access. None blocks 4F.
