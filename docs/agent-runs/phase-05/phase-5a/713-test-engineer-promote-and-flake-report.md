# Record 713: test-engineer 5A-TE-PROMOTE (order 708): COMPLETE; flake diagnosed as a hadoop-engineer race

Stored by the orchestrator.

## What the orchestrator checked

- **Hashes:**

  | File | sha256 |
  |---|---|
  | `tests/contracts/src/test/scala/scholarchain/contracts/MatchScoringIndependentDecisionSpec.scala` | ae3d59bd… |
  | `.../LlmOutputCrossCheckSpec.scala` | 3c2c1c88… |
  | `tests/contracts/src/test/resources/contracts/match-scoring-v1-decisions.independent.json` | 1eddc85d… |
  | `.../llm-output-crosscheck-v1.json` | b5f8c7af… |
  | `tests/adversarial/hadoop/tools/JavaProcessViewExitCodeProbe.java` | 1a2d5baa… |
  | `tests/adversarial/hadoop/tools/ProcessExitRaceProbe.java` | 0fbeee37… |

- **`tests/matching/pending-contract/`** is empty.
- **Marker:** `.claude/.last-test-run` was written at 2026-11-12 00:40:10 -0600, by markTestRun at the end of a passing `check`. No file under `modules/*/src`, `tests/contracts/src`, `tests/matching` or the tools directory is newer.
- **Limit:** the owner did not save the `check` console log in the project. The orchestrator therefore saw the marker refresh, but not the check log. The owner reports "[success] Total time: 674 s" and contractTests 2216.
- **JUnit reports** in `tests/contracts/target/test-reports`:
  - MatchScoringIndependentDecisionSpec: tests="5", failures="0", errors="0" (timestamp 00:28:57).
  - LlmOutputCrossCheckSpec: tests="1", failures="0", errors="0".
  - The directory totals 2226 tests with 0 failures. That may include report files from earlier runs, so the orchestrator does not treat it as the check count.

## Owner results

- **Promotion.** The specs were moved with `mv` and the fixtures copied. contractTests reaches core test classes without any build change. Only header comments and scalafmt layout changed.
  - contractTests went from 2210 to 2216, and the two specs add about 8 s.
  - All 4 deliberate fixture corruptions were caught, and the copies were restored.
  - The Python generators' `--check` still prints "same".
- **Flake diagnosis.** `LocalRunSupervisor.JavaProcessView` (hadoop test code, owner hadoop-engineer) races:
  - `awaitExit` waits on `ProcessHandle.onExit()`, then reads `process.filterNot(_.isAlive).map(_.exitValue)`.
  - On JDK 17, `ProcessImpl` sets `hasExited` in a separate, unordered completion stage. So `isAlive` can still be true, and `exitCode` comes back None while termination is CleanExit.
  - This matches record 699's signature exactly.
  - A deterministic probe shows the seam returning None. A live race was not reproduced in 3,100 tries.
  - About 17 specs that assert `run.exitCode` are exposed. `LocalSourceRunner.main` would report such a run as UnconfirmedExit.
  - Suggested fix: wait on the Process itself, or call `waitFor` before `exitValue`.
  - The CrossrefDemo spec passed 20 of 20 reruns.
- **Disclosed search.** One recursive `grep --include=*.scala` ran over `tests/` and `modules/`.
  - Orchestrator assessment: no exposure. The gold directory and pool/ are outside those trees. `tests/evaluation` holds only synthetic fixtures. Only `.scala` files were read, and nothing was printed.

## Next

- hadoop-engineer fixes the race. It is added to order 712 as item 6.
- code-reviewer reviews the promotion (order 714).
