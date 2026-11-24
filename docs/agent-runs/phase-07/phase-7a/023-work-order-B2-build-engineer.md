# Record 023: work order B2 to build-engineer (F9: storage in the required-test gate)

Issued by the orchestrator for the human's final-package order, item 3. Stored verbatim.

```text
WORK ORDER B2 — Phase 7A, build-engineer, structural

Worktree (project root): /home/namkhanh/ScholarChain-phase07-storage, branch phase-07-storage-local.
Build variant: `storage` (Scala 3, `core`). Compatibility requirement: no change to core, core212 or
sparkAnalytics settings; checkScalaBoundary must stay clean.

Finding F9 (code-reviewer R1/R2, records 014 and 019): build.sbt:250
  lazy val requiredTestProjects = Seq(core, core212, hadoop, sparkAnalytics, contractTests)
omits `storage`, so a storage suite that silently finds zero tests would not fail `check`.

Task: inspect how requiredTestProjects is consumed by markTestRun / the required-test gate (it is
the "one definition of the projects that must run at least one test"). If adding `storage` is the
missing change, add it, preserving existing entries and order and all unrelated behavior. If the
real gap is elsewhere, make the minimal correct change and explain it. No new dependency, no ledger
change, no other project changes. Do not touch modules/**, tests/** or docs/**.

Standing limits: local only. Do not touch /home/namkhanh/ScholarChain, -phase06, -phase08-embedding,
scholarchain-e2-c4-32b660f. No commit or push. A denied operation is never retried through another tool.

Gate (worktree root, JDK 17, one sbt process at a time here):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 scalafmtSbtCheck
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
`check` also covers test-engineer's T2 changes (if any) under tests/adversarial/storage/**; report any
failure exactly with its owner. Save outputs and exits under target/phase7a-gates/B2/. Run `check` in
the background and wait for completion. Known intermittent outside storage: hadoop
IdentifierDeterminismSpec C2 (hadoop-engineer); report it exactly if it appears.

Report: local report contract; exact build.sbt diff (vs current, whose SHA-256 is 31b158f0…); how the
gate consumes the list (file:line); per-project markTestRun counts; whether storage is now enforced.
```
