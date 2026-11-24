# Record 01: checkpoint, bindings and routing (orchestrator)

Observed 2026-11-14 in the session launched in this worktree. All checks are LIVE reads.

## Checkpoint

| Item | Observed |
|---|---|
| Launch root / cwd | `/home/namkhanh/ScholarChain-phase06-integration` |
| Git root | `/home/namkhanh/ScholarChain-phase06-integration` (linked worktree) |
| Branch | `phase-06-integration-local` |
| HEAD | `4519e2103c04c09c2bab0478020fadfc0e095679`. This is the expected baseline: a merge of `230422145a660b03444128554724a0e8b9c8239e` (Phase 5) and `49a5297f29abff9141c274c8c4ea14fe6b08b320` (Phase 6 SP-7). |
| Index / worktree | Clean. Only ignored build output was present: `.variants/`, `project/project/`, `project/target/`, and the `modules/*/target/` directories. |
| In-progress operations | No merge, rebase, cherry-pick or revert. |
| Active tasks | None in this worktree. A `storage/testOnly` sbt process belongs to another worktree's session and is not touched. |
| Prior start of this work | None found. No G1 source and no J09 output for this order existed. |

## Co-compilation evidence preserved

- **Source:** the session scratchpad log of the baseline co-compilation, run before this order.
- **Command:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 projects checkJdk checkScalaBoundary "sparkAnalytics/compile" "sparkAnalytics/Test/compile"`, exit 0.
- **Preserved as:** `logs/00-cocompile-4519e21.log`. The copy is byte-identical to the original.
- **SHA-256:** `675df45494a6d10f71fc527de363520fa11307114761b94de54639cbd99d8503`.
- The build was not repeated.

## J11 bindings read from the completions

Read with `json.load` from each `resolution-run-completion.json`. Filenames were not trusted.

| Cohort | J11 run (`runId`) | J11 snapshot (composite) | Completion SHA-256 | DBLP_EXTRACT upstream | Extraction snapshot | DBLP policy | DBLP runDir |
|---|---|---|---|---|---|---|---|
| B2 | `run-5a72800000000000000000000000b2c0` | `2026-10-03__openalex-venue-year-2026-11-11` | `b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640` | `run-5ab20000000000000000000000000d01` | `2026-10-03` | `dblp-slice-v2` | `~/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/dblp/runs/snapshot=2026-10-03/run=run-5ab20000000000000000000000000d01` |
| 4e | `run-5a728000000000000000000000004ec0` | `2026-10-03__api-pilot-2026-11-02` | `3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601` | `run-4e000000000000000000000000000d01` | `2026-10-03` | `dblp-slice-v1` | `~/ScholarChain/docs/agent-runs/phase-04/phase-4e/raw/demo/dblp/runs/snapshot=2026-10-03/run=run-4e000000000000000000000000000d01` |

- **Both completions:** `policySha256` is `sha256:d537eacd…fe53`, the accepted policy, and `evidenceClass` is `REAL_SAMPLE_DERIVED`.
- **B2 artifact records:** AUTHORSHIPS 20475, COUNTS 1, DERIVED_DECISIONS 336, MEMBERSHIP 20475, RESEARCHERS 113, REVIEW_ITEMS 3.
- **4e artifact records:** AUTHORSHIPS 44, COUNTS 1, DERIVED_DECISIONS 24, MEMBERSHIP 44, RESEARCHERS 12, REVIEW_ITEMS 0.
- **Observation:** the `~/ScholarChain/modules/hadoop/target/5a/export-768*` directories hold only `match-decisions`. They are not J09 graph exports.

## Routing (sequential, one sbt at a time in this worktree)

1. **hadoop-engineer:** the J09 order, record 02. Outputs go only under `modules/hadoop/target/phase06-int/`.
2. **spark-engineer:** the G1 order, record 03 or later. It edits `modules/spark/**` only. Outputs go under `modules/spark/target/phase06-int/`.
3. **test-engineer:** independent G1 tests under `tests/adversarial/spark/**`.
4. **code-reviewer:** read-only review of the delta.
