# 4F step 6: code-reviewer final review 01 (REQUEST_CHANGES) and orchestrator dispositions

**Order:** `48`. **Verdict: REQUEST_CHANGES.** The reviewer found "no blocking defect in production code". The requested changes are records, evidence, two documentation and diagnostic items, and the diffs for two partial checks.

## Confirmed by the reviewer

- **Gates re-read:**
  - s6: exit 0, all Passed; dataset suite exit 0; validator exit 3 with structural PASS; s6 diff empty;
  - s4;
  - krun-2000: 51 PASS;
  - p3-compare-3 and demo-compare-2: 0 problems.
- **Behaviour** matches `22` §3-§5 as amended by `24` A-3/A-6/A-7 and `26` B-4, with file:line evidence:
  - the seven types and the venue source per type, with the journal ID from the folded name;
  - MULTIPLE_VENUES on the source element only, and VENUE_ELEMENT_NOT_SOURCE;
  - editors are never mentions, and only depth-2 children are mapped;
  - 59 counters, and no new reject reason;
  - the prescan decision order is identical in both drivers, with the J03/J05 outcome asymmetry;
  - candidate steps 1-6;
  - task membership AND equality checks;
  - F7 `foreign`;
  - REAL_RAW_EXTRACT, with the downstream DBLP set pinned to {REAL_RESERIALIZED, SYNTHETIC}.
- **Scope:** the 86 paths are the closed list plus R-3a, R-3b, R-3c and the `44` addition. DblpJobs.scala is unchanged. The core, T1 and T2 hashes equal their records.
- **The comparator** keeps condition 4, and its masks are justified.
- **The k decision** applies the frozen rule exactly, and the k=2000 evidence meets A-10.
- **G1** excludes `rel` and `multiline_title`.

## Findings and dispositions

| # | Sev | Finding | Disposition |
|---|---|---|---|
| 1 | MED | The k=2000 re-cut has no recorded order or report. `46`:7 cites a report that does not exist | **Fixed:** new `44a` records the order verbatim (sent by message) and the dataset-engineer report (exit 0, SHA-256 match, meta `96d0fd16…`, no dump read). `46`:7 is corrected |
| 2 | LOW | `47` overclaims: the k=2000 run is not closure evidence | **Fixed:** `47` limits closure to the 40-record committed tests and states that the k=2000 run is not closure evidence |
| 3 | LOW | The DBLP evidence-class refusal detail "its evidence class is not one this run writes" (IdentifierPublication.scala:426) is false for REAL_RAW_EXTRACT. JOBS.md:678 omits the evidence-class rule | **Repair, ruling R-6a:** hadoop-engineer corrects the DBLP-role detail text and documents the rule at JOBS.md:678. CandidatePublication.scala:1095 is the identifier-class check, and its text stays true, so it is unchanged |
| 4 | LOW | `49`: "datasets unchanged since `11`" is not what the hashes show | **Fixed:** `49` says unchanged since `gates/s2-start`, after the 1b repair |
| 5 | INFO | p3-compare-2 is unexplained; selftest-fixture-2 outputs are missing | **Fixed:** `46` explains every attempt; `gates/selftest-compare-v2-fixture-2/` is added |
| 6 | INFO | JOBS.md present-tense "unchanged" statements are now false: :362, :649, :667, :831, :857 | **Repair, ruling R-6b:** hadoop-engineer makes each true with the smallest change, for example "unchanged apart from the 4F changes recorded in the J01 sections". This is documentation consistency, of the R-3b kind |
| — | — | Partial checks: line-level JOBS.md and the step-4 "no assertion weakened" | **Supplied:** after the repair, the orchestrator writes the full diffs to `gates/final-review-diffs/` for the re-review |

**Rulings R-6a and R-6b** are made under human order `28` ("Owner repairs within that scope are authorized"):
- R-6a touches IdentifierPublication.scala, which is on the closed list, and its spec.
- R-6b touches JOBS.md places, a documentation-consistency addition of the R-3b kind.

Neither is a scope change. Both require a fresh full check before the re-review.
