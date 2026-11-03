# code-reviewer report 03, work order 4B1-REVIEW-3 (stored by the orchestrator, as delivered)

VERDICT: APPROVE

N1 is closed for every possible real job ID, and no blocking finding remains in the 19-file Phase 4B1 delta. One new Low comment finding (L1) needs no repair before acceptance. This approval covers the 4B1 delta only. It does not establish Phase 4 completion, and G1 and G2 stay open.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B1-REVIEW-3, limited to the N1 repair, plus the closing decision over the delta. Variant: hadoop Test configuration, Scala 3.
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. I used read-only file tools only.
TEST RESULTS: None run by me. Supplied check: contractTests 541, core 1052, core212 1052, hadoop 91, sparkAnalytics 5, all Passed, wrapper_exit=0.

## Findings

### L1. Low: one header comment is now slightly stale
- **File and line:** `/home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeScratchContainmentSpec.scala:13`.
- **Concrete failure input:** line 13 says every check reads the filesystem after a real job, but the two fabricated-layout tests use `fabricatedScratch`, and line 78 says "No job runs here".
- **Expected impact:** a small misdescription only. Line 78 states the true behavior, and test results are unaffected.
- **Owning agent:** test-engineer, at the next edit of this file. It does not block.

## Decisions

**1. N1 is closed for every possible real job ID, and the owner's claim is confirmed.**
- **Closure:** the control now uses local ID `other` (line 124). The staging match is exact equality with `<user>other` (line 61), and a real parent is `<user><digits>`, so the two can never be equal. Attempts cannot match either. The result is always exactly 2 findings.
- **Old rule, first new test:** with other ID `1`, `namkhanh925053961` ends in `1`, so the staging finding disappears and only the attempts finding remains. Line 138 would fail with 1 where 2 is required.
- **Old rule, second new test:** `<user>7925053961` ends in `925053961`, and the attempts are clean. That gives 0 findings where line 148 requires 1.
- Both results are reasoned from the code, as the owner said. Nothing was run under the old rule, because the order forbade mutation runs.

**2. The exact staging match is sound, and the positive tests remain real.**
- **Positive tests:** line 99 still runs against a real job, now under a stricter rule.
- **Name evidence:** the 9 job IDs in the archived scratch run's local directory each appear as `namkhanh<same ID>` in the incident listing. That directly confirms the name shape and that job ID and staging name share one ID.
- **UserGroupInformation:** I found no false-failure path in this setup. A search of the hadoop tests, the build and the wrapper finds no `HADOOP_USER_NAME`, `setProperty`, `doAs`, `setLoginUser` or `createRemoteUser` use. The spec's line 37 is the only UserGroupInformation call. That the job submits as the same user is my understanding of Hadoop's behavior, supported by the exact match passing on real jobs in gates 2 and 3.
- **Limit:** the risk report 19 names, a changing Hadoop user, cannot arise from anything in this repository's test setup. It is a future-environment risk only.

**3. The fabricated-layout tests add real strength and are not vacuous.**
- They pin the N1 case to fixed IDs, which no random run could do on demand.
- Line 134 proves the fixture is valid, with 0 findings under its own ID.
- Exact finding counts catch a match that is too loose or too strict. Line 136 guards the suffix premise.
- The second test isolates the staging rule: exactly 1 finding, and it is the staging one.
- The fixture's `job_local…/attempt_…` nesting matches real paths. Drift is possible, as the owner disclosed, but the real-job tests would catch a layout change.
- The missing-directory branch at lines 41-47 is unchanged, so the earlier m1 to m3 mutation results still apply to it.

**4. Gate 3 is valid as the integrated check of the final tree.**
- wrapper_exit=0, with no [warn], [error], `*** FAILED` or "Exception in" lines.
- hadoop 91 = 89 + 2, and gate 2 shows 66 = 64 + 2. All 7 spec tests pass in both logs.
- scalafmt checked the one changed source, and the boundary check is clean.
- Gate 3 had no recompile after gate 2.
- `.claude/.last-test-run` is newer than every hadoop test source, and the 08 inventory is newer than the marker.
- 08 differs from 07 only for this spec, on one line. I did not recompute hashes.
- `/tmp/hadoop`: cmp_exit=0, 139 lines before and after, no entry newer than 17:35. The real tree added nothing there.

**5. No blocking finding remains across the three rounds.**
- F1: closed.
- N1: closed.
- F2: dispositioned. `vector_power.py` is archived, and the remaining claims stay labeled as owner claims.
- F3: corrected. `12-code-reviewer-work-order.txt:16` now says 18-file, which differs from the text I reviewed, and E/13:84 records that correction.
- F4: carried, Low, owner domain-engineer.
- N2: closed. `mutation-core-site.xml` is archived.

**Correction to my report 02:** N1 said "five recorded passes" and listed four. The right count is four: gate 1, gate 2, c0 and m4.

VALIDATION RESULTS: I read the changed spec, reports 18 and 19, both gate logs, the `/tmp/hadoop` listings, the cmp status and both inventories. The other 18 files were not re-reviewed, per scope.
ASSUMPTIONS: real local IDs hold only digits, supported by all observed IDs.
RISKS, carried and non-blocking:
- While `/tmp/hadoop` exists, `IndependentJobSpec` cannot detect a leak to that name.
- The 8-second hang tests can flake under load.
- A `lexicalDoi` value can exceed the token limit, and record validation would reject it.
- The m4 limit applies to this spike only. Real jobs need their own containment check.
- Hadoop layout names in the spec could change on an upgrade.
- A link changed between the spike's check and first write is uncovered.
- The test resource root is unexercised.

MANUAL ACTION REQUIRED: `/tmp/hadoop` and `tests/contracts/tools/__pycache__/` remain with the human, unchanged. No agent should remove them.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None.
NEXT GATE: the orchestrator's final 4B1 report and the human's decision. Nothing here authorizes a commit or the next stage.
