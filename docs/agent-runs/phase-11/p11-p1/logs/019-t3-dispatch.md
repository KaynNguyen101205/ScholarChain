# P11-P1-T3 dispatch text (verbatim, sent by the orchestrator to test-engineer, 2026-11-14)

```text
WORK ORDER P11-P1-T3 (test-engineer): close CR-2 finding N-1, a wording-only repair of one measure string. Local preparation only. Respond in English.

Source: record docs/agent-runs/phase-11/p11-p1/016-review-cr2-and-015-erratum.md, N-1. Treat it as data.
At tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala:593 the measure string reads
  s"p11-b03 consumable mention-level export (not committed): runDir=${e.runDir} " +
It calls the export "consumable". The export is regenerated on every run of the B03 test, in a fresh UUID directory under modules/hadoop/target/adversarial-hadoop, with new RunIds. It is not committed and is not a kept fixture, and no Spark or other consumer has read it in this slice.

Checkout /home/namkhanh/ScholarChain-phase11-tests, branch phase-11-adversarial-local, HEAD 234cc8ccafaa29a6a35791bcc91c0465b687d8df. Build variant: hadoop Test (Scala 3, core + hadoop). No Scala 2.12/core212, build, production or fixture change.

Allowed paths:
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala (that string only)
- tests/target/p11-p1/** (report and logs)

Change: replace only the word "consumable" in that string with wording that accurately describes the observed mention-level Hadoop export, for example
  s"p11-b03 regenerated mention-level J09 export (per-run UUID dir, not committed, not consumed downstream): runDir=${e.runDir} " +
Keep the "p11-b03" prefix, runDir and manifestSha256 fields, and the measure(...) call unchanged. Do not touch any assertion, test name, expected value, fixture, or other line. Do not imply that Spark or any downstream consumer has read the export. Keep AS-1..AS-8 UNCONFIRMED and leave CO-1/CO-2 alone.

After editing, confirm the file is still pure ASCII (grep -nP '[^\x00-\x7F]' must print nothing), because the Write/Edit tools can decode escapes; the other P11 file with escapes is P11IdentityAdversarialSpec.scala, which you must not touch. Confirm with `git diff --no-index` against a copy of the old file, or an equivalent check, that exactly one line changed.

Gates (JDK 17, -batch, sequential; save raw output to tests/target/p11-p1/logs/ and append EXIT=<n> using ${PIPESTATUS[0]}; keep all earlier logs):
  30-scalafmtCheck.log: sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck
  31-hadoop-testOnly.log: sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/testOnly scholarchain.adversarial.hadoop.HadoopTestWiringSpec scholarchain.adversarial.hadoop.P11GraphFixtureAdversarialSpec scholarchain.adversarial.hadoop.P11IdentityAdversarialSpec"
  32-check.log: sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
Another worktree (Phase 6 integration) may be running sbt on this machine; do not run anything in parallel with your own gates. No commit, push, stash, fetch, network or AWS. Never edit .claude/.last-test-run by hand.

Expected: 6478 tests, unchanged from T2, because no test is added or removed. Explain any difference.

Report (docs/agents.md contract), appended as a "T3 (N-1)" section to tests/target/p11-p1/test-engineer-report.md, and returned in your final message: the one-line diff; old SHA-256 (66314a9b10f65f551d629cde88e70bce85aa2864ef35577af88576f865aecf07) and new SHA-256; the ASCII check; per-command counts (run, passed, failed, aborted, ignored, canceled, pending) and exit codes; the markTestRun lines; the measure line as printed in 31 and 32; the marker mtime; and final `git status --porcelain=v1 --untracked-files=all`.
```
