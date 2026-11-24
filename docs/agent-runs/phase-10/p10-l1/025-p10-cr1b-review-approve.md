# Record 025: P10-CR1b, code-reviewer delta verdict on inventory v2: APPROVE

Author: orchestrator, 2026-11-13. Read-only review (Read, Grep, Glob; no command run, no file
written). This is a reviewer approval of a candidate scope, not human acceptance.

## Scope

- Inventory v2: `target/p10l1-gates/CR1/inventory-v2.tsv`, 56 rows, SHA-256
  `35a458b46723244cb4415ac03b5019c78d0505f678d0e99f3e771bde1664f000`.
  - build-engineer: `build.sbt`.
  - service-engineer: 47 rows under `modules/services`.
  - test-engineer: 8 rows under `tests/integration/services`.
- Orchestrator check after the verdict: `sha256sum -c` reports all 56 digests match, so the reviewed
  snapshot is the frozen one.

## Verdict: APPROVE (no BLOCKER, MAJOR or MINOR finding)

| Item | Disposition | Reviewer evidence |
|---|---|---|
| F1 MAJOR | CLOSED | `JobStore.scala:97-107` terminal guard. `QueryHooks.none` is the default and is never passed by `startFromEnv` (`QueryApi.scala:136-140`). Tests at `RepairR1Spec.scala:32-111` |
| F2 MINOR | CLOSED | Per-principal index whose owner is checked against the auth-name pattern (`RecordStore.scala:122-149,210-212`). Cap applied after ownership (`EvidenceApi.scala:25-28`). Trait default documented (`SERVICES-LOCAL.md:298-303`) and tested both ways |
| F3 MINOR | CLOSED | `QueryRequest.scala:170-205,245`; validation runs before `submit` (`QueryApi.scala:114` < `:124`). Test `RepairR1Spec.scala:196-247` |
| F4 MINOR | CLOSED | `RepairR1Spec.scala:251-371` |
| F5 | CLOSED | `GraphApi.scala:157-166`; `SERVICES-LOCAL.md:355-359`; `RepairR1Spec.scala:375-399`, `GraphApiIT.scala:263-271` |
| I-2, I-3, I-4, I-9, I-10 | CLOSED (documented or implemented) | `SERVICES-LOCAL.md:304-307, 268-273, 248-252, 183-185`; `IdempotencyStore.scala:14`, `QueryService.scala:181,200` |
| I-5 | CLOSED with an unreachable residual | Re-arm at `QueryService.scala:84-102`; it cannot double-fire or spin |
| I-1, I-6, I-7, I-8, I-11 | carried to the Phase 12 handoff | as in record 022 |

test-engineer suites:
- The expectations are independent literals. The reviewer checked the 12 c-ranking IDs against P9
  gate I `answer.json:58-71`: they match exactly and in order.
- No token is persisted.
- Only constructor seams are used, and none is reachable over HTTP or from environment variables.
- The timing margins are adequate.
- There is no vacuous pass.

New INFO items, all carried and none blocking:
- **N-1** (test-engineer): the IT harness `SwitchableStore` (`Harness.scala:290-313`) does not
  forward `queriesCitingOwnedBy`. The independent evidence tests therefore use the unindexed
  default path, while the per-principal index is covered by the module suites.
- **N-2** (service-engineer): a record directory written with the v1 index layout has no evidence
  index under v2. This affects local `target/` data only.
- **N-3**: a record with a missing principal counts as an I/O failure toward the store breaker.
  It is unreachable in production.

The reviewer's stated gate: `services/test` and `sbt check` must be observed passing on inventory
v2. This is recorded in record 026.
