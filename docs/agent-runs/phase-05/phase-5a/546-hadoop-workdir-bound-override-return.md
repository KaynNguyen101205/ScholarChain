# Record 546: return to order 544 (5A-HE-B2-WORKDIR) — run-specific candidate maxWorkDirBytes override; record 540 F1/F2

Owner: hadoop-engineer. Human order 543. Order `544-hadoop-workdir-bound-override-order.txt`. Build: hadoop on `core` (Scala 3); no modules/core change. No b2 run; nothing under modules/hadoop/target/5a/ touched. Nothing committed. Agent status: COMPLETE.

## Change (as reported; orchestrator-verified where marked)

- `LocalCandidateRunner` (J05/J06) accepts `--max-work-dir-bytes <n>` via new main-source `WorkDirBoundOverride`: ASCII digits only, 1 ≤ n ≤ 1,073,741,824 (the 1 GiB ceiling of human order 543); zero, negative, above-ceiling, malformed and repeated values refused with usage, exit 2, before supervision. Without the flag the bound stays 268,435,456 and the child command is unchanged. The child and driver get the same value; the child prints `max.work.dir.bytes=<n>` and `max.work.dir.bytes.override=true|false` after the `max.input.bytes` lines. Watchdog, post-job sample, J06 projection, final and last samples all read the effective `bounds.maxWorkDirBytes`; driver code unchanged.
- Combined with `--max-input-bytes`: both apply, each validated independently (either order); an invalid or repeated one refuses the run.
- The identifier runner does not take the flag (ignored as an unknown name; a test confirms its manifest keeps 256 MiB).
- Provenance: manifest `parameters.maxWorkDirBytes`; run-outcome `maxWorkDirBytes` and `overshootBytes` (existing candidate-run-outcome-v1 fields).
- F1: JOBS.md scope sentence now says `--kill-grace-seconds` sets kill grace; new section "Run-specific maxWorkDirBytes override (J05/J06 only)".
- F2: vacuous assertions removed; `BoundOverrideEntryPointSpec` starts both runners by main class through `LocalRunSupervisor` (as the b2 lane does): invalid/repeated flags exit 2, no supervisor lines, configured run root and log dir absent, case-directory listing unchanged; a success through the same layout populates them, so the assertion can fail.
- SYNTHETIC runs: default SUCCEEDED (268,435,456 recorded); bound peak/10 → BOUND_EXCEEDED exit 4 with the effective value in the detail and overshoot = peak − bound; peak × 1.5 and 1 GiB → SUCCEEDED with the same published candidate IDs as default; entry point with both flags (110100480 / 1073741824) exit 0, four stdout lines in order, both values in the manifest.
- Risks: unknown flags still silently ignored (a misspelled flag fails safe on b2: default 256 MiB was exceeded); 1 GiB is authorized, not measured sufficient; L1/L2/J06 peaks and the pair (5,000) and block bounds unmeasured on b2; no gate sees the bound.

## Files (sha256 verified by the orchestrator)

| File | sha256 |
|---|---|
| `modules/hadoop/src/main/scala/scholarchain/hadoop/WorkDirBoundOverride.scala` (new) | fc8375d67ff9044b65c34efe61e2600f8e957977d8ac5a58c5457bef0fba1bee |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/WorkDirBoundOverrideSpec.scala` (new, 12 tests) | 25a8104b3bdd2a48178e3ac368cfd1c088574749d56fcd27b9c64758847caf73 |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/BoundOverrideEntryPointSpec.scala` (new, 7 tests) | f8e65a04f05f3aa7108f7c81e77ae6c3211ec4f6b2c4522e23180d3d671be60d |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalCandidateRunner.scala` | 7379f5e9915faa29fb4cbef43a200b93dbb697cb2c2707ccb9c44816277acc31 |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/InputBoundOverrideSpec.scala` | 7470ebd7df3971f201e590a87510299839b3d86a55ce819f8465a70b64bf788d |
| `modules/hadoop/JOBS.md` | 1076f0674f86ac766efe74a84b4a13d19186378f992fc27e24f6d80197c6c20e |

Unchanged (verified): `InputBoundOverride.scala` 6de77823…, `LocalIdentifierRunner.scala` 9b266e36…. This order's own diff: `546-hadoop-workdir-bound-override.diff`, sha256 b4cfb81f64a8b687489a9d807cf75dd97e8348d7ce3550103d85d33ad7d56d9a (6 file sections: the three above modified and three new). Tracked code diff `git diff HEAD -- modules/core modules/hadoop build.sbt project`: before 0e5ccd8c… (record 539), after 5cdd1e732c9bf57e… (orchestrator-observed).

## Gate (orchestrator-observed)

`sbt check` log sha256 458a94ea5201156be067a640ff5bb87ae49c6db9b161267ba542dc7eb7abdec9: `[success] Total time: 710 s`, 0 `[error]` / `*** FAIL`. markTestRun all Passed: contractTests 2206, core 2526, core212 2526, entityResolution 0, hadoop 2245, rag 0, services 0, sparkAnalytics 178, storage 0. Marker 2026-11-11T08:55:56Z. No sbt/java process left.

Next: code-reviewer review (order 547) before the b2 candidate run.
