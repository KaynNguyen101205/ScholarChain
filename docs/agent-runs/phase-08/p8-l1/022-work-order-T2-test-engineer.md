# Record 022: work order P8-T2 to test-engineer (test hygiene N2, N3, N4)

Issued by the orchestrator after P8-CR2 (record 020). Stored verbatim.

```text
WORK ORDER P8-T2 — Phase 8 local preparation P8-L1, test-engineer

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: rag (Scala 3)
Test classpath via tests/adversarial/embedding wiring; no Scala 2.12 involvement. Write only
tests/adversarial/embedding/** . No change to build.sbt, modules/**, prompts/** or docs/**.

Read docs/agent-runs/phase-08/p8-l1/020-review-CR2-code-reviewer.md (N2, N3, N4) and verify each
against your files before changing them.
1. N2: ChildProcess.scala:109-110 reads the child's output to EOF before waitFor(300, SECONDS),
   so a hung child hangs the build. Drain stdout/stderr without blocking the timeout (separate
   thread or redirect to a file), waitFor with the timeout, destroy the child forcibly and fail the
   test with a clear message on timeout, close every stream.
2. N3: EmbeddingTestSupport.scala:237 creates /tmp/p8t1-* directories that are never deleted.
   Create temp state under the build's target directory or delete it reliably after each suite
   (also on failure). Do not delete directories you did not create in this run; the ~400 existing
   /tmp/p8t1-* directories from earlier runs are left for the human to decide.
3. N4 (optional, recommended): add an independent test that semantic-context-v1 refuses
   (`context-over-budget`) rather than exceeding maxTotalBytes when even the minimal envelope
   cannot fit, as documented in prompts/embedding/semantic-context-v1.md; and make
   FixtureRunsSpec.scala:306-315 either compare vectors against your independent vector function or
   rename the test to what it checks.
Do not weaken any assertion. A test that exposes a production defect stays failing; name the owner.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check   (ONCE, run_in_background, uptime
     before and after; this is the final integrated repository check for P8-L1: report every
     markTestRun line exactly and whether the marker was written)
Outputs under target/p8l1-gates/T2/. Also report the count of /tmp/p8t1-* directories before and
after your gate (to show no new ones are left).

No AWS, network, credentials, data acquisition or spending. Do not read or touch other checkouts.
Do not commit or push. Never hand-edit the generated test marker. A denied operation is never
retried through another tool.

REPORT: the repository report contract plus exact per-suite counts and files changed.
```
