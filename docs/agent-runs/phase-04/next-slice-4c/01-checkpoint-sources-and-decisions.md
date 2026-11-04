# Next slice: checkpoint, sources and Phase 4A decisions (orchestrator, read-only)

## Checkpoint

| Check | Observed |
|---|---|
| Branch, HEAD, parent | `main`, `71ed4a334e8d386999d414698f4511f8c654d25f`, `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` |
| `git status -sb` | `## main...origin/main`. The local ref only; not fetched |
| Staged, tracked changes, untracked | 0, 0, 0 before this directory |
| Stray `.pyc` | Absent, as the human reported. `tests/contracts/tools/` holds the two tracked `.py` files |

No sbt command, test, job, cache read or network access was used.

## Sources read

- `CLAUDE.md`, `docs/agents.md`.
- The assignment at `~/cs441-reference/course-project`, HEAD `a139f4a5bbd1a4b434bc017454526fd2482836a4`, clean:
  - `README.md:1107-1199`, the Phase 4 work order and gate;
  - `README.md:2192-2245`, "Detailed Hadoop requirements" and the recommended J01-J09 chain.

  This is the authoritative job plan. `docs/agents.md` transcribes its ownership matrix.
- The Phase 4A plan. It exists **only in this session's transcript**, not in the repository: the Phase 4A order said "do not create or modify files". The transcript is `~/.claude/projects/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf.jsonl`, line 258, an orchestrator message at 2026-11-02T21:28:14Z, sections 3.3, 5 and 6. The order itself is at line 12. The plan is orchestrator output, not a human ruling.
- Accepted records:
  - `phase-4b1/00-work-order.txt` (rulings D2 and D3), `phase-4b1/24-human-gate.md`, `phase-4b1/handoff/05-outstanding-decisions.md`;
  - `phase-4b2/00-work-order.txt` (P1 and R1-R4), `phase-4b2/19-acceptance-package.md`, `phase-4b2/21-human-gate.md`;
  - `modules/hadoop/JOBS.md`.
- Core contracts: `SourceRecords.scala`, `GraphRecords.scala`, `Values.scala`, `StableIds.scala`, `OpenAlexAuthorId.scala`, `Wire.scala`, `ConfigComponents.scala`.
- Tracked data files only: `datasets/dataset-manifest.yaml`, `datasets/schemas/openalex.md`, `datasets/samples/**` metadata, `datasets/acquisition-orders/dblp-2026-10-03.yaml`, `datasets/sampling-policy/dblp-prefix-sample-v{1,2}.json`.

## D1 and D4

| | D1 | D4 |
|---|---|---|
| Question, Phase 4A §3.3, translated | Where do the blocking and feature code live? | Confirm the `Component.Hadoop` configuration sections and the new keys |
| Phase 4A recommendation | Three tiers: `entity-resolution-engineer` specifies the policy, `domain-engineer` writes pure functions in core, and `hadoop-engineer` writes the distributed execution. This needs a constitutional diff | Extend the sections in stage 4C. `ConfigComponents.scala:51-53` calls the sets "A PROPOSAL of the domain owner", to be confirmed by each owning agent and the human |
| What it gates, per Phase 4A | Stage 4E: J05 and J06 | Contract item C7, the blocking and team-size bounds Hadoop cannot read today. In the stage table, all of stage 4C |
| Repository references | `phase-4b1/handoff/05-outstanding-decisions.md:19` ("D1 (blocking and feature ownership)"); `phase-4b2/19-acceptance-package.md:162` | The same two lines ("D4 (Hadoop configuration sections)") |
| Status | **Undecided.** No human order rules on it. The 4B1 order ruled only D2 and D3 | **Undecided.** No human order rules on it |
| Current code | `docs/agents.md:18` gives "blocking keys, match features" to `entity-resolution-engineer`. The assignment gives Phase 4 steps 4 and 5 to `hadoop-engineer` | `Component.Hadoop` interprets `application`, `storage.rawBucket` and `storage.curatedBucket` only |

**Correction for the record.** `19-acceptance-package.md:162` says "J02 to J06 depend on D1 and D4 from Phase 4A". The Phase 4A plan is narrower:
- D1 gates J05 and J06.
- D4 gates C7, which only J05 and J06 need.
- J02 depends on contracts C2, C3 and C4, not on D1. It depends on D4 only through the plan's stage ordering, which placed all of stage 4C behind D4.

The 4B2 record is left unchanged. This file states the difference.

The other Phase 4A decisions:
- D2 and D3 were ruled in the 4B1 order.
- The 4B2 order's R1 ("Accept inproceedings only") narrowed D6 for 4B2.
- D5 (a raw DBLP sample for G1) is undecided; see `05`.
