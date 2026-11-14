# Record 018: P10-B1, services Test roots (build-engineer)

Author: orchestrator, 2026-11-13. Work order: record 004 §4 step 2. Owner: build-engineer.

## Result (agent report, verified by the orchestrator)

- Change: `build.sbt`, `services` block only, +6 lines after `testedProject`: a comment plus
  `Test / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "tests/integration/services/src/test/scala"`
  and `Test / unmanagedResourceDirectories += (ThisBuild / baseDirectory).value / "tests/integration/services/src/test/resources"`,
  the same pattern as the `rag` block.
- Agent gates (agent-reported output, exit codes observed by the agent):
  - `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/Test/compile`: exit 0, `[success] Total time: 37 s`.
  - `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 scalafmtSbtCheck`: exit 0.
- No dependency, plugin, ledger, packaging or `dockerPreflight` change. `core212` and
  `sparkAnalytics` are untouched (Scala boundary unaffected).

## Orchestrator verification

| Check | Observed |
|---|---|
| `git diff --stat` | `build.sbt | 6 ++++++`, 1 file changed, 6 insertions |
| `git show HEAD:build.sbt \| sha256sum` | `b67bea75a29b4ed8389999db77c7aa310b129501dd9a0b470242212f943cca49` |
| `sha256sum build.sbt` (after B1) | `f969dc4c91535118ed6234a58ad9c8ff98f677c0f719b57bf6c9aa4dbd2094e4` |
| Diff limited to the `services` block | yes (single hunk at `@@ -215,6 +215,12 @@ lazy val services = project`) |
| Hook root, behavioural (record 004 §3) | `git -C /home/namkhanh/ScholarChain-phase10-services status` shows ` M build.sbt`; `git -C /home/namkhanh/ScholarChain status --porcelain` has no path matching `modules/services`, `tests/integration`, `docs/agent-runs/phase-10` or `build.sbt` (grep exit 1). The subagent wrote the Phase 10 worktree, so the guard root is this worktree |

## Hook event

After B1 the Stop hook `verify-tests-ran.sh` reported "stopping with source changes and no test
marker" for `build.sbt`. This is expected: the order's full `sbt check` is step 7, after
implementation, tests and review, and running it during B1 would have meant a second concurrent sbt
process. No marker was written by hand.

Status: P10-B1 complete. D-TESTROOT (record 003) is satisfied locally and is not committed.
