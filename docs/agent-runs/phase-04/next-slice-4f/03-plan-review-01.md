# 4F planning review 01: code-reviewer (REQUEST_CHANGES) (stored verbatim by the orchestrator)

The orchestrator gave the order inline (4F-PLAN-REVIEW-1): a read-only review of `00`, `01` and `02` against the assignment at `a139f4a` and the cited records, with no cache read. The text below is copied from the agent's hand-back report, with the harness's indentation removed. The dispositions are in `04-plan-addendum-1.md`.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4F-PLAN-REVIEW-1. A read-only review of the 4F planning records. I wrote nothing.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only and opened nothing under datasets/cache/**.
TEST RESULTS: not applicable. No tests were run.
VALIDATION RESULTS: I checked every claim the order asked about against the cited files. The confirmed claims and the defects are listed below.
ASSUMPTIONS: The gitStatus snapshot (only next-slice-4f/ untracked) is the planning state. I did not re-check git, because I have no Bash.
RISKS: Two of the 4F acceptance criteria cannot be met as written (findings 1 and 2).
MANUAL ACTION REQUIRED: H1 needs wider wording before the human decides it (findings 1, 2, 3 and 11).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator revises 01 and 02, then code-reviewer re-reviews them.

VERDICT: REQUEST_CHANGES

## Claims confirmed against the records
- **R1.** J01 accepts `inproceedings` only (JOBS.md:44-46; DblpFieldAssembly.scala:327-343). R1 was a 4B2 ruling only (phase-4b2/00:25-27; next-slice-4c/01:50).
- **DBLP selected subset.** `selected_subset_rule` is DECIDED as the complete pinned release (manifest :565-568).
- **Portfolio and ORCID.** DEC-1 covers candidate scope only (:42-46). DEC-3 is PENDING with access BLOCKED (:53-64).
- **G1 and G2.** Defined at phase-03/human-gate.md:31 and :55.
- **D1 and D4.** Ruled in next-slice-4e/19.
- **Carried items.** F7 is at phase-4c/05:44. F8, L3, RR-4E-1, the Unicode LOW and the BK §2 LOW match 4c/28, 4d/27, 4e/36 and 4e/39.
- **Core contract.** `WorkRecord.recordType` is a free `Option[String]` (SourceRecords.scala:255, 312).
- **J09.** README:2240 says J09 consumes match decisions.
- **Order constraints.** No external-review section, no ChatGPT attribution, and there are only two planning files.
- **Choice of slice.** 4F is a defensible choice for the next implementation slice. It needs no network, and the larger gap (N2, three additional normalized datasets) needs human acquisition decisions first.

## FINDINGS

### 1. HIGH: The plan has no entity-declarations source for J01 on raw DBLP bytes
**Evidence:**
- J01 resolves entities only from a DOCTYPE internal subset or a `--declarations` file (JOBS.md:149, 182, 339).
- An unknown entity is the reject `UNRESOLVED_ENTITY` (JOBS.md:59).
- The 4B2 human order says "Use no cache DTD and fetch nothing" (phase-4b2/00:64).
- The raw dump's entities come from the external DTD. The v2 sampler needed the DTD for character entities (policy JSON in phase-3g-attempt2/05-measurement-record.json:53-64). The current real sample had its entities expanded (manifest :143).

Neither 01 nor 02 says where J01, its module specs or test-engineer's script get DBLP's entity table.

**Failure:**
- Every raw record that contains `&ouml;` or a similar reference becomes `UNRESOLVED_ENTITY`.
- §3.4 items 2 and 4 then measure rejects, not parsing, and G1 cannot close for entities.
- Test-engineer cannot read the cache to build an independent table.

**Fix:**
- Add a prerequisite: dataset-engineer derives a tracked character-entity declarations file from the SHA-verified cached DTD. It records the DTD's SHA-256 and a license note, and holds general entities only, so it passes the EntityTable rules.
- J01 runs and the independent script use that file.
- H1 must explicitly narrow or lift the 4B2 "no cache DTD" ruling for this purpose.

### 2. HIGH: The H1 prefix-extract cap conflicts with the R4 bounds that 02 reuses unchanged
**Evidence:**
- 02:9 reuses R4 unchanged.
- R4's J01 bounds are `maxInputBytes` 32 MiB, `maxDecompressedBytes` 64 MiB for `.gz` input, `maxWorkDirBytes` 256 MiB and `deadline` 180 s (JOBS.md:174-190).
- H1 (01:230) allows a plain-XML extract of up to 64 MiB decompressed (01:177-179).

**Failure:**
- A plain extract over 32 MiB is REFUSED before planning (JOBS.md:151).
- A gzipped 64 MiB extract plus its wrapper exceeds `maxDecompressedBytes`.
- The 51 MB v2 prefix produced 80,524 mentions and 183,398 inproceedings pairs (measurement :259-268), so J01, J07 and J08 output at R=1 and R=2 can plausibly breach the 256 MiB work-directory limit or the 180 s deadline.
- §3.4 item 4 ("exit 0") is therefore unachievable, or it silently changes a human ruling.

**Fix:**
- Either size the extract to fit R4 (plain extract of about 30 MiB or less, or a `.gz` extract whose decompressed size including the wrapper is 64 MiB or less), and have the step-2 consult predict the work-directory bytes and runtime;
- or add an explicit human decision that amends R4 for this run.

### 3. MEDIUM: The plan ignores tracked evidence about the prefix's record types, so journal articles may get no raw evidence
**Evidence:**
- phase-3g-attempt2/05-measurement-record.json:2-6 and 197-214: the first 97,434 records span 51,188,629 decompressed bytes.
- Those records are: `article` 3, `book` 4,718, `data` 27,810, `incollection` 44,798, `inproceedings` 19,997, `mastersthesis` 6, `phdthesis` 3, `proceedings` 99.
- No `www` or `person` record appears.
- Article candidates are 0. The only skip reason is NO_AUTHORS (5), so all 3 articles had no authors.
- 01:180 cites only the v1 note.

**Failure:**
- The 64 MiB or smaller prefix extract will contain essentially no authored journal article, yet §3.1 item 1 rests on journal articles.
- The 512 MiB raw-shape scan may also fail to fill the `article` quota.
- "Not found" is then recorded, and the core motivation of the slice goes unevidenced.

**Fix:**
- State this composition in 01.
- Add an acceptance line that reports authored `article`+`journal` records found in the raw subset and the prefix run, with failure handling.
- Consider offering, in H1, a quota-stop stream scan past the prefix, up to a full-stream pass. The v2 rate (about 51 MB in 1.9 s) suggests a full pass is feasible; that is an estimate, not a measurement. A full pass would also give whole-file gzip CRC validation and per-type corpus counts, both recorded as unperformed at human-gate.md:47.

### 4. MEDIUM: The scope of the policy-label change is mis-cited and understated
**Evidence:**
- 01:27 and §4.4 cite IdentifierJobs.scala:550-622. Those lines write J04's own `IdentifierJobNames.PolicyVersion` into groups and conflicts; they are not the J03 upstream check.
- The real single-valued checks are:
  - IdentifierObservations.scala:57-64 and 128-133;
  - IdentifierPublication.scala:200;
  - IdentifierPipeline.scala:237, which records the *expected* label;
  - CandidatePublication.scala:176-181, 309 and 403;
  - CandidatePipeline.scala:593;
  - CandidateSubjectJobs.scala:680 and 704.
- PipelineDriver.scala:988 writes one run-level `policyVersion`.
- J07 copies the label into teams (DblpJobs.scala:282).
- core ExactIdentifiers.scala:531 names `dblp-slice-v1` in a comment (domain-engineer).

**Failure:**
- This is a type change from `String` to a set at about 8 sites, not an "additive allowlist edit".
- Completions would record a constant instead of the observed upstream label.
- The "mixed labels in one run" alternative conflicts with the single run-level label.

**Fix:**
- Enumerate the closed list from these sites.
- Require completions to record the observed label.
- Rule out the alternative or specify it.
- Note the core comment for domain-engineer.
- Also: `RECORD_TYPE_<tag>` already exists for every R1-listed tag (JOBS.md:46, 115), so 01:195 ("replaces its rejection counter") is wrong.

### 5. MEDIUM: The P3 rule "exactly one mask, every other byte equal" cannot be implemented
**Evidence:** The 4E comparator byte-compares output parts, `.crc` files, job-completion.json and run-completion.json, and compares the identifier bindings `runCompletionSha256` and `jobCompletionSha256` exactly (phase-4e/tools/compare-regression-runs.py:9-23).

**Failure:**
- A label change alters every DBLP output part, its CRC, its listed SHA-256, and every downstream binding. New counters also appear in run-outcome.
- §3.4 item 5 and §4.4 therefore cannot pass as written.

**Fix:** Specify a comparator for v2 that:
- substitutes the label;
- recomputes and verifies the hash chain separately in each tree, as 4E did for `runOutcomeSha256`;
- lists the counter-catalog additions as the only allowed outcome differences.

### 6. MEDIUM: The trigger for the Unicode LOW repair rests on a false premise
**Evidence:**
- Grep finds 0 matches for `slice-v1|policyVersion` in tests/adversarial/hadoop/expected/ (the 10 `candidate-*.expected.json` files).
- The label does appear 74 times in tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json, and in several adversarial and module specs.

**Failure:**
- 01:63, 01:210, §3.4 item 7 and 02 step 4 regenerate the wrong files.
- The 4D identifier expectation is missed.
- The Unicode LOW's "directly relevant" condition never fires.

**Fix:**
- Put identifier-demo.expected.json (regenerated through expected_identifier_demo.py) and the literal-label specs on the closed list.
- Carry the Unicode LOW to test-engineer as a separate item, or state an actual relevance.

### 7. MEDIUM: The tracked-subset size conflicts with the validator, and the dataset test gate is missing
**Evidence:**
- validate_manifest.py:62-66 and 2001-2007 hard-code `MAX_BYTES_PER_SAMPLE_FILE` = 64 KiB and a 512 KiB total ("editing the manifest cannot relax them").
- H1 allows a 128 KiB subset.
- A verbatim raw-XML sample is a new sample kind that the validator does not know.
- Step 1 gates only on `validate_manifest.py` exiting 0. It has no sampler tests and no dataset suite run, although the dataset-engineer gate is "Dataset validation tests" (docs/agents.md) and CLAUDE.md requires a feature test for every behavior change.

**Fix:**
- Split the subset into files of 64 KiB or less, or route a validator change with tests.
- Add tests for the new scripts under datasets/tests, and require the full dataset suite to exit 0 at steps 1a and 1b.

### 8. MEDIUM: Venues can be over-merged across types
**Evidence:**
- `venueIdFromName` hashes only the source and the folded name (StableIds.scala:337-341). It is called at DblpFieldAssembly.scala:268-274.
- `venueType` is set to None (DblpFieldAssembly.scala:302).
- §4.2 takes venues from `journal` and from `booktitle` (including incollection book titles) into one namespace.

**Failure:** A journal and a conference or book with the same folded name become one venue-v1 record and one venue group.

**Fix:**
- The step-2 consult decides how venues are typed: populate `venueType`, or use a type-qualified ID, which would be a domain-engineer change in both variants.
- Add an adversarial case where a `journal` and a `booktitle` share a folded name.

### 9. LOW: The reconciliation omits some items
- README:153 ("Normalize at least three additional datasets with Hadoop MapReduce") is the most direct Phase 4 basis for N2 and is not cited.
- README:2207 requires S3 input and output prefixes in each job's documentation. JOBS.md:20 says "Not set", and the S3 curated output (README:1186) is missing from §6.
- The `executeGuarded` comment item (phase-4b2/21:60-62) is not listed, although it is in PipelineDriver, the driver F7 may touch.

**Fix:** Add these to §2 and §6.

### 10. LOW: H2 gives no rationale for rejecting `data`
**Evidence:** `data` is 27,810 of the first 97,434 records (measurement :200). 01:199 justifies only `www` and `person`.

**Fix:**
- State the reason for rejecting `data` and its effect.
- Report editor-only and zero-author works separately, so they do not inflate the 100,000-work minimum (README:461).

### 11. LOW: H1 should name the consequences the human is accepting
H1 should state that it authorizes:
- verbatim raw records, with author names and `orcid` attributes, in Git beyond the earlier human cap of 20 records and 64 KiB (manifest :176-177; retention at human-gate.md:32);
- a decompressed derived copy, where 4c/05:16 had said "No decompressed copy is written".

**Fix:** Add both to the H1 wording.

### 12. LOW: The plan should confirm the entity-resolution policy or say why no consult is needed
**Evidence:** candidate-features-v1.md:125 reasons from "DBLP `inproceedings` mentions". Widening J05/J06 input through the candidate-gate label is not a change to key or feature semantics under the D1 refinement, but the policy text assumes an input set that 4F changes.

**Fix:** Add a read-only entity-resolution-engineer confirmation at step 2, or record why none is needed.

### 13. LOW: The decisions blocking Phase 4 completion have no recommendations
**Evidence:** §7 lists the Crossref order, DEC-3 and G2, and the third dataset with no recommendation or effect, although the order (item 4) asks for both.

**Fix:** Add recommendations. Since N2 is the largest hard requirement (README:153, 2823, 2846), suggest that the human start the acquisition decision in parallel with 4F.

## Files reviewed
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4f/01-plan.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4f/02-proposed-work-order.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3g-attempt2/05-measurement-record.json
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
- /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/tools/compare-regression-runs.py
````
