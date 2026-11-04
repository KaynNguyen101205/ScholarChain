# 4F step 2: code-reviewer design review 02 of `22` and `24` (REQUEST_CHANGES) (recorded by the orchestrator)

The order 4F-REVIEW-DESIGN-2 was sent inline. **Verdict: REQUEST_CHANGES** (1 MEDIUM, 2 LOW). This record summarizes the agent's hand-back report. Every finding is answered in `26-design-freeze-addendum-2.md`.

## Confirmed by the reviewer

- **F1-F3, F6-F12** are resolved. **F4 and F5** are resolved except for findings 2 and 1 below.
- The A-9 hashes match `22`:158 (k=3000, truncated) and `18`:28 (k=10000).
- **A-3** is consistent with CandidatePipeline.scala:2041-2083. A prescan `Left(refuse(UpstreamRefused, …))` goes through `beforeAnyWrite`, so no run directory is created.
- **A-6, the parts read.** Both drivers hash-check J01 works and mentions (IdentifierPublication.scala:76-80; CandidatePublication.scala:192-196).
- **A-6, the tasks.** J03 checks the work label and the embedded mention labels (IdentifierObservations.scala:157-162). J05s checks the work label only (CandidateSubjectJobs.scala:704).
- **A-6, mention-line labels.** Collecting them is stricter than any task check, which is acceptable, but must be stated.
- **A-6, decision order.** It matches the code (IdentifierPipeline.scala:413-415; CandidatePipeline.scala:886-888).
- **A-5** keeps condition 4.

## Findings

| # | Sev | Finding | Disposition in `26` |
|---|---|---|---|
| 1 | MED | A-5 rule 2 omits the J01, J07 and J08 `stats` parts. The two new accepted works add 2 lines to each, so a correct after-tree would fail | B-1 |
| 2 | LOW | JOBS.md :699 (J03 INTEGRITY is described only as a TaskSignal), :777 (J03 UPSTREAM_SET_INVALID is "refused before any write"; A-7 writes run-outcome) and :955 (J05 "INTEGRITY is typed and FAILED") are not in A-4. A-7 names only :859 | B-2 |
| 3 | LOW | A-5 rule 6 binds one runId, but the rule covers fixture-r1 and fixture-r2 (different run IDs embedded in provenance) | B-3 |
| obs | — | An undecodable `mentions` line now stops a run that no task would have failed. The prescan paragraph should state this | B-4 |
