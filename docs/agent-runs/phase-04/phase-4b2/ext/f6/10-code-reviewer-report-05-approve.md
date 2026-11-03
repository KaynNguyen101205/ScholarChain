# code-reviewer report 05: JOBS.md D1 and R2 correction (stored verbatim by the orchestrator)

Agent `abe72cd0d8cd182a3`, work order 4B2-F6-REVIEW-2, sent by message after `09`. This report is appended; report 04 (`08`) is unchanged.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B2-F6-REVIEW-2. A narrow, read-only check of the JOBS.md correction made under ext/f6/09 for D1 and R2 from report 08 (report 04 of this review series). Build variant: modules/hadoop, Scala 3, documentation only. The Scala boundary is untouched.

VERDICT: APPROVE

D1 is closed, the R2 wording is accurate, and the evidence holds. This is not human acceptance, and I do not claim Phase 4 is complete.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read and Grep only.

1. JOBS.md now matches the code.
   - :269 now says "any non-fatal exception (`scala.util.control.NonFatal`)", followed by "A fatal throwable is not caught: see Crashes below". This matches every catch on the settle path in PipelineDriver.scala: `case NonFatal` at 1094, 1108, 1129, 1171, 1201, 1204, 1207 and 1063.
   - :298 (Crashes) names OutOfMemoryError, other VirtualMachineError, LinkageError and InterruptedException as propagating out of `DblpPipeline.run` with the commit left in place.
     - All of these are excluded by `scala.util.control.NonFatal`, which also excludes ThreadDeath and ControlThrowable.
     - "Such as" makes the list examples rather than a complete set, so it is correct.
   - :285 now limits "no stray outcome text" to refusals by the pre-check. This matches `writeAtomically`: the first `exists` check (PublicationGate.scala:132) comes before `create(temporary, false)` (:134).
   - It also says a failure after the temporary file exists leaves `_run-outcome.json.tmp` in place, holding the text or part of it. That matches the code: the write, the second `exists` check (:137) or the rename (:138) can each throw with the temporary file left behind.
   - The failure outcome then written by `writeFailureOutcome` (D:1043-1063) cannot be created. The cause is either the occupied temporary name, through `create(..., false)`, or the pre-check if the target appeared in the meantime. Either way it is caught and reported as not written. The text names only the first cause, but its conclusion holds in both cases.
   - "Nothing removes the temporary file" is true: no code deletes it.

2. Nothing else in JOBS.md changed in meaning. I read lines 264-308 in full; the only changes are the three sentences above. Every section heading sits at the same line number as in my previous review: rule 4 at :245, Settling at :267, the Crashes bullet at :298, and Completion schemas at :303. That fits an edit confined to those single-line paragraphs. No isolation or new guarantee is claimed: :295 "They are not isolation" and :301 are unchanged.

3. The evidence holds.
   - raw/f3-2/f3-check-2.exit.txt reads `exit=0`. The log shows markTestRun: contractTests 541, core 1052, core212 1052, hadoop 572, sparkAnalytics 5, all Passed, then `[success] Total time: 94 s`.
   - gates/f3-2/f3-check-2.diff.txt is empty. The post snapshot has 196 paths, and the pin file has 2 lines (the expected pair).
   - Against gates/f3/f3-check.post.sha256, JOBS.md differs (d1d8c161… becomes 401073c3…). Everything I checked is identical: PipelineDriver.scala, PublicationGate.scala, LocalPipelineRunner.scala, PostCommitWithdrawalSpec.scala, AdversarialPipelineChild.scala, DblpPostCommitFailureAdversarialSpec.scala, HadoopTestWiringSpec.scala, build.sbt, project/versions.properties and core Wire.scala. I did not compare all 196 lines one by one.
   - raw/final-runs-5/exits.txt: pre, export, real, fixture and post all exit 0. gates/final-runs-5/final-runs-5.diff.txt is empty. That post snapshot has 196 paths, and its JOBS.md, PipelineDriver and PublicationGate hashes match f3-check-2's.
   - final-runs-5-verify.txt: real 18 of 18 and fixture 16 of 16 listed files verified, budgets 38 = 38 and 5 = 5, no problems, and no `.revoked` entry.
   - Both runs' .out.txt files show SUCCEEDED, exit 0, `pairs.published=true` and `run.completion=COMMITTED`.
   - I cannot recompute any SHA-256 values.

FINDINGS: none.

CARRIED, unchanged:
- R1 (the commit rename's copy-then-delete fallback) and R3 (no end-to-end test of withdrawal after a late breach), from report 04;
- F5, LOW;
- G1 and G2 remain open;
- the F2 limit (a file restored during J01 passes both checks);
- the concurrent-reader window and crash exposure, as documented;
- the residues awaiting the human.

TEST RESULTS: none run by me. f3-check-2 and final-runs-5 were observed from their exit files and logs.
VALIDATION RESULTS: all three items were verified against the cited lines and files.
ASSUMPTIONS: the NonFatal semantics come from the Scala standard library's documented behavior.
RISKS: the carried items above.
MANUAL ACTION REQUIRED: human review.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator records the disposition and the archive, then stops for external review.
```

**Orchestrator note.** The orchestrator recomputed the comparison of all 196 lines that the reviewer did not make. It ran `diff` between `gates/f3/f3-check.post.sha256` and `gates/f3-2/f3-check-2.post.sha256`, which showed exactly one differing line, `modules/hadoop/JOBS.md`. It also checked `final-runs-5.post.sha256` against `f3-check-2.post.sha256` with `cmp`: they are equal byte for byte.
