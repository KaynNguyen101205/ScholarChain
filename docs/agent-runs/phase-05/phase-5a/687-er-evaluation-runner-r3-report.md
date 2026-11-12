# Record 687: entity-resolution-engineer 5A-ER-EVAL-R3 (order 681): COMPLETE

Stored by the orchestrator. The file hashes are in `687-runner-r3-files.sha256`. It holds 27 files, with paths relative to `modules/entity-resolution`.

## What the orchestrator checked

- **`sha256sum -c`** from `modules/entity-resolution`: 27 OK, 0 failed. The tree has 18 main and 9 test files. The new test file is Order681Spec.scala (3fa8af6d…).
- **`modules/entity-resolution/target/wo681/check.log`** (94c78272…):
  - "[success] Total time: 1028 s … 9:49:40 PM", `rc=0`, 0 `[error]` lines.
  - markTestRun: contractTests 2210, core 2640, core212 2640, entityResolution 135, hadoop 2249, sparkAnalytics 181; rag, services and storage ran 0. All Passed.
- **Marker:** written 2026-11-11 21:49:39 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Jar:** sha256 6b6b5df7c9c2ce57d17e169147f6b99e4b663d60a1092164f002444cb469fa7c.
- **Black-box log** `wo681/blackbox.log` (33f92dc0…): "Ran 72 tests in 157.800s" and "OK". The suite file is unchanged (6a2c20a1…).
- **Not rerun by the orchestrator:** the L1 and independent-metrics suites. The owner ran only `test_cli_blackbox.py`.

## Changes reported by the owner

- **F1, the held-out label.** The authorization gains two members, `heldOutResultFreezeSha256` and `labelsSeenDuringTuning`. Evaluate mode requires both, and refuses with AUTHORIZATION_INVALID at E2 if either is missing.
  - The label is fixed at E2, before any return file is opened, and appears in markdown and JSON:
    - **null and false:** the R7 held-out banner;
    - **another freeze:** the exact §9 item 1 "not held-out" label;
    - **`labelsSeenDuringTuning` true:** adds the §9 item 3 label.
  - When the named freeze equals this freeze, the run refuses with HELD_OUT_RESULT_UNDER_THIS_FREEZE. This is stricter than EV, and the stricter behavior was requested by order 681.
  - Synthetic mode is unaffected.
  - **Correction, recorded after review 689 I-b:**
    - "Requires both" holds as follows. With **both** members missing, evaluate mode refuses AUTHORIZATION_INVALID at E2, and the refusal is logged.
    - With **exactly one** missing, or with a wrong type, the refusal comes at parse time, before reservation, and is console-only. That is EV §5 item 5.
    - The both-or-neither check also applies in synthetic mode. Synthetic **report output** is unaffected.
- **F2.** All commands now print codes only. New codes:
  - SYNTHETIC_COMPLETED;
  - FREEZE_VALID;
  - REPORT_DIR_*;
  - FIXTURE_DIR_*;
  - GOLD_ROOT_NOT_ABSOLUTE;
  - ARGUMENT_PATH_NOT_ABSOLUTE;
  - FREEZE_UNREADABLE.
- **F3.**
  - Fault hooks now let tests reach the untested refusal branches.
  - `main` is split so the top-level catch and the uncaught-exception handler can be tested.
  - A cross-process lock probe uses a child JVM. Lock DENIED at the `published` append. GRANTED after the attempt ends, as a control.
  - **Mutation:** reading the log through `Files.readAllBytes` makes the probe fail ("GRANTED"). Runner.scala was restored to a0d9ecb1…, which the orchestrator confirmed.
- **I2 and I3.**
  - The help text now states the synthetic-tree residual.
  - A staging file's name is recorded before its copy is written.
- **R7-F1.** All run verification moved to E2: set pin, Dc, decision files, J10 run outcome and J11. Side effect: a missing J11 completion now refuses at E2. EV E2 covers "the files and runs".

## Owner-reported risks

- The new console codes widen the vocabulary. Review should confirm they fit EV §5.
- About 72 more SYN fixture directories were added under the git-ignored `tests/evaluation/target/`.
- The owner's wait loop busy-spun for about 3 minutes. The owner stopped it, and `check` still passed.

## Orchestrator duty

At §11 E1, every evaluate authorization must carry `heldOutResultFreezeSha256` and `labelsSeenDuringTuning`. Added to the evaluation command checklist.

## Still open

- I1, the issued-manifest schema constant, awaits the human.
