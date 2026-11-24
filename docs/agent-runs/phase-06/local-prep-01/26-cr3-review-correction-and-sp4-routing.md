# CR-3 code-reviewer verdict, correction to record 25, and the SP-4/TE-3 routing (orchestrator)

## CR-3: REQUEST_CHANGES

- **Method.** Read-only (Read, Grep, Glob). No commands were run.
- **Scope.** The final diff: build.sbt and .scalafmt.conf, modules/spark/**/collab, and tests/adversarial/spark/**.
- **Overall.** No correctness or data-loss defect was found in the reader, the publication path, the fixture-rule code or the integration stamping. Verified as claimed:
  - FX-COMPLETE-WORK-1 is consistent across the constants, the manifest, the summaries and the tests. R4, R5 and R6 are implemented and tested independently.
  - Reader inventory:
    - closed-world;
    - one recursive listing at every depth;
    - narrow metadata;
    - explicit-path reads;
    - materialization between two digest passes;
    - row-count, schema and provenance checks by count only;
    - non-COMPLETE status refused;
    - write publishes COMPLETE last.
  - Integration stamping:
    - the run is never labelled "integrated";
    - gates G1–G6 are listed;
    - REAL input with the fixture rule is refused unless authorized;
    - the CLI's real mode is unavailable.
  - F2–F6 are resolved. N3 (partial), N5, N7, N8 and N9 are honestly open.
  - The only production collect is the bounded digest list. The no-broadcast setting holds. AqeOnSpec compares AQE on and off.
  - TE independence holds. Nothing is pending or ignored. TE-2b's edits match the contract and were not weakened.
  - Ownership and boundaries hold: modules/core and GraphExportReader are unchanged, there is no Phase 5 import, sparkAnalytics is Scala 2.12 on core212, and the added roots are Test-only.

### Blocking finding

**B1 (MEDIUM).** No test asserts three of the new fail-closed branches:
- `write` publishing `VERIFY_FAILED` (CollabOutputs.scala:237–247);
- `VERIFY_CHANGED_DURING_READ` (:635–637);
- `VERIFY_UNREAD_FILE` (:606–615 and :226–228).

The existing tests would still pass with any of these branches disabled:
- KnownGraphSpec's delete-after-return test passes because of materialization alone.
- TE's "publication-after" test asserts only `!(COMPLETE && forged > 0)`.
- The digest-job tests count jobs only.

`VERIFY_FAILED` appears in te2b-run6.out.txt:89 only as printed information. Nothing asserts it.

### Non-blocking findings

| ID | Finding |
|---|---|
| N1 | A work whose mention rows are all integrity-rejected gets `[INTEGRITY, NO_AUTHOR_MENTIONS]`. NO_AUTHOR_MENTIONS is computed from valid mentions only. Separately, duplicate rejected rows of one mention repeat its ID in `integrityRejectedMentionIds` and inflate the count. |
| N2 | The `inputFiles` check runs in one direction only, and on a frame other than the materialized one. readVerified does not refuse glob metacharacters in the run path; write does. The run still fails closed, but under a less accurate refusal code. |
| N3 | A declared-empty table (`files: []`) whose whole directory, `_SUCCESS` included, was deleted still verifies. |
| N4 | The fixture-rule gate refuses only on an exact `REAL_SAMPLE_DERIVED`. A RESOLUTION mapping over input of any other class gets `UNCLASSIFIED` and passes unrefused. Unreachable today. |
| N5 | TE's Run A/B test reads build output behind `assume`, so in a clean checkout it is CANCELED. |
| N6 | readVerified runs materialization, counts and footer jobs inside `DigestJobGroupId`, and no job-recording test covers readVerified. A stale manifest `.crc` throws ChecksumException where a refusal belongs. A symlink cycle is not handled (not executed). |
| N7 | Nits: `s2-fixture-mapping.tsv:4` still names FX-COMPLETE-WORK-0. A TE test name says "one digest collect" while the test asserts 2. |

## Correction to record 25 (author: orchestrator)

Record 25 says, in its TE-2b section, that `VERIFY_CHANGED_DURING_READ` was "Not exercised by test-engineer. … spark-engineer's own spec covers it". **That is false.** The orchestrator relayed TE-2b's statement without checking it. Record 24 describes only a spec that deletes files after readVerified returns, and that spec passes from materialization alone. Record 25's dispositions for F1b ("TE 'F1 time-of-check'; SP specs") and P1 ("TE 'publication-after' → VERIFY_FAILED") overstate what the tests assert, in the same way. The code paths exist, but no test protects them against regression. Record 25 is not edited.

## Cancelled full check (run 2)

- **Command.** `timeout 9000 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, started 2026-11-13T10:45:00-06:00.
- **Cancelled by the orchestrator** with TaskStop after CR-3 returned REQUEST_CHANGES. The tree was no longer frozen, so a pass could not have certified the final state.
- **No exit code.** The marker was not written and is still dated 06:42:48.
- **Partial log.** `full-check-2-cancelled.out.txt` (`94e0646c…213f`).
- **One failure observed before the cancellation:**
  - Spec: `hadoop` `OrcidCandidateBoundarySpec`, "the same upstreams without ORCID still give a candidate run that SUCCEEDS".
  - Result: `Expected Succeeded, but got Failed the run stopped on RuntimeException (OrcidCandidateBoundarySpec.scala:37)`.
  - `modules/hadoop` has no change in this worktree (`git status` is empty for it).
  - The same spec passed in full check run 1 (record 20).
  - A Phase 5 JVM was running in `~/ScholarChain` at the time.
- **Classification:** a baseline intermittent failure, not diagnosed. Owner: hadoop-engineer. It is like the record 06 intermittents. It is not caused by Phase 6 changes, and Phase 6 work makes no change to it. The final check will show whether it recurs.

## Orchestrator rulings

- **R3 meaning (CR-3 N1).** Record 21's text says "a work with no author-mention rows". The orchestrator applies it literally: NO_AUTHOR_MENTIONS applies only when the work has **zero mention rows of any validity** in the input. A work whose rows are all integrity-rejected has mention rows. Its reasons are `[INTEGRITY]` only, with every rejected mention ID recorded.
  - Per-reason mention IDs are distinct mention IDs.
  - Counts are distinct mentions per class.
  - Every rejected row stays in rejected-records.

  This is the orchestrator's literal reading of the human's text, listed for the human acceptance review.
- **N3.** This is a direct requirement of record 21: "A missing or unexpectedly empty table cannot masquerade as a valid empty result". It is repaired now, not deferred.
- **N2, N4, N6 and N7.** These are local correctness and hygiene items, cheap enough to repair now.
- **N5.** test-engineer makes the 19/18 validation self-contained. The test against on-disk run artifacts stays as an additional check.

## SP-4 order to spark-engineer

Owned paths only: `modules/spark/**`. The constraints are unchanged:
- sparkAnalytics, Scala 2.12, core212;
- no modules/core change;
- no commit, no marker, no full check;
- do not edit tests/adversarial/spark;
- use the sbt waiter.

1. **B1.** Add deterministic module tests that fail if the branch is removed:
   - (a) `write` returns `VERIFY_FAILED` with `publication.verified = false`, and the late file is not listed, when a file appears between the readback and the second listing.
   - (b) `VERIFY_UNREAD_FILE`: a manifest that lists, with its correct digest, a file Spark hides (for example `.x.parquet`), in a table that also has visible files.
   - (c) `VERIFY_CHANGED_DURING_READ`, made deterministic, for example by:
     - a test-only Hadoop FileSystem under a test scheme that changes a file's bytes on the N-th open; or
     - an injectable hook between materialization and the second digest pass. It must be test-only, and inert unless set.

   If (c) cannot be made deterministic, say exactly why. Then record it as an untested branch rather than adding a vacuous test.
2. **N1.**
   - Literal R3: NO_AUTHOR_MENTIONS only for zero mention rows of any validity.
   - Distinct mention IDs per reason, and distinct counts.
   - Tests: an all-rejected work gives `[INTEGRITY]` only. Two rejected rows of one mention give one ID and a count of 1.
3. **N2.**
   - Check `inputFiles` against the verified set in both directions, on the frame that is actually materialized.
   - Refuse glob metacharacters in the run path in readVerified.
   - Test both.
4. **N3.**
   - Every declared table must have its directory and `<table>/_SUCCESS` present, including tables declared empty. Otherwise refuse with `VERIFY_MISSING_FILE` or a specific code.
   - Test: a deleted empty-table directory is refused, and a legitimately empty table is accepted.
5. **N4.**
   - Refuse whenever `mapping.kind` is RESOLUTION and the fixture rule is in force without authorization, whatever the input class.
   - Also refuse `UNCLASSIFIED`.
   - Test it.
6. **N6.**
   - Use a separate job group for readVerified's verification jobs, so that `DigestJobGroupId` means digest collects only.
   - Add a job-recording test showing that readVerified collects no graph data.
   - A ChecksumException on the manifest becomes a refusal: `VERIFY_MANIFEST_MALFORMED` or a digest code.
   - Symlinks: refuse any symlink found in the listing, or document why not. Add a test if it is feasible on the local FS.
7. **N7.** Fix the stale `FX-COMPLETE-WORK-0` comment in `s2-fixture-mapping.tsv`.
8. **The 18-table contract.** Make sure a self-contained module test runs readVerified on an S2-style run (18 tables), not only on the on-disk artifacts.
9. **Gate.**
   - `sbt fmt`, then `sbt "sparkAnalytics/test"`. Report per-suite counts, with TE suites listed separately, and any TE assertion that broke.
   - Rerun local runs A and B with new IDs, `run-…60686` and `run-…60687`, then `--verify-run` on both.
10. **Report.** Write it to `modules/spark/target/phase06-local-run/sp4-report.md` first, then hand back.

## TE-3 order to test-engineer (after SP-4)

1. "publication-after" must assert `status == VERIFY_FAILED` and `publication.verified == false`. It must also assert that readVerified on that run refuses with `VERIFY_STATUS_NOT_COMPLETE`.
2. Make the Run A 19-table / Run B 18-table validation self-contained, by building both kinds of run in the suite. Keep the on-disk check as extra evidence.
3. Rename the "one digest collect" test.
4. Optional, independent: the R3 literal reading, using an all-integrity-rejected work.
