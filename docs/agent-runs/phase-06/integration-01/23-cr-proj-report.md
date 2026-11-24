# Record 23: code-reviewer report CR-PROJ-1 (stored by the orchestrator)

**Verdict: APPROVE.** No blocking findings: 2 LOW and 2 NIT. The reviewer is read-only and ran no commands. It formed its verdict before reading record 20, and it did not read pool/ directories, gold labels or evaluation sheets.

**Pin check by the orchestrator, after the review.** `sha256sum -c 20-sp-proj-files.sha256` gave 15 OK out of 16. The one mismatch is `tests/.../g1/TeG1ResolutionMappingSpec.scala`, which test-engineer was editing in parallel under record 21 and which is out of this review's scope. All 10 reviewed spark files match their pins.

## Verified against the record-17 order (reviewer's statements)

- **(A) Reader first.**
  - `project` accepts only a `ResolutionMappingSource`. Its constructor is private, and it is built only from a `ValidatedResolution` (ResolutionMappingSource.scala:74-79, 209-229).
  - `open` is unchanged and unfiltered.
  - An invalid OpenAlex line, and a changed OpenAlex-only file, still produce reader refusals (Projection spec, test at line 197).
- **(B) Source from the schema.** The source is the typed `provenance.sources` field (`SourceRef.sourceType` and `snapshot`), paired with completion upstream roles: DBLP_EXTRACT↔DBLP and SOURCE_NORMALIZE↔OPENALEX (ResolutionMappingProjection.scala:160-191). This follows policy §7.6, A.10 and X-7 (policy lines 56 and 687). No ID prefix is read; the only prefix use is a test cross-check. The per-row snapshot equality is stricter than X-7 requires, fails closed, and is stated in LIMITS.
- **(C) Exclusion.**
  - Only a row with exactly one OPENALEX entry, carrying the declared SOURCE_NORMALIZE snapshot, with mentionId and workId both outside the export, is excluded.
  - The categories are disjoint, applied in a fixed order of precedence. Errors are never counted as exclusions.
  - All 9 categories are tested with exact counts (spec, line 321).
- **(D) Binding and coverage.**
  - Refusals: MAPPING_NOT_BOUND (checked both before and inside `project`), MAPPING_UPSTREAM_INVALID, and MAPPING_PROJECTION_REFUSED. The last lists every category and count, and returns no mapping.
  - `openProjected` releases the cache on Left.
  - On success, the rows are the J11 rows unchanged: null becomes UNCOVERED, IDs and statuses are copied, and nothing is recomputed.
  - The J11 run identity and the DBLP_EXTRACT identity stay distinct.
- **Graph-side checks unchanged.** CollabGraph.scala is not in the delta: binding 237-245, G4 257-266, MAPPING_ROW_MISMATCH 567-572, coverage 574-579.
- **Spark discipline.**
  - Only counts return to the driver.
  - Joins are shuffles. The broadcast and bloom-filter settings are restored afterwards.
  - The persisted frame is released in a `finally` block.
  - Diagnostics are deterministic.
- **Manifest v2.**
  - The writer selects v2 only when `projection.isDefined`. v1 output is unchanged. `publishingProblem` runs before any file is created.
  - Tampered v2 blocks are refused (spec, lines 608-668).
- **Probe guard.** The bg-jobs anchor is still tied to the loading checkout, and output stays under that repo's `g1-proj`. `g1/` is refused.
- **Ownership and Scala.** All 10 files are under `modules/spark/**`. No Scala 3-only syntax.
- **Real-artifact probe outputs agree with the code.**
  - B2: 20475 = 20161 OPENALEX excluded + 314 matched, all errors 0.
  - 4e: 44 = 19 excluded + 25 matched, all errors 0.

## Findings

1. **LOW: a relabelled or unknown manifest revision bypasses the v2 projection rule** (CollabOutputs.scala:708-722 `revisionMappingProblem`; ResolutionMappingProjection.scala:489).
   - Relabel: a COMPLETE v2 run with a nonzero error in `inputs.mapping.projection`, relabelled `collab-graph-run-manifest-v1`, still passes `readVerified`. The v1 rules ignore the projection block.
   - Unknown or removed revision: labelled v0, labelled with an unknown string, or with no revision at all, the run passes with no revision rule.
   - This extends CR-6 F3 (unknown revisions accepted).
   - Required: the ledger records it, and no relabel-tamper refusal is claimed.
   - Optional fix: refuse a projection block under any revision other than v2. An allow-list of revisions needs its own order, per CR-6 F3.
   - Owner: spark-engineer (code), orchestrator (ledger).
2. **LOW: the v2 block is not tied to the export or to the mapping's row count at write time** (ResolutionMappingProjection.scala:421-460 `manifestBlock`, 466-483 `publishingProblem`).
   - The export run ID and export manifest SHA are left out of the block. `publishingProblem` compares neither with `result.input`, and does not compare `matchedRows` with the mapping's row count, although `readVerified` checks that (line 578).
   - Case 1: projecting on export A, then building with export B (same upstream, different exportRunId), is not detected.
   - Case 2: a hand-built RESOLUTION mapping whose diagnostics disagree with its row count publishes a COMPLETE manifest that `readVerified` later refuses.
   - The production CLI passes the same input to both steps (CollabGraphJob.scala:331-335).
   - Fix: record the export identity in the block, and check both at publication. Owner: spark-engineer.
3. **NIT: a thrown projection skips the cache release** (ResolutionMappingSource.scala:150-154 `openProjected`).
   - The cache is released on Left only. A `diagnose` that throws (for example, the reader's re-check failing on a recompute) leaves the cache persisted.
   - Fix: release in a try/catch. Owner: spark-engineer.
4. **NIT: the frozen diff shows CollabOutputs.scala as a whole new file.** It was not in record 13. The successor package should include a HEAD-relative diff for it. Owner: orchestrator.

**Reviewer risks.** The combined tree is not green until test-engineer updates G1-17. `diagnose` runs about 20 count jobs, which is fine at sample scale but should be revisited before production scale.

## Orchestrator disposition

- **Routed to spark-engineer as repair SP-PROJ-2:** finding 2, finding 3, and the narrow part of finding 1 (refuse a projection block under any revision other than v2). This goes after TE-PROJ-1, so only one sbt runs at a time.
- **Kept open in the ledger:** finding 1's general case, unknown or removed revision strings, as an extension of CR-6 F3. An allow-list needs its own order.
- **Finding 4:** handled in the successor package with a HEAD-relative diff.
