# Repair loops and ratification: where the records are (index written 2026-11-29)

This index adds no decision and no result. Every path below is an existing file of this tree, opened on 2026-11-29. It exists so that a reader can find, in one place, the records that show the repair loop required by the project rules and the human ratification records.

## 1. A repair handled as the rules require (phase 13, 2026-11-14)

The chain is a series of work orders, each stored as a numbered record in [phase-13/p13-01](phase-13/p13-01/):

| Step | Record | What it shows |
|---|---|---|
| Blocked agent returns `BLOCKED-ON` with evidence and owner, routed by the orchestrator | [008-wo-p13-i1r1-repair-and-runs-round2.md](phase-13/p13-01/008-wo-p13-i1r1-repair-and-runs-round2.md) §1 | `infra-engineer` report: `STATUS: BLOCKED-ON test-engineer (V-AP-42, V-OG-36 expectations), via the orchestrator`; 2 failing cases of 324, with the next gate named |
| Independent test run after the repair | [009-wo-p13-t1r1-report.md](phase-13/p13-01/009-wo-p13-t1r1-report.md) | `test-engineer` report, `STATUS: COMPLETE`, 3 new failing tests left in place, owner of the defects `infra-engineer` |
| Review finds defects | [010-review-p13-cr1-request-changes.md](phase-13/p13-01/010-review-p13-cr1-request-changes.md) | `code-reviewer` (read-only) `REQUEST_CHANGES`; the orchestrator re-hashed the reviewed bytes |
| Repair by the owner agent, then re-test | [011](phase-13/p13-01/011-wo-p13-i1r3-repair-check-full-and-smoke5.md), [012](phase-13/p13-01/012-wo-p13-t1r2-report.md) | repairs I1R2 and I1R3 with before and after hashes; `test-engineer` re-run, 5 failures left as production defects |
| Further rounds | [013](phase-13/p13-01/013-wo-p13-i1r4-repair-and-candidate-v2.md) to [022](phase-13/p13-01/022-wo-p13-t1r4-report-and-candidate-v4.md) | repair, review `REQUEST_CHANGES` (014, 019), repair (016, 020), human decision on a blob-hash exception (017) |
| Validated | [023-review-p13-cr4-approve.md](phase-13/p13-01/023-review-p13-cr4-approve.md) | `code-reviewer` `APPROVE`, no blocking findings; the orchestrator ran `sha256sum -c` on the 60-file manifest and all passed |

About the "fresh context": by the topology in `docs/agents.md`, each subagent receives only its role file, the project memory, its work order and the reports pasted into that work order, so each work order above (repair, test re-run, review) ran in a new subagent context. The records name the work orders and their authors; they do not contain a separate sentence saying "fresh context" for each one, so this statement rests on the topology rule, not on a per-record quote.

A second, earlier loop is in [phase-01](phase-01/): the initial agent report, the repair reports (`repair-01-report.md`, `repair-02-and-review.md`, `repair-03-complete.diff`) and the human gate after them.

## 2. Human ratification of the constitutional files

- [phase-01/human-gate.md](phase-01/human-gate.md): "Decision: RATIFIED for the reviewed Phase 1 control-plane snapshot", recorded 2026-10-31T19:23:01Z, with the snapshot manifest; [phase-01/repair-03-human-gate.md](phase-01/repair-03-human-gate.md) records the gate of the last repair.
- [phase-12/emr-b2-hcl-01/RATIFICATION-APPLICATION.json](phase-12/emr-b2-hcl-01/RATIFICATION-APPLICATION.json): `RATIFIED_AND_APPLIED_UNSTAGED`, authorizing actor "human project owner, current user message", patch sha `879045a9…`, 2026-11-17, with the controlled files and their before and after hashes.
- Changes to the constitutional files after those dates (for example the fresh-session sentence in `docs/agents.md`) are in `controlled-files.patch` and take effect only when the owner applies it; they carry no ratification record of their own.

## 3. Limits

- The phase-13 chain is about the automation scripts of phase 13, not about the Hadoop or Spark code.
- This index does not make the records of other phases consistent with `git`; see [D03-G02-E03-RECONCILIATION.md](D03-G02-E03-RECONCILIATION.md) for the commit-hash gaps that remain.
