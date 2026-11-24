STATUS: BLOCKED-ON
OWNER: test-engineer
WORK ORDER: P11-P1-T1 (record 005 section 5, revision 1a). Checkout /home/namkhanh/ScholarChain-phase11-tests, branch phase-11-adversarial-local, HEAD 234cc8ccafaa29a6a35791bcc91c0465b687d8df (unchanged). Build variants: contractTests (Scala 3, core only) and the hadoop Test configuration (Scala 3, core + hadoop). No Scala 2.12 or core212 source touched.

Inputs verified before use (sha256sum, all equal to the work order):
- 002-test-to-requirement-map.md a63ceb1f8620feb138a2557269386cbc95566cd17fc494f6f3d101d28819fe9c
- 003-hand-checked-fixtures-and-expected-values.md 2166c8fd39242137256df9762322ae84d45298086cb034e11f8401f0f9913c95
- 006-baseline-check-result.md ae9b56959e49708b2dab0d697807c2c46f6b63e68163d6232fc78ad5ab94c811

FILES CREATED (all untracked, all inside the allowed list):
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala (sha256 a616d923a4ba271f91da52d5b9936178a4588ccd37ef91b77ebccab6aa481511)
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala (f58784bfc36b1572d1470433ec115dd21ef74df0a2f3afe245547d156ca5a44f)
- tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml (7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306)
- tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml (ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321)
- tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala (311b19513d1796279a767152510b7a813c0837dcf2547138fab4605ab833ce3c)
- tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json (32f782d19b077f56f8738c55be5ecb3c38af1305a0ecfc631cd7d0119e26b7fa)
- tests/target/p11-p1/logs/{00-scalafmtCheck,01-scalafmt,02-hadoop-testOnly,03-contract-testOnly,04-check}.log and this report (gitignored)

FILES MODIFIED: none. `git status --porcelain=v1 --untracked-files=all` after formatting and after check shows only the six files above, plus the pre-existing untracked docs/agent-runs/phase-11/** records. No commit, push, merge, stash, fetch, network or AWS use. .claude/.last-test-run not touched by hand (markTestRun did not write it; mtime still 2026-11-13 17:20:12 -0600).

COMMANDS RUN (cwd /home/namkhanh/ScholarChain-phase11-tests, JDK 17 via -java-home /usr/lib/jvm/java-17-openjdk-amd64, -batch):
0. sbt hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck -> exit 0 (log 00). Only my three new Scala files were candidates; no non-owned file would change.
1. sbt hadoop/Test/scalafmt contractTests/Test/scalafmt -> exit 0 (log 01). git status afterwards: only allowed paths.
2. sbt "hadoop/testOnly scholarchain.adversarial.hadoop.P11GraphFixtureAdversarialSpec scholarchain.adversarial.hadoop.P11IdentityAdversarialSpec" -> exit 0 (log 02)
3. sbt "contractTests/testOnly scholarchain.contracts.P11GraphFixtureRecordContractSpec" -> exit 0 (log 03)
4. sbt check -> exit 1 (log 04, 41,467 lines, sha256 7678f8dc7c2e59a91d851130b4292e2b01d576dda60ec6da4b19ea8d381656a8; sbt reported "Total time: 6568 s"). Note: the background wrapper reported exit 0, which is the exit of the trailing echo; the sbt exit recorded in the log is EXIT=1.

TEST RESULTS (counted from the logs: "[info] - " lines, "*** FAILED ***", "!!! CANCELED", "!!! IGNORED", "(pending)", "*** ABORTED"):
| Command | Run | Passed | Failed | Errored/aborted | Skipped/ignored | Canceled | Pending | Exit |
|---|---|---|---|---|---|---|---|---|
| 2 hadoop testOnly (2 P11 suites) | 10 | 10 | 0 | 0 | 0 | 0 | 0 | 0 |
| 3 contractTests testOnly | 4 | 4 | 0 | 0 | 0 | 0 | 0 | 0 |
| 4 check, total | 6477 | 6476 | 1 | 0 | 0 | 0 | 0 | 1 |
check per project (markTestRun lines 41435-41443): contractTests 916 Passed (baseline 912 + 4); core 1737 Passed; core212 1737 Passed; entityResolution 0; hadoop 1990 Failed (baseline 1980 + 10); rag 0; services 0; sparkAnalytics 97 Passed; storage 0. 6477 "[info] - " lines = 6463 baseline + 14 new. All 14 P11 tests passed inside check as well (14 "[info] - P11" lines, none failed).

FAILURES:
F-1 (check, hadoop): HadoopTestWiringSpec "every source file in this tree has a compiled class beside the others" FAILED (log 04 line 9620).
- Expected versus actual: the spec's hand-kept registry `named` (HadoopTestWiringSpec.scala:64-146) does not list the two new sources; actual source set additionally holds "P11GraphFixtureAdversarialSpec" and "P11IdentityAdversarialSpec".
- Cause: a registry update that accompanies any new file in tests/adversarial/hadoop. NOT a production defect, and my new tests are not wrong.
- Owner: test-engineer (tests/**), but HadoopTestWiringSpec.scala is outside this work order's allowed path list, so I did not edit it.
- Severity: minor (gate-blocking; no behavior defect).
- Exact repair for the orchestrator to authorize: append to the `named` vector in tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala
    "P11GraphFixtureAdversarialSpec" -> "P11GraphFixtureAdversarialSpec.tasty",
    "P11IdentityAdversarialSpec" -> "P11IdentityAdversarialSpec.tasty"
  then rerun sbt check.
No production defect was exposed by any P11 test.

VALIDATION RESULTS (what each test asserts; expected values hand-derived):
P11GraphFixtureAdversarialSpec (real local Hadoop, DblpPipeline.run and GraphExportPipeline.run, through the public gates):
- P11-B01: G1 counters PUBLISHED_WORKS 4, MENTIONS 8, PUBLISHED_MENTIONS 8, TEAMS 4, TEAMS_SOLO 1, TEAMS_ZERO_AUTHOR 0, OVERSIZE_AUTHOR_TEAM 0, EMITTED_PAIR 5, J08 DUPLICATE 0; TeamFacts(4, 3, 3, Some(5)); oversize-teams empty (threshold read from PipelineBounds.design, 3 <= it); team checker clean; 8 authorships; J01 read the authors in the written order.
- P11-B02: every J08 pair equals the set derived here: all position pairs i<j per work, oriented by java.util.Arrays.compareUnsigned over UTF-8 bytes (contract text Utf8Order.scala:31-32, :108-109; JOBS.md:108, :1448), positions following mentions, teamSize; 5 lines, no repeats. No call to UnsignedUtf8 or PairOrder. Discrimination observed: 3 of 5 G1 pairs have canonical order opposite to position order, so a position-order implementation would fail.
- P11-B03/F05: J09 export of G1: level MENTION, matchDecisions NONE, source DBLP, evidenceClass SYNTHETIC, snapshot p11-g1-synthetic; workNodeCount 4, mentionNodeCount 8, authoredEdgeCount 8, mentionPairEdgeCount 5, isolatedMentionCount 1, zeroAuthorWorkCount 0; rowCount works 4 / teams 4 / authorships 8 / pairs 5, single partition 2020; every line's schemaVersion is its table's (no coauthor-edge/graph-edge/match-decision/researcher line); authorship researcherId/resolution/confidence null; directory lines equal gate lines; exported rows equal J01/J07/J08 rows byte for byte; manifest run.upstream.runId names the DBLP run. Consumable export kept (not committed) at modules/hadoop/target/adversarial-hadoop/p11-g1-export-c0de2106-.../run=run-3f503b3ba1851ab1f5829dfae4a5f1d1 (testOnly run; check made its own fresh copy).
- P11-B04: G3 export: every table's partitions are exactly [2014, 2015, 2020, __HIVE_DEFAULT_PARTITION__] (token written from JOBS.md, not read from core); per partition works 1, teams 1, authorships 2, pairs 1; every row's year matches its partition; the null partition holds only dblp:p11/g3/t4 with year null.
- P11-E06: G1 rerun under new upstream and export RunIds, same snapshot and reducers: J01 works and mentions, J07 teams and authorships, J08 pairs equal after masking each run's RunId and different before masking; J09 per-table masked canonical content and digest equal by the test tree's own oracle (GraphExportIndependentOracle), unmasked rows differ, manifest `content` byte-equal.

NEGATIVE CONTROLS (each checker on corrupted copies of the real published output in fresh directories under modules/hadoop/target/adversarial-hadoop; published files never touched). All reported as required:
| Corruption (copy of) | Checker | Reported |
|---|---|---|
| exact copies (J07 teams, J08 pairs) | team, pair, masked | nothing (quiet, as required) |
| one J08 pair line removed | pair; masked | "pair line count 4, expected 5", "expected pair absent"; masked difference |
| one J08 pair reversed (IDs and positions swapped) | pair; masked | "pair not canonical under unsigned UTF-8", "expected pair absent", "unexpected pair"; masked difference |
| one J07 team size changed (p1 3 -> 4) | team; masked | "dblp:p11/g1/p1 team size 4, expected Some(3)", "lists 3 mentions for team size 4"; masked difference |
| exact copy of the J09 export root | export | nothing |
| J09 export pairs line removed | export | row-count mismatch (pairs 4 vs 5), "expected pair absent" |
| J09 export pair reversed | export | "pair not canonical" |
| J09 export team size changed | export | "dblp:p11/g1/p1 team size 4" |
| G3 export: null-year works file moved under year=2015 | export (partition) | row-count mismatch; "works row of year __HIVE_DEFAULT_PARTITION__ under year=2015" |

P11IdentityAdversarialSpec (real J01 run over an in-memory document; names written with \u escapes):
- P11-A04: "Alexey Ivanov" against "Аlеxеy Ivаnоv": normalizedName "alexey ivanov" vs "аlеxеy ivаnоv"; mention keys exactly {R1|ivanov|a, R1F|ivanov|alexey, R1C|ivanov|alexey|petrova} vs the Cyrillic-token set, intersection empty; mention IDs differ, and differ even with work and position held fixed (mnt1 hashes rawName). Positive control in the same test: a byte-identical "Alexey Ivanov" in another work gives equal normalizedName and equal keys; "José Müller" and its NFD form give equal normalizedName "josé müller" and equal keys exactly {R1|muller|j, R1F|muller|jose, R1C|muller|jose|petrova}.
- P11-A10: u = (Alice Anders, Bob Brown, Carol Chen), u' = (Carol Chen, Alice Anders, Bob Brown), partner v = (Alice Anders, Bob Brown, Dave Dunn). Fallback work ID differs (premise; already covered at contract level by IndependentIdVectorSpec.scala:116). Per-mention key sets for every family and level equal per name; Alice's set equals the hand set {R1|anders|a, R1F|anders|alice, R1C|anders|alice|brown, R1C|anders|alice|chen}. All 22 MENTION features of 9 mention pairs, seen from the subject side, equal except the positional set {position.left, position.right}, which changed in all 9 pairs (positive control). All 18 WORK features of (u,v) vs (u',v) equal except the positional set {authors.firstFamilyEqual 1 -> 0, authors.positionalFamilyEqualCount 2 -> 0}. Work keys: W1/W1Y/W2 equal; W3 changes "W3|anders|2019" -> "W3|chen|2019" (FF-positional by policy). "Positional" is derived from the policy text: candidate-features-v1.md:139-140 (position.*), :177 with blocking-key-v1.md:98 (FF), :180 (positionalFamilyEqualCount); blocking-key-v1.md:99 (coFamilies is a set over other positions) and :130-137 (key layouts). No undeclared order-dependent feature or key was found.

P11GraphFixtureRecordContractSpec (named as an artifact well-formedness check):
- P11-A07: artifact status "FIXTURE EXPECTATION, NOT OBSERVED", baseline commit, record 003 digest, AS-1..AS-8 all UNCONFIRMED; 5 edge rows (4 G1, 1 G2) built through CoauthorEdge.create, 7 metric rows (5 G1, 2 G2) through ResearcherMetrics.create, each validates and round-trips byte-stably; the artifact equals a second hand transcription of record 003 sections 3.2 and 4 (edges, metrics, components, distances incl. d(A,E) null, articulation point C, bridge C-D, betweenness, coreness, G2 edge and metrics, self-pairs dropped 1, counterfactual weight 3 and M_R1 2). Edge IDs are built through StableIds.coauthorEdgeId as a construction input (independently vectored in IndependentIdVectorSpec), not as a value under test. G2 values that record 003 does not state (A_r 1.0, component size 2, M works {q1,q2}, first/last year 2021) are isolated under `derivedForRecordShape` and excluded from the record 003 comparison.
- Not re-asserted (existing coverage): self-pair, reversed pair, edge window (RuleContractSpec.scala:82-169, PairOrderSpec.scala:77); C > T, M > T, W < C, componentSize 0 (RuleContractSpec.scala:545-572); VERIFIED with empty evidence (ValidationSpec.scala:1365).

CONTRACT OBSERVATIONS (reported, not asserted):
- CO-1 researcher-metrics-v1 (GraphRecords.scala:274-330) does not constrain A_r = T/P, M_r against team sizes, or W against edge weights. Observed in check: "P11-OBSERVATION researcher-metrics-v1 accepts M_A=3 (wrong per record 003): true". So P11-A07 is not evidence of value correctness. Owner if a rule is wanted: spark-engineer (metric contract), with domain-engineer for core validation.
- CO-2 AnswerClaim.validate (RuntimeRecords.scala:488-505) checks only non-empty, distinct evidence IDs, so it cannot detect a dangling evidence ID (CL-4). Not tested. Owner: rag-engineer (verifier), domain-engineer (record).

REQUIREMENT IDS COVERED (mention level / artifact only): P11-A04, P11-A10, P11-B01, P11-B02, P11-B03, P11-B04, P11-E06, P11-F05 (mention-level end-to-end fixture plus artifact), P11-A07 (well-formedness only). Not covered, no producer at baseline and no substitute written: B06-B18, C01-C06, D02-D09, E01-E03, E07, researcher level of F05.

ASSUMPTIONS:
- AS-1..AS-8 stay UNCONFIRMED; no test asserts researcher-level behavior. The artifact is labelled FIXTURE EXPECTATION, NOT OBSERVED and claims no graph production correctness.
- Researcher IDs, component IDs, policy and metric labels in the artifact are placeholders for record construction.
- Masking for J01/J07/J08 lines replaces the exact RunId text; each line is required to contain its RunId.

RISKS:
- R-1 The check gate fails until F-1's registry lines are added; the test marker is stale (the Stop hook flagged it).
- R-2 The G1/G3 fixtures are synthetic and ASCII except A04's names; they say nothing about real DBLP shapes.
- R-3 B02's discrimination depends on the hashed mention IDs: 3 of 5 pairs reverse position order. A change of fixture names or keys changes that number; it is printed as a measure line, not asserted.
- R-4 Mention IDs are ASCII hex, so B02 does not separate unsigned from signed byte order (the existing F03 coverage does).
- R-5 A04's NFD positive control relies on J01 folding to NFC; the confusable check covers Latin/Cyrillic only, not Greek or full-width.
- R-6 sbt reported a total time of 6568 s for check, against 534 s at baseline; the cause was not investigated (possibly machine load).

MANUAL ACTION REQUIRED: the orchestrator authorizes test-engineer to edit HadoopTestWiringSpec.scala (two registry lines, F-1), then reruns sbt check.
BLOCKED-ON OWNER: orchestrator (widen the work order path list to tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala; the file's owner is test-engineer).
BLOCKED-ON EVIDENCE: tests/target/p11-p1/logs/04-check.log lines 9620-9621 (FAILED, expected/actual sets) and 41439-41467 (markTestRun: hadoop ran 1990 tests: Failed; marker not written; EXIT=1).
NEXT GATE: registry edit, sbt check exit 0, then code-reviewer.

---

# T1a amendment (work order P11-P1-T1a, orchestrator)

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: P11-P1-T1a, amending P11-P1-T1. Register the two new specs in HadoopTestWiringSpec, then rerun the gates. Build variant: hadoop Test configuration (Scala 3). Same checkout, branch and HEAD 234cc8ccafaa29a6a35791bcc91c0465b687d8df.
FILES CREATED: tests/target/p11-p1/logs/10-scalafmtCheck.log (sha256 9408e5858b9ff60e41ecb7aaea77ab48b02ad71c7b128676af191ed2995239e0), 11-wiring-testOnly.log (15aa4ad59e1b780763188bc1c60b4a6fc00822786a284debdf559879fe404f28), 12-check.log (67988dc8b29945fa4b3a9828dc86ab4284e8654ed038bacc98e24a4da46f4242, 41,459 lines). The 0x logs are kept.
FILES MODIFIED: tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala, new sha256 d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf. The six P11 files are unchanged.

Diff (`git diff -- <file>`):
```diff
@@ -143,7 +143,10 @@ class HadoopTestWiringSpec extends AnyFunSuite {
       // 4C-TE-1: no global mutable state in hadoop and core main classes.
       "SharedStateChecker" -> "SharedStateChecker.tasty",
       "NoSharedStateFixtures" -> "NoSharedStateFixtures.tasty",
-      "NoSharedMutableStateAdversarialSpec" -> "NoSharedMutableStateAdversarialSpec.tasty"
+      "NoSharedMutableStateAdversarialSpec" -> "NoSharedMutableStateAdversarialSpec.tasty",
+      // P11-P1-T1: Phase 11 local preparation slice.
+      "P11GraphFixtureAdversarialSpec" -> "P11GraphFixtureAdversarialSpec.tasty",
+      "P11IdentityAdversarialSpec" -> "P11IdentityAdversarialSpec.tasty"
     )
```
- One existing line changed: the trailing comma after the former last entry. The appended entries need it to compile. Its text is otherwise unchanged.
- The .tasty names equal the source names, verified under modules/hadoop/target/scala-3.3.9/test-classes/scholarchain/adversarial/hadoop/ (P11GraphFixtureAdversarialSpec.tasty and P11IdentityAdversarialSpec.tasty).

COMMANDS RUN (JDK 17, -batch; run one after another, never in parallel):
- 10: hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck. EXIT=0. No 10b format run was needed.
- 11: "hadoop/testOnly scholarchain.adversarial.hadoop.HadoopTestWiringSpec scholarchain.adversarial.hadoop.P11GraphFixtureAdversarialSpec scholarchain.adversarial.hadoop.P11IdentityAdversarialSpec". EXIT=0.
- 12: check. EXIT=0. sbt reported "Total time: 537 s".

TEST RESULTS (counted from the logs):

| Command | Run | Passed | Failed | Aborted | Ignored | Canceled | Pending | Exit |
|---|---|---|---|---|---|---|---|---|
| 11 testOnly (3 suites) | 18 | 18 | 0 | 0 | 0 | 0 | 0 | 0 |
| 12 check | 6477 | 6477 | 0 | 0 | 0 | 0 | 0 | 0 |

- Command 11 runs 8 HadoopTestWiringSpec tests plus the 10 P11 tests. The ScalaTest summary reads "Tests: succeeded 18, failed 0, canceled 0, ignored 0, pending 0".
- Command 12 has 6477 `[info] - ` occurrences. 6476 start a line; one, at line 2517, is interleaved after an SLF4J message. The log holds 0 `FAILED ***`, 0 `*** ABORTED`, 0 `!!! CANCELED`, 0 `!!! IGNORED` and 0 `(pending)`, and all 14 P11 tests appear.

markTestRun lines (12-check.log):

| Project | Tests | Result |
|---|---|---|
| contractTests | 916 | Passed |
| core | 1737 | Passed |
| core212 | 1737 | Passed |
| entityResolution | 0 | Passed |
| hadoop | 1990 | Passed |
| rag | 0 | Passed |
| services | 0 | Passed |
| sparkAnalytics | 97 | Passed |
| storage | 0 | Passed |

VALIDATION RESULTS:
- F-1 from T1 is resolved. HadoopTestWiringSpec passes, and no other test changed outcome.
- Marker refreshed by markTestRun, not by hand: .claude/.last-test-run mtime is 2026-11-13 22:41:21.520 -0600 (was 17:20:12). Its content is 2026-11-14T04:41:21.521960838Z.

Final `git status --porcelain=v1 --untracked-files=all`:
- ` M` HadoopTestWiringSpec.scala.
- `??` the six P11 files from T1.
- `??` docs/agent-runs/phase-11/p11-p1/** records and logs, including the 010-t1-* copies the orchestrator stored. I did not write those.
- No other path.

ASSUMPTIONS: none beyond T1.
RISKS:
- T1 risks R-2 to R-5 remain.
- R-1 (gate red) is resolved.
- R-6: this check took 537 s, close to the 534 s baseline, so the earlier 6568 s looks like machine contention.
MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none.
BLOCKED-ON EVIDENCE: none.
NEXT GATE: code-reviewer.
