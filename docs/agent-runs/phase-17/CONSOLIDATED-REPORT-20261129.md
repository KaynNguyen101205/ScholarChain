# Phase 17 (course numbering): consolidated report, written 2026-11-29

**Not a historical record.** Written on 2026-11-29 from the evidence that exists in this tree. It is not a work order, a review, a human gate or a commit record of the time, and it approves nothing. The earlier index of this phase is [INDEX.md](INDEX.md); the hashes of its sources are in [SOURCES.sha256](SOURCES.sha256). Phases 15 to 17 were not run as separate agent phases: their work was done together with phase 14 and the final batch, so this folder holds present-day indexes, and this file adds the report fields.

```text
STATUS: PARTIAL
OWNER: not an agent run; assembled by the orchestrator from existing evidence
WORK ORDER: none (retrospective)
FILES CREATED: this file
FILES MODIFIED: none
COMMANDS RUN: none in this report; the commands behind each cited result are in the cited run folders
TEST RESULTS: repository gate `sbt clean check` (observed passing on the merged tree on 2026-11-29), `scripts/tests`, guard fixtures, `validate-agent-files.sh`
VALIDATION RESULTS: the required documents are listed against what exists in INDEX.md; commands in README were not all replayed
ASSUMPTIONS: the course numbering of phases 15 to 17 is taken from the course project README as quoted in INDEX.md
RISKS: the history facts of the V1 autograder (G02, G03, E03, P01) stay open and are explained in `D03-G02-E03-RECONCILIATION.md`; videos are rebuilt from run logs with the owner's voice, links pending
MANUAL ACTION REQUIRED: the owner decides what to submit; items marked missing in INDEX.md stay missing
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: see "Missing" in INDEX.md
NEXT GATE: owner review and submission
```

## Evidence this report points to

- [INDEX.md](INDEX.md) required documents against what exists and the final gate
- `reports/final-report.md` and `docs/submission-checklist.md`
- [../D03-G02-E03-RECONCILIATION.md](../D03-G02-E03-RECONCILIATION.md)
- `docs/evidence/run29-c10k-full-ohio/` and `docs/evidence/run30-c50k-full-ohio/` (full 10K and 50K runs, PIPELINE OK), `docs/evidence/run32-c10k-chain-ohio/` and `docs/evidence/run33-c10k-yarn-ohio/` (10K chain mode on EMR, the second with the Hadoop stages as YARN applications on one node, both PROVEN), `docs/evidence/run25-full-small-ohio/`, `docs/incidents/ohio-run-failures-2026-11.md`
