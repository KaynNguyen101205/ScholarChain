# 4F plan addendum 2, with the consolidated human decisions (orchestrator)

**Status: PROPOSAL.** This answers the re-review `05` (code-reviewer, REQUEST_CHANGES: 4 MEDIUM, 4 LOW). Precedence: **this addendum, then `04`, then `01` and `02`**. Earlier records are unchanged. §6 gives the **only** current text of H1 and H2, and it supersedes `01` §5 and `04` B-10.

## C-1. Stop semantics (05 finding 1)

- **Bounded stops** are byte bounds and EOF only:
  - the compressed-byte limit;
  - the decompressed-byte limit (12 GiB);
  - EOF.

  Only a bounded stop publishes outputs.
- **Failures:** wall clock (1,800 s), address space (512 MiB), and every parse, decode, input and output failure, as in `sample_dblp_v2.py:15-21`. A failure publishes **no** sample, extract or declarations file. It may publish one measurement record with counts that are labelled as coming from a failed scan.
- **Reproducibility.** The outputs are a function of the dump bytes and the policy only, not of host speed.

## C-2. K is fixed before execution, with a deterministic re-cut (05 finding 2)

- **The pass writes a capped extract.** The step-1a policy fixes `K_max` = 10,000 records per H2-accepted type and an extract cap of **96 MiB plain**, untracked.
  - Records are taken per type in stream order.
  - The first record of a type that does not fit the remaining extract budget **closes that type**. Later records of that type are skipped and counted. Other types continue.
  - This is deterministic for fixed dump bytes.
- **The J01 input is a re-cut of that extract.** It is the **first k records of each type in extract order**, at most 30 MiB plain, to fit R4 `maxInputBytes` of 32 MiB unchanged.
  - The re-cut reads **only the derived extract** (like v2's `--export-subset`), never the dump.
  - It **refuses** rather than truncates when the result would exceed 30 MiB.
  - k is chosen at step 2 from a prediction of J01, J07 and J08 work-directory bytes and runtime against 256 MiB and 180 s. The prediction uses the extract's measured per-type counts and the tracked v2 ratios (80,524 mentions and 183,398 pairs per 19,997 `inproceedings`, `phase-3g-attempt2/05:259-268`).
  - Any smaller k is a deterministic sub-selection, so choosing k needs no second cache read.

## C-3. The bound source of the DBLP label, and the coupled sites (05 finding 3)

**Rule.** The observed DBLP label is read **from the J01 `works` record lines**: each line's `provenance.policyVersion`. Those lines are hash-bound today, because J01's `job-completion.json` lists each part's SHA-256, and the gates check it.
- J03 asserts that every DBLP line of one upstream run carries **one identical label** from the accepted set {`dblp-slice-v1`, `dblp-slice-v2`}. A second label in one run, or a label outside the set, is the existing INTEGRITY `UNSUPPORTED_UPSTREAM_POLICY`.
- The candidate run applies the same rule to the lines it reads.
- No DBLP completion schema changes, so `openPairs`, P3 bytes for J02, and the DBLP completion format are unaffected.

**Coupled sites, which change together.** The consult freezes the full list.

| Pair or site | Coupling |
|---|---|
| `IdentifierPipeline.scala:237` ↔ `CandidatePublication.scala:299-311` | The second rebuilds the first exactly for `UPSTREAM_SET_INCONSISTENT` (`:296-298`). Both must use the same observed label |
| `CandidatePipeline.scala:593` ↔ `CandidatePublication.scala:403` | A record builder and its reader |
| `IdentifierObservations.scala:57-64, 128-133`, `IdentifierPublication.scala:200`, `CandidatePublication.scala:176-181`, `CandidateSubjectJobs.scala:680, 704` | Checks: single value → accepted set |
| Producers: `DblpFieldAssembly.scala:110`, `PipelineDriver.scala:988`, `DblpJobs.scala:282` (J07 teams), **`DblpJobs.scala:446` (J08 pairs)** | Emit `dblp-slice-v2` |
| `ExactIdentifiers.scala:531` (core comment) | domain-engineer, comment only |

## C-4. Venue identity: a narrow type-qualified ID for journals (05 finding 4)

Option (a) in `04` B-7 is **withdrawn**, because it cannot separate IDs. The recommendation is the narrowest form of (b):
- **A new core function** for `journal` venues only. It is a separately tagged `StableIds` formula, such as `venueIdFromJournalName`.
- **The `booktitle` formula stays unchanged,** so `inproceedings` venue IDs and bytes stay unchanged, apart from the label.

Consequences:
- **This is a core change**, which corrects `01`:103 and `02`:16. It is a domain-engineer step in shared source for `core` and `core212`. It is additive in `StableIds.scala`, with a spec, an ID vector, and its README note.
- **No entity-resolution consult is needed,** because venue is not a v1 blocking key or feature input (G-4E-1).
- **Residual risk:** `incollection` and `proceedings` `booktitle` values share the booktitle namespace with `inproceedings`. DBLP itself uses `booktitle` for all three. This is recorded, not changed.

## C-5. Citations and characterizations (05 findings 5, 6, 7)

- **B-12 third-dataset row, replaced:**
  - **Recommendation:** OpenCitations as the contingency if DEC-3 stays blocked. It is keyless, and its CC0 dedication is VERIFIED in Phase 3A (`phase-3a/03:239`, not re-verified since). Phase 3A judged it "best keyless fifth" (`:238-239`). README:451 calls it an optional enrichment for the coauthorship analysis. Its role would be DOI-keyed citation edges and citation-neighbourhood evidence (README:516-530 tier 3).
  - **Semantic Scholar** is in the README:451 recommended set, but its full data needs an API key (`phase-3a/03:225-226, 233`), which is a human account step. Its terms reference "CC BY-NC or ODC-BY" (`:228-229, :358`). A key must come from AWS Secrets Manager (CLAUDE.md), and that infrastructure does not exist yet.
  - **Either contingency amends DEC-1** (manifest :42-46), which is a human decision. It is needed only for later Phase 4 work, not for 4F.
- **B-9 `data` rejection.** The characterization of `data` as "research data and software artifacts" is **UNVERIFIED** until step 1b's sampled `data` records show their content. The citations are corrected:
  - "for every paper": README:1152;
  - coauthor records: README:156;
  - the earlier README:154 and :1135-1139 citations are withdrawn.

  H2 therefore includes a confirmation point after step 1b (§6).
- **B-8:** cite README:2823 only.

## C-6. The current decision texts (05 finding 8): the only ones the human is asked to approve

**H1. Bounded reads of the held DBLP dump and DTD by dataset-engineer. No network, no new transfer.**
1. **Declarations file.**
   - Derived once from the cached DTD `dblp-2023-06-28.dtd`, after verifying SHA-256 `03ec35cb…897d`.
   - General character entities only; at most 64 KiB; tracked.
   - This **lifts the 4B2 ruling "Use no cache DTD" for this derivation only**.
2. **One full-stream pass** of the cached dump `dblp-2026-10-03.xml.gz`, after verifying its manifest SHA-256.
   - **Bounds:**
     - the whole compressed file;
     - at most 12 GiB decompressed;
     - wall clock 1,800 s;
     - address space 512 MiB.
   - **Stops:** byte bounds and EOF are bounded stops. Wall clock and memory are failures that publish no sample or extract (C-1).
   - **Outputs:**
     - corpus counts per tag and per authored or editor-only record;
     - the whole-stream gzip CRC result, if EOF is reached;
     - the raw-shape sample;
     - the capped type-quota extract: `K_max` 10,000 per accepted type, at most 96 MiB plain, untracked, deterministic fit rule (C-2).
   - One execution.
3. **One re-cut** of that extract into the J01 input: the first k records per type, at most 30 MiB plain, untracked. It reads only the derived extract. Further re-cuts with a different k are allowed under the same rule, reading only the extract.
4. **Git retention.** Up to 40 verbatim raw DBLP records, including author names and `orcid` attributes, committed under `datasets/samples/dblp-raw/`: at most 128 KiB in total, in files of at most 64 KiB, plus the declarations file. This **exceeds the earlier human DBLP sample cap** of 20 records and 64 KiB (manifest :176-177).
5. **Decompressed derived copies.** The extract and the re-cut are decompressed copies, untracked under `datasets/cache/derived/`. The `next-slice-4c/05:16` outline had said "No decompressed copy is written".
6. **Order of operations.** code-reviewer approves the policies and scripts before the single execution.

**H2. The accepted DBLP record types (lifts the 4B2 narrowing R1).**
- **Accept:** `article`, `inproceedings`, `proceedings`, `book`, `incollection`, `phdthesis` and `mastersthesis`.
- **Editors are never authors.** Editor-only works become zero-author works, with no team pairs.
- **Keep rejecting, counted:** `www` and `person` (DBLP person pages, kept for a later Phase 5 identity consult), and `data`.
- **The `data` rejection is provisional.** It is confirmed or revised by the human after step 1b shows sampled `data` records. If the human revises it, H2 is re-issued before step 2.
- **Reporting.** Editor-only and zero-author works are reported separately, and are not counted toward the 100,000-work minimum (README:461).

**Consequence stated with H2 (05 finding 8, the B-11 fallback).** If the step-2 entity-resolution confirmation declines the candidate-gate widening:
- J05/J06 keep accepting `dblp-slice-v1` runs only;
- **no `dblp-slice-v2` DBLP run can feed a candidate run** until a later label or policy step.

J03/J04 would still accept v2.

## C-7. Amendments to `02` (in addition to `04` B-13)

- **Step 1a:** the policy fixes `K_max`, the 96 MiB extract cap, the fit rule, the re-cut rule and the C-1 stop semantics. Tests cover each.
- **Step 1b:** reports the per-type counts of the extract and the sampled `data` records, for the H2 confirmation point.
- **Step 2:**
  - chooses k (C-2);
  - freezes the C-3 sites and the bound-label rule;
  - schedules a **domain-engineer step 2c** for the journal venue ID (C-4), gated by `core/test` and `core212/test` and by code-reviewer before step 3.
- **Step 3:** uses the C-4 function for `journal` venues.
