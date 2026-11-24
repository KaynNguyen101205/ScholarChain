# Record 007: CR-0 code-reviewer report on records 000-006 (stored by the orchestrator)

Reviewer: code-reviewer (Read/Grep/Glob only). Stored verbatim in substance by the orchestrator,
2026-11-13; the reviewer wrote no file. Scope: records 000-006 and `logs/006-baseline-check.log` at
baseline `234cc8c`. LOCAL PREPARATION REVIEW; it cannot establish any Phase 11 verdict.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: CR-0, read-only adversarial review of P11-P1 local preparation records 000-006 plus logs/006-baseline-check.log in /home/namkhanh/ScholarChain-phase11-tests (baseline 234cc8ccafaa29a6a35791bcc91c0465b687d8df, branch phase-11-adversarial-local). This is a LOCAL PREPARATION REVIEW. It cannot establish any Phase 11 verdict.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: none run; supplied baseline output cross-checked against the stored log
VALIDATION RESULTS: below
ASSUMPTIONS: orchestrator-supplied git observations accepted as supplied, except where checked directly
RISKS: see findings
MANUAL ACTION REQUIRED: none; fixing the minor findings is optional before dispatching test-engineer
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: human launches the worktree session (record 005 §2), then test-engineer slice P1, then a fresh code-reviewer pass over the tests/** diff
VERDICT: APPROVE (scope: the seven records and one log, at baseline 234cc8c; no test source reviewed because none exists yet)
```

## Validation summary

- Record 003 values recomputed independently from README:66-102 and 1249-1349: G1 (all metrics,
  edges, components, paths, articulation point C, bridge edge C–D, betweenness C=2, coreness
  2/2/2/1/0, mention-level 4 works/8 mentions/5 pairs/4 teams/1 solo), G2, G3, G4 and CL-1..CL-4
  all correct. AS-1..AS-8 stated as unconfirmed with named definers. No value in 002 or 003 is
  presented as observed. Record 006 counts, `EXIT=0` and `Total time: 534 s` match log lines
  41417-41427; 0 `FAILED ***`, `CANCELED`, `IGNORED` or `(pending)` markers.
- 21 README citations and 15 repository citations checked: accurate except F-3 and F-5.
- Branch SHAs in record 004 match `.git/refs/heads`; no fabricated SHA, path or command.
- Every path in record 005 §5 is under `tests/**` (guard `owns()` line 97); `tests/target/**` is
  gitignored; no planned test needs a build change. Guard anchoring claim (lines 67-75, and
  313-315 for outside-project subagent writes) accurate. Baseline rationale follows order §2.
  No instruction triggers AWS, network, spending, data acquisition or a guard bypass.

## Findings (no critical or major)

| ID | Sev | Location | Finding | Fix proposed |
|---|---|---|---|---|
| F-1 | minor | 002 B19, B10 (record part), D01; 005 §5 item 3 | Planned rule checks duplicate existing coverage: `RuleContractSpec.scala:545-572` (C>T, M>T, W<C, componentSize 0), `ValidationSpec.scala:1365` (VERIFIED with empty evidence), `RuleContractSpec.scala:82-169` (edge order and window) | Mark EXISTING; redirect P1 to deltas |
| F-2 | minor | 002 D01 vs 003 §7 | CL-4 (dangling evidence ID) conflated with the empty-evidence rule; no record-level check can detect a dangling ID (`RuntimeRecords.scala:492-502`; `AnswerResponse` holds a bundleId) | Keep CL-4 under D02/D08, BLOCKED D-P9 |
| F-3 | minor | 002 A02 (W-1) | `DblpGzipAdversarialSpec:168` asserts `outcome != Succeeded`; only the other two cases of that test and the whole `:209` test assert nothing | Restate W-1 |
| F-4 | minor | 002 A07; 005 §5 | `ResearcherMetrics.validate` accepts M_A=3 (NC-G1-2), A_r≠T/P and any W≥C, so "values accepted" also passes for wrong values; INV:6 citation overstates | Remove INV:6 from A07 |
| F-5 | minor | 002 C03 | README:666-667 cited for provenance; correct line is 668 | Fix citation |
| F-6 | minor | 005 §5 P11-F05 | `g1-expected.independent.json` not loaded by any test, so it can drift | Require P11-A07 to load and validate it |
| F-7 | minor | 005 §5 P11-A04 | No positive control: "distinct keys" passes if key derivation returns garbage | Byte-identical and NFC-equivalent NFD names must give equal keys |
| F-8 | minor | 005 §5 gate | `sbt fmt` = `scalafmtAll;scalafmtSbt` (build.sbt:344) can rewrite non-owned files | Scope formatting or revert non-owned changes through the owner |
| F-9 | minor | 002 A09, B09 | P11:3 is DOI records (README:1680); A09/B09 concern duplicate DBLP keys/works | Fix category citation |

Notes, not defects: record 002 omitted the baseline Spark consumer `GraphExportReader` (97
sparkAnalytics tests; not graph analytics, so INV:6 stays blocked). Record 006 UTC times versus the
log's local times are consistent with UTC-6.

Disposition: all nine findings are applied by the orchestrator in record 008.
