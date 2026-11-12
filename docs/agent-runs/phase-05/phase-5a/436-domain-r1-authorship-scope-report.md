# Record 436: domain-engineer 5A-DE-I3e — record 433 R-1 (T-10 authorship scope), #77 test split, rightId regression: COMPLETE

Stored by the orchestrator. Order `435`. modules/core/** only; both variants.

**Orchestrator verification (observed):** ResolutionInvariants 5ae68c67… (was 9a6fe839…), ResolutionInvariantScopeSpec 5e43da02… (was ef59e146…); unchanged ResolutionModel 65636e58…, ResolutionRules ec3fbd01…, ResolutionRunOutcome 70e10341…, policy 7c7b8abd…; tracked `git diff --stat -- modules/core` still 5 files, +11/−5 (record 353), so the other core files the stop hook listed changed only in modification time; generator `--check` "checked 27 files, 0 differ"; marker 2026-11-10 11:37:33 (owner's fully green `sbt check`; counts from JUnit XML per owner: core 2511, core212 2511, hadoop 2201, sparkAnalytics 173, contractTests 2176); no sbt or find process left. Orchestrator rerun (core and core212 `testOnly scholarchain.domain.Resolution* scholarchain.domain.JavaSerializationSpec`, then contractTests `ResolutionReferenceBindingSpec`): core "Tests: succeeded 728, failed 0"; core212 "Tests: succeeded 728, failed 0"; binding "Tests: succeeded 1244, failed 0"; exit 0.

**Disclosed deviation (owner):** a slow recursive `find` for test-report directories was stopped with `pkill`, which also ended its own shell; no output used.

**Next:** ER consult on R-1's code and the three new expected sets (order 437), then one combined code-reviewer re-review (order 438) of core (records 430, 436) and the reference/binding (records 426, 434).

## Owner report (verbatim)

STATUS: COMPLETE

`sbt check` exited 0 and was fully green. markTestRun refreshed the marker to 2026-11-10T17:37:33Z. T-10's authorship-line check is now limited to B-3, as R-1 asked. The #77 test is split into a determined assertion and a separately named OPEN pin. I also added the optional `rightId`-only regression.

OWNER: domain-engineer

WORK ORDER: 5A-DE-I3e, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/435-domain-r1-authorship-scope-order.txt
- Build variants: `core` (Scala 3) and `core212` (Scala 2.12), one shared source. Both compile and pass.
- Inputs: record 433 (FINDING R-1 and points (2) and (3)), record 430, record 428.
- Policy 7c7b8abd… (DRAFT) was not touched. Its hash is still 7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6.

FILES CREATED: none

FILES MODIFIED (sha256 before → after):
1. /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala: 9a6fe8398daee79036f6af156a09b5104fcf528443bbf67df7eebd3a076b3860 → 5ae68c67bd316bd9cceedbf2cd09cfa91711abb0ef1eabbd3f2b2f921e6dbc3e
   - This is the only behaviour change: T-10's last conjunct (old :733) now skips authorship lines whose `mentionId` is not in B-3. A comment cites record 433 R-1, policy (a)-(e) and §6.3 "and no other line". The new code:
     ```
     written.authorships.forall(a =>
       !b3.contains(a.mentionId.value) ||
         a.researcherId.map(_.value) == expectedId(a.mentionId.value)
     )
     ```
   - Unchanged:
     - `authorshipsSafe`, the null-shape check over every line, inside T-10 and T-12.
     - T-10's derived-decision `sameSet`.
     - T-10's `inB3` membership check.
     - T-12.
   - No public signature change.
2. /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionInvariantScopeSpec.scala: ef59e1469780c54beee1253fac32ca0aaecae019476e27ce2cf54129248f4a77 → 5e43da02d56a03f5fe4a6fb1fce0a58f383d12ba6b35d9550e8da361de1be900. It now has 9 tests (was 5), shared by both variants.
   - Scaladoc: it now covers records 428 D and 433 R-1. It says the expected sets are "derived by hand from the policy text … except where a test name is marked OPEN", and that an OPEN pin follows a reading the ER owner recommends that the human has not yet accepted.
   - Item 2, #77 split. Both tests share a helper `withExtraMembershipOutsideB3`.
     - (a) "record 426 #77: an extra membership row outside B-3 fails T-14, not T-9 or T-10". It asserts T-14 is in the failing set, T-9 and T-10 are not, and the listing is [X-10].
     - (b) "record 426 #77: [T-1, T-6, T-7, T-14] under the record 428 recommended reading (OPEN, pending human acceptance; W-e2/W-e3)". It asserts the exact set.
   - Item 1, R-1:
     - "record 433 R-1: an extra authorship line outside B-3 with a researcherId fails exactly [T-12]". It copies d1's MAPPED line, which is ACCEPTED with a non-null `researcherId`, under `mnt1:`+32×f. The listing is [X-10].
     - Control: "record 433 R-1 control, in scope: a B-3 authorship line with a wrong researcherId fails T-10". It fails exactly [T-10, T-12], which is T-10 (e) plus T-12 (d). The listing is [X-10].
   - Item 3, optional: "in scope, T-9 and T-10 fail: a member's derived decision with a wrong rightId only". It fails exactly [T-9, T-10] with listing [X-10], per policy :486 (d) and A.2 :804. Only `rightId` differs; every anchor field is asserted equal to the original.
   - To support it, the test helper `derivedFor` gained an optional `researcher: Option[ResearcherId] = None` parameter. It is test-only.

COMMANDS RUN:
- All sbt calls used `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`:
  - `core/scalafmt`, `core/Test/scalafmt`, then `core/testOnly` and `core212/testOnly` over `scholarchain.domain.Resolution*` and `scholarchain.domain.JavaSerializationSpec`.
  - `check` once, run in the background with no timeout wrapper, piped into grep and `head -80`. A `tail --pid` waiter ran until it exited.
- `python3 -I -B modules/core/tools/gen_resolution_vectors.py --check`
- Spec edit: `python3 -I -B -` on stdin, applied to my own file. Code edit: the Edit tool.
- Read-only commands: `sha256sum`, `stat`, `sed -n`, `grep`, `git status`/`git diff --stat`, `ls -ld`, and `python3 -I -B -c` summing JUnit XML under the project's target test-reports.
- One recursive `find` for test-report directories was too slow. My `pkill` to stop it also ended its own shell (exit 144). No output was used from it.
- Nothing was read under the held-out gold directory. I checked with pgrep that no sbt, find or waiter process is still running.

TEST RESULTS:
- Targeted runs: core "Tests: succeeded 728, failed 0"; core212 "Tests: succeeded 728, failed 0". That is the previous 724 plus 4 new.
- Generator `--check`: "checked 27 files, 0 differ", exit 0.
- `sbt check`: exit 0 (PIPESTATUS=0). Every stage line in the captured output printed [success]. The marker `.claude/.last-test-run` was rewritten at 11:37:33.
- Per-project counts: my `head -80` cut off the "Tests:" summary lines, so these come from the JUnit XML reports this run wrote (mtime 11:26:50 or later):

  | Project | Suites | Tests | Failures | Errors |
  |---|---|---|---|---|
  | core | 54 | 2511 | 0 | 0 |
  | core212 | 54 | 2511 | 0 | 0 |
  | hadoop | 173 | 2201 | 0 | 0 |
  | sparkAnalytics | 6 | 173 | 0 | 0 |
  | contractTests | 21 | 2176 | 0 | 0 |

  - core and core212 are 2507 plus 4.
  - entityResolution, rag, services and storage have no tests.
- Older report files (ProbeTmpSpec, TemporaryD3ProbeSpec, TemporaryClasspathProbeSpec, AwsFreeContractSpec) are left over from earlier runs and not part of this run. I excluded them and did not touch them.
- ResolutionInvariantScopeSpec: all 9 tests passed in both variants (reports at 11:27:22 and 11:27:10).
- The hadoop mode-000 directory from record 430 was 700 before the run and was 700 again after it (mtime 11:35). Its test passed.

VALIDATION RESULTS:
- contractTests binding checks: ResolutionReferenceBindingSpec ran 1244 tests with 0 failures and 0 errors (report at 11:27:51). No binding test changed to failing.
  - I did not capture the per-check summary lines ("INDEPENDENT failure-input checks …, mismatching …"). I cannot quote those figures for this run; I can only say the spec was green.
  - Reference case "(o) T-12 (c) extra" (`extra_full`, which copies `authorship[0]`) still agrees with core.
- Stable IDs, schema versions and wire formats are unchanged. There is no contract break. The change affects only the diagnostic `failedInvariants` for inputs with an authorship line outside B-3 that carries a non-null `researcherId`: those now fail [T-12] where they used to fail [T-10, T-12]. The listing (X-10) is unchanged.
- The other files I own were not touched, including ResolutionModel 65636e58….

ASSUMPTIONS:
- `authorshipsSafe`, the null-shape check over every line, stays in T-10 over all lines. The order scoped only the `researcherId` check at :733.
- The exact sets in the new R-1 and `rightId` tests ([T-12], [T-10, T-12], [T-9, T-10]) are my own reading of the policy text and are not marked OPEN. The ER consult should confirm them.

RISKS:
- If the human rejects record 428's reading (W-e2/W-e3), only the OPEN pin for #77 changes. The determined #77 test still stands.
- The R-1 change is a scope ruling that core implements ahead of the policy's wording pass (W-e6 and the related items).

MANUAL ACTION REQUIRED:
- The ER consult on R-1's code and the three new expected sets, before code review, as the order states.
- The human decision on W-e2/W-e3 is still pending.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: entity-resolution-engineer consult on 5A-DE-I3e, then code-reviewer, combined with the test-engineer reference work per the routing in record 433.