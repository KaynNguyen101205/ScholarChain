# Record 481: spark-engineer 5A-SE-A17 — Scala 2.12 reader under A17, re-pin, record 446 NITs: COMPLETE

Stored by the orchestrator. Order `477`. modules/spark/** only; sparkAnalytics on core212.

**Orchestrator verification (observed):** ResolutionReader 7b34f066… (was bee562d7…) — the main-source diff has no non-comment changed line (scaladoc only); ResolutionReaderSpec 6b447c7d…, ResolutionReaderProbeMain 622d8889… (doc only); unchanged ResolutionNio 0db2d1b3…, ResolutionAcceptance 5298eff1… (production accepted set empty); `git diff --stat -- modules/spark` 3 files +41/−11 (diff `481-spark-a17.diff`); marker 2026-11-10 16:18:51 local (owner's second `sbt check` exit 0; first failed scalafmtCheck on its own doc wrap); sparkAnalytics 178 per owner. No process left.

**Result:** Q-3 already held (decode before rule; R10 → OUTCOME_NOT_READABLE, never NOT_SUCCEEDED), now pinned by a discriminating test; H-1 does not apply (no upstream re-open; D8); scaladoc re-pinned to e59ddbe5…; record 446 NITs 2-4 done. No ER consult needed (no behaviour change).

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: 5A-SE-A17, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/477-spark-a17-order.txt. Build variant: sparkAnalytics on `core212` (Scala 2.12) only. The compatibility requirement is unchanged: no build file, no dependency and no `core` or Scala 3 artifact was touched. Policy DRAFT e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d. I checked it with sha256sum before starting.

## Summary
- **Item 1, Q-3 (§7.6 :542): the reader already does this. Production behaviour is unchanged.**
  - `ResolutionReader.readOutcome` decodes with `ResolutionRunOutcome.readBytes` before it calls `ResolutionOutcomeRule.check`.
  - Any codec error, including core R10 (`ResolutionRunOutcome.scala:472-475`, "R10: job names must be distinct"), becomes OUTCOME_NOT_READABLE with `outcomeRule = None`.
  - The rule only runs on an outcome that decoded, so a repeated job name can never produce OUTCOME_NOT_SUCCEEDED.
  - A regression already existed: `(g) OUTCOME_NOT_READABLE: an outcome with a repeated jobs[].job (R10, BD-W11; D7)`. I strengthened it in two ways:
    - (i) It now also asserts `r.outcomeRule == None`.
    - (ii) I added a new test, "(g) a repeated jobs[].job is OUTCOME_NOT_READABLE, never OUTCOME_NOT_SUCCEEDED, on an outcome the rule would refuse (policy section 7.6 Q-3, human order 453 section 1; core R10)".
  - How the new test works:
    - It uses a NOT_STAGED/FAILED outcome with two jobs.
    - Control: with two distinct names, the bytes decode and the reader gives OUTCOME_NOT_SUCCEEDED / NotSucceeded, through the existing `ruleRefusal` helper.
    - Then the second name is changed to "ResearcherResolutionJob". The codec now refuses with R10, and the reader gives OUTCOME_NOT_READABLE, with `outcomeRule` None and "R10" in the detail.
    - Why this discriminates: a reader that judged the outcome by its states first would answer OUTCOME_NOT_SUCCEEDED.
  - I ran no mutation. The rule cannot be reached without a decoded outcome, so the decode-then-rule order can't be inverted without rewriting the function.
- **Item 2, H-1: does not apply, as record 461 says. No change.** The Scala 2.12 reader re-opens no upstream and has no upstream or Jobs step. This is the accepted D8 difference, stated in the scaladoc's "NOT APPLIED" paragraph. A recorded `runDir` with a `.` or `..` segment in the completion's `upstreams` is never opened by this reader.
- **Item 3, re-pin:**
  - The `ResolutionReader.scala` scaladoc now cites DRAFT `e59ddbe5…f45d`, A17c, the A17 pass of human order phase-5a/453 §1, and a one-clause statement of Q-3. It was `7c7b8abd…eef6`.
  - `git grep` found no other current-policy pin under modules/spark.
  - `SyntheticResolutionAcceptance.scala:7` names DRAFT `aaf3c621…` only as an example of a revision the test set must never hold. That is not a pin, and I left it unchanged.
  - `ResolutionAcceptanceSpec` hashes the policy file at test time, so it needs no re-pin.
  - The JOBS.md `9f2c2a66…` citation was out of scope and is unchanged.
- **Item 4, record 446 NITs, all trivial and done (test-only):**
  - NIT 2: the probe doc in `ResolutionReaderProbeMain` now says `driver`/`full` use the test-only accepted set and production bounds, while `partition`/`unlisted` use no accepted set.
  - NIT 3: the absent-case loop now first asserts `tasks.map(_.path) == results(absent).map(_.path)`.
  - NIT 4: the driver D3 test now uses `fresh("driver-d3")` instead of `fresh("pre-read")`.
  - NIT 1 was about report text only. No code was involved.

FILES CREATED: none
FILES MODIFIED (sha256 before → after; the before values are HEAD and match record 446):
- /home/namkhanh/ScholarChain/modules/spark/src/main/scala/scholarchain/spark/ResolutionReader.scala — bee562d72615fc361f01efb445bf119f02a3df0a13bbacf9019ed00974e08aec → 7b34f0660530bb714940a1d82232241f57f0cca0d5bd0121d57a6e8784939e5f (scaladoc only)
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderSpec.scala — 68efaad52e440caefe63e5236f06de1ea44e7920c713029402d8c4ff0457aae5 → 6b447c7d4de08e4c21495e28b8bdbfe97082df8e731cd337662d6157469447ff
- /home/namkhanh/ScholarChain/modules/spark/src/test/scala/scholarchain/spark/ResolutionReaderProbeMain.scala — b7148501d800acd8175052d3fecf25c27a38f8d5233582130192e49c4bbe3312 → 622d8889536681b82767bf085bc278f0bb2bbf7dfd39e29387aa60afb5aecd4b (scaladoc only)
- `git diff --stat -- modules/spark`: 3 files, +41/−11.

COMMANDS RUN:
- Reading and searching:
  - `sha256sum` on the policy and the changed files.
  - `git grep` limited to modules/spark and modules/core/src/main, plus `git status`, `git diff` and `git show HEAD:` for the hashes.
  - `sed -n` and the Read tool on records 461, 475, 440 and 446 and on the spark sources.
- Editing: Edit, plus one `python3 -I` stdin script that made three exact single-occurrence replacements in the two test files.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/testOnly scholarchain.spark.ResolutionReaderSpec"` → 53 succeeded, 0 failed.
- `sbt ... check` (first run) → exit 1: scalafmtCheck flagged `ResolutionReaderProbeMain.scala` (my doc wrap).
- `sbt ... sparkAnalytics/Test/scalafmt` → reformatted that 1 file. I used it in place of `sbt fmt` so that other owners' modified files were not touched.
- `sbt ... check` (second run), with no outer timeout → EXIT=0, `[success] Total time: 709 s`. The marker `.claude/.last-test-run` was refreshed at 16:18:51.
- `timeout 900 sbt ... sparkAnalytics/test` → 178 succeeded, 0 failed, 6 suites. I re-ran it only to get the count, because my `check` output filter did not catch the per-suite totals.
- Process limits — disclosed deviations:
  - The harness moved the second `sbt check` to the background after 180 s. It captured the output to its own task file under the session scratchpad, /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/tasks/b1lkfcmlw.output. I did not redirect it myself.
  - A waiter `tail -f | grep` was also moved to the background. I stopped it with `kill` after `check` finished (exit 143), and `pgrep` then showed no remaining waiters.
  - No background command is left running.
  - No search ran from / or /home, nothing under target or the held-out gold directory was touched, and no denied operation was bypassed.

TEST RESULTS:
- `sbt check` exit 0, observed.
- sparkAnalytics: 178 succeeded, 0 failed (was 177 per record 446; +1 is the new Q-3 test).
- The `check` log shows both R10 tests passing, along with the hadoop "Q-3 …" tests already in the tree.

VALIDATION RESULTS / OUTPUT SCHEMAS AND INVARIANTS:
- No output schema changed. The reader still exposes the same six typed RDDs plus the completion and outcome, and every record keeps its own `provenance-v1`.
- Invariants rechecked by the suite:
  - (g) order: decode first, then the rule. R9 and R10 give NOT_READABLE with no rule token.
  - D3 pre-read pins on the driver, executor and (e) paths.
  - There is no collect of records.
- No metrics are computed by this reader, so the time-window and bridge-definition laws do not apply.

ASSUMPTIONS:
- "Core as of record 476" is the current working tree. The R10 codec text is in `modules/core/src/main/scala/scholarchain/domain/ResolutionRunOutcome.scala`, which shows no uncommitted change.
- The `aaf3c621…` example in `SyntheticResolutionAcceptance` is not a "spark mention" of the current policy that needs re-pinning.

RISKS:
- The pin goes stale again if the policy changes after e59ddbe5.
- The JOBS.md `9f2c2a66…` citation in the same scaladoc was not rechecked against current JOBS.md, which hadoop-engineer owns.
- The strengthened test pins behaviour through core's R10 message prefix "R10:". If core changes that text, `codecRefuses` fails and the cause is visible.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: ER consult on this delta (read-only, already running in parallel), then the test-engineer re-derivation and re-pin, then one combined code-reviewer review.