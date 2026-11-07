# 4J-D final review 01 (code-reviewer, 4J-D-REVIEW-FINAL): REQUEST_CHANGES; stored by the orchestrator

**Target:** the 100-path 4J-D delta (`gates/4j-d/delta-paths-4j-d.txt`, `delta-4j-d.sha256`).

**Report contract:** STATUS: COMPLETE; FILES CREATED: none, FILES MODIFIED: none; no command run; no forbidden path read.

## Confirmed by the reviewer

- **Conformance:**
  - stage 1 follows S-3 exactly;
  - stage 2 is a names-only, raw-filesystem B-7 (b) listing;
  - stage 3 is a full outer join;
  - stage 4 decodes with `core212` codecs, with B-12 complete;
  - stage 5 count ties;
  - stage 6 covers `12` §8 step 6 and B-14;
  - the read API is `binaryFiles` on manifest-listed paths only;
  - no `maskedDigest`.
- **The no-collect proof is sound:**
  - the result-stage call-site allow-list expects exactly 22 jobs;
  - the positive control is in a separate group;
  - the bounded wait is correct;
  - no helper hides an action;
  - the C-5 deny-list grep (extended) has no RDD-action hits. `previous.foreach` at `:214` runs on a local `Vector`.
- **The class-load probe** checks the driver and 4 tasks, with positive controls. `sparkAnalytics` depends only on `core212`.
- **The fixtures:**
  - exactly the closed set (37 + 61 files);
  - provenance accurate: the sample and DTD hashes, relative paths, the pre-repair uncommitted-tree origin, the H-A and H-B attribution;
  - the tests touch only copies.
- **Counts and semantics** are distributed and in the ordered sequence. S2 10/25/25/38 and S1 32/43/43/239, with the per-work semantics proved.
- **Rulings:**

  | Decision | Ruling |
  |---|---|
  | A1 | accepted |
  | A2 | accepted; carry the code difference with the gate |
  | A3 | conforms to B-2.2; test it (F-4) |
  | A4 | conforms |
  | A5 | accepted as a fail-closed precondition; test it and document it (F-3) |
  | A6 | accepted; fix the doc (F-3) |
  | A7, A8 | accepted |
  | R5 | accepted |

  **None changes the frozen contract, graph semantics or evidence permissions.**

## Findings

| # | Severity | Finding | Disposition |
|---|---|---|---|
| **F-1** | MEDIUM | **Two required stage-6 checks have no isolating test.** Removing the per-work year check (`GraphExportReader.scala:794-797`) or the multiplicity check (`:792-793`) leaves all 70 tests green | **Repair:** add the two isolating cases. Year: S2 `teams/year=2017` moved to 2016, consistently. Multiplicity: a duplicated authorship line with the counts raised. Both expect `CROSS_TABLE_MISMATCH` |
| **F-2** | MEDIUM | **The exposed rows are not tied to the hashed bytes.** Stage 3 (`:430-436`) and stage 4 (`:636-641`) are two separate reads. A file-only rewrite in between is accepted. R2 (`:132-136`) re-reads evicted blocks without checks. **HUMAN-STOP-1 if carried** | **Repair (preferred, so no human stop):** hash each file inside the stage-4 decode read (`decodeFile`) against the manifest's `(bytes, sha256)`, and use those digests as stage 3 (one read, stage order unchanged). A mismatch on recompute fails the job closed. Test: change a file after `open`, force a recompute, and expect a failure |
| F-3 | LOW | A5 is untested. The scaladoc ("every other outcome is the Either") contradicts A6: I/O exceptions escape, for example a bad manifest `.crc` | **Repair:** add the A5 test, and correct the doc |
| F-4 | LOW | A3's wider scope is untested (`_other.tmp` should give `AMBIGUOUS_COMPLETION`). There are no combined-fault order tests for stage 2 or stage 4. The A1 bounds are untested | **Repair:** the A3 case and one combined case each for stage 2 and stage 4. The bound tests are optional |
| F-5 | INFO | `se1/greps.out.txt` records `<deny-list>`, not the literal pattern | **Repair:** record the literal pattern in the evidence |
| F-6 | INFO | `framedLines` holds a whole file in executor memory, which is fine within 64 MiB and should be revisited before the 100k run. Spec temporary copies accumulate under `target/` | **Carry,** with the 100k decision. Cleanup is not authorized |

**HUMAN-STOP flags:** only HUMAN-STOP-1, and only if F-2 is carried. **The orchestrator routes F-2 to repair, so no human stop arises.**
