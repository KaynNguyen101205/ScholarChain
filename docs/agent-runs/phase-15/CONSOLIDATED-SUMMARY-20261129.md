# Phase 15 (course numbering): consolidated summary, written 2026-11-29

**Not a historical record.** Written on 2026-11-29 from the evidence that exists in this tree. It is not a work order, a review, a human gate or a commit record of the time, and it approves nothing. The earlier index of this phase is [INDEX.md](INDEX.md); the hashes of its sources are in [SOURCES.sha256](SOURCES.sha256). Phases 15 to 17 were not run as separate agent phases: their work was done together with phase 14 and the final batch, so this folder holds present-day indexes, and this file adds this summary.

| Item | Content |
|---|---|
| Completeness | PARTIAL (work done in part; see the missing list in INDEX.md) |
| Who assembled it | not an agent run; assembled by the orchestrator from existing evidence |
| Work order | none (retrospective) |
| Files created | this file |
| Files modified | none |
| Commands run | none in this report; the commands behind each cited result are in the cited run folders |
| Tests | the experiment package is not a test suite; script tests (`scripts/tests`) and the benchmark run in the repository gate |
| What was measured | Experiments A (baseline) and B (burst on a fixed single node) have measurements; C (embedding backlog), D (query load), E and F are marked not run in INDEX.md; no scale-out or scale-in and no CloudWatch elasticity data exist |
| Assumptions | the course numbering of phases 15 to 17 is taken from the course project README as quoted in INDEX.md |
| Open limits | one EMR node only; the course's elasticity measurements (items 19 and 20 of the demo) are not done |
| Owner decision | the owner decides what to submit; items marked missing in INDEX.md stay missing |
| Blocked on | none |
| Missing evidence | see "Missing" in INDEX.md |
| Next step | owner review and submission |


## Evidence this report points to

- [INDEX.md](INDEX.md) experiments A to F with what exists and what is missing
- `docs/evidence/run29-c10k-full-ohio/` and `docs/evidence/run30-c50k-full-ohio/` (full 10K and 50K runs, PIPELINE OK), `docs/evidence/run32-c10k-chain-ohio/` and `docs/evidence/run33-c10k-yarn-ohio/` (10K chain mode on EMR, the second with the Hadoop stages as YARN applications on one node, both PROVEN), `docs/evidence/run25-full-small-ohio/`, `docs/incidents/ohio-run-failures-2026-11.md`
- `experiments/RESULTS-ohio-single-node.md`
