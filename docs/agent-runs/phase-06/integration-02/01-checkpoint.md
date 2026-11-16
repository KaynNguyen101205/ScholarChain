# Record 01: checkpoint and routing for the G4, graph and R4 order (orchestrator)

LIVE reads, 2026-11-14, before any edit under the record 00 order.

## Checkpoint

| Item | Observed |
|---|---|
| Launch root and Git root | `/home/namkhanh/ScholarChain-phase06-integration` |
| Branch | `phase-06-integration-local` |
| HEAD | `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4`, as expected. Single parent `4519e21`. This is the accepted G1 adapter and DBLP projection. |
| Index | empty |
| Worktree | Clean except the untracked `docs/agent-runs/phase-06/integration-01/commit.txt`. Its SHA-256 is `512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4`, matching the owner's pin. It is left untouched. |
| Active tasks | No sbt or java process. An apparent hit was only the pgrep command's own shell. |
| Prior start of this order | None. No integration-02 directory, no G4 source, no graph-run output. |
| Evidence location | `docs/agent-runs/phase-06/integration-02/` is new. integration-01 is committed in `b8d56b0` and is not modified. |

## Reused inputs (from integration-01 records 01, 04, 16, 18 and 30; verified there)

| Cohort | J11 resolution run (own, composite snapshot) | DBLP_EXTRACT run / snapshot | J09 export run / manifest SHA-256 |
|---|---|---|---|
| B2 | `run-5a72800000000000000000000000b2c0` / `2026-10-03__openalex-venue-year-2026-11-11`. Completion `b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640`. | `run-5ab20000000000000000000000000d01` / `2026-10-03` | `run-6e09000000000000000000000000b201` / `7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534` |
| 4e | `run-5a728000000000000000000000004ec0` / `2026-10-03__api-pilot-2026-11-02`. Completion `3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601`. | `run-4e000000000000000000000000000d01` / `2026-10-03` | `run-6e090000000000000000000000004e01` / `1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256` |

**J11 run directories:**
- B2: `~/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0`
- 4e: `~/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0`

**J09 export directories:**
- B2: `modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output`
- 4e: `modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output`

## Window check against the actual inputs (read-only `json.load` over the J09 part files)

| Cohort | works: count, min year, max year | J08 pairs (J09 `pairs`): count, min year, max year | Documented window | Result |
|---|---|---|---|---|
| B2 | 100, 1973, 2025 | 666, 1973, 2025 | 1973–2025 | Consistent |
| 4e | 10, **1973**, 2022 | 38, 1983, 2022 | 1983–2022 | No pair lies outside the window. At least one 1973 work exists, but no J08 pair is dated before 1983, so the window drops no pair. Reported here rather than substituted. The implementer must report which works fall outside the window and why. |

## Routing (sequential; one sbt process at a time in this worktree)

1. **spark-engineer, SP-G4-1:** G4 policy, Spark-local evidence representation, R4 verifier, fixture tests, focused gate. No real cohort run yet.
2. **test-engineer, TE-G4-1:** independent tests, including the A/B/U fixture and the R4 negative tests.
3. **code-reviewer, CR-G4-1:** read-only review of the implementation. Repairs go back to the owners.
4. **spark-engineer, SP-G4-2:** on frozen bytes, real graph runs and exhaustive R4 for B2 and 4e.
5. **test-engineer, TE-G4-2:** independent result checks of the materialized cohort outputs.
6. **Orchestrator:** final `sbt check`. Then a final review and the package.
