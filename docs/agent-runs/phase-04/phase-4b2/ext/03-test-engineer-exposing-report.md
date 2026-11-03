# test-engineer exposing report, work order 4B2-EXT-TEST-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE. As the order expected, the new regressions fail now and expose EXT-1 and EXT-2. I kept those failures. Both defects belong to hadoop-engineer.
OWNER: test-engineer
WORK ORDER: 4B2-EXT-TEST-1 (resumed after the rate-limit cut). Target: tests/adversarial/hadoop in the hadoop Test configuration, Scala 3, against core. I edited only files under tests/adversarial/hadoop/**. I deleted nothing, ran no mutation, and did not run the full check.

FILES CREATED (in tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/):
- DblpFinalizationBreachAdversarialSpec.scala (EXT-1, 2 tests). It wraps J08's JobControl in FillBeforeFinalCheckControl. On the first successful `succeeded` call, the driver's last call before its final job check, the wrapper waits on conditions, not time, until no regular file is left under <runDir>/hadoop-tmp and two consecutive walks of the run directory agree (a finished run's hadoop-tmp was observed to hold only directories). It then writes a filler so the run directory's walked total is exactly maxWorkDirBytes - margin. Breach test: margin 64, maxWorkDirBytes 4 MiB; it requires BOUND_EXCEEDED, a nonzero exit, pairsPublished false, and refusal by both openPairs and open on J08's output. Control: margin 1 MiB; it requires SUCCEEDED, exit 0, 4 pairs accepted by the gate, and open on J08 accepted.
- DblpManifestSchemaAdversarialSpec.scala (EXT-2, 5 tests), built on copies of a real published run:
  - Control 1: the unedited run is accepted. Each run-completion completionSha256 equals the SHA-256 of that job completion's bytes, which the test checks instead of assuming. Re-rendered manifests with no change in meaning are accepted for J01, J08 and the run completion.
  - Control 2: files: [] on a J01 output that holds only _SUCCESS and its manifest is accepted. inputs: [] is measured only.
  - J01 through open: 13 edits each to inputs and to files: the array replaced by [null]; appended null, a number, a string, true, [] or {}; a mixed array with null first and a number last; an appended copy of a valid member that lacks path, bytes or sha256, or has bytes as a string or sha256 as a number.
  - J08 through openPairs: the same 26 edits, with the run completion's J08 entry re-pointed at the edited manifest's SHA-256 in each copy.
  - Run-completion jobs through openPairs: 10 edits: appended null, a number, a string, true or {}; a mixed array; a copy of the J08 entry that lacks job, or lacks completionSha256, or has completionSha256 as a number, or has job as null.
  - Each case asserts refusal and only measures the reason code.
FILES MODIFIED: HadoopTestWiringSpec.scala (two entries added).

COMMANDS RUN (repository root, Java 17, offline wrapper, one sbt at a time; logs in modules/hadoop/target/x1-logs/): dev-01 (compile error in the test, fixed); dev-02 (11 passed, 4 failed); listings of the repository root and /tmp/hadoop before and after the gate; bash $G $O x1-expose pre (exit 0); offline-sbt.sh "hadoop/testOnly scholarchain.adversarial.hadoop.DblpFinalizationBreachAdversarialSpec scholarchain.adversarial.hadoop.DblpManifestSchemaAdversarialSpec scholarchain.adversarial.hadoop.HadoopTestWiringSpec" > x1-expose.out.txt with exit recorded (exit=1); bash $G $O x1-expose post (exit 0); then read-only hadoop/Test/scalafmtCheck (exit 0).

TEST RESULTS (x1-expose): 11 succeeded, 4 failed, 0 [warn] lines. HadoopTestWiringSpec 8/0; DblpFinalizationBreachAdversarialSpec 2/1; DblpManifestSchemaAdversarialSpec 5/3.
Failing now, owner hadoop-engineer:
- EXT-1, "a breach caused only by finalization after J08's last check is BOUND_EXCEEDED, with no pairs": outcome SUCCEEDED, exit 0, pairsPublished true. Margin 64, limit 4,194,304: before the filler 16,914 bytes; filler 4,177,326; at the last job check 4,194,240 (limit - 64). Written after that check: J08 job-completion.json 560 bytes, run-completion.json 520 bytes, run-outcome.json 3,893 bytes. Total without the outcome file 4,195,320; final total 4,199,213. The driver itself recorded peak 4,195,320 and overshoot 1,016, yet reported success. The control (margin 1,048,576) passed: 3,145,728 at the check, final total 3,150,701, SUCCEEDED.
- EXT-2, J01: 13 of 26 invalid manifests accepted by open: every null, primitive, nested-array and mixed member of inputs, and of files except files replaced by [null].
- EXT-2, J08: 13 of 26 accepted by openPairs, the same pattern.
- EXT-2, run completion: 8 of 10 accepted by openPairs: null, number, string, true, mixed, {}, a J08 copy lacking job, and a J08 copy with job: null.
Passing now: the EXT-1 control and both EXT-2 controls. Already refused: every incomplete or wrong-type object member in J01 and J08 inputs and files (MALFORMED_MANIFEST); files: [null] (UNLISTED_FILE, masked rather than caught by schema checking); a run-completion J08 copy lacking completionSha256, or with it as a number (COMPLETION_MISMATCH).

VALIDATION RESULTS: hash pre paths=192 (t2's 190 plus 2 new files), pin-differences=2 (the expected pair); post identical=yes, sha256-of-snapshot=f72f087090ff671fea221d96ba9326c7cc6c0c3aab41f92c6e11ea288fc157aa, diff 0 bytes. Against the t2 post snapshot, only HadoopTestWiringSpec.scala changed hash and two paths were added. Repository root (28 entries) and /tmp/hadoop (139 lines) byte-identical before and after.

ASSUMPTIONS: the EXT-1 filler size comes from the test's own walk; its correctness rests on the two conditions, not timing; the re-walk loop has no sleep, is bounded at 120 s, and settled in 2 walks both times. The breach test asserts BOUND_EXCEEDED but not peak > limit, because a repair that accounts for metadata before writing may never exceed the limit. Whether a valid empty files array is accepted follows design section 7 rules 1 to 3; inputs: [] is not fixed by the specification and is measured only.
RISKS: the EXT-1 trigger relies on `succeeded` being the driver's last call before its final job-level check; if a repair moves the check, the margin arithmetic needs review. files: [null] is refused only through UNLISTED_FILE. sbt check fails until the repair.
BLOCKED-ON OWNER: hadoop-engineer (EXT-1, EXT-2).
NEXT GATE: hadoop-engineer repair, then the integrated Java 17 offline check, then code-reviewer.

---

Orchestrator verification: x1-expose exit=1; pre and post snapshots identical, SHA-256 f72f0870...57aa; exactly four FAILED lines (log lines 23, 91, 93, 95); 11 succeeded, 4 failed. The ADVERSARIAL-MEASURE ext1 lines match the sizes above. Evidence copied to ext/gates/x1/ and ext/raw/x1/.
