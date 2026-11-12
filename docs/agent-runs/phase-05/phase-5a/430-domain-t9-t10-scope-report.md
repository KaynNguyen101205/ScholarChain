# Record 430: domain-engineer 5A-DE-I3d — T-9/T-10 scope fix (record 428) and guard message (record 403 finding 1): FAILED (expected pin failure plus a leftover test directory); code change complete

Stored by the orchestrator (with the Write tool: an earlier Bash attempt to write this record was blocked by guard-dangerous.sh because the command text named a controlled file; nothing was written by that attempt and no controlled file was involved). Order `429`. modules/core/** only; both variants.

**Orchestrator verification (observed):** ResolutionInvariants 9a6fe839… (was 4dfedc4b…), ResolutionModel 65636e58… (was 6bb34c45…), new ResolutionInvariantScopeSpec ef59e146…; unchanged ResolutionRules ec3fbd01…, ResolutionRunOutcome 70e10341…, ResolutionComputationSpec 9d94f884…, ResolutionScaleSpec f41e2935…, JavaSerializationSpec b591274d…, ResolutionOutcomeRefusalSpec 30e8d045…; ResolutionGoldenSpec 79916276… and ResolutionNestingSpec bad1007d… equal record 332's values; ResolutionContractsSpec 593f0840… and ResolutionFixtures bfb66462… carry modification times from 2026-11-09 (not touched by this order; the stop hook listed them by its own criterion). Generator `--check`: "checked 27 files, 0 differ". Test marker not refreshed (owner's `sbt check` exit 1).

**The two `sbt check` failures:** (1) contractTests FINDING-4 pin — expected by the order (it pins core's old sets); (2) hadoop ResolutionGateSpec "(p) real permissions (N-b): mode-000 directories" — `AccessDeniedException` on a directory left at mode 000 by the owner's own `timeout 600`-killed first `sbt check` (the test's `finally` did not run). **Orchestrator action:** observed `modules/hadoop/target/resolution-gate-spec-i2b/p-mode-000-one/run/ResearcherResolutionJob/output/mm` at `d---------` (empty, mtime 10:10) and restored it to 700 (`chmod 700`; generated test output, no data; the test removes the tree itself on its next run). A broader `find` for other mode-000 directories under target trees was too slow and was stopped; the next full `sbt check` (test-engineer order 432) will show any other leftover.

**Next:** ER consult on this change (order 431) in parallel with the test-engineer reference fix and pin conversion (order 432, whose `sbt check` must be fully green); then one code-reviewer re-review of core and reference.

## Owner report (verbatim)

STATUS: FAILED. The code change is done and both variants pass, but `sbt check` exited 1 with two failures. One is the expected contractTests FINDING-4 pin. The other is a hadoop failure that my own interrupted run caused, not a defect in the change. The test marker was not refreshed (still 2026-11-10 09:46:41). Section 2 below has the repair, which is a human or orchestrator call.

OWNER: domain-engineer

WORK ORDER: 5A-DE-I3d, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/429-domain-t9-t10-scope-order.txt
- Build variants: `core` (Scala 3) and `core212` (Scala 2.12), one shared source. Both compile and pass.
- Inputs: record 428 D, record 426 FINDING-4, records 402 and 403.
- Policy 7c7b8abd… (DRAFT) was not touched.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionInvariantScopeSpec.scala, sha256 ef59e1469780c54beee1253fac32ca0aaecae019476e27ce2cf54129248f4a77. Shared test source, 5 tests:
  - baseline: nothing fails.
  - #73 analog: an extra `MatchDecisionV2.derived` for the UNRESOLVED mention d2, carrying the researcher's own ID and anchor fields. It fails exactly [T-10], listing [X-10].
  - #77 analog: a copy of d1's MAPPED membership row with `mentionId` `mnt1:` + 32×f. It fails exactly [T-1, T-6, T-7, T-14], listing [X-10]. That is the reading record 428 recommends; T-1, T-6 and T-7 stay open until the human accepts it.
  - Two in-scope controls showing T-9 and T-10 still fire: a wrong `researcherId` on a B-3 row, and a member's derived decision with a wrong anchor observation.

FILES MODIFIED (sha256 before → after):
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala: 4dfedc4b… → 9a6fe8398daee79036f6af156a09b5104fcf528443bbf67df7eebd3a076b3860
  - New local `inB3`: the membership rows whose `mentionId` is in B-3.
  - New local `recomputedMembers`: the members of `model.researchers`.
  - T-9's membership check reads `inB3` only. Its decision check reads only decisions whose `leftId` is in `recomputedMembers`.
  - T-10's membership `researcherId` check reads `inB3` only. T-10's `sameSet` over derived decisions and its authorship checks are unchanged, so T-10 (c)/(e) still catches the extras.
  - Comment added citing record 428 D.
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionModel.scala: 6bb34c45… → 65636e580da754d5958cd1bbfef2b05bb84407eb49c0e07034571d7d7fe638ed. Record 403 finding 1 / record 402: the guard message no longer claims "X-7 holds". It now reads:
  `"... decoded mention line(s) repeat a mentionId (a shared slot, which X-7 refuses, or an ID collision; the run must not compute)"`
  The substring "repeat a mentionId" is kept. The scaladoc now says "barring a `digest128` collision".
- No public signature change. No other behaviour change.
- Unchanged and verified by hash: ResolutionRules ec3fbd01…, ResolutionRunOutcome 70e10341…, ResolutionComputationSpec 9d94f884…, ResolutionScaleSpec f41e2935…, generator 8046a04c….

COMMANDS RUN:
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64` with:
  - `core/scalafmt` and `core/Test/scalafmt`
  - `core/testOnly` and `core212/testOnly` over `scholarchain.domain.Resolution*` and `JavaSerializationSpec`
  - `check`, twice
  - `contractTests/testOnly scholarchain.contracts.ResolutionReferenceBindingSpec`
- `python3 -I -B modules/core/tools/gen_resolution_vectors.py --check`
- Read-only grep, sed, sha256sum, git status and ls inside the repo, excluding target directories.
- File edits by `python3 -I -B -` on stdin (my own files only) and Write.
- The two-line `sbt check` output was captured by the harness's background task files in the session task directory, not by my own redirection.
- Nothing was read under the gold directory. No background command is left running: I killed my own stale `tail --pid` waiter.

TEST RESULTS:
1. Targeted runs:
   - First run: 26 passed, 1 failed. It was my new test, which built an empty-anchor decision that the producer rightly refuses. I fixed the test.
   - After the fix: core "Tests: succeeded 724, failed 0"; core212 "Tests: succeeded 724, failed 0". That is the previous 719 plus 5 new.
2. Generator `--check`: "checked 27 files, 0 differ", exit 0.
3. `sbt check`, first attempt: my own `timeout 600` wrapper killed it (exit 124, "Terminated") before any results printed.
4. `sbt check`, second attempt: exit 1, total 583 s. markTestRun: "marker not written".

| Project | Tests | Result |
|---|---|---|
| core | 2507 | Passed |
| core212 | 2507 | Passed |
| sparkAnalytics | 173 | Passed |
| entityResolution, rag, services, storage | 0 each | Passed |
| contractTests | 2175 | Failed |
| hadoop | 2201 | Failed |

   - **contractTests, expected failure:** ResolutionReferenceBindingSpec, test "FINDING-4 (open, reported, expectation unchanged): six failure inputs on which core and the reference agree on [X-10] but not on the failed invariants". Message, from the targeted rerun:
     `Some((Vector("T-10"), Vector("T-10"))) did not contain (Vector("T-10"), Vector("T-9", "T-10")) FailureResult(73,combined-x1-x2-x6-x7,(z) T-10 (c) extra: a derived decision for a mention that is not MAPPED,Bound,Vector(),1,false,Some((Vector(T-10),Vector(T-10)))) (ResolutionReferenceBindingSpec.scala:1451)`
     The pin stops at its first broken assertion (#73), so #77's new core set does not show in the message. The core-side regression covers #77 by analogy.
   - **hadoop, not caused by the change:** ResolutionGateSpec, test "(p) real permissions (N-b): mode-000 directories, cancelled where mode 000 does not block", failed with `java.nio.file.AccessDeniedException: /home/namkhanh/ScholarChain/modules/hadoop/target/resolution-gate-spec-i2b/p-mode-000-one/run/ResearcherResolutionJob/output/mm`.
     - Cause: my killed first `sbt check` stopped this test inside `withClosed` before its `finally` restored the permissions.
     - The directory is still `d---------`, mtime 10:10, which is before the second run started at about 10:11:27.
     - The test's `written("p-mode-000-one")` then cannot delete the leftover tree.
     - Every other hadoop test passed, including the ResolutionPipelineSpec "obligation (c)" test, which matches "repeat a mentionId".

VALIDATION RESULTS:
- Other cases whose failing set changed: no bound case besides #73 changed. In the same binding run, "INDEPENDENT failure-input checks 194, mismatching 0" and "INDEPENDENT vector checks 3152, mismatching vectors 0". Every negative control and the ACCOUNTING test passed.
- The 7 stand-in (e) inputs that are not compared are the same seven record 426 named (#10, #11, #34, #86, #87, #91, #92). Record 426 did not store their earlier core sets, so I cannot show directly that those are unchanged. None of them involves a membership row outside B-3 or a derived decision outside the recomputed members, so the scope change should not reach them.
  - Current core sets: #10 [T-1, T-9, T-10, T-12, T-14]; #11 [T-7, T-10, T-12, T-14]; #34 [T-12]; #86, #87, #91 and #92 each [T-1, T-2, T-3, T-4, T-6, T-11, T-14].
- Listings: [X-10] is unchanged in the regressions and in the binding.

ASSUMPTIONS:
- "Member of a recomputed researcher" means a mention in `ResearcherModel.members` of `model.researchers`.
- A member whose researcher has no ID (X-15 territory) is still in T-9's decision scope and still fails it, as before.

RISKS:
- #77's T-1, T-6 and T-7 depend on the human accepting record 428's recommendation (W-e2, W-e3). The core spec pins the recommended set.
- Record 428 D left one question unchecked, and I did not decide it: which invariant covers a decision whose `rightId` names a researcher that no membership row carries.

MANUAL ACTION REQUIRED:
1. Restore the leftover directory before the next `sbt check`. It is generated hadoop build output I don't own, so I left it alone. Either run `chmod 700 …/mm`, or delete that `resolution-gate-spec-i2b` target tree. This is the orchestrator's or a human's call (or hadoop-engineer's).
2. Route the order steps that follow: the ER consult on this change, then test-engineer converts the FINDING-4 pins for #73 and #77, and that order's `sbt check` must be fully green, which also refreshes the marker.

BLOCKED-ON OWNER: none for the code. The leftover `modules/hadoop/target` directory goes to the orchestrator or a human, or to hadoop-engineer.

BLOCKED-ON EVIDENCE: `ls -ld` on the `mm` path shows `d--------- 2 namkhanh namkhanh 4096 Nov 10 10:10`, and ResolutionGateSpec.scala:996-1007 (`withClosed`, then `written("p-mode-000-one")`).

NEXT GATE: entity-resolution-engineer consult on 5A-DE-I3d, then code-reviewer (together with the test-engineer reference fix, per record 428 routing).

Stable IDs and schema versions: none changed. No contract break: the change affects only `failedInvariants`, which is diagnostic, for #73-type and #77-type inputs. The affected consumers are the contractTests FINDING-4 pin (test-engineer) and J11's recorded `failedInvariants` (hadoop-engineer), whose diagnostic value now drops T-9 and T-10 for those inputs.
