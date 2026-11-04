# 4F planning review 02: code-reviewer re-review of addendum 1 (REQUEST_CHANGES) (stored verbatim by the orchestrator)

The orchestrator gave the order inline (4F-PLAN-REVIEW-2): a read-only re-review of `04` against `03`, with no cache read. After the order was sent, the B-12 "third dataset" row of `04` was corrected (README:445 → README:443/451) and the reviewer was told; the review covers the corrected row. The text below is copied from the agent's hand-back report, with the harness's indentation removed. The dispositions are in `06-plan-addendum-2.md`.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4F-PLAN-REVIEW-2. A read-only re-review of 04-plan-addendum-1.md against my review 03, taking 01 and 02 into account. I reviewed the corrected B-12 row as it stands now. I wrote nothing.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only and opened nothing under datasets/cache/**.
TEST RESULTS: not applicable
VALIDATION RESULTS: I checked each B-item against the cited source, the assignment README and the records. Results are below.
ASSUMPTIONS: I could not measure file sizes, so B-6's baseline of 94,639 bytes is unverified. The validator computes it at step 1b.
RISKS: Four MEDIUM design defects remain (findings 1 to 4). None is a blocker on the order of the earlier HIGHs.
MANUAL ACTION REQUIRED: The human needs one consolidated H1 text before deciding (finding 8).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator writes an addendum 2, then a focused code-reviewer delta check.

VERDICT: REQUEST_CHANGES

## Status of my earlier findings 1 to 13
- **1. Resolved (B-1).** The DTD's SHA-256 (03ec35cb…), its size of 13,134 bytes and the DOI `10.4230/dblp.xml.dtd.2023-06-28` match manifest :533 and :839-845 and the measurement record :58-62. Lifting the 4B2 ruling for that use only is correctly scoped.
- **2. Resolved in substance.** A plain extract of 30 MiB or less fits R4 (JOBS.md:174). The sequencing of K is new defect 2.
- **3. Resolved.** The full-stream pass and the authored-article stop line address it. The stop semantics are new defect 1.
- **4. Partly resolved.** The run-level label and the ruling-out of the alternative are correct. The "observed label" rule has no source (new defect 3).
- **5. Resolved (B-4).** Per-tree hash-chain verification is sound. No stable ID hashes the upstream label: StableIds.scala:420 and :477, and the cbk1 and mc1 IDs use the blocking policy.
- **6. Resolved.** I re-confirmed 0 label matches in tests/adversarial/hadoop/expected/.
- **7. Resolved.** 94,639 + 131,072 + 65,536 = 291,247 bytes, which is at most 524,288. The hard caps match validate_manifest.py:62-66 and 2001-2007.
- **8. Not resolved.** See new defect 4.
- **9. Resolved,** apart from a citation nit (finding 7).
- **10. Partly resolved.** See finding 6.
- **11. Resolved.** Finding 8 covers the wording.
- **12. Resolved.** Finding 8 covers the fallback consequence.
- **13. Resolved.** The corrected row has notes (finding 5).

## FINDINGS

### 1. MEDIUM: B-2's stop semantics break the sampler's safety pattern and make outputs depend on machine speed
**Evidence:** In the v2 pattern, `WALL_CLOCK_ABORT` and `MEMORY_ABORT` are failures and no sample is published (sample_dblp_v2.py:15-21; measurement record :133-157). B-2 (04:34-40) makes hitting any bound, including the 1,800 s wall clock and the 512 MiB address space, "a recorded bounded stop".

**Failure:** A time stop yields a sample, an extract and corpus counts whose content depends on host speed. That is not reproducible, and the G1 evidence and the P3 inputs then rest on it.

**Fix:**
- Bounded stops are byte bounds and EOF only.
- Wall clock and memory stay failures. At most, they may publish labelled counts with no sample or extract.

### 2. MEDIUM: K is chosen after the single execution that produces the extract
**Evidence:**
- B-2 (04:46) has the step 2 consult "lower K until the prediction fits".
- Step 1b (04:162-168) runs the one authorized pass before step 2.
- H1 allows one execution.
- No rule makes the 30 MiB cap deterministic, such as which record is dropped when the next one does not fit.

**Failure:** Lowering K needs a second cache read, which is unauthorized, or an undefined re-cut.

**Fix:**
- Either fix K and a deterministic fit rule in the step-1a policy, predicted before execution from the tracked v2 measurements (80,524 mentions and 183,398 pairs per 19,997 inproceedings, measurement :259-268);
- or write the extract so that any smaller K is a deterministic sub-selection of it, and authorize, inside H1, a re-cut that reads only the derived extract (as v2's `--export-subset` reads only its bundle).

### 3. MEDIUM: B-3's "observed label" has no bound source, and the site roles are mis-stated
**Evidence:**
- `UpstreamEvidence` has no policy field (IdentifierPublication.scala:24-29).
- DBLP's label is written only in run-manifest.json (PipelineDriver.scala:975-993). No gate binds that file: only the run-completion, job-completion and run-outcome SHA-256 values are bound.
- IdentifierPipeline.scala:237 and CandidatePublication.scala:299-311 are coupled builders. The second rebuilds the first "exactly" for `UPSTREAM_SET_INCONSISTENT` (:296-298).
- CandidatePipeline.scala:593 builds a record; it is not a check. It is coupled with CandidatePublication.scala:403.
- DblpJobs.scala:446 (J08 copies the label into pairs) is missing from the producer row.

**Failure:** If 237 records an observed label and 309 does not, every v2 upstream fails the consistency check. And "observed" cannot be read from bound evidence today.

**Fix:**
- The consult must name the bound source of the label: for example, a label field in a hash-bound DBLP completion (a schema change that affects P3 and `openPairs`), or a single-valued label set observed by J03 and asserted.
- Mark 237/309 and 593/403 as pairs that change together.
- Add :446 to the producer row.

### 4. MEDIUM: B-7's recommended option (a) does not prevent the venue merge
**Evidence:**
- `venueId` is still `H(source, foldedName)` (StableIds.scala:337-341).
- `WorkRecord.venueId` and J01's `V|venueId` grouping (JOBS.md:36-37) key on that ID.

**Failure:**
- Journal and conference works with the same folded name keep sharing one venueId.
- Under (a), two venue-v1 records would carry the same ID, which downstream venue nodes cannot tell apart.

**Fix:**
- Recommend (b) in its narrowest form: a type-qualified ID for `journal` venues only, with the `booktitle` formula unchanged, so `inproceedings` venue bytes do not change.
- This is a domain-engineer step in both variants.
- Revise "no core change is expected" (01:103 and 02:16).

### 5. LOW: The corrected B-12 row is accurate on the README but understates the tracked records
**Evidence:**
- README:443 has no license column, and README:451 makes OpenCitations optional and puts Semantic Scholar in the recommended set. Both are correct.
- The API-key requirement is supported by phase-3a/03:225-226 and :233.
- But "OpenCitations … terms are unconfirmed" omits phase-3a/03:239, which records CC0 as VERIFIED from the official statement (a Phase 3A observation, not re-verified since).
- The row also omits Semantic Scholar's "CC BY-NC or ODC-BY" API-license reference (:228-229, :358).
- Either contingency changes the DEC-1 candidate scope (manifest :42-46), which is a human decision.
- A Semantic Scholar key in Secrets Manager presupposes AWS infrastructure that does not exist yet.

**Fix:** Cite these records and add the DEC-1 amendment and the secrets dependency to the row.

### 6. LOW: B-9's rationale for rejecting `data` is unsourced and mis-cited
**Evidence:**
- 04:5 says every new fact came from tracked files, but datasets/schemas/dblp.md holds no description of `data`.
- README:154 is about entity-link candidates, and 1135-1139 covers identifiers and blocking. "For every paper" is at README:1152, and coauthor records at :156.

**Fix:**
- Label the characterization unverified until step 1b's sampled `data` records show what they are.
- Correct the citations.
- Allow H2 to be confirmed in light of that evidence.

### 7. LOW: B-8 cites README:2823-2826
Only 2823 is the dataset line.

**Fix:** Cite 2823 only.

### 8. LOW: H1 is spread across files and mixes superseded caps
**Evidence:**
- 01:230 still gives 64 MiB compressed, 512 MiB decompressed, 300 s, and a prefix extract of 64 MiB.
- 04 B-2 and B-10 replace these but never restate H1 in one place.
- B-11's fallback hides a consequence: the label is run-level `dblp-slice-v2`, so if the candidate-gate widening is dropped, J05 and J06 can consume no new DBLP run.

**Fix:** Write one consolidated H1 text containing:
- the whole file, 12 GiB, 1,800 s, 512 MiB, with the corrected stop semantics;
- the extract: 30 MiB or less, K and the fit rule, and any re-cut;
- the subset: 40 records and 128 KiB, in files of 64 KiB or less;
- the declarations file: 64 KiB or less;
- one execution each;
- B-10 (a) to (d).

Also state the B-11 consequence.

## Still needed from the human before implementation authorization
H1, in the consolidated wording, and H2. Nothing else for 4F. The contingency's DEC-1 amendment is needed only for later Phase 4 work.

## Files reviewed
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4f/04-plan-addendum-1.md
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierPublication.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/IdentifierPipeline.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidatePublication.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/CandidatePipeline.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PipelineDriver.scala
- /home/namkhanh/ScholarChain/datasets/scripts/sample_dblp_v2.py
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md
````
