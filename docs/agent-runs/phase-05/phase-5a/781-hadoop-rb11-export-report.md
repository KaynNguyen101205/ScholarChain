# Record 781: hadoop-engineer 5A-HE-RB11 (order 773): COMPLETE. The R-B11 README-layout export runs locally

Stored by the orchestrator. The report is condensed here. No S3, AWS or network was used, and nothing was committed.

## Files

| File | SHA-256 |
|---|---|
| `modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionExport.scala` (new) | `f0cfebb0…962a` |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalDecisionExportRunner.scala` (new; the entry point, on the Test classpath like the other local runners) | `c285950a…7da4` |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/DecisionExportSpec.scala` (new, 14 tests) | `336d1a97…edf` |
| `modules/hadoop/JOBS.md` (modified) | `8af04475…bd8e2` |

J10, its outputs and its accepted sets are unchanged.

## Contract

- **Input.** One committed J10 run, opened only through `DecisionRunGate.openDecisionRun`: Dc, the outcome rule, and every listed file checked by hash.
- **Output.** `<exportRoot>/match-decisions/policy=<Dc decisionPolicyVersion>/run_id=<Dc runId>/` holds:
  - the `part-r-NNNNN` files, byte-identical to the source;
  - `_decision-export-completion.json` (`decision-export-completion-v1`, Hadoop-local). It records:
    - the source run and its Dc SHA-256;
    - the evidence class;
    - the threshold-set versions;
    - each file's path, bytes, SHA-256 and records;
    - counts by outcome, by kind, and by kind and outcome;
    - `baseCommit`.

    It holds no time and no export-root path, so it is deterministic.
- **Publication.**
  - The export is staged first.
  - Each file is written with CREATE_NEW, then read back and hashed.
  - The source is re-opened through the gate.
  - The staging directory is published with an atomic rename, then verified.
  - It never overwrites. Residual: a concurrently created **empty** target directory could be replaced by the rename, which is documented.
- **Refusals and failures.** 19 REFUSED codes (exit 2, nothing written) and 6 FAILED codes (exit 3). Rejects are 0 by construction.
- **Runner flags:** `--decision-run-dir`, `--decision-run-id`, `--decision-snapshot`, `--export-root` (must be under `modules/hadoop/target`) and `--base-commit`.

## Exercised on the two real runs (entry point `hadoop/Test/runMain scholarchain.hadoop.LocalDecisionExportRunner`)

Export root: `modules/hadoop/target/5a/export-768/match-decisions/policy=match-scoring-v1/`

| | b2 `run=run-5a72800000000000000000000000b2a0` | 4e `run=run-5a728000000000000000000000004ea0` |
|---|---|---|
| Result | SUCCEEDED, exit 0 | SUCCEEDED, exit 0 |
| Evidence class | REAL_SAMPLE_DERIVED | REAL_SAMPLE_DERIVED |
| Records (= Dc) | 2,347 (1,192 + 1,155) | 24 (11 + 13) |
| A / R / U / C (= record 735) | 392 / 1,353 / 582 / 20 | 19 / 0 / 4 / 1 |
| MENTION_MENTION / WORK_WORK | 2,207 / 140 | 19 / 5 |
| part-r-00000 | `9ca0c00e…` (equal to the source and Dc) | `48375f18…` (equal) |
| part-r-00001 | `4a5b4e6c…` (equal) | `0b4623c1…` (equal) |
| Manifest | `fab602cf…7aa2` | `c9a33408…e3da` |

**Owner checks:**
- `cmp` shows every exported part byte-identical to its source.
- Independent `grep` recounts equal the runner's counts.
- No staging directory remains.
- Re-exporting 4e gives REFUSED `EXPORT_TARGET_EXISTS` (exit 2).
- A replay into `export-768-replay` is byte-identical under `diff -r`.

**Orchestrator re-check:**
- `sha256sum` and line counts of all six exported files reproduce the values above.
- Both manifests give evidence class REAL_SAMPLE_DERIVED, record counts 2,347 and 24, and source completion hashes equal to the Dc pins.

## Gates

- `hadoop/test`: exit 0, 2,357 succeeded, 0 failed, 2 canceled. The canceled ones are existing permission-dependent tests. Both hadoop scalafmt checks passed.
- The repository `sbt check` failed at scalafmt on domain-engineer's in-progress core files (order 778), not on this work. The orchestrator reruns `check` after all workstreams land.

## Risks (owner)

- The empty-directory rename residual.
- `sourceRun.runDir` differs when one run is exported from two different paths.
- A SYNTHETIC run can be exported, so consumers must check `evidenceClass`.
- `decision-export-completion-v1` is Hadoop-local. Moving it into `modules/core` would be domain-engineer's work.
- JOBS.md line 1885 ("No real J10 run has run") is stale text from an earlier order.

The S3 copy is storage-engineer's and needs separate authorization.
