# F6 repair: hadoop-engineer report and orchestrator validation

## hadoop-engineer report (agent `aa17aff693fafa7d1`, work order `05`), condensed

**Status:** COMPLETE.
- Scope was `modules/hadoop/**` only. No core, Spark, build, dependency or `tests/**` change.
- The four exposing F6 cases pass, unchanged.

**Files.**

| Change | File |
|---|---|
| Created | `modules/hadoop/src/test/scala/scholarchain/hadoop/PostCommitWithdrawalSpec.scala`, 6 tests |
| Modified | `PipelineDriver.scala`, `PublicationGate.scala` |
| Modified | `LocalPipelineRunner.scala`, test tree: one print line `run.completion=` |
| Modified | `modules/hadoop/JOBS.md` |

**New sequence** (D = `PipelineDriver.scala`, G = `PublicationGate.scala`):
1. Stage (D:851), then a final joined sample (D:854-855). EXT-1 is unchanged.
2. Commit (D:877).
3. Post-commit `openPairs` (D:881).
4. `execute` (D:1097) wraps `executeGuarded` (D:1113). Non-fatal exceptions become FAILED (D:1129), and the watchdog `finally` is guarded (D:1125).
5. The success-outcome write in `succeed` (D:1157) is caught, and a failure becomes FAILED.
6. Every failure goes through `settle` (D:1183), which calls `withdraw` (D:1195) and then a non-throwing `writeFailureOutcome` (D:1043).
7. `withdraw` revokes by renaming to `_run-completion.json.revoked`. It never replaces an existing name. It reports REVOKED only if `run-completion.json` is gone **and** a fresh `openPairs` refuses (D:1206). Otherwise it reports REVOCATION_FAILED.
8. `writeAtomically` (G:129) now refuses an existing target before it creates its temporary file (G:132).

**Names.**
- `runCompletion` states: NOT_STAGED, STAGED_NOT_COMMITTED, COMMITTED, REVOKED, REVOCATION_FAILED.
- `PipelineResult.pairsPublished` now means that the commit is in place and was not shown to be withdrawn. It is therefore `true` under REVOCATION_FAILED, which agrees with the gate.
- Exit codes are unchanged: FAILED 3, BOUND_EXCEEDED 4.

**Documentation (`JOBS.md`).**
- New sections: "Settling a failure after the commit" and "Final-state guarantee".
- The concurrent-reader window between commit and settle is stated. It is a bounded number of local file operations, not a time bound, with no lock, and no isolation is claimed.
- A crash, SIGKILL or power loss after the commit leaves the run committed.
- REVOCATION_FAILED stays acceptable until a human acts.

## Gates (verified by the orchestrator; copies in `gates/f2`, `gates/f3`, `raw/f2`, `raw/f3`, each `cmp`-verified)

| Gate | Command | Exit | Totals | Hash |
|---|---|---|---|---|
| `f2-focused` | `hadoop/testOnly` on 10 suites: PostCommitWithdrawalSpec, DblpPostCommitFailureAdversarialSpec, DblpFinalizationBreachAdversarialSpec, DblpManifestSchemaAdversarialSpec, FinalizationProtocolSpec, CompletionSchemaSpec, PublicationGateSpec, LocalRunSupervisorSpec, PipelineBoundsSpec, HadoopTestWiringSpec | `exit=0` | 108 succeeded, 0 failed; 0 warn or error lines | Pre = post. Paths 196, pin differences 2 (the expected pair). Snapshot `8aa2d2053666185a14d75b2c6816f1770a87d233b84bd8d4726b0df2c7340f02` |
| `f3-check` | `offline-sbt.sh check`, Java 17 | `exit=0` | contractTests 541, core 1052, core212 1052, hadoop 572, sparkAnalytics 5; others 0; all Passed; 0 warn or error lines | Pre = post. The same snapshot `8aa2d205...0f02`, equal byte for byte to the f2 post |

- **Development runs, not cited:** dev-1 (15 passed) and dev-hadoop-test (572 passed). Logs are in `raw/f2/`.
- **Marker:** markTestRun refreshed `.claude/.last-test-run` at 2026-11-03T19:54:29Z, as part of `f3-check`. No hand edit.
- **Changes since `f1-expose`:**
  - Modified: `PipelineDriver.scala`, `PublicationGate.scala`, `LocalPipelineRunner.scala`, `JOBS.md`.
  - Added: `PostCommitWithdrawalSpec.scala`.
- **Live tree:** after the gate, `sha256sum -c` on the f3 post snapshot reported all files OK.
- **Repository root and `/tmp/hadoop`:** identical before and after each gate. `/tmp/hadoop` has 139 entries.
- **Superseded gates:** none.

## Cited sample runs `final-runs-4` (orchestrator)

**How the runs were made.**
- Script `raw/final-runs-4.sh`, a fresh directory `modules/hadoop/target/final-runs-4`. The script refuses an existing directory.
- Hash-bracketed through `modules/hadoop/target/gate-hashes-orch`.
- The class path was exported with the offline wrapper.
- Each run: `timeout 600 unshare --map-current-user --net`, Java 17, `LocalPipelineRunner`, base commit `fcdd3cfd...`.
- The run made after the last source change.

**Hashes.** Pre exit 0 and post exit 0. Post identical, with snapshot `8aa2d205...0f02`, equal byte for byte to the f3-check post. Diff 0 bytes; pin differences 2.

| | Real (REAL_RESERIALIZED, 2026-10-03) | Fixture (SYNTHETIC) |
|---|---|---|
| Exit file | `real exit=0` | `fixture exit=0` |
| Outcome | SUCCEEDED, exit 0, `pairs.published=true` | SUCCEEDED, exit 0, `pairs.published=true` |
| `run.completion` / `run-outcome.json` `runCompletion` | COMMITTED | COMMITTED |
| Works, DOI | 10, 5 | 4, — |
| Mentions, teams, maximum team | 25, 10, 7 | 8, 4, 3 |
| `emittedPairs` = `pairBudget` | 38 = 38 | 5 = 5 |
| Rejects | 0 | 2, `UNSUPPORTED_RECORD_TYPE` |
| Listed files verified, by size and SHA-256 through the job and run completion chain (`raw/final-runs-4-verify.txt`) | 18 of 18 | 16 of 16 |
| `_run-completion.json.revoked` present | No | No |
| stderr | 0 bytes | 0 bytes |

- All values match the expected values recorded since 4B2.
- The output keys differ from final-runs-3 only by the new `run.completion=` line.
- The repository root and the `/tmp/hadoop` listing (139 lines) were byte-identical before and after.
- The archive copy `raw/final-runs-4/` holds 67 files, the same convention as final-runs-3: Hadoop `.crc` sidecars are omitted. It was `cmp`-verified.
