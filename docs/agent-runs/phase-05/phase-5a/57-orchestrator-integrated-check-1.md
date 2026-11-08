# Record 57: integrated `sbt check` gate-1 (orchestrator, LIVE) — GREEN

**Command (JDK 17; the machine's default JDK 21 fails two Unicode pins even at HEAD):**

```text
cd /home/namkhanh/ScholarChain
sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
```

**Tree:** HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df` plus the uncommitted Phase 5A working tree (policies, core, hadoop, tests/contracts) as of records 51, 53 and 54. Log: session scratchpad `orch-check-1.out` (sha256 `faf4e7f816d67182476a788d108308009fdfc35d7634c74051d7db799ce12a4a`; untracked).

**Result: exit 0.** `*** FAILED ***` / `*** ABORTED ***` lines: 0. `checkScalaBoundary: 9 projects, 27 classpaths, clean` (twice). scalafmt checks `[success]`. Total time 689 s.

```text
markTestRun: contractTests ran 932 tests: Passed
markTestRun: core ran 1783 tests: Passed
markTestRun: core212 ran 1783 tests: Passed
markTestRun: entityResolution ran 0 tests: Passed
markTestRun: hadoop ran 2004 tests: Passed
markTestRun: rag ran 0 tests: Passed
markTestRun: services ran 0 tests: Passed
markTestRun: sparkAnalytics ran 97 tests: Passed
markTestRun: storage ran 0 tests: Passed
[success] Total time: 689 s (0:11:29.0), completed Nov 8, 2026, 11:46:12 AM
```

`.claude/.last-test-run` written by `markTestRun`: `2026-11-08T17:46:11.841859730Z`.

**Comparison with the accepted Phase 4 gate c3:** contractTests 912 → 932 (+20 v2 vector spec); core 1737 → 1783 and core212 1737 → 1783 (+46 each: v2 domain tests); hadoop 1979 → 2004 (+25 incl. the v2 specs; c3 also counted one canceled permission test); sparkAnalytics 97 unchanged.

**Caveat:** green under DRAFT policies (records 25, 42) and an uncommitted tree. code-reviewer 5A-CR-4 on the hadoop diff is pending. Any later change re-requires this gate.
