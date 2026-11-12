# Record 498: spark-engineer — final re-pin to the A17d DRAFT (order 496, spark part): COMPLETE

Stored by the orchestrator. modules/spark/** only; sparkAnalytics on core212.

**Orchestrator verification (observed):** ResolutionReader b28c27a3… (was 7b34f066…); ResolutionNio 0db2d1b3…, ResolutionAcceptance 5298eff1… unchanged; `git diff -U0 f4771b29 -- modules/spark/src/main` contains no non-comment changed line (scaladoc only since P2); marker 2026-11-10 19:32:09 local (owner's `sbt check` exit 0: contractTests 2206, core 2526, core212 2526, hadoop 2212, sparkAnalytics 178 per owner). The hadoop and spark re-pins (records 497, 498) change only a test literal, JOBS.md citations and a scaladoc; hadoop main sources are byte-identical to the state reviewed in records 486/493 — not separately reviewed.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: 5A-HE/SE-PIN-FINAL, spark part only. Order file: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/496-hadoop-spark-final-repin-order.txt. Build variant: sparkAnalytics on `core212` (Scala 2.12) only. The compatibility requirement is unchanged: I touched no build file, no dependency, no `core` and no Scala 3 artifact. Before starting, I checked the policy with sha256sum: cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627, which matches the order. It was the same after the gate.

## Summary
The `ResolutionReader.scala` scaladoc now pins the policy to DRAFT `cf75487f…e627` (A17d). It used to pin `e59ddbe5…f45d` (A17c). The change is to the scaladoc only, with no behaviour change, and `sbt check` exits 0.

- **The pin keeps history.** It names A17c `e59ddbe5…f45d` as the earlier bytes, and says the A17d changes are "wording only and touch no clause this reader implements". It also keeps the existing historical citations: the A17 pass (order 453 §1, Q-3), the A16 reconciliation (order 358 D1 to D8), and the implementation specification `aaf3c621…265e` (order 276 §1).
- **I checked that claim against record 488.** A17d changed policy lines 179, 486, 582, 596, 600, 739, 759 and 957. §7.6, at lines 502–547, holds readers (a) to (g) and RC-135/136/154/160. Appendix A.9 (RRC) is at lines 921–937. None of the changed lines falls in either range.
- **The diff is comments only.** `git diff -U0` of the file shows no changed line that isn't a scaladoc line. The PostToolUse formatter rewrapped the paragraph, and scalafmtCheck passed inside `check`.
- **No other pin needed changing.** After the edit, `git grep` under modules/spark (target excluded) finds `e59ddbe5` only in the new historical clause and `cf75487f` only in the new pin.
  - `ResolutionRunFixture`/`SyntheticResolutionAcceptance` `aaf3c621…` is a test fixture and a "never accepted" example. It is not a current pin.
  - `ResolutionAcceptanceSpec` hashes the policy file at test time.
  - `ResolutionAcceptance.Production` is still empty.
- **JOBS.md `9f2c2a66…` is unchanged.** The order asks only for the policy pin, and this is a JOBS.md revision citation. Current JOBS.md is 69569a52…, which hadoop-engineer owns. Same treatment as record 481.

FILES CREATED: none
FILES MODIFIED (sha256 before → after):
- /home/namkhanh/ScholarChain/modules/spark/src/main/scala/scholarchain/spark/ResolutionReader.scala
  - Before: 7b34f0660530bb714940a1d82232241f57f0cca0d5bd0121d57a6e8784939e5f (record 481 state; HEAD is bee562d7…)
  - After: b28c27a34bfae46844fe9a948d3670a10d4041c472aec953f0c673ac70c10c4d
  - Scaladoc only.

These files are unchanged by this order and still carry record 481's uncommitted edits:
- ResolutionReaderSpec 6b447c7d4de08e4c21495e28b8bdbfe97082df8e731cd337662d6157469447ff
- ResolutionReaderProbeMain 622d8889536681b82767bf085bc278f0bb2bbf7dfd39e29387aa60afb5aecd4b

Other unchanged files: ResolutionNio 0db2d1b3…, ResolutionAcceptance 5298eff1….

`git diff --stat -- modules/spark` against HEAD: 3 files, +42/−11. Record 481 had +41/−11; the extra line comes from this order's scaladoc rewrap.

COMMANDS RUN:
- Inside /home/namkhanh/ScholarChain only:
  - `sha256sum`
  - `git grep` over modules/spark and modules/hadoop, excluding `**/target/**`
  - `git status`, `git diff`, `git show HEAD:`
  - `grep`/`sed`/`awk` on the policy headings, records 477/481/482/483/488/493/495, and the scaladoc
  - Edit tool, once
- Process checks with `pgrep`/`ps`. Before sbt, the only other process was the orchestrator's earlier job (PID 435982), which was then running `researcher_resolution_expected.py selftest`. No java or sbt was running. I did not touch it.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` with no timeout:
  - Started with run_in_background. Output went to /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/se-496/check.out.
  - Result: EXIT=0, `[success] Total time: 707 s`, completed 19:32:09.
- Waiting: I used `timeout 590 tail --pid=<sbt java pid> -f /dev/null` twice.
  - The first wait reached 590 s while sbt was still running. It exited 124 and did not stop sbt.
  - The second wait exited 0 when sbt finished.
- At the end, neither java nor any waiter was running. No background command is left running. No search ran outside the repo, and I touched nothing in target or the held-out gold directory.

TEST RESULTS: `sbt check` exit 0, observed. markTestRun results, all Passed:

| Project | Tests |
|---|---|
| contractTests | 2206 |
| core | 2526 |
| core212 | 2526 |
| hadoop | 2212 |
| sparkAnalytics | 178 |
| entityResolution, rag, services, storage | 0 each |

The log has 0 `[error]` lines. The marker .claude/.last-test-run was refreshed at 2026-11-10 19:32:09 local.

VALIDATION RESULTS / OUTPUT SCHEMAS AND INVARIANTS:
- No output schema changed. The reader still exposes the same six typed RDDs plus the completion and outcome, and each record keeps its `provenance-v1`.
- The invariants are unchanged and the suite rechecked them:
  - (g): decode first, then the rule. R9 and R10 give OUTCOME_NOT_READABLE with no rule token.
  - D3 pre-read pins.
  - No collect of records.
- The production accepted set is still empty while the policy is DRAFT.
- This reader computes no metrics, so the time-window and bridge-definition laws do not apply.

ASSUMPTIONS:
- The order's statement, backed by records 488, 493 and 495, that A17d is wording only for spark is correct. I confirmed it only by the line ranges above.
- The JOBS.md `9f2c2a66…` citation is historical and outside this order's scope.

RISKS:
- No test compares the pin with the policy file's hash, so `sbt check` passes even when it is stale. It goes stale again after any further policy pass, including the acceptance edit, which would give accepted bytes d537eacd….
- The JOBS.md `9f2c2a66…` citation has not been checked against current JOBS.md (69569a52…).

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: orchestrator verification of the hashes, then code-reviewer on the hadoop and spark re-pins, then the human acceptance decision on cf75487f… / d537eacd….