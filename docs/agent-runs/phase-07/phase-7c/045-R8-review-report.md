# Record 045: R8 code-reviewer verdict on the WO-7C-4 delta (read-only)

Received 2026-11-14.
- The reviewer used only Read, Grep and Glob. It ran no commands, did not observe the tests, and did
  not recompute hashes.
- The findings are reproduced in full below. The answers are condensed by the orchestrator.

**VERDICT: APPROVE.** The reviewer found no correctness, data-loss or security defect. There are four
Low findings.

## Answers (condensed)

1. **Release path.**
   - `execute` never writes a binding and never calls `createIndex`. Its only object write is the
     pointer (`CrossStore.scala:119-120`, `GuardedRun.scala:924`).
   - `pinBindings` only reads (`GuardedRun.scala:766-808`).
   - `VectorLoader.load` makes reads only (`checkBinding` at `:237-281`, `checkIndex` at `:218-232`).
     It rejects on a missing target and blocks every vector (`:404-421`). `ensureIndex` is removed.
   - No provisioner remains in main source. The only `createIndex` is the existing port trait and its
     fake.
2. **Binding v2.**
   - The reader is strict. Fields must match exactly, every field is validated, fingerprints are
     checked for syntax only, the bytes must be canonical, and v1 or unknown schemas are refused
     (`IndexBinding.scala:79-300`).
   - The location is keyed by bucket and index.
   - Generation and model fingerprint are separate fields. Nothing is imported from Phase 8.
3. **Pins.**
   - `run-targets-v2` is written create-only, only while PLANNED, and before any lock (`:956-987`).
   - The pin is the SHA-256 of the bytes actually read (`:801`). The etag is excluded from the
     content hash.
   - `checkRecorded` refuses a v1 record and any change to resources, release or pins (`:821-861`).
   - Terminal cleanup releases only the recorded v1 or v2 resources.
   - The R7 rules and R7-1 are unchanged.
4. **Strict guard.**
   - The order is acquire, then `checkProvisioned`, then `verifiedStagesPresent`, then `publish`. No
     data write, S3 staging included, happens before the guard passes.
   - `getIndex` comes first:
     - `None` gives TARGET_UNAVAILABLE;
     - `Left` gives READ_FAILURE.
   - The binding is checked, and the observed definition is compared with both the plan and the
     binding.
   - `getVectors` runs only after the definition matches. The ownership and collision checks are
     unchanged.
   - An empty index passes. The standalone `check` is unchanged.
5. **Publication boundary.**
   - `verifyPresent` runs for every stage before LOADING→VALIDATING and again before
     VALIDATING→PUBLISHED (`CrossStore.scala:281-317`).
   - On failure the run moves to FAILED through an allowed transition. There is no PUBLISHED
     transition and no pointer, and the locks are kept.
   - No VERIFIED stage is skipped without content verification.
   - **Open point 5 is accepted.** The VALIDATING branch does not rerun the strict guard. It makes no
     data write, `checkRecorded` pins the release and digests, and `verifyPresent` re-reads the index,
     the binding (exactly) and every content hash. Those hashes include `runId`.
6. **The I1 observation.** It is consistent with E3: a same-name recreation with identical binding
   bytes cannot be told apart from the original. The FAILED stage had no verified content to lose,
   and both pre-publication checks prove the reloaded content. **However, STORAGE.md overstates the
   guarantee (R8-1).**
7. **Tests.**
   - Case 1, Case 2 (I1-I3), E7 and the `verifyPresent` spies are all present.
   - The `assertGuardBeforeData` relaxation keeps its intent.
   - The S10 baseline repair keeps its intent.
8. **STORAGE.md.** Mostly accurate. The exceptions are R8-1 and R8-2.
9. **Scope.** Only the listed paths changed. There is no change to RunLedger or the port traits.

## Findings (verbatim)

**R8-1 | Low | `modules/storage/STORAGE.md:2051-2052, 2059-2060`**
- **Defect:** the document says "A recreated *empty* index is detected" and "A different physical
  index always needs a new run". Neither holds unconditionally:
  - detection happens only when the vector stage is already VERIFIED (`verifiedStagesPresent`,
    `GuardedRun.scala:865-878`);
  - for a PENDING, LOADING or FAILED vector stage, a recreated empty index under the same bucket and
    name, with identical binding bytes, passes the strict guard and is reloaded and published (T6 I1,
    `ProvisionedReleaseAdversarialSpec.scala:464-471`).
- **Failure input:** I1. V1 is lost before the vector stage, P12/P14 recreate it empty with an
  identical binding, and the resume publishes into the new incarnation.
- **Fix:** qualify both sentences. Detection applies only to VERIFIED stages. For a non-VERIFIED
  stage, a same-name recreation with identical binding bytes counts as restoration (E3) and is
  reloaded. "Different physical index" means a different bucket or index name.
- **Owner:** storage-engineer.

**R8-2 | Low | `modules/storage/STORAGE.md:1792-1794`**
- **Defect:** the "Guarded run" call path still names `PreWriteGuard.check`. `execute` now calls
  `checkProvisioned` (`GuardedRun.scala:892`), after `pinBindings` and the TARGETS write, and runs
  `verifiedStagesPresent` before `publish`. The amendment at `:1805-1807` mentions only
  `verifyPresent` inside `publish`.
- **Failure input:** a reader following `:1793` would expect the standalone mode, where an absent
  index passes.
- **Fix:** update the call path to: pin, then TARGETS v2, then acquire, then `checkProvisioned`, then
  `verifiedStagesPresent`, then `publish`.
- **Owner:** storage-engineer.

**R8-3 | Low | `modules/storage/src/main/scala/scholarchain/storage/replay/PreWriteGuard.scala:475-476`**
- **Defect:** the standalone-mode comment says the loader writes the v1 binding create-only, "so
  another one would refuse the load". Since WO-7C-4 the loader neither writes nor reads v1. It reads
  only v2 (`VectorLoader.scala:237-241`). The rationale is now false (record 042 open point 4).
- **Failure input:** a maintainer relying on the comment would assume v1 still gates loads.
- **Fix:** reword the comment to describe the legacy v1 check as a standalone diagnostic only. No
  behavior change.
- **Owner:** storage-engineer.

**R8-4 | Low | `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/ProvisionedReleaseAdversarialSpec.scala:165-218`**
- **Defect:** the Case 1 "final target" breaks include a binding-read `Left` and an absent index. They
  have no `getIndex` `Left` and no case where the observed index definition differs while the binding
  is correct, for either the fresh run or the FAILED resume. The module suite covers both only for a
  seeded PLANNED run (`GuardedRunSpec.scala:737-772`), never on a FAILED resume.
- **Failure input:** a regression that treated a `getIndex` `Left` as absence or a pass on the resume
  path would not be caught by a Case 1 test.
- **Fix:** add two breaks, "final getIndex Left" (expect READ_FAILURE, GuardStopped and 0/0/0) and
  "final index of another definition" (expect INDEX_DEFINITION_INCOMPATIBLE). Run them in both Case 1
  loops.
- **Owner:** test-engineer.

## Orchestrator disposition

All four findings fall within the WO-7C-4 owners' scope and are cheap to fix. They are routed under
the human's step to "repair findings within ownership scope and rerun affected gates".
- **S11 (storage-engineer):** R8-1 and R8-2 in STORAGE.md, and R8-3, a comment-only change in
  PreWriteGuard.scala.
- **T7 (test-engineer):** R8-4.
- **R9:** a refresh review, followed by the final check.
