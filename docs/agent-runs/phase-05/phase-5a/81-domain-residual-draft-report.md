# Record 81: domain-engineer report 5A-DOM-4 (residual DRAFT comments in modules/core)

Stored by the orchestrator. Order `78`. Shared `modules/core` (core Scala 3, core212 Scala 2.12); comments only; no sbt.

| File | Line | Before → After | sha256 after (prefix, orchestrator-verified) |
|---|---|---|---|
| `BlockingPolicy.scala` | :201 | "(DRAFT policy, work order 5A-DOM-1)" → "(ACCEPTED by human order phase-5a/68)" | `2db6ec8c905f05a2` |
| `CandidateFeatures.scala` | :69 | same form (work-order mention dropped to stay ≤ 100 columns; the file headers :24-31 still cite 5A-DOM-1 and the accepted hash) | `ae34f1279439b020` |
| `MatchCandidates.scala` | :23-27 | "The DRAFT labels blocking-key-v2 and candidate-features-v2 (work order 5A-DOM-1, PC-35)" → "The labels blocking-key-v2 and candidate-features-v2 (ACCEPTED by human order phase-5a/68; work order 5A-DOM-1, PC-35)", paragraph rewrapped at 100 columns, line count unchanged | `ea71c15deb97607b` |

Owner checks: standalone `scalafmt 3.11.5 --check` on the three files passes; no edited line exceeds 100 columns; exact-string edits inside comments only. Orchestrator re-grep: `DRAFT` in `modules/core/src` → 0 occurrences.
