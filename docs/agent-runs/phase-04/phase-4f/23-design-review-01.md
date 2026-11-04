# 4F step 2: code-reviewer design review 01 of `22` (REQUEST_CHANGES) (recorded by the orchestrator)

The order 4F-REVIEW-DESIGN-1 was sent inline. **Verdict: REQUEST_CHANGES** (5 MEDIUM, 7 LOW). This record summarizes the agent's hand-back report. Every finding is answered in `24-design-freeze-addendum-1.md`.

## Confirmed by the reviewer

- **§1.** The exit semantics and the diagnostics are accurate, apart from one overstatement (F8). Unchanged-from-baseline is not equated with a pass, and the exit-0 reconciliation is correct.
- **§3.** The J01 rules are consistent with the code, R2-R4 and C1-C5. The count of 59 of 64 is correct.
- **§4.** The coupled sites cover every `expectedPolicy` / `CandidateUpstreams.policy` user.
- **§5.** The preimage matches IdHash and `namedEntity`.
- **§6.** k=3000 is justified, and maxGroupValues counts distinct values.
- **§8.** The existing paths keep condition 4.
- **§9.** G1 is kept open correctly.
- **Scope** is respected.

## Findings

| # | Sev | Finding | Disposition in `24` |
|---|---|---|---|
| 1 | MED | §7 misses `PublicationGateSpec.scala:74` (expects 1 reject part on the fixture; under v2 there is none) | A-1 |
| 2 | MED | There is no code-reviewer gate after 2c, which `06` C-7 and `19` D4 require | A-2 |
| 3 | MED | A candidate label failure "FAILED before any write" is not consistent with 4E deviation 3, which covers refusals only. Pre-write problems in `bindUpstreams` map to REFUSED today (CandidatePipeline.scala:2053-2069). The identifier prescan runs after the run directory exists | A-3: option (a), REFUSED |
| 4 | MED | The JOBS.md edit scope is too narrow (:100-129, :665, :692, :783, :814, :859, :913, :1016 become false) | A-4 |
| 5 | MED | The fixture rule does not match the artifacts: a zero counter is absent; outcome-scalar and J07/J08 deltas are missing; baseline relative order; self-test coverage for condition 4 | A-5 |
| 6 | LOW | Prescan gaps: are mention labels collected; the decision order; role scope (DBLP_EXTRACT only; an OpenAlex-only identifier run is legal) | A-6 |
| 7 | LOW | The zero-works refusal is accepted with conditions: it is a behaviour change; UPSTREAM_SET_INVALID is a structural meaning; J03 writes run-outcome but J05 does not | A-7 |
| 8 | LOW | §1 overstates: exit 3 shows consistency with the recorded offsets and SHA-256, not verbatim origin | A-8 |
| 9 | LOW | The expected re-cut hashes are not in the repository at full length | A-9 |
| 10 | LOW | §6 and §10 drop the R=1/R=2 C3 run, venue group sizes, the oversize-teams count, the k-run check against `18`, a stop rule, and maxXmlDepth | A-10 |
| 11 | LOW | T2 independence: the SourceType wire literals are not stated; the provisional IDs could be copied; the `--dblp-policy v1` proof is missing from §7 | A-11 |
| 12 | LOW (opt.) | Label G1 shapes as mapped or counted-only | A-12 |
