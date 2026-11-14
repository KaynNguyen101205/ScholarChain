# Record 29: code-reviewer report CR-PROJ-2 on the final frozen delta (stored by the orchestrator)

**Verdict: APPROVE.** No blocking findings: 1 LOW and 2 NIT. The reviewer is read-only and ran no commands. It formed the verdict before reading records 20, 24 and 26. It did not read pool/ directories, gold labels, evaluation sheets or `~/ScholarChain/**`.

**Pin check by the orchestrator, after the review.** `sha256sum -c 27-final-files.sha256` gave 17 of 17 OK. The reviewed bytes are the frozen final delta.

## Verified (reviewer's statements)

### (a) Repair SP-PROJ-2

- **R1** (ResolutionMappingProjection.scala:636-661):
  - `excludedSources` must be an array of objects, each with a string `sourceType`, and no type may appear twice.
  - The keys of `excludedBySourceType` must equal the declared types.
  - The counts must be non-negative and sum to `excludedRows`.
  - `excludedRows` > 0 requires a non-empty `excludedSources`.
  - Every failure is VERIFY_MANIFEST_MALFORMED.
- **R2** (CollabOutputs.scala:727-750):
  - Any `inputs.mapping.projection` key, null included, is refused under any revision other than exactly v2.
  - Without that key, these remain accepted: v0 under the v0 rules, v1 under the v1 rules, and an unknown, non-string or absent revision under no revision rule.
  - v2 without the block is refused. No revision allow-list is added (CR-6 F3).
- **R3:**
  - Write side: the block carries `export{exportRunId, manifestSha256}`. `publishingProblem(p, input, mappingRows)` checks the export identity and that `matchedRows` equals `mapping.rows`; a missing count is a problem. Its only production caller is `CollabOutputs.write:254-258`, and the check runs before anything is created.
  - Read side: `manifestProblem` checks the export block against the `inputs` record.
- **R4** (ResolutionMappingSource.scala:152-168): on a throw, `releasingOnThrow` releases the cache and rethrows the same throwable. A release failure is added as suppressed. Left still releases; Right keeps the cache.
- **Nothing else changed:**
  - CollabGraph.scala is untouched: binding 237-248, G4 257-271, MAPPING_ROW_MISMATCH 560-573, coverage 574-581.
  - v1 output is identical.
  - Refusal and exit codes are unchanged.
  - The probe is unchanged and writes only text reports, never a manifest.

### (b) Test-engineer files

- TeProj covers record-17 §4 items 1-8 on synthetic runs.
- Every authorized build is on SYNTHETIC input. The J09-classed input in P-16 is built without authorization.
- No real artifacts are referenced.
- P-19 and P-20 exercise the R1 and R2 paths.
- In G1-17, the non-covering run gives MAPPING_PROJECTION_REFUSED, with the asserted counts. The covering run, from the tracked S2 resource, gives the G4 refusal without authorization.
- The tamper controls are meaningful.

### (c) Conformance to record 17 §2-3

All requirements hold:
- the reader runs first;
- the source discriminator is the typed SourceRef;
- only legitimate rows are excluded;
- error categories are disjoint and never counted as exclusions;
- the DBLP_EXTRACT binding is checked, with exact J09 coverage;
- rows are copied unchanged, with null becoming UNCOVERED;
- the J11 identity and the DBLP_EXTRACT identity are kept distinct.

The probe outputs reconcile:
- B2: 20475 = 20161 + 314.
- 4e: 44 = 19 + 25.

Both cohorts have all errors at 0.

## Findings

1. **LOW: a consistent two-field rewrite gets past R1.** (ResolutionMappingProjection.scala:636-661; the doc claim is at 529-534.)
   - In a COMPLETE v2 manifest, set `excludedSources[0].sourceType` to "DBLP" or "CROSSREF", and rename the `excludedBySourceType` key to match. `readVerified` accepts the result, so a verified record could claim that DBLP rows were legitimately excluded.
   - Spec lines 937-945 also pin, as VERIFIED, a v2 record with no declared excluded source, which the writer can never produce.
   - The repair meets order 25 R1 to the letter, and the manifest is unsigned. Not blocking.
   - Optional fix:
     - require each excludedSources (role, sourceType) to be in NonDblpRoles;
     - require the declared set to equal NonDblpRoles;
     - require dblpSource to be (DBLP_EXTRACT, DBLP).
   - Owner: spark-engineer.
2. **NIT: stale header and test names in TeProj.** The header (lines 47-48) still says P-19 and P-20 are kept even when they fail. The test names at 1182 and 1208 still say "DEFECT-PROBE". Both tests now pass. Owner: test-engineer.
3. **NIT: TeG1 header wording, carried over from record 13.** Line 49 says "The one build that passes the G4 authorization", but G1-16 also passes it. Both builds are on SYNTHETIC input. Owner: test-engineer.

**Reviewer risks.**
- Every v2 check is internal consistency only; the manifest is unsigned.
- A v2 run relabelled to v0, v1, an unknown or an absent revision, with its block removed, still verifies (CR-6 F3).
- `diagnose` runs about 20 count jobs, which should be revisited before production scale.

## Orchestrator disposition

None of the three findings is routed under this order. Each fix would change the frozen, reviewed and checked delta, which would require another focused gate, a full check and a review. The owner decides at acceptance.

| Finding | Ledger ID | Disposition | Owner |
|---|---|---|---|
| 1 | P-L1 | Optional fix stated above | spark-engineer |
| 2 | P-N1 | Open | test-engineer |
| 3 | P-N2 | Open | test-engineer |
