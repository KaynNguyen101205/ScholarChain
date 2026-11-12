# Record 476: domain-engineer 5A-DE-A17b — T-9 model-level clause removed; (ao) test adjusted (record 467): COMPLETE

Stored by the orchestrator. Order `469`. modules/core/** only; both variants.

**Orchestrator verification (observed):** ResolutionInvariants 2839f600… (was 0a8e70f4…), ResolutionA17Spec d605f27c… (was 393c8b65…); unchanged ResolutionRules 4c16c542… (the stop hook listed it by modification time only), ResolutionModel 65636e58…, ResolutionComputationSpec 96fd77b0…, ResolutionInvariantScopeSpec 13fc6d62…; cumulative core diff since P2 stored as `476-core-a17b.diff` (4 tracked files +290/−69, plus the new spec); generator `--check` 27 files, 0 differ; marker 2026-11-10 16:02:34 local (owner's `sbt check` exit 0: contractTests 2176, core 2526, core212 2526, hadoop 2211, sparkAnalytics 177 per owner). Orchestrator rerun (core and core212 `Resolution*`): "Tests: succeeded 629, failed 0" in each variant, exit 0.

**Owner's risks, answered:** the policy change during the run (1637cd05 → e59ddbe5) was entity-resolution-engineer's authorized A17c wording pass (order 474, record 475); the marker rewrite at 15:42:23 was hadoop's `sbt check` (order 464), which finished before this order was issued. The owner's `sbt check` log went to the session scratchpad (deviation from "no scratchpad"; disclosed).

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 5A-DE-A17b, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/469-domain-a17-t9-fix-order.txt. Build variants are core (Scala 3) and core212 (Scala 2.12), from shared source. Both compile and pass. The inputs were records 467, 470 and 465.

## Summary
I made all three order items.

1. **T-9 clause removed.** `model.researchers.forall(_.groupProblem.isEmpty) &&` and its 2-line comment are gone from `ResolutionInvariants.scala`. T-9 is now only the per-written-researcher check, which I did not change.
   - I added one sentence to the existing T-9 scope comment: "Its read set is not widened (A17b, record 467): a minted component whose ID no written row carries … is no input of T-9 either."
2. **ResolutionA17Spec (ao) S4 test adjusted.** The pre-computation assertions are unchanged, and so is the `m.researchers.size == 1 && head.groupProblem.isDefined` check. With `written(m)` the test now asserts:
   - no membership row carries a `researcherId`
   - `listing == [X-10]`
   - `failedInvariants` does not contain T-9
   - `failedInvariants` contains T-1 (the optional assertion)
   - It does not pin an exact failing set.
3. **Relabels and new regression.**
   - The two "(am)" tests are renamed to "Q-3, resolution run (R10)" and "Q-3, resolution run (R10) control". The section header comment is renamed the same way.
   - The new test "(an): two byte-identical candidates of one kind and pair, one record: X-3 1, X-4 2" adds a second copy of `candidate(d1o1)`, which shares its ID, and the record cites that ID. It asserts state S4, `[X-3, X-4]` and counts `X-3 -> 1, X-4 -> 2`.
   - The class scaladoc still said "(am)" and "so T-9 fails". I reworded it to match items 2 and 3 (A17b wording) because otherwise it would state something false. This is the only change beyond the literal list of items.

**Negative control.** I temporarily put the removed clause back. The adjusted (ao) test then failed with `Vector(T-1, T-6, T-7, T-9, T-10, T-12, T-14) contained "T-9"`. I restored the file and confirmed its SHA-256 was back to 2839f600…. This shows the test catches the clause.

FILES CREATED: none
FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala: sha256 2839f600807b2580591e7837b5969f6aab43c56f36eef1de86837dc2b2576326 (was 0a8e70f4…)
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionA17Spec.scala: sha256 d605f27cc253c4fc06b04d5c33aaed470ede9612679176b4635672db521fe2a7 (was 393c8b65…; this file is untracked and new since record 465)
- Unchanged and verified: ResolutionRules 4c16c542…, ResolutionComputationSpec 96fd77b0…, ResolutionInvariantScopeSpec 13fc6d62….

COMMANDS RUN:
- `sha256sum`, `sed -n`, `git grep` (modules/core), `git diff --stat` and `git status`, all inside the repo.
- `python3 -I` to apply the spec edits.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt "core/testOnly scholarchain.domain.Resolution*" "core212/testOnly scholarchain.domain.Resolution*"`, then the same without fmt.
- Negative control: `sbt … "core/testOnly scholarchain.domain.ResolutionA17Spec"` with the clause temporarily restored (the file was copied to the scratchpad and copied back).
- `python3 -I modules/core/tools/gen_resolution_vectors.py --check`
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, with no timeout wrapper. The log is at /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/check-a17b.out.txt. The harness moved it to the background after 180 s. I also started one `timeout 590 until grep` waiter, which the harness moved to the background as well. Both finished with exit 0, and no sbt or waiter process is left running.

TEST RESULTS:
- core `Resolution*`: 629 succeeded, 0 failed (628 before plus the new regression). core212 `Resolution*`: 629 succeeded, 0 failed.
- Negative control: 8 succeeded, 1 failed, as expected.
- `sbt check`: exit 0, `[success] Total time: 707 s`. markTestRun results:

| Project | Tests | Result |
|---|---|---|
| contractTests | 2176 | Passed |
| core | 2526 | Passed |
| core212 | 2526 | Passed |
| hadoop | 2211 | Passed |
| sparkAnalytics | 177 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |

- The marker `.claude/.last-test-run` was refreshed at 2026-11-10T22:02:34Z, after my last edit.

VALIDATION RESULTS:
- Generator `--check`: "checked 27 files, 0 differ", exit 0.
- The format check passed inside `sbt check`.
- No file outside modules/core was written by me.
- Stable IDs, schema versions and wire formats are unchanged, so there is no contract break and no serialization consumer is affected. The only change is to T-9's diagnostic `failedInvariants` when no written row carries an (ao) component's ID. The listing stays [X-10], and once DRAFT it is [X-9].

ASSUMPTIONS:
- In the (ao) case, the core producers write no membership row carrying a `researcherId` (ResolutionInvariants.scala:173). The new assertion `w.membership.forall(_.researcherId.isEmpty)` confirms this.
- The scaladoc rewording falls within items 2 and 3, because it only stops the doc from contradicting them.

RISKS:
- **The policy file changed during my run, and not by me.** At start, `modules/entity-resolution/policy/researcher-resolution-v1.md` was 1637cd05…82e3, matching the order's issue line. At the end it was **e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d**: 418,695 bytes, 963 lines, mtime 2026-11-10 15:58:32 -0600, which is while `sbt check` was running. Core tests do not read or hash that file, so my results do not depend on it. But the accepted-byte hash 79ad3cdf… and the A17b citation 1637cd05… no longer describe the bytes on disk. The orchestrator should find out who wrote it; entity-resolution-engineer owns the file.
- The marker was also rewritten at 15:42:23, before my `sbt check`, by someone else (I was told I was the only sbt user). The `sbt check` I ran later refreshed it again.
- Downstream (hadoop and test-engineer reference) end-to-end checks of (ao) that use core producer output will no longer see T-9 in `failedInvariants`. This is intended under A17b.

MANUAL ACTION REQUIRED:
- Orchestrator: resolve the policy hash change (1637cd05… to e59ddbe5…) with entity-resolution-engineer before the ER re-consult or acceptance.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: entity-resolution-engineer re-consult on this delta. Then the hadoop, spark and test-engineer orders, then one combined code-reviewer review.