# 4J plan review 03 (code-reviewer, work order 4J-PLAN-REREVIEW-2): REQUEST_CHANGES

**Stored by the orchestrator.**
- **Review target:** `08-addendum-2.md`, read with `00`-`07`.
- **Verdict:** REQUEST_CHANGES.
- **Reviewer's report contract:**
  - STATUS: COMPLETE;
  - FILES CREATED: none, FILES MODIFIED: none;
  - COMMANDS RUN: none (no shell).
  - The reviewer read nothing forbidden.
- **The `c356db2` message body:** accepted as orchestrator-observed, not independently verified.

The dispositions are in `10-addendum-3.md`. The orchestrator re-verified F1 and F5 against source:
- `SourceRecords.scala:93` encodes `runId`.
- `DblpJobs.scala:281` and `:445` copy it.
- `DblpAdversarialSupport.scala:34` and `:78` give a fresh RunId by default.
- The manifest's `candidate_scope` is at `:37-39`.

## Closure of the review-02 findings

| Status | Findings |
|---|---|
| **CLOSED** | N1, N3, N4, N5, N7, INFO-1, INFO-2 |
| **PARTIAL** | N2 (F1), N6 (F2, F3) |

## New findings (as reported)

- **F1. MEDIUM. B-3 makes criteria 5 and 13 unmeetable.**
  - Every exported row carries `provenance.runId` (`SourceRecords.scala:93`; `DblpJobs.scala:281, :445`), and criterion 2 requires it. So per-table file SHA-256 values are not run-invariant, and they also vary with the reducer part layout.
  - A fresh 4J-E S2 run gets a new RunId (`DblpAdversarialSupport.scala:34, :78`).
  - **Required:** compare line multisets after masking a frozen, closed set of row-level run-variant fields, or pin the upstream RunId. Define digests over the canonical sorted multiset, and state whether the two-RunId and reducer variants still apply.
- **F2. MEDIUM. Criterion 15's Spark part has no authorized fixture.** D-J4 covers S2 only. Parts 1-2 have no owner or stage.
  - **Required:** assign the owners and stages, and add an S1 run to 4J-C under (ii).
  - **Required:** widen D-J4 to a small S1-derived fixture under (ii), or drop part 3.
- **F3. LOW.** "The first DBLP-pipeline consumer to validate one" is wrong. Identifier runs have accepted raw extracts since 4H (`JOBS.md:758, :780`). **Reword.**
- **F4. LOW. Gaps in B-1 sequencing:**
  - 4J-B could start before the 4J-0 APPROVE and S-1;
  - S-1's tree is not stated;
  - no rule says how a post-review edit counts;
  - R1's 50-run bound is unreachable, and running out of time is undefined.
- **F5. INFO.** `candidate_scope` is at manifest `:37-39`, not `:42-46`.
- **F6. INFO. The B-2 method must trace helper call sites,** for example `linesOf` → `readAllBytes` over `regularFiles` results (`DblpAdversarialSupport.scala:188-189, :218-224`). It must also add `Files.readAllLines` and `Files.find` to the patterns.

## Confirmed by the reviewer

- The refusal set of criterion 15 is appropriate.
- The consolidated table matches, apart from F1 and F2.
- The Scala-boundary statements are intact.
- The plan answers both questions in `00`.
- Nothing exceeds the planning order.
