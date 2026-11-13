# Record 004: work order P8-B1 to build-engineer (rag independent-test wiring)

Issued by the orchestrator under record 002 section 4.1. Stored verbatim.

```text
WORK ORDER P8-B1 — Phase 8 local preparation P8-L1, build-engineer, structural only

Worktree (project root): /home/namkhanh/ScholarChain-phase08-embedding
Branch phase-08-embedding-local, HEAD 234cc8ccafaa29a6a35791bcc91c0465b687d8df.

Build variant: `rag` project only (Scala 3, dependsOn core, storage). Compatibility requirement:
no change to core, core212, storage or sparkAnalytics; rag must not depend on core212,
sparkAnalytics, entityResolution, or any Scala 2.12 artifact. checkScalaBoundary must pass.

Task: in build.sbt, change the `rag` project's settings to add
  Test / unmanagedSourceDirectories   += (ThisBuild / baseDirectory).value / "tests/adversarial/embedding/src/test/scala"
  Test / unmanagedResourceDirectories += (ThisBuild / baseDirectory).value / "tests/adversarial/embedding/src/test/resources"
mirroring the existing hadoop wiring and its comment style (sbt skips a root that does not exist).
Independent embedding tests compile against rag's Test classpath, which includes storage.
Do not touch the `storage` project block (a parallel Phase 7 worktree edits it). Do not create
tests/** directories (test-engineer owns tests/**). No new dependency, no ledger change
(project/versions.properties), no alias change, no other project change.

Standing limits: local only; no AWS, credentials, network calls beyond sbt's existing dependency
cache, deployment, or data acquisition. Do not read or touch /home/namkhanh/ScholarChain,
/home/namkhanh/ScholarChain-phase06, /home/namkhanh/ScholarChain-phase07-storage, or
/home/namkhanh/scholarchain-e2-c4-32b660f. Write only build.sbt (plus gate output under the
git-ignored directory below). Do not commit or push. A denied operation is never retried through
another tool. Never hand-edit the generated test marker.

Gate (from the worktree root, one sbt process at a time, JDK 17 required):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt     (only if scalafmtSbtCheck needs it)
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/Test/compile
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
Save each command's full output and exit status under target/p8l1-gates/B1/ (git-ignored), e.g.
  rag-test-compile.out.txt / .exit, check.out.txt / check.exit, via shell redirection
  (cmd > file 2>&1; echo $? > file.exit).
`check` took about 28 minutes at baseline. Run it with a long timeout (or in the background and
wait for its completion), and never report it before observing its exit status.
Do not write under docs/; the orchestrator copies gate output into docs/agent-runs/**.

Report: the repository report contract, with the exact diff of build.sbt, each command, its exit
status, and the observed markTestRun lines and any FAILED/error lines.
```
