# SP-1 result and erratum to record 08 (orchestrator)

## Erratum to record 08 (author: orchestrator)

Record 08's "Mention conservation" totals are an **arithmetic error by the orchestrator**. Its own per-work list, which matches the fixture in record 00 §3–4, is:

| Work | Mentions | Members |
|---|---|---|
| w1 | 3 | A B C |
| w2 | 3 | D E F |
| w3 | 2 | C D |
| w4 | 2 | A B |
| w5 | 3 | D E_alias_1 E_alias_2 |
| w6 | 1 | G |
| w7 | 2 | A U |

| Value | Record 08 stated (wrong) | Corrected |
|---|---|---|
| Mention rows, w1–w7 | 18 | **16** |
| Mention rows on included works (w1–w6) | 16 | **14** |
| Mention rows on excluded works (w7) | 2 | 2 (unchanged) |
| Unresolved mentions | 1 | 1 (unchanged) |

- The corrected values were checked with shell arithmetic: `$((3+3+2+2+3+1+2))` = 16 and `$((3+3+2+2+3+1))` = 14. spark-engineer reached the same values independently by hand.
- The correction comes from the expected-value record's own per-work data. It does not come from the implementation's output.
- Record 08 is left unedited as evidence. This erratum supersedes its two totals. Every other value in records 02 and 08 stands.

## SP-1 (spark-engineer) report, condensed by the orchestrator

- **Status.** COMPLETE (local preparation only), owner spark-engineer. Real integration was NOT RUN.
- **Files.**
  - Created only under `modules/spark/**`:
    - 7 main sources in `scholarchain.spark.collab`.
    - 11 test sources.
    - 4 TSV test resources.
    - Test `log4j2.properties`.
  - Modified: none. `git diff --quiet -- modules/core` passes, and `build.sbt` holds only BE-1's diff. The orchestrator verified this with `git status`.
- **Gate.**
  - `sbt fmt` exited 0.
  - `sbt "sparkAnalytics/test"` exited 0: 171 succeeded, 0 failed, 1 pending, 10 suites, 11m05s at host load 25–30.
  - The pending test asserts record 08's wrong totals. It will be converted to the erratum values.
- **Expected versus actual.** Every record 02 value in all three windows equals the computed result on both the w1–w6 and the w1–w7 runs. So does every record 08 value except the two totals corrected above. The computed values were 16 and 14.
- **Local runs** (Spark local[2]):
  - **A, SYNTHETIC known graph w1–w7.** Exit 0. Status COMPLETE, 31/31 invariants, 19/19 tables read back. Manifest `modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060680/collab-graph-run-manifest.json`, SHA-256 `34066dfc22033dc5adae2ef8c0a3ea12b3416d54484652c3eba0d13ec78c9f2c` (the orchestrator re-hashed it and it matches).
  - **B, S2 J09 export with the SYNTHETIC fixture mapping.** Evidence class SYNTHETIC_DERIVED, **not real integration**. Exit 0. Status COMPLETE, 31/31 invariants, 18/18 tables read back. Manifest `.../s2/run=run-00000000000000000000000000060681/collab-graph-run-manifest.json`, SHA-256 `dcdf9fb772b220a51cb52b2cd38acaf7599ec63eda96a6cd2a16392a97da8193` (re-hashed, matches).
  - **C, real-integration command with `--mapping-kind resolution`.** Runner exit 3, sbt exit 1. Refused with `MAPPING_SOURCE_UNAVAILABLE`, as designed, and wrote no output.
- **Communities.** Weighted label propagation in spark-sql with a partially asynchronous update mask (`pmod(xxhash64(seed, iteration, window, id), 2)`), the keep-current-on-tie rule, a sha2(seed:label) tie-break, and maxIterations 50.
  - Seed 0 and seed 1 converge to identical partitions.
  - Repartition equivalence holds across 19 tables.
  - Detected communities equal the supplied partition in 2020 and 2020–2021. In 2021 they differ: {A,B}, {C,D,E}, {G}.
- **Driver actions.** NoCollectSpec shows count, checkpoint, localCheckpoint and parquet jobs, plus 1 digest collect. It found no broadcast and no scalar subquery.
  - Defect found and fixed: Spark 3.5's runtime bloom filter had put a subquery on the driver path. It is now disabled, and so is auto-broadcast; both settings are recorded in the manifest.
- **Real-integration rerun command and dependencies D1–D6.** See record 14, which consolidates them.
- **Risks raised by the agent:**
  - The O(n²) team self-join has no oversize-team cap.
  - Label propagation convergence is recorded, not guaranteed.
  - Local checkpoints between reliable ones fail closed.
  - Manifests contain absolute local paths.
  - `prepareSession` mutates the caller's session configuration.

## Host state at the time of this record

Two other sessions were running full `sbt check`: one in `/home/namkhanh/ScholarChain` (Phase 5) and one in `~/ScholarChain-phase08-embedding`. A Phase 7 compile was also running. This worktree's full `sbt check` is deferred until the host is quieter.
