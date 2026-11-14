# Record 058: final Java 17 `sbt check` on the settled WO-7C-5 snapshot (orchestrator)

## Command

- **Command:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`
- **Log:** `gates/check-7c5/check.log`
- **Exit file:** `gates/check-7c5/check.exit`, which reads **0**
- **Completed:** 2026-11-14 11:29:47, after 1,164 s

## Snapshot integrity

- `gates/check-7c5/pre-check.sha256` is a copy of `gates/S13/s13-files.sha256`, the snapshot R11
  approved. It covers 5 paths.
- `sha256sum -c` passed before the check and again after it.
- `build.sbt` and `project/` are unchanged against HEAD.

## Results

| Project | Tests | Result |
|---|---|---|
| contractTests | 912 | Passed |
| core | 1,737 | Passed |
| core212 | 1,737 | Passed |
| hadoop | 1,980 | Passed |
| sparkAnalytics | 97 | Passed |
| storage | 589 | Passed |
| entityResolution, rag, services | 0 each | — |

- The log has no `[error]` line.
- **Total: 7,052 tests.** The WO-7C-4 commit had 7,042, with storage at 579. The +10 tests are:
  - `IndexBindingToolSpec`, with 8 tests;
  - `IndexBindingToolAdversarialSpec`, with 2 tests.
- The test marker `.claude/.last-test-run` was refreshed by `markTestRun`.

## Tool evidence from this run

`IndexBindingToolAdversarialSpec` starts at log line 43144.

**Item 1: a valid rendered binding.**
- `render`: exit 0. `verify`: exit 0.
- The independent check agrees: 898 bytes, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`.
- Locator:
  - bucket: `adv-local-bucket`
  - key: `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`
- `execute`:
  - A split (10, 15, 1, 6);
  - coordination=32, stageData=17, pointer=1, provisioning=0;
  - stageDispatches=4;
  - Published.
- The stored `bindingSha256` equals the digest above.

**Item 2: the same binding with one extra LF.**
- The file is 899 bytes, `sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea`.
- `verify`: exit 3.
- `execute` was refused before any dispatch:
  - outcome `TargetsRefused(… binding bytes are not the canonical rendering of their content)`;
  - A split (5, 0, 0, 0);
  - coordination=5, stageData=0, pointer=0, provisioning=0;
  - stageDispatches=0.
