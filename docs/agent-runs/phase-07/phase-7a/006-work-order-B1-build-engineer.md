# Record 006: work order B1 to build-engineer (independent-test wiring for storage)

Issued by the orchestrator under record 004 Step 1. Stored verbatim.

```text
WORK ORDER B1 — Phase 7A, build-engineer, structural

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage
Branch phase-07-storage-local, HEAD 234cc8ccafaa29a6a35791bcc91c0465b687d8df.

Build variant: storage project only (Scala 3, dependsOn core). Compatibility requirement:
no change to core, core212 or sparkAnalytics; storage must not depend on core212,
sparkAnalytics, entityResolution, or any Scala 2.12 artifact. checkScalaBoundary must pass.

Task: in build.sbt, add to the `storage` project
  Test / unmanagedSourceDirectories   += (ThisBuild / baseDirectory).value / "tests/adversarial/storage/src/test/scala"
  Test / unmanagedResourceDirectories += (ThisBuild / baseDirectory).value / "tests/adversarial/storage/src/test/resources"
mirroring the existing hadoop wiring and its comment (sbt skips a missing root).
Do not create tests/** directories (test-engineer owns tests/**). No new dependency, no
ledger change (project/versions.properties), no other project changes.

Standing limits: local only; no AWS, credentials, network calls beyond sbt's existing
dependency cache, deployment, or data acquisition. Do not touch /home/namkhanh/ScholarChain,
/home/namkhanh/ScholarChain-phase06, /home/namkhanh/ScholarChain-phase08-embedding, or
/home/namkhanh/scholarchain-e2-c4-32b660f. Write only build.sbt. Do not commit or push.
A denied operation is never retried through another tool.

Gate (from the worktree root, one sbt process at a time, JDK 17 required):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt   (only if scalafmtSbtCheck needs it)
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/Test/compile
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
Save each command's full output and exit status under the git-ignored build-output directory
  target/phase7a-gates/B1/   (e.g. storage-test-compile.out.txt / .exit, check.out.txt / check.exit)
via shell redirection. Do not write under docs/; the orchestrator copies gate output into
docs/agent-runs/** (human-owned evidence it assembles).
`check` took about 44 minutes at baseline; run it in the foreground with a long timeout or in
the background and wait for it; never report it before observing its exit status.

Report: the local report contract, with the exact diff of build.sbt, each command, its exit
status, and the observed result lines (count of ScalaTest result lines and any FAILED/error lines).
```
