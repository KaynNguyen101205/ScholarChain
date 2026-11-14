# CR-4 code-reviewer verdict, and the SP-5/TE-4 routing (orchestrator)

## CR-4: REQUEST_CHANGES

- **Method.** Read-only (Read, Grep, Glob), with no commands. The reviewer relied on `sp4-mutation.log.txt` for the mutation evidence.
- **Scope.** The frozen diff after SP-4 and TE-3. Snapshot `frozen-tree-final.sha256` (`2deb2973…0c66`, 139 files).

### Resolved (verified in code)

- **CR-3 B1.** Each of the three branches now has a test that fails when the branch is removed:
  - write's `VERIFY_FAILED` (ReaderHardeningSpec :92–151, and TE's publication-after at :496–543);
  - `VERIFY_UNREAD_FILE` (:155–194);
  - `VERIFY_CHANGED_DURING_READ` (:198–221).
- **The seam.** `afterMaterializationHook` is a no-op unless set, has no production assignment, is reset in `finally`, and runs under forked tests with parallel execution off.
- **CR-3 N1–N7.** Resolved as ruled in record 26.
- **TE-3.** The self-contained 19/18 test, and the test for a declared-empty table's directory and `_SUCCESS`.
- **No other regressions.** Closed-world inventory, publication order, FX-COMPLETE-WORK-1 labels, integration stamping, the single collect, nothing pending or ignored, no weakened assertions.
- **Boundaries hold.**

### Blocking finding

**B2 (MEDIUM-LOW).** A regression introduced by the SP-4 repair of N1. Owner: spark-engineer.

- **Cause.** `integrityRejectedMentionCount` is `countDistinct(mentionId)` and the IDs are `collect_set(mentionId)` (CollabGraph.scala:605–611). Both ignore nulls.
- **Reachable input.** A row with a null mentionId and a non-null workId is rejected as `INVALID_MENTION_ID` (:436). The left joins at :432–433 keep it.
- **Effect.** The work gets a rejected count of 0, so R1 does not fire. It has a row, so R3 does not fire either. The work stays INCLUDED with a truncated team.
- **Why the invariant misses it.** The invariant (:691–697) uses the same count.
- **Reachability.** No current producer emits a null mentionId. The public `CollabGraph.build` admits one, and the code explicitly defends against it.
- **Orchestrator verification.** Read CollabGraph.scala:428–440, :600–630 and :688–698. The cause is confirmed.

### Non-blocking findings

| ID | Owner | Finding |
|---|---|---|
| N-a | spark-engineer | write's own unread-file branch (CollabOutputs.scala:226–228, giving READBACK_FAILED) is untested. Defense in depth: readVerified would still refuse. |
| N-b | spark-engineer | The guarantee "nothing else is in the run directory" is overstated. `listAll` lists files only, so an empty extra directory is accepted. No data can be read from it. |
| N-c | spark-engineer | The KDoc order of step 0 (glob, then symlink) differs from the code (glob, then manifest, then symlink). |
| N-d | spark-engineer | `private[collab]` is public in bytecode, so "cannot be set from outside" holds for Scala source only. |
| N-e | spark-engineer | The exit-code doc (CollabGraphJob.scala:35) omits VERIFY_FAILED. The behaviour is correct: exit 1. |
| N-f | test-engineer | The comment at Te1ReaderContractSpec:497–499 says the plant lands "before the digest listing". It lands between the first and second listing. |
| N-g | test-engineer | **Unverified hypothesis.** A run path containing a space or `%` may make `inputFiles` URI strings differ from the verified paths. That would fail closed as VERIFY_UNREAD_FILE or READBACK_FAILED. Check it by execution. |

## Cancelled full check (run 3)

- **Command.** `timeout 9000 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, started 2026-11-13T12:02:47-06:00.
- **Cancelled.** The orchestrator stopped it with TaskStop after CR-4's REQUEST_CHANGES, because the tree will change.
- **Result.** No exit code, and no `*** FAILED` line before the cancellation. The marker is unchanged (06:42:48).
- **Log.** `full-check-3-cancelled.out.txt` (`123cab19…5d72`).

## Orders

### SP-5 (spark-engineer)

Constraints as before: `modules/spark/**`, Scala 2.12/core212, no core change, no commit, no marker, no full check, do not edit tests/adversarial.

1. **B2.**
   - Decide R1 from the **row** count of integrity-rejected rows per work, nulls included, for example a new `integrityRejectedRowCount` column. Use the same value in the invariant.
   - Keep distinct non-null IDs and distinct counts for reporting.
   - Record a null-ID row in the evidence so it is not invisible, for example a count of null-ID rejected rows. The precise form is the implementer's choice; state it.
   - Add a module test: a work with one valid ACCEPTED mention and one null-mentionId row is EXCLUDED with R1, the invariant holds, and the rejected record is present.
   - Show by mutation that the test fails under the SP-4 behaviour.
2. **N-a.** Add a test for write's unread-file branch: a hidden `.x.parquet` planted under a table before the first listing gives READBACK_FAILED. Show by mutation that it fails when the branch is removed.
3. **N-b.** Either refuse unexpected directories, including empty ones (closed world on directories), or correct the guarantee text. Prefer refusing. Legitimate partition directories of a partitioned table must still pass.
4. **N-c, N-d, N-e.** Correct the docs to match the code.
5. **Gate.**
   - `sbt fmt`, then `sbt "sparkAnalytics/test"`, with per-suite counts and TE suites listed separately.
   - Local runs A and B with `run-…60688` and `run-…60689`, and `--verify-run` on both.
   - The report goes to `modules/spark/target/phase06-local-run/sp5-report.md` first.

### TE-4 (test-engineer, after SP-5)

1. **N-f.** Fix the comment.
2. **N-g.** Test the hypothesis by execution: write and readVerified a run under a path containing a space and a `%`. Report the outcome. If it fails, classify it, keep the failing test, and route it.
3. Run the four TE suites.

### After both

1. Freeze the tree.
2. Run the full `sbt check`.
3. Run CR-5, limited to the SP-5 and TE-4 delta, plus confirmation that nothing else changed against `frozen-tree-final.sha256`.
