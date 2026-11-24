# Record 012: CR-1 code-reviewer report on slice P1 (T1 + T1a) (stored by the orchestrator)

Reviewer: code-reviewer (Read/Grep/Glob only; ran no command, wrote no file). Stored verbatim in
substance by the orchestrator, 2026-11-13. LOCAL PREPARATION REVIEW; it cannot establish the
integrated Phase 11 verdict.

Orchestrator spot checks of the findings before routing: F-1 confirmed (0 `\u0` escapes; raw
non-ASCII literals at `P11IdentityAdversarialSpec.scala:54,56,57,143,144,156,157,161`); F-3 confirmed
(`RuleContractSpec.scala` has no self/reversed-pair test, only line 257 for match decisions; the
reversed-pair test is `AdversarialContractSpec.scala:33`); F-7 confirmed for `JOBS.md:1436` ("Rejects
| none").

```text
VERDICT: APPROVE (scoped: local preparation; does not establish the integrated Phase 11 verdict)
No critical or major findings. Eight minor findings and four observations, all verified against the
files. None changes an observed pass/fail result or puts a wrong expected value in place.

Validation summary
- G1/G2 values recomputed by hand from README:70-102; equal to record 003 §3.2/§4 and
  g1-expected.independent.json:59-132. Label "FIXTURE EXPECTATION, NOT OBSERVED" (line 2),
  notEvidenceOf, AS-1..AS-8 UNCONFIRMED with owners, placeholders stated; no production-correctness
  claim.
- A04/A10 hand values checked against blocking-key-v1 §§2-5, §8 and candidate-features-v1 §§2.1, 3,
  4. Confusable code points U+0410, U+0435 ×2, U+0430, U+043E; Nfc U+00E9/U+00FC vs Nfd e+U+0301 /
  u+U+0308.
- Independence: B02/A10 use java.util.Arrays.compareUnsigned; PairOrder/UnsignedUtf8 appear only in
  comments. GraphExportIndependentOracle calls no core code (its lines 8-9, 213-297). ContractSupport
  utf8Compare is JDK-only (70-76).
- Citations Utf8Order.scala:31-32, 108-109; JOBS.md:97, 108, 1448, 1450; GraphRecords.scala:274-330;
  RuntimeRecords.scala:488-505; policy refs in P11IdentityAdversarialSpec:23-36: correct.
- CO-1 accurate (M=3 <= T=3 passes GraphRecords.scala:316-320); CO-2 accurate (RuntimeRecords:498-504).
- Negative controls use the same checkers (pairProblems, teamProblems, maskedProblems, exportProblems)
  on copies under modules/hadoop/target/adversarial-hadoop; observed in 010-t1a-11 log lines 27-31.
- Scope: tests/** only; imports in-boundary; no Spark/core212/build/production change; no substitute
  verifier. HadoopTestWiringSpec diff = comma + comment + two entries (146-149).
- Record and log pointers verified (T1a-12: 16, 852-855, 29703-29710, 39737-39738, 41449-41459
  EXIT=0; T1-04: 9620, 41435-41467 EXIT=1). 6476 line-start + 1 interleaved (2517) = 6477; 0
  failure markers in T1a-12, 1 FAILED in T1-04; ScalaTest summaries 10/4/18; deltas +4/+10 match.

F-1 minor. P11IdentityAdversarialSpec.scala:19-20 claims "names written with \u escapes, so every
  code point is visible in review"; literals at 54, 57, 143, 156, 157, 161 are raw (Grep \\u0 finds
  none); same claim in report line 69. The test never asserts the script of Confusable, and expected
  key sets reuse the same literals, so an edit to Greek look-alikes would still pass and be reported
  as Latin vs Cyrillic. Owner test-engineer. Fix: \uXXXX escapes; assert exact code points / Cyrillic
  script; correct report; rerun T1a-11 command and check.
F-2 minor. P11GraphFixtureAdversarialSpec.scala:263-277 (used 645-653) masks by l.replace(runId, …)
  anywhere in the line, not runId fields (record 002 E06). A J01 regression copying the RunId into a
  non-provenance mentions field would be masked and E06 would still pass; J09 masking is path-scoped
  but J01 mentions are not exported (JOBS.md:1400). Owner test-engineer. Fix: path-scoped masking
  (provenance.runId, authors[*].provenance.runId) like the oracle's maskLine, or assert the RunId
  occurs only at those paths; rerun.
F-3 minor. Self-pair and reversed-pair coverage cited to RuleContractSpec.scala:82-169 (record 002
  B10 incl. rerun command, 005:137-138, 008:12, P11GraphFixtureRecordContractSpec.scala:22-23, report
  line 75). Actual: tests/contracts/.../AdversarialContractSpec.scala:33-83, IndependentIdVectorSpec
  .scala:166, PairOrderSpec.scala:77. B10's command does not exercise the behavior. Owners:
  orchestrator (002/005), test-engineer (spec comment, report). Fix: cite correctly; B10 command
  contractTests/testOnly scholarchain.contracts.AdversarialContractSpec plus
  core/testOnly scholarchain.domain.PairOrderSpec.
F-4 minor. P11GraphFixtureAdversarialSpec.scala:320-328 exportProblems checks (schemaVersion per
  table; authorship researcherId/resolution/confidence null) have no negative control (536-569,
  604-629). They carry B03's "mention level only" claim. Owner test-engineer. Fix: add two
  corruptions (non-null researcherId on an authorship line; coauthor-edge-v1 schemaVersion in pairs)
  and assert the messages.
F-5 minor. Record 010 §1 paraphrases the T1 dispatch constraints and the T1a amendment; neither is
  archived verbatim. Owner orchestrator. Fix: archive both texts verbatim and reference them.
F-6 minor. Record 002 B03 (002:54) and F05 (002:122), report line 52: B03 export called a
  "consumable Phase 6 fixture", but it lives in a random UUID dir under modules/hadoop/target, gets
  new RunIds per run (manifest sha256 eacab13c… in T1a-11:28 vs 521dee57… in T1a-12:20926), is not
  committed and is removed by sbt clean. Owners: orchestrator (002), test-engineer (report). Fix:
  describe as regenerable by the B03 command, or let owners decide a pinned-RunId export with a
  recorded masked digest.
F-7 minor. Wrong line citations: P11GraphFixtureAdversarialSpec.scala:56 cites JOBS.md:1435 for the
  null-partition token (it is 1432); :524 cites JOBS.md:1428 for "Rejects | none" (it is 1436);
  P11IdentityAdversarialSpec.scala:140 cites blocking-key-v1.md:30 (folding is at 33);
  g1-expected.independent.json:137 cites README:73 for A_r (it is README:74). Owner test-engineer.
F-8 minor. Records 002/005 rev 1a re-read: consistent with what was built except F-3 and F-6.
  Owner orchestrator. Fix: fold into map revision 2.

Observations: O-1 A07's record-003 digest check compares two constants (label check, not
provenance). O-2 UUID dirs under modules/hadoop/target/adversarial-hadoop accumulate (existing
convention, DblpAdversarialSupport.scala:24-25). O-3 determinism otherwise sound; R-3/R-4 disclosed
accurately. O-4 no network, AWS, secret or MCP use; fixtures have no DOCTYPE or entities.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: CR-1, read-only adversarial review of P11-P1-T1 + T1a; LOCAL PREPARATION REVIEW.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: not rerun; supplied results agree with raw logs at the cited lines.
VALIDATION RESULTS: as above.
ASSUMPTIONS: SHA-256 values not recomputed (no Bash); contents reviewed on disk; README 64-103 read;
  no Phase 5 material read.
RISKS: local preparation only; AS-1..AS-8 unconfirmed; researcher-level rows BLOCKED; repairs to
  F-1/F-2/F-4 change hashes and need reruns and a fresh review.
MANUAL ACTION REQUIRED: route F-1, F-2, F-4, F-7 and the spec/report parts of F-3, F-6 to
  test-engineer; F-5, F-8 and the 002/005 parts of F-3, F-6 to the orchestrator. Human acceptance not
  given here.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: owner repairs, reruns (hadoop/testOnly of the P11 specs and HadoopTestWiringSpec; sbt
  check with JDK 17), map revision 2, fresh scoped review, then human acceptance.
Reviewed scope: baseline 234cc8c, nothing committed; the seven tests/** files with the hashes in
  record 011 §1; records 000, 002 rev 1a, 003, 004, 005 rev 1a (008 for context), 009, 010, 011;
  logs/010-test-engineer-report-final.md, logs/011-scoped-tests-diff.patch,
  logs/011-tested-state-manifest.txt, logs/010-t1-0{0..4}-*.log, logs/010-t1a-1{0,1,2}-*.log.
```

## Routing (orchestrator)

| Finding | Route | Record |
|---|---|---|
| F-1, F-2, F-4, F-7; spec comment and report parts of F-3, F-6 | test-engineer, work order P11-P1-T2 | 013 |
| F-5 | orchestrator: dispatch texts archived verbatim in `logs/010-dispatch-texts.md` | 013 |
| F-8; record parts of F-3, F-6 | orchestrator: requirement map revision 2 (new record, records 002 and 005 not overwritten) | 016 |

Records 002 and 005 are not edited; their corrections appear in map revision 2.
