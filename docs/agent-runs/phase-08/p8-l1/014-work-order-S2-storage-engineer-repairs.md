# Record 014: work order P8-S2 to storage-engineer (review repairs F1-F4, F7)

Issued by the orchestrator after code-reviewer P8-CR1 (record 013). Stored verbatim.

```text
WORK ORDER P8-S2 — Phase 8 local preparation P8-L1, storage-engineer, repairs

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding (branch
phase-08-embedding-local, baseline 234cc8cc). Build variant: `storage` (Scala 3) on `core` only;
same compatibility requirement and limits as P8-S1 (record 005). Write only modules/storage/**.
Do not modify tests/adversarial/** (test-engineer) or modules/rag/** (rag-engineer).

READ: docs/agent-runs/phase-08/p8-l1/013-review-CR1-code-reviewer.md (findings and the
orchestrator's F1 repair policy), and your own EMBEDDING-LOCAL.md.

REPAIRS
F1 (HIGH, must fix). Selecting a different generation must start from what is being served.
  Policy: when the target generation is not the selected one and a selection exists, the commit
  (and the selection swap) is allowed only if, after the merge, the candidate live set covers every
  logical chunk live in the currently selected generation, and every chunk not in this run's input
  has the same content revision in the candidate as in the selected generation. Otherwise block:
  previous selection and its live set unchanged, the target not selected, a typed blocker /
  rejection with a clear code (e.g. `incomplete-relative-to-selected`), exit 2. Stale revisions in
  the target for chunks in this run's input are retired as today. Add tests for the reviewer's two
  scenarios: (a) A{R1,R2v1} -> B{R1,R2v2} -> A with input R1 only must NOT select A and must keep
  serving R2v2; (b) A{R1,R2} selected, B with input R1 only must NOT select B and R2 stays
  retrievable. Also a positive test: a full-input switch still selects. Update EMBEDDING-LOCAL.md
  (lines ~138-140 currently document the defective behavior). Confirm the record 002 Runs A-D
  counts are unchanged (FixtureRunsSpec).
F2 (LOW). Metadata-only change treated as already current. Either include a digest of the
  metadata-bearing fields in the "current"/reuse test and record a metadata-only revision, or
  document it explicitly as a known limitation with a test that pins the documented behavior.
  State which you chose and why.
F3 (LOW). One permanent batch failure fails every unit in the batch. Either isolate (retry a
  permanently failed multi-unit batch at size 1 before classifying each unit, with attempts
  accounted honestly) or document it with a pinning test. State which.
F4 (LOW). "marked not selectable" overstated; public `select` ignores `lastValidation`. Make
  `select` refuse a generation whose last validation failed (or restrict its visibility) and make
  the documentation exact. Test it.
F7 (LOW). Torn last event-log line swallows the next event and can repeat sequence numbers.
  Before appending, if the file is non-empty and does not end in '\n', write '\n' first; make
  sequence numbering robust to skipped lines. Test it.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt now):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test     (rag consumes storage; report
     counts; failures in tests/adversarial/** are reported, not edited)
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check        (ONCE, run_in_background, wait
     for the completion notification; record `uptime` before and after; report hadoop-only
     timing failures separately)
Save outputs and exit statuses under target/p8l1-gates/S2/.

STANDING LIMITS: as in P8-S1. No AWS, network, credentials, data acquisition or spending. Do not
read or touch the other checkouts. Do not write under docs/. Do not commit or push. Never hand-edit
the generated test marker. A denied operation is never retried through another tool.

REPORT: the repository report contract plus, per finding, the change made (file:line) or the
documented decision, the new tests, and exact per-suite counts.
```

## Amendment (orchestrator, sent after dispatch)

Gate amended: no full `sbt check` in P8-S2. It would fail deterministically on the known rag
semantic-context test (only P8-R2 can fix it), so it cannot refresh the marker, and it costs 1-2
hours under the current load. S2 gate = fmt, storage/test, rag/test with exact counts. One
integrated `sbt check` runs after P8-R2. A SubagentStop stale-marker block is quoted in the report,
never worked around.
