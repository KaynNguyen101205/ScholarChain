# Record 005 — BF-1 diagnosis (WO-P13-T0, test-engineer) and orchestrator verification

- Date: 2026-11-14. Report author: `test-engineer`. Stored by the orchestrator (human-owned evidence).
- Order: diagnosis only; no repository writes authorized. The agent wrote no repository file; `.claude/.last-test-run` remained absent (observed by the orchestrator after the run).

## 1. Verdict

**DIAGNOSED (mechanism), owner `hadoop-engineer`.** Not a path/space defect and not labelled flaky. The test-support supervisor `modules/hadoop/src/test/scala/scholarchain/hadoop/LocalRunSupervisor.scala` waits on `ProcessHandle.onExit` (L49–53) but reads the exit code through `Process.isAlive`/`exitValue` (L58: `process.filterNot(_.isAlive).map(_.exitValue)`). In JDK 17 these are completed by different callbacks on different threads (`ProcessHandleImpl.onExit` → `handleAsync`; `ProcessImpl.hasExited` set by the reaper's synchronous `handle`), so the waiting thread can observe `onExit` complete while `Process.isAlive` is still true → `SupervisedRun(CleanExit, None, …)` (L141) → spec L232/236 → assertion L242.

## 2. Evidence

| Item | Observation |
|---|---|
| Baseline log `sbt-check.out.txt` (`b79f7486c84d45237bc640db57dec2bf90debfca62b77e3168a34e8eaa9cb4c9`) L41201 | `ADVERSARIAL-MEASURE path case=run root with a space exit=None cwdEntries=Vector() outcome=REFUSED` — the child completed its REFUSED path; only the parent's exit read was empty (orchestrator re-grepped). |
| Baseline L41209 | `Expected Vector(), but got Vector("run root with a space: CLEAN_EXIT exit None, expected 0 or 2") (DblpProcessAdversarialSpec.scala:242)` |
| Source (orchestrator re-read at HEAD) | `LocalRunSupervisor.scala` L49–53 `handle.onExit.get(...)`; L58 `exitCode` via `process.filterNot(_.isAlive)`; L140–141 CleanExit branch; L149 TerminatedAfterTerm also reads `child.exitCode`. |
| Standalone reproduction (JDK 17, outside sbt) | 14 `None` in ≈65,600 spawns (≈2/10,000), with and without load. `race2.log` `4fcd828d8deeced31f4dc14d5a215b5eecd39fd3574713a14b97039a93b04cc8`, `race-true.log` `5c3c4dca0de4974b3ce6ef883faeb2f27231071a632e3e3468c12cf0df1c3857`, `race-large.log` `e8cad1d0987e56bfaae0a693dd62bf2e3e670d86cca800bcbfef4727a1dcd113`; sources `Race.java` `8c96c9645df269c737e659b7919dd06fe99d0bd739ef6fafe009f7fa07f5aecb`, `Race2.java` `cc29ad305c9b9c40d01e809187ca3054ba832feceefe773ee24bd4f73a480828`, `Exit2.java` `82dd8479ad777a70c160857a36d1cc376fa150821d99637af065e7defd00eb46`. |
| sbt reproduction | `hadoop/test` 07:51:31Z→08:11:33Z exit 0, 1,980 passed; `testOnly DblpProcessAdversarialSpec` ×3 exit 0, 6/6 each. 52 supervised spawns, 0 `None` (consistent with the rate). Logs `sbt-hadoop-test-1.out.txt` `f9532963c3074af95b10b887f37b4d0e6b6241ace799ca18e4fbae44e888c1d5`, `sbt-testOnly-x3.out.txt` `f21f9d98ca777d43e5eb86541a909e2c39cf740cd947c33fc2ad721cd88c13db`, `exit-codes.txt` `5e7aad051fade1f14d0d9b9af17c03a997132388b08ab1e500ba8238d0dcdc55`. |
| Location of scratch evidence | `/tmp/claude-1000/-home-namkhanh-ScholarChain-phase13/0a705a19-84a4-4312-aae2-8900606e69a3/scratchpad/bf1/` (session scratch; not durable — copy before closure if HQ needs it). |

Rejected hypotheses: space/comma in path (H2), timeout/destroy (H3; CleanExit came from the first `awaitExit`), stream reader (H4), shared temp dir/port (H5). Parallel suites in the unforked sbt JVM (`build.sbt` L151–171, `markTestRun` L326–350) raise the hit rate but are not required (H6/H7).

Limit: the baseline failure was not replayed inside sbt; the cause rests on the single code path that yields `CLEAN_EXIT` + `None`, JDK 17 bytecode (`javap`; `src.zip` is a dangling link), and the standalone reproduction.

## 3. Proposed repair (NOT authorized here; needs a `hadoop-engineer` order, then `code-reviewer`, then `sbt check`)

- `LocalRunSupervisor.scala` L49–53: when `process` is `Some(p)`, wait with `p.waitFor(wait.toMillis, MILLISECONDS)` (returns only after `hasExited` is set); keep `handle.onExit` for descendant handles (`process = None`). No timeout increase, no retry, no edit to `DblpProcessAdversarialSpec`.
- Same defect class elsewhere (all `hadoop-engineer`): `LocalPipelineRunner.scala:251`, `LocalGraphExportRunner.scala:264`, `LocalIdentifierRunner.scala:287` map CleanExit+None to `UnconfirmedExit` (production local-run evidence can misreport); `LocalRunSupervisorSpec.scala:139,235,279`, `LocalGraphExportRunnerSpec.scala:59`; `TerminatedAfterTerm` L149. `LocalSourceRunner`/`LocalCandidateRunner` not read.
- Optional cross-module stress test under `tests/**` (`test-engineer`, separate order); probabilistic, ≈10,000 spawns for reliability.

## 4. Effect on P13

BF-1 stays **OPEN** until the owner repair lands. Any `sbt check` in P13 can fail on it at a low rate; such a failure is reported as observed, never rerun-until-green.
