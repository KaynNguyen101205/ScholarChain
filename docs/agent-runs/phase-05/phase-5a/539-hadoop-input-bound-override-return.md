# Record 539: return to order 538 (5A-HE-B2-BOUND), run-specific maxInputBytes override

Owner: hadoop-engineer. Human order: 537. Order: `538-hadoop-input-bound-override-order.txt`. Base commit f4771b29d61f7a14d4fd60b98971f00265a47e19. Nothing committed.
Agent status: COMPLETE. No b2 run in this order.

## Change (as reported, orchestrator-verified where marked)

- `LocalIdentifierRunner` (J03/J04) and `LocalCandidateRunner` (J05/J06), both Test-classpath runners used by the b2 lane, accept `--max-input-bytes <n>`.
- Validation in new main-source `InputBoundOverride`: ASCII digits only, 1 ≤ n ≤ 134,217,728 (128 MiB, the ceiling human order 537 authorizes). Zero, negative, above-ceiling, malformed values and a repeated flag are refused with usage, exit 2, nothing written.
- Without the flag both defaults stay 67,108,864 and every other bound is unchanged and not overridable (candidate maxPairsTotal and maxPairsPerTask 5,000, maxBlockBytes 64 MiB, maxWorkDirBytes 256 MiB). No driver code changed.
- Provenance of the effective value: `run-manifest.json` `parameters.maxInputBytes` (existing field); the refusal detail ("… above maxInputBytes <effective>", in J03/J04 `run-outcome.json` `detail`; J05/J06 writes no run directory on refusal, C-G2); child stdout lines `max.input.bytes=<n>` and `max.input.bytes.override=true|false`.
- Not carried by the frozen contracts: `identifier-run-outcome-v1`, `candidate-run-outcome-v1` and both completion-v1 contracts are read strictly, and no completion records the manifest hash, so no gate sees the value. Options (not taken): a new outcome version with the field, or a new completion version recording the manifest hash.
- Risk: unknown flags are ignored by the runners (pre-existing), so a misspelled flag silently applies the default. The b2 run must assert the `max.input.bytes=` and `max.input.bytes.override=true` stdout lines.
- Not tested: an input above 64 MiB passing under the override (fixture size); the b2 run is the first such case.

## Files (sha256 verified by the orchestrator)

| File | sha256 |
|---|---|
| `modules/hadoop/src/main/scala/scholarchain/hadoop/InputBoundOverride.scala` (new) | 6de7782323d90d410ba611e7be364e5baad6a5f85ab16cee14a188c0dc66e071 |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/InputBoundOverrideSpec.scala` (new, 16 tests) | 761742cfe0174d18d03739f68a997495b7e15317fb37a2b78d07eb9f59100e12 |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalIdentifierRunner.scala` | 9b266e366dfb3397c1942b357545510e96f166bd93f08d705cfed9a50fae8ad0 |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalCandidateRunner.scala` | be33373c5f2e346f49fd7181d54b2a7cf6db11ab269161a162fc1d75150e45ab |
| `modules/hadoop/JOBS.md` | 56ddfd96ab463c9cf43a4fdd8ddddcf340df8321dedde282ccfb836cf58f79cd |

- This order's own diff of the three modified files against the agent's pre-edit copies: `539-hadoop-input-bound-override.diff`, sha256 5c0cbd9100aa64cbd6e06db29255b209e4f0e39942ce225359a19809fce7564a (the two new files are whole-file additions, hashed above).
- `git diff HEAD -- modules/core modules/hadoop build.sbt project`: before 6368682059ed82bf… (= record 536), after 0e5ccd8c1345978ea5b19878aeb8a82d2608c3a1bcab0a0081fd87ad7db275d0 (orchestrator-observed).

## Gate (orchestrator-observed)

- `sbt check` (offline wrapper, JDK 17) log sha256 f890543fbf36f6f44c979b3a5477b106abb5dc6236cb79f4c52ddb46addb73aa: `[success] Total time: 846 s`, 0 `[error]` / `*** FAIL` lines.
- markTestRun, all Passed: contractTests 2206, core 2526, core212 2526, entityResolution 0, hadoop 2226, rag 0, services 0, sparkAnalytics 178, storage 0. Marker `.claude/.last-test-run` 2026-11-11T07:34:01Z.
- No sbt or java process remained.

## Next

code-reviewer review of the five files (order 540) before any b2 run.
