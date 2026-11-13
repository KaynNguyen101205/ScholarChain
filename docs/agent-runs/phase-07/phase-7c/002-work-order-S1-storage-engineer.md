# Record 002: work order S1 (storage-engineer), dispatched 2026-11-13

- The orchestrator dispatched it after record 001 was written.
- The dispatched text is summarized faithfully below. Its specification is record 001 §2 and §4, by
  reference.

**Specification.** Record 001 §4.1-4.8.
- Module tests must cover §5.2.
- Free choices (type names, key encoding, component grammar) must be documented in scaladoc and in
  STORAGE.md, and stated in the report.
- Reuse the existing primitives.
- Do not modify `Writers.scala` or any other existing source file. If needed, track "observed FREE on
  this invocation's first read" in a separate bounded loop that uses the same `Retrier`.

**Paths, and nothing else:**
- `modules/storage/src/main/scala/scholarchain/storage/dynamodb/LoadLocks.scala` (new);
- `modules/storage/src/test/scala/scholarchain/storage/dynamodb/LoadLocksSpec.scala` (new);
- `modules/storage/STORAGE.md` (only a new "Load locks" section).

Any other path is a stop condition, reported as BLOCKED-ON.

**Constraints:**
- No RunLedger transition changes and no existing test or golden changes.
- No wiring, guard or descriptor.
- No writes outside the project root by any tool, including Bash. No log files: command output goes
  in the report.
- A guard block means stop and report, without retrying.
- No AWS, network or credential access.
- No git add, commit, stash, checkout or restore.
- One sbt process at a time, on JDK 17.

**Gates, run by the agent:**
1. `scalafmtOnly` on the two Scala files.
2. `storage/scalafmtCheckAll` and `storage/Test/scalafmtCheckAll`.
3. `storage/testOnly scholarchain.storage.dynamodb.LoadLocksSpec`.
4. `storage/test`.
5. `git status --porcelain` and `git diff --stat`.

The agent does not run the full `check`.

**Baseline for comparison:** HEAD `9dd4f11`. `modules/storage/STORAGE.md` SHA-256 before S1:
`aea438e43ccd591af762e0a304a53c05ec21ac03df438efe0c0fcdeb6884282b`.
