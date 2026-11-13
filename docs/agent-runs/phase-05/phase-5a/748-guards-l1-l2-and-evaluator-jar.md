# Record 748: guards L1 and L2 (EV §13) and the evaluator jar, orchestrator runs under human order 728

Authority: human order 728; resume plan record 743 steps 4 and 5. Label-free. The fixtures are synthetic only. Raw console output is kept under `modules/entity-resolution/target/wo728-freeze/` (git-ignored).

## Evaluator jar (step 5)

- HEAD at build: `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9`.
- `git status --porcelain -- modules/core modules/hadoop modules/entity-resolution` was empty before and after.
- Command: `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch entityResolution/assembly`. This is JDK 17, coursier offline, in an empty network namespace.
- Exit 0: `[success] Total time: 3 s, completed Nov 12, 2026, 5:55:03 PM`. Built: `modules/entity-resolution/target/scala-3.3.9/entityResolution-assembly-0.1.0-SNAPSHOT.jar`.
- Jar SHA-256: **`72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`** (13,912,380 bytes). There was no source change. The build reused the classes compiled from the committed sources.

## L1: no label input path (`tests/evaluation/test_l1_leakage_guard.py`, sha256 `8f2e9a4f…d000`)

- Run at 2026-11-12, on the tree of HEAD `32b660f` (tracked module, prompts and tests trees clean).
- Command: `python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -p test_l1_leakage_guard.py -v`.
- Result: **Ran 16 tests, OK** (exit 0).
- The scan reported "scanned text files 842, links 0 (not followed), unopened .csv/.zip 0" and "violations 0".
- It allowed and listed 3 policy-document hits, all in `modules/entity-resolution/policy/er-evaluation-v1.md` (WO-HEADER=1, WO-RETURN=2), as designed.

## L2: order of events, black-box CLI (`tests/evaluation/test_cli_blackbox.py`, sha256 `6a2c20a1…ad2f`)

- Run at 2026-11-12T23:55:19Z, against the jar above:

  ```
  ER_EVAL_JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java \
  ER_EVAL_CLI_JAR=<abs jar> \
  ER_EVAL_FIXTURE_TAG=wo728freeze \
  python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -p test_cli_blackbox.py -v
  ```

- The suite header confirms it ran against the jar: "[CLI] RAN against …entityResolution-assembly-0.1.0-SNAPSHOT.jar sha256 72ed5638…24dd … java /usr/lib/jvm/java-17-openjdk-amd64/bin/java".
- The same line notes that these are not the record-679 artifact bytes. That is expected: the jar was rebuilt after C1 and C2.
- Result: **Ran 72 tests in 101.338s, OK** (exit 0). 72 passed, 0 skipped.
- Synthetic fixtures went under `tests/evaluation/target/wo728freeze-*` (git-ignored).

## Not run here

- The synthetic-metrics suite (`test_synthetic_metrics_independent.py`) is not a §13 guard. `sbt check` runs no Python suite, so record 751 reruns the whole `tests/evaluation` and `tests/matching` suites next to the gate.
- L3 is record 747. L4 is the evaluation tool's own hash checks (`check-freeze`, record 751).
