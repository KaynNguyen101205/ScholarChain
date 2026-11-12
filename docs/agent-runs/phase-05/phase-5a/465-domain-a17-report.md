# Record 465: domain-engineer 5A-DE-A17 — A17 decisions in modules/core: COMPLETE

Stored by the orchestrator. Order `462`. modules/core/** only; both variants; base P2 commit f4771b29.

**Orchestrator verification (observed):** ResolutionRules 4c16c542… (was ec3fbd01…), ResolutionInvariants 0a8e70f4… (was 5ae68c67…), ResolutionComputationSpec 96fd77b0…, ResolutionInvariantScopeSpec 13fc6d62…, new ResolutionA17Spec 393c8b65…; unchanged ResolutionModel 65636e58…, ResolutionRunOutcome 70e10341…, policy b70802e6…; `git diff --stat -- modules/core` 4 files +289/−68 plus the new spec (diff `465-core-a17.diff`, 663 lines, including the new spec); generator `--check` 27 files, 0 differ; marker 2026-11-10 14:36:15 (owner's `sbt check` exit 0: contractTests 2176, core 2525, core212 2525, hadoop 2201, sparkAnalytics 177 per owner). Orchestrator rerun (core and core212 `Resolution*` + JavaSerializationSpec): "Tests: succeeded 742, failed 0" in each variant, exit 0.

**Notes:** the expected cross-module pin failures did not occur (the hadoop, spark and contract pins compare acceptance sets or are data/scaladoc, not the policy file's hash); they are stale and are re-pinned by their owners. Owner deviation: the `sbt check` log went to a file in the session scratchpad; an early recursive grep into target directories was killed; five other generators were mistakenly run with `--check` and failed without writing anything. ER consult (order 466) on the T-9 `groupProblem` assumption and the other assumptions.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 5A-DE-A17, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/462-domain-a17-order.txt. Build variants: core (Scala 3) and core212 (Scala 2.12), one shared source. Both compile and pass. Policy is the DRAFT b70802e6…5d87 (I checked its SHA-256 before and after); base commit is f4771b29.

## Summary
All 8 order items are implemented in shared `modules/core` source. `sbt check` exited 0, and **no test outside modules/core failed**. That differs from the order, which expected hadoop, spark and contractTests to fail. The pins do not fail because none of them hashes the policy file:
- `modules/hadoop/.../ResolutionAcceptanceSpec.scala:25` uses `DraftSha256` (7c7b8abd…) only in comparisons against the acceptance sets and the stand-in. It never compares it with the file's hash.
- In spark, the 7c7b8abd value is only in a scaladoc comment in `ResolutionReader.scala:17`.
- In contractTests, the policy SHA is data inside the reference vectors file.
- None of the reference vectors uses the inputs whose results changed.

So these pins are stale but they pass. Their owners still need to re-pin them as planned.

## What changed (per order item)
1. **X-3/X-4, literal reading** (`ResolutionRules.scala`). A new private `citedCandidate` returns a candidate only when it is the unique published candidate of the record's subject kind and canonical `PairOrder` pair.
   - X-3 counts records that cite no candidate, or whose `candidateId` is not the cited candidate's ID.
   - X-4 counts candidates that no record cites, so a candidate that is not unique for its pair is never cited.
   - Count units are unchanged: X-3 counts records, X-4 counts candidates.
2. **T-1** (`ResolutionInvariants.scala`):
   - The per-row class, `reasons` and `blockingChecks` check now runs only on rows in B-3 (`forall` instead of `exists`).
   - The researcher clause now compares, as multisets, each written researcher's distinct member `mentionId` set with the member sets of the minted components. It no longer compares researcher IDs.
   - A researcher is a `researcherId` carried by written membership rows, and its written members are those rows, including rows outside B-3 and repeated rows.
3. **T-6:** the number of written rows with a non-null `researcherId`, counted with multiplicity, must equal `mentionsMapped` (`ALL`).
4. **T-7:** still exactly one-to-one with B-3, so a missing, duplicate or extra row each fail it. The checks for a mention in two researchers and for two ORCIDs or two OpenAlex author IDs now use the distinct member sets.
   - **T-8** (implied by the A17 counting rule, not a numbered order item) now counts members as rows, with multiplicity.
5. **T-9:**
   - It reads only rows that carry a `researcherId`, plus derived decisions whose `leftId` is a written member.
   - From the written members' OBS and GRP it recomputes the rung, the `scr1` ID, `rulesFired`, Q and the group:
     - exactly one distinct `openalex-author` value gives rung 2; otherwise rung 4, and the researcher fails;
     - zero groups for the value means a null `anchorGroupId`, one group means that group's ID, and two or more groups means the researcher fails.
   - It checks each row's `researcherId` and each decision's `rightId` (W-e6) against the recomputed ID.
   - It no longer reads rows in B-3 that carry no `researcherId`.
6. **(ao) and `groupProblem`:** I confirmed that the existing `model.researchers.forall(_.groupProblem.isEmpty)` clause makes T-9 fail for (ao). I kept it, so T-9 fails whatever is written, including when the researcher's rows could not be built at all. The per-researcher check from GRP also fails (ao) on its own. See ASSUMPTIONS.
7. **Q-3 and R10:** confirmed. `ResolutionRunOutcome.checkRules` R10 ("R10: job names must be distinct", path `jobs`) refuses a repeated `jobs[].job` on both decode and encode. So `readBytes` returns a Left: the outcome cannot be read, and no outcome-rule state is reached. J10's outcome rule is hadoop-engineer's.
8. **Record 438 R-2:** T-10 and `authorshipsSafe` are unchanged.

## Tests (shared source, both variants)
- **`ResolutionInvariantScopeSpec`:**
  - The doc comment now describes the A17 scope.
  - The OPEN #77 pin is now the determined test "(aj) … exactly [T-1, T-6, T-7, T-14]".
  - (ai) is pinned to exactly [T-10].
  - New: (ak) exactly [T-6, T-7, T-14]; (al) exactly [T-1, T-6, T-8, T-10, T-14].
  - New: record 461 item 4 (the anchor carrier's row written UNRESOLVED) gives exactly [T-1, T-6, T-8, T-9, T-10, T-14].
  - New: a T-1 control (a row outside B-3 with no `researcherId` gives exactly [T-7, T-14]).
  - New: T-7 missing and duplicate unmapped rows each give [T-7, T-14].
  - New: relabelling every member row with another ID does not fail T-1, but fails T-9, T-10 and T-14.
- **New `ResolutionA17Spec`:**
  - (am): R10 refuses a SUCCEEDED, COMMITTED, published outcome with a repeated job name on decode and in the producer; a control with distinct names decodes.
  - (an): [X-3, X-4] with counts 1 and 2, and [X-3, X-4, X-9] while DRAFT; citing either of the two IDs gives the same listing.
  - (an′): [X-4] with count 2, and [X-4, X-9] while DRAFT.
  - An (an) control: a unique candidate is cited, and a WORK candidate on the same endpoints is another kind.
  - (ao): S4 with no rule before computation, [X-9] while DRAFT, and after computation [X-10] with T-9 failing. T-9 also fails when the written `anchorGroupId` is group g, group h or null. An X8 control with one group passes.
- **`ResolutionWorld.Spec`** (in `ResolutionComputationSpec.scala`) gained a `groups` parameter. Its default is empty, so earlier tests are unchanged.
- **Negative control:** with the f4771b29 versions of the two main files temporarily restored, 5 of the new tests failed: (an), (ak), (al), the T-1 control and the T-1 relabel test. I then restored my files and confirmed their SHA-256 values. (an′), (ao) and item 4 also pass on the old code, as the old semantics predict.

FILES CREATED:
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionA17Spec.scala, sha256 393c8b656669c7d4b7fadbc324ddca9af75a7964f2ce4f866b90542ce5c6a496

FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRules.scala, sha256 4c16c5426c366f07eca5139c381ed5df5b9b2fcf61722ee45f2a4fdc44a5f660
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala, sha256 0a8e70f49dae1fdeb5dbe96dd22c7ae9eb5a6c88d8fc770ba2bb44b418fb01e0
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionComputationSpec.scala, sha256 96fd77b09f903ed41fd6c87d0cf493dbca8a5311a9e55d5b2559cce979d70eb2
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionInvariantScopeSpec.scala, sha256 13fc6d623c9a5f9f29a17ccc84fbd7c77c82afcb1c54511207c73b781ab4692e
- `git diff --stat` for modules/core: 4 files, +289/−68, plus the new spec.
- Policy is unchanged at b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87.

COMMANDS RUN:
- Reading and search: Read, `sed`, `grep` and `git grep` inside the repository; `git show f4771b2:` for the negative control; `sha256sum`.
- An early recursive `grep -r` over `modules` and `tests` ran into target directories and was moved to the background. I killed it; it wrote nothing.
- `python3 -I` heredoc scripts to apply edits to my own files.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "core/testOnly scholarchain.domain.Resolution*"`: 614 passed, before the test changes.
- `sbt ... fmt "core/testOnly scholarchain.domain.Resolution*" "core212/testOnly scholarchain.domain.Resolution*"`: 628/628 passed in each variant.
- Negative control `sbt ... "core/testOnly scholarchain.domain.ResolutionA17Spec scholarchain.domain.ResolutionInvariantScopeSpec"` on the f4771b29 main files: 5 failed, 18 passed (expected).
- `python3 -I modules/core/tools/gen_resolution_vectors.py --check`: "checked 27 files, 0 differ", exit 0.
- I also ran `--check` on the other five generators by mistake. They do not support the flag, read it as an output directory, and failed with FileNotFoundError. They created nothing (I checked).
- `timeout 3600 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` in the background, logged to /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/check.out.txt, plus `timeout 170 tail -f | grep` waiters.
- One busy-wait waiter and one tail waiter were moved to the background; I killed both. No background process is left running.

TEST RESULTS:
- `sbt check`: exit 0, `[success] Total time: 1271 s`.
- markTestRun:
  - contractTests: 2176 tests, Passed
  - core: 2525 tests, Passed
  - core212: 2525 tests, Passed
  - hadoop: 2201 tests, Passed
  - sparkAnalytics: 177 tests, Passed
  - entityResolution, rag, services, storage: 0 tests each
- `.claude/.last-test-run` was refreshed at 14:36:15, after the last edit.
- Failing tests outside modules/core: **none**.

VALIDATION RESULTS:
- Generator `--check`: 0 of 27 differ.
- Format check passed inside `sbt check`.
- No change outside modules/core. The other modified paths in `git status` (datasets/*, the policy, tests/datasets/) were already there and are not mine.

ASSUMPTIONS:
- **Model-level `groupProblem` clause in T-9 (needs ER consult).** I kept it so that "T-9 fails … whatever is written" also holds when the producers cannot build the researcher's rows. It reads the recomputed minted components, which are not literally in T-9's A17 read set. The per-written-researcher GRP check alone also fails (ao) whenever rows are written.
- **Minted components in T-1.** T-1's one-to-one comparison uses every minted component (`model.researchers`), including any whose anchor key cannot be built. X-15 refuses that case before X-10 is evaluated.
- **Duplicate candidates in X-3/X-4.** Two byte-identical published candidates on one kind and pair count as "two or more", so neither is cited.
- **Outcome filter in T-9.** T-9 checks every derived decision whose `leftId` is a written member, without filtering on `outcome`, because `outcome` is not in its read set. T-10 judges the outcome.

RISKS:
- The expected cross-module failures did not appear, because the hadoop, spark and contract pins do not hash the policy file. Stale 7c7b8abd pins stay in hadoop's test, spark's scaladoc and the contract vectors until their owners re-pin them.
- The reference implementation (test-engineer's) has not changed. Its X-3/X-4 and T-9 still differ from core for (an), (an′) and (ao), but no reference vector exercises them yet.
- Stable IDs, schema versions and wire formats: no change. No contract break, and no serialization consumer is affected. Only rule and invariant semantics changed, as the A17 text requires.

MANUAL ACTION REQUIRED:
- The ER consult (entity-resolution-engineer) on this change, especially the T-9 `groupProblem` assumption.
- Follow-up orders for the hadoop, spark and test-engineer re-pins, as record 461 routes them.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: entity-resolution-engineer consult review, then hadoop, spark and test-engineer orders, then one combined code-reviewer review.