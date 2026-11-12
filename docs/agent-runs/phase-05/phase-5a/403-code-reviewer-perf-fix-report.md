# Record 403: code-reviewer 5A-CR-57 — re-review of record 391 finding 1 fix (domain order 392, record 399): APPROVE

Stored by the orchestrator. Order `401`. Read-only (Read, Grep, Glob inside modules/core and the record directory); no command run; hashes and test counts taken from record 399 (orchestrator-observed).

**Orchestrator verification (observed, after the review):** ResolutionModel 6bb34c45…, ResolutionInvariants 4dfedc4b…, ResolutionRules ec3fbd01… unchanged.

**Disposition:** record 391 finding 1 closed. Findings 1-2 (LOW, domain-engineer: guard message wording in the collision case; optional ORCID-scan mutation to show the budget catches it) for a later domain order, batched with any core change the remaining work needs. Finding 3 (INFO) carried to the next ER policy pass (record 402 W-a/W-b) and to hadoop's I3 driver (order 398, already stated).

## Reviewer report (verbatim)

VERDICT: APPROVE

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-57 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/401-code-reviewer-perf-fix-order.txt). This re-reviews record 391 finding 1 as fixed by domain order 392 (record 399), with ER consult record 402 as input. Build variants: core (Scala 3) and core212 (Scala 2.12), shared source. Compatibility requirement: the shared source must compile and pass in both variants. Record 399 shows 719/719 per variant in the orchestrator rerun, and 2502/2502 per variant in the owner's `sbt check`.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read, Grep and Glob only. I kept Grep and Glob inside modules/core, with one Glob on the record directory. I did not search target directories, and I did not touch the gold directory, packets, labels or return files.

TEST RESULTS: I ran nothing. These are the results the orchestrator supplied in record 399:
- Targeted rerun: core 719 passed and 0 failed; core212 719 passed and 0 failed.
- The owner's `sbt check` exited 0.
- Generator `--check` reported "checked 27 files, 0 differ".
- The existing specs are unchanged, with the same hashes as before: ResolutionComputationSpec 9d94f884… and ResolutionRunSpec 6b837154….

VALIDATION RESULTS (I checked each criterion against the code):

1. Outputs are byte-identical. Every changed path computes the same values as the formulas it replaces.
   - `innerDecisions` (ResolutionModel.scala:260-270) builds `compOf` only from components with two or more members (:308-310), and components partition the nodes. A decision with both endpoints in component C is therefore exactly one with `compOf(left) == compOf(right) == C`. That is the same set the old `mmBetween` filter selected.
   - `groupBy` keeps encounter order within each bucket in Scala 2.12 and Scala 3, so each bucket is `mm` filtered, in `mm` order.
   - Decisions whose endpoints fall in no component (including singletons, X-5 endpoints, and decisions that cross components) land in no bucket.
   - `compOf` indexes match `pre` and `componentModels`, because both are built with `multi.zipWithIndex` followed by `map` (:338, :401). So the mention-class lookup at :493-495 is consistent.
   - `researchersByValue` (:275-281) lists researcher indexes in ascending order, because `researcherOrcids` is in index order and `groupBy` keeps that order. Each researcher's values are distinct (`values()` applies `distinct`, :325-326). The split values are still sorted under UnsignedUtf8 (:604).
   - The Map results are only looked up, never iterated into output.
   - `carried` now gathers observations through `obsBySubject` in a different order, but every consumer either sorts and dedups (`values`) or sorts by value (`sortedStable`, :445-449 and :607-611). Order therefore cannot reach output.
2. `sortedByUtf8` keeps the same order (:161-194).
   - It compares the same strict `Utf8.encode` bytes as `UnsignedUtf8.compare` (Utf8Order.scala:14-55), element by element, which is the `Ordering.Tuple3` order.
   - Equal keys are possible only for equal strings, so the stable TimSort cannot reorder anything visible.
   - It returns inputs with fewer than two elements unchanged, as before.
   - One theoretical difference: it encodes every key eagerly, so it could throw on malformed text that a lazy comparison would never reach. That cannot happen here. Every key is a parsed MentionId or WorkId endpoint (MatchDecisionV2.scala:309-313, :368-372), a mention ID, or a `subjectKind` wire value.
   - The U+FF5E versus U+1F600 case is tested (ResolutionScaleSpec.scala:98-122).
3. T-7 index (ResolutionInvariants.scala:647-666). An observation counts exactly when its subjectKind is MENTION, its subjectId is a member, and its namespace matches. `members` is a Set and only distinct values are counted, so the result is the same set cardinality as before. This agrees with ER record 402 (2).
4. No public signature change that I could detect. The new helpers are `private[domain]`, and `PassView` and `x1Of`, `boundDecisionOf` and `bindingOf` are private. Without a prior version I cannot diff, but hadoop compiled and passed in the owner's `sbt check`, and JavaSerializationSpec is unchanged.
5. The guard (ResolutionModel.scala:294-298) fires only outside the precondition.
   - A repeated mentionId means the same (workId, position, rawName). That is a shared slot, which `x7` refuses before computation (ResolutionRules.scala:661-673). Both `x7` and the guard read `origins(runs)`.
   - Byte-identical repeat lines are also shared slots. The test at ResolutionScaleSpec.scala:290-308 shows that case is listed `[X-7]` and then throws.
   - The only divergence is a 128-bit digest collision (record 402).
   - In-repo callers call `compute` only on S4 runs with no prior rule: ResolutionComputationSpec.scala:282 and the scale spec.
6. `PassView` (ResolutionRules.scala:348-375) keeps X-1 decoding nothing when there are two or more entries.
   - `x1Of` takes `classified` by name and forces it only when there are fewer than two entries (:331-342).
   - `boundDecisionOf` does not evaluate `x1Holds` unless there is exactly one decision entry (:416).
   - The `flatMap` that reads `classified` runs only after `boundDecisionOf` returns Some.
   - With exactly one entry, `classified.headOption.flatten` is `classifyLines(decisionLines(p))`, the same value that `BoundRuns` held before.
   - The order of the state ladder (S1, then S2, then S3, then S4), the `s4Findings` rule order and the `RuleIds` sort in `evaluate` are unchanged (:766-806).
7. The scale test is meaningful.
   - The 50,000-component world has one accepted record per component and 1,000 rejected crossing records, and each of its 50,000 researchers carries one ORCID value. Under the replaced formulas that is about 2.55×10^9 set lookups for the decision filter plus about 2.5×10^9 scans for the ORCID count. The owner's mutation with `mmBetween` put back did not finish within 590 s at 100k components.
   - It asserts every minted component, every mapped mention, one inner edge per component, 500 ORCID splits with exact members and observations, and `effective.size`.
   - The time is measured only around `compute`, not world construction, using the computing thread's CPU time. `compute` is single-threaded, so GC and JIT threads are excluded.
   - It is not flaky by design. Headroom is about 2x at the observed loaded 14.4 s against 30 s. This is acceptable, and the owner disclosed it.
8. The refusal spec discriminates (ResolutionOutcomeRefusalSpec.scala:38-67).
   - For each vector whose note is tagged R<n>, the set of R tags in its errors must equal `{R<n>}`. If that rule were lost, the set would be empty and the test would fail.
   - Every R1 to R10 has a vector (:33-36).
   - The R9 and R10 paths are pinned (:69-84).
   - The message prefixes "R1:" to "R10:" exist in ResolutionRunOutcome.scala:386-475.
   - Non-R vectors are only required to have at least one non-R refusal. That matches the stated scope.

FINDINGS (none blocking):
1. LOW, documentation accuracy. Owner: domain-engineer.
   - Location: ResolutionModel.scala:295-297. The exception text reads "decoded mention line(s) repeat a mentionId (X-7 holds; the run must not compute)".
   - Failure input: two different (workId, position, rawName) triples whose `mnt1` digest128 collides. X-7 does not hold in that case.
   - Impact: the operator gets a misleading diagnosis in an unreachable collision case only. Behaviour is fail-closed and correct.
   - Fix: reword along the lines of record 402, e.g. "a shared slot, which X-7 refuses, or an ID collision".
2. LOW, test coverage gap. Owner: domain-engineer.
   - The CPU-time budget is shown to catch a reverted decision filter, by the owner's mutation. It has not been shown to catch a reverted ORCID value scan on its own. That scan is about 2.5×10^9 short-Vector `contains` calls on this world: probably over 30 s, but unmeasured.
   - The equality reference test (ResolutionScaleSpec.scala:84-96) pins the result, not the cost.
   - Optional: run that mutation once, or record the estimate.
3. INFO, carried forward. Owner: entity-resolution-engineer, next policy pass.
   - The collision-only divergence between the guard (operational stop) and the literal policy text (X-10 refusal) is open under W-a and W-b in record 402.
   - The obligation that the I3 driver treats the throw as an operational stop stays with hadoop-engineer (records 391, 399 and 402).

ASSUMPTIONS:
- The prior code is untracked and could not be diffed. I judged equivalence against the replaced formulas as described in records 391 and 399, the reference implementations kept in ResolutionScaleSpec.scala:19-35, and the unchanged existing specs.
- I accepted the file hashes and test counts as the orchestrator observed and supplied them in record 399. I did not recompute them.

RISKS:
- The CPU budget has about 2x headroom on a loaded host. A much slower CI host could fail it. The remedy is to raise the budget, which stays far below the cost of the old formulas.
- Wall-clock time is used only as a fallback on a JVM that cannot measure thread CPU time. Under contention that fallback would likely fail, as the second gate attempt in record 399 did. It is not used on HotSpot 17 on Linux.
- `evaluate` followed by `boundRuns` still decodes twice. The owner disclosed this and it is not blocking.

MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator can close record 391 finding 1. The LOW items are optional and go to domain-engineer under a later order. W-a and W-b go to the next ER policy pass.

Relevant files:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionModel.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionInvariants.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ResolutionRules.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionScaleSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ResolutionOutcomeRefusalSpec.scala