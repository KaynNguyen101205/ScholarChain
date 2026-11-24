# Record 014 — WO-P14-D2 (deploy-engineer) returned report, archived by the orchestrator

## Summary

- **Agent status:** COMPLETE. The work was documentation only.
- **Files:** 1 created (`p7-binding-tool-delta.md`) and 4 rewritten. All are in `reports/deployments/phase-14/`.
- **Commands the agent reports:** read-only Git forms C11-C18 (C13 exited 128 on an ambiguous argument), plus C19, which appears only in the hand-off.
- **Not run:** scripts, sbt, java, AWS and tests.
- **Not recorded:** no approval and no decision.
- **Pinned comparison:** still pinned to `1581466`. Verdicts R1-R12 are unchanged. R13 keeps its verdict with reframed text.

## Orchestrator-observed outputs

| File | Lines | SHA-256 |
|---|---|---|
| `deployment-record-template.md` | 235 | `0cfd99b86944d04759a24991b817a2fe374b9bcf4008bd894ba96d32e42d4e6a` |
| `local-rehearsal.md` | 216 | `66c0b360186c013f76ff94667a55020aaaa031ca26449562d954299607f266b2` |
| `p7-binding-tool-delta.md` (new) | 131 | `17793d29578321a4611a139aee516863c2c2b2311931c54342c4ab89ba3622c2` |
| `phase-14-local-report.md` | 198 | `82964fd3582e16a1caa0fcb540f07714549b2e34ac90c3036ba813973064c92a` |
| `vector-binding-publication-design.md` | 185 | `30a28f6ac07ac9b6ace6d7ef31100b19ef777dccb0bf103cd219a9db35631b09` |

Working-tree state:
- `git status --porcelain=v1` shows `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`.
- `scripts/` holds only `.gitkeep`.

## What the agent reports

- **Lock findings.** These are code-level only, over fake ports, with AWS not run.
  - A partial acquisition rolls back only locks that were newly acquired or uncertain. A rollback can end `RetainedUncertain`.
  - `HeldOnEntry`, `Adopted` and `AdoptionUncertain` are never rolled back.
  - Release is permitted only in PUBLISHED or ABANDONED. Its per-resource outcomes include `Refused` and `Failed`, and there is no lease or expiry.
  - Neither a leak nor a guaranteed release is inferred.
  - Later handling is UNVERIFIED: the code points to "record 001 §4.6", which is not in the pack.
- **Pre-lock refusals.** `LedgerUnavailable` is listed only for the ledger create or read (L911-918), and the VALIDATING `checkRecorded` refusal is added (L950-951). The post-lock `LedgerUnavailable` (L866-867) is noted.
- **Route reframing.** The open question is whether publication, read-back and `execute` can be reached through an existing approved script under an existing route.
  - A constitutional change is CONDITIONAL.
  - The text says current restrictions are not to be bypassed.
  - Rule 7 is labeled.
  - Option (b) now includes human approval (DP-20).
- **Delta note.** It is written against `5a410da`. It distinguishes "P7 tool available" from "P13 packaging integrated and reviewed", which remains PENDING.
- **Dependencies.**
  - The DP-08 and DP-12 rows now cite `5a410da` and record 061 §1.
  - The P13 rows read "last observed (record 005 §5); not re-observed; present status PENDING".
- **DP-13 brief.** It adds the exact row quote, the decision needed, four alternatives, the consequence, and the decision owner (the human, recorded by factory-engineer). It does not request a decision.

## Orchestrator fact check: P8 paths

The agent's C12 output is the **commit diff** of `3fba7b0`, which touches `modules/storage/src/main/scala/scholarchain/storage/embedding/*`. A read-only `git ls-tree` of the **tree** at `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` also contains `modules/rag/src/main/scala/scholarchain/rag/embedding/*` (`ChunkV1`, `FakeEmbedder`, `FixtureV1`, …), last changed in `33ca7b0` ("feat(embedding): add verified local embedding preparation"). Both observations are true.

The DP-13 brief at report L78-79 presents the `modules/rag` paths as relayed from record 013 and the `modules/storage` commit paths as observed. That framing is accurate. This fact goes to T1 and CR for checking.

## Next

Two checks run in parallel on the hashes above:
- WO-P14-T2, focused verification by test-engineer;
- WO-P14-CR4, read-only review by code-reviewer.
