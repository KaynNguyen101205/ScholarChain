# 4E step 4: code-reviewer review of steps 1-3 (APPROVE) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator dispositions:**
- Finding 1 (test-engineer, three tautological assertions): goes into the step 6 test-engineer order, which comes before step 8.
- Finding 2 (BK §2 wording): carried for entity-resolution-engineer, as ruled in `17`/`18`.
- Finding 3: carried into the step 5 order `22`.
- Finding 4: not required, as the reviewer decides. It is offered to hadoop-engineer as an optional in-run invariant.
- Finding 5: carried as INFO.
- Finding 6: goes into the step 6 order (independent digest vectors).

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4E-REVIEW-2, step 4 of next-slice-4e/15 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/20-code-reviewer-step4-order.txt). This was a read-only review of steps 1 (the 09 clarification diff only), 2a, 2b (A, B, R1) and 3. Build variants reviewed: shared modules/core source compiled as `core` (Scala 3.3.9) and `core212` (Scala 2.12.18); `contractTests` (Scala 3, test only, against `core`); standard-library Python tools.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I have no Bash. I used Read, Grep and Glob only.
TEST RESULTS: I ran no tests. From the gate files I read myself:
- c1: `c1-core.exit.txt` reads `exit=0`. `c1-core.out.txt:1498` and `:2993` each read "Tests: succeeded 1451, failed 0" (core, then core212).
- t1-2: `t1-2-check.exit.txt` reads `exit=0`. `t1-2-check.out.txt:5313-5321` are the markTestRun lines: contractTests 689, core 1451, core212 1451, entityResolution 0, hadoop 979, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed. `:5322` is `[success]`. `:1239` reads "unicode code points checked against the JDK: 164".
VALIDATION RESULTS:
- Gate validity (check 7):
  - c1 and t1-2 each have their own directory, exit 0 and an empty `hashes/*.diff.txt` (0 bytes, identical bracket).
  - t1 is exit 1 with an invalid bracket. t1-2 supersedes it, as recorded.
  - The core212 run is a real Scala 2.12 run: VariantWiringSpec runs in the core212 pass (`c1-core.out.txt:1501-1504`). Shared core specs (BlockingVectorsSpec, the goldens, ConfigBlockingSpec) run in both variants.
- Closed list (check 3):
  - The session-start git status shows exactly 23 modified tracked files: the ratified docs/agents.md plus the 22 closed-list files in 13 and 19. ConfigLoaderSpec is allowed by A-17: only `:48` (47) and the bounds row at `:388-393`.
  - The existing goldens and ID vectors are in base.pre.sha256 (36 domain resource lines), and none appears among the reported FAILED lines. So P2 holds on the supplied output. I did not run sha256sum myself.
- Independence (check 4):
  - The R1 changes are only D1 (a recording superset) and D2 (an invalid input replaced). I checked by hand that the new ORCID 0000-0003-1415-9269 has a valid ISO 7064 check digit (9).
  - The harness at CandidateVectorContractSpec.scala:82-166 fails closed:
    - It works out each input's code points itself on the JDK: the input, its NFD and its NFC.
    - It fails when a needed code point is missing from the entry or from the table, or when an entry has no `codePoints`.
    - It checks every table entry against `Character.getType` and `Normalizer`.
    - Subjects that core refuses are not skipped silently: `:251-261` fails the gate.
    - The 4 OQ-2 entries are asserted as refused, and their count is pinned at `:344`.
- Policy hashes: the frozen 09 values are asserted at CandidateVectorContractSpec.scala:564-573.
ASSUMPTIONS:
- I took the base state and the sha256sum -c lines from the orchestrator-observed records 13 and 19 and from base.pre.sha256. I could not see the base file contents, so for Ids.scala and StableIds.scala I confirmed only that they are additive in structure (Ids.scala:385-408, StableIds.scala:584-684).
- I accepted the 09 clarification diff as stated. It is consistent with the current policy text I read: BK:42-43, :55, :219, :382-383 and CF:41.
RISKS:
- The mention-to-source binding gap is carried. Core cannot bind an mnt1 to its SourceRef without the work, so CandidateBlockMember, CandidateCoverage, CandidateOverflow, MatchCandidate (MENTION) and CandidateSide accept a mention ID with another source's SourceRef. Only `CandidateSide.forMention` binds by construction. J05s and J06 must build sides only through `forMention` and `forWork`.
- `MatchCandidate.read` does not apply the inline/pointer form rule. `formProblems(c, maxInlineBlockIds)` must be called by the step 5 in-run check and the step 5 gate, with the run's recorded value.
- core212 is not compared against the independent vectors. It is compared only against domain-engineer's own second derivation.
- PC-11 is still pending human confirmation.
MANUAL ACTION REQUIRED:
- The human confirms PC-11.
- The stray `/home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc` is untracked and not git-ignored. Removing it needs authorization.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: step 5 (hadoop-engineer). Findings 1 and 2 go to a bounded test-engineer order before step 8. Findings 3 to 6 are carried.

VERDICT: APPROVE

How the CHECK items came out:
1. Contracts:
   - The five published records, the internal side codec and the registry match 12 §4 as amended by 10 A1-A6, 14 A-6 and 19 P1/P2. This covers the fields, `BlockDisposition.of`, inline and oversize blocks, the `coverage-by-block:` and `blocks-by-candidate:` pointers, the streamed Builder, the coverage keyCount rules, strict ObjReader decoding, and the label allowlists with null model and prompt versions.
   - The cbk1 and mc1 preimages match 12 §4 exactly (StableIds.scala:622-681), with level as decimal text.
   - `exactGroupIds` and `exactConflictIds` are inline, sorted and not bounded.
   - Nothing decides, scores, thresholds or ranks.
2. D4:
   - No default in any layer (ConfigBlockingSpec:67-78; the defaults file has no blocking key).
   - Hadoop interprets exactly six paths (ConfigComponents.scala:408-423), and the schema stays v1.
   - Affected and unaffected components are each tested in core (ConfigBlockingSpec:106-146) and in contracts (ConfigComponentContractSpec:458-585).
   - The source-break wording in 13 matches 19 D4 and A-8.
3. Closed list and P2: confirmed on the supplied output, with the limits stated above.
4. Independence: satisfied (see VALIDATION RESULTS).
5. ER finding 1 is NOT required (see finding 4).
6. I compared BlockingText, BlockingPolicy and CandidateFeatures line by line against BK §§2-12 and CF §§1-7, and found no divergence. Exception safety is acceptable: record factories go through `Validated.build`, which catches NPEs, and the leftovers are in finding 5.
7. Gates are valid as stated.

FINDINGS

1. LOW: weak tests (three tautological assertions). Owner: test-engineer.
   - Evidence:
     - CandidateRecordContractSpec.scala:403: `assert(CandidateCoverage.membership(mD.subjectId, mO.source, b, producer, runId).isLeft || true)`, under the comment "the subject must be bound to the line's source".
     - The same file at :537: `assert(CandidateFeatures.compute(mD, mD2).isRight || true)`.
     - The same file at :590: `assert(CandidateBlockLink.of(m, b2, BlockingFamily.R1, 0, producer, runId).isLeft || true)`.
   - Failure input: each of these passes whatever core returns. At :403, core actually accepts a DBLP mention with an OpenAlex SourceRef (the carried binding gap), but the test reads as if binding were enforced.
   - Impact: the 689-test count includes three checks that check nothing, and the :403 comment states a guarantee that does not exist. No production defect is hidden, because the gap is already recorded.
   - Fix: replace each one with an assertion of the actual behavior, labeled as a residual. For example, assert `.isRight` at :403 with the comment "residual: core cannot bind a mention to its source; the producer binds", and the same at :590 for family/blockId consistency, which is a cross-record gate check. Or delete them. Do this in a bounded order before step 8.

2. LOW: the BK §2 reference and harness obligations disagree for rootKeyText inputs (carried, policy wording). Owner: entity-resolution-engineer.
   - Evidence: BK:42 requires the reference to record, for a rootKeyText input, only the code points "classified under §10 step 5". BK:43 has the harness derive "the input, plus its JDK Normalizer NFD and NFC forms" for every vector input.
   - Failure input: `bk17-f2-decomposed`. A reference that meets BK:42 exactly fails the gate, as t1 showed (17-test-contracts-report-b.md:23-27).
   - Impact: no false pass is possible, because the harness is the stricter rule. A conforming reference can still fail.
   - Fix: reconcile the wording under a later label or a recorded consult, as ruled in 17 and 18. It does not block 4E.

3. INFO: the mention-binding gap and the form rule are not enforced by the decoders. Owner: hadoop-engineer (step 5).
   - Evidence:
     - `SourceAssertionRules.subjectProblem` cannot bind an mnt1 to its source: MatchCandidates.scala:328-329 (members), :994-996 (coverage), :1380-1382 (candidate), :1728-1730 (overflow, called with `None`).
     - `MatchCandidate.validate` does not apply `formProblems` (:1279-1299).
   - Failure input:
     - a DBLP mention ID carrying an OpenAlex SourceRef;
     - a decoded pointer-form candidate with `blockCount` 1.
     Both decode successfully.
   - Impact: a producer bug could publish mislabeled sides, or the wrong form.
   - Fix (step 5 order): build sides only through `CandidateSide.forMention` and `forWork`; call `formProblems` with the recorded `maxInlineBlockIds` in the in-run check and in `openCandidate`; and add seam tests for both.

4. LOW, optional: ER consult finding 1. The coverage validator is wider than the policy. Owner: domain-engineer. Decision: NOT required for 4E.
   - Evidence: CandidateCoverage.noBlockProblem (MatchCandidates.scala:954-964) accepts lines the policy rules out:
     - TOO_MANY_KEYS at W1, W2 or W3;
     - KEY_TOO_LONG with keyCount ≥ 2 at a single-key level (BK:157, :278).
   - Failure input: (W1, 0, KEY_TOO_LONG, keyCount 3) is accepted.
   - Impact: none on correct producers. `BlockingPolicy.evaluate` cannot produce these lines, and hadoop builds lines from `KeyResult`. The validator rejects nothing the policy allows.
   - Reason not required: tightening it would mean a core change and a re-gate for a tripwire that `evaluate` already makes unreachable. If it is wanted, allow TOO_MANY_KEYS only at RX, RW and WX level 0, and require keyCount == 1 for KEY_TOO_LONG at R1/0, R1/1 and every W level. Alternatively, hadoop-engineer asserts it as an in-run invariant at step 5.

5. INFO: public helpers that are not total on null or empty input. Owner: domain-engineer (optional).
   - Evidence:
     - `CandidateFeatures.exactConflictIds(null, _)` throws an NPE (CandidateFeatures.scala:389-392).
     - `BlockDisposition.of(null, ...)` throws an NPE when the block is oversize (MatchCandidates.scala:71).
     - `BlockingText.firstCodePoint("")` throws (BlockingText.scala:153).
     - `CandidateBlock.countsOf(null)` throws (MatchCandidates.scala:448-460).
   - Impact: every internal caller guards these inputs, and BlockingText documents that it takes non-null, well-formed text. There is no reachable failure from the records.
   - Fix: none required. Optionally return Left, or document the precondition, in a later bounded order.

6. INFO: block and candidate digests have no independent derivation. Owner: test-engineer (step 6, optional).
   - Evidence:
     - The independent vectors cover cbk1 and mc1 only (CandidateVectorContractSpec.scala:497-562).
     - `memberDigest` and `blockDigest` (tags `scholarchain.candidate-block-members` and `scholarchain.match-candidate-blocks`, MatchCandidates.scala:213-280) are checked only by core's own recomputation and by domain-engineer's same-author generator (13 RISKS item 6).
   - Impact: a framing slip in the digests that stays self-consistent would not be caught by an independent check. The framing does reuse IdHash.field (IdHash.scala:24-44), which cbk1 and mc1 checks cover independently.
   - Fix: at step 6, add a few independent digest vectors from the README framing. This needs no core change.

Leftovers noted:
- the untracked .pyc above;
- test-engineer's scratchpad `head.scala` and `tail.scala` (17, deviation 2);
- the frozen copies under `modules/hadoop/target/4e/t1-2/logs/`.

Relevant paths:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/MatchCandidates.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/blocking/BlockingPolicy.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/blocking/CandidateFeatures.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/blocking/BlockingText.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/StableIds.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/CandidateRecordContractSpec.scala
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/CandidateVectorContractSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/target/4e/c1/c1-core.out.txt
- /home/namkhanh/ScholarChain/modules/hadoop/target/4e/t1-2/t1-2-check.out.txt
````
