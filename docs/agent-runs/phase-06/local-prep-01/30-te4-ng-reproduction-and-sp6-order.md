# TE-4 result: N-g reproduced; SP-6 order (orchestrator)

## TE-4 (test-engineer)

- **File changed:** only `Te1ReaderContractSpec.scala`.
  - **N-f:** the comment was corrected.
  - **N-g:** two new tests were added.
  - The refusal detail now appears in each variant's info line.
- **Command:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt "sparkAnalytics/testOnly scholarchain.adversarial.spark.collab.*"`, run twice. Both runs exited **1**: 66 tests, 64 passed, 2 failed.
- **Log:** `te4-run9.out.txt` (`4429c13e…6ef9`). The orchestrator re-read its two FAILED lines and the `Tests:` line.
- **N-g (CR-4 hypothesis): REPRODUCED by execution.**
  - A legitimate run written by `CollabOutputs.write` under a parent directory named `a b` or `p%20q` gets status **READBACK_FAILED**, so readVerified refuses it with VERIFY_STATUS_NOT_COMPLETE.
  - Manifest evidence:
    - every readback entry has writtenRows equal to readRows;
    - every file is counted as "unread";
    - `differingDistinctRows` equals the table's file count.
  - Diagnostic: on a copy of the run with only the status set to COMPLETE, readVerified ACCEPTS. The false negative is therefore in write's readback file comparison.
  - Mechanism, from reading the code: `filesRead` (CollabOutputs.scala:177–178) builds `new Path(f)` from the URI strings of `df.inputFiles`. Hadoop's string constructor re-escapes `%` (`%20` becomes `%2520`), so the relative paths never match.
  - Classification: **implementation defect, fail-closed** (a false negative; nothing forged is accepted). Owner: spark-engineer.
- **The other variants under SP-5:** V01–V18 are unchanged in code and data.
  - V05 is still ACCEPTED as `_SUCCESS` metadata.
  - The others are VERIFY_UNLISTED_FILE. The directory variants now name the directory first.
- **No assertion was weakened.**

## SP-6 order (spark-engineer)

Constraints as before: `modules/spark/**`; Scala 2.12/core212; no core change; no commit; no marker; no full check; do not edit tests/adversarial/spark; use the sbt waiter.

1. **Fix the file-identity comparison** used by `filesRead` and by every other place that compares Spark's `inputFiles` with the verified set, in write and in readVerified.
   - Both sides must be compared in one canonical form. For example, parse each `inputFiles` entry with `new Path(new java.net.URI(f))`, or compare fully qualified, decoded paths on both sides.
   - Reuse one helper, so that write and readVerified cannot diverge.
   - The paths given to Spark for reading must also be safe for these characters.
2. **TE-4's two N-g tests must pass unedited.**
3. **Add module tests** for run directories whose names contain:
   - a space;
   - `%`, including a literal `%20` and `%25`;
   - `#`;
   - a non-ASCII character.

   Each test checks that write is COMPLETE and that readVerified ACCEPTS with the declared rows. If a character is refused by design, for example by the glob or path-list rule (VERIFY_PATH_INVALID), state that and test the refusal instead.
4. **Show by mutation** that the new tests fail with the old `new Path(f)` comparison.
5. **Confirm** that the closed-world and two-way input-file checks still refuse V01–V18, and keep refusing unread or extra files, under the new comparison.
6. **Gate:**
   - `sbt fmt`;
   - `sbt "sparkAnalytics/test"`, with per-suite counts and the TE suites listed separately;
   - runs A and B with `run-…60690` and `run-…60691`, and `--verify-run` on both.
7. **Report:** write it to `modules/spark/target/phase06-local-run/sp6-report.md` first.

## After SP-6

- If the TE suites pass unedited, test-engineer needs no further round.
- Then freeze the tree and run the full `sbt check`.
- Then CR-5 reviews the SP-5, TE-4 and SP-6 delta against `frozen-tree-final.sha256`.
