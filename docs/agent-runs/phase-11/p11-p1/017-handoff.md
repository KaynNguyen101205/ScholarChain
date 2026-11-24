# Record 017: P11-P1 slice handoff (orchestrator)

Author: orchestrator, 2026-11-13. This closes the local continuation of P11-P1 slice P1 and awaits
the human acceptance decision. It does not record human acceptance, a commit, or a Phase 11 verdict.

```text
STATUS: COMPLETE
OWNER: orchestrator (main session launched in /home/namkhanh/ScholarChain-phase11-tests)
WORK ORDER: human continuation order of 2026-11-13 ("Continue ScholarChain P11-P1 from the existing
  preparation package"), executing record 005 §4-§5 under human order 000. Delegated work: test-engineer
  P11-P1-T1, T1a, T2; code-reviewer CR-1, CR-2.
FILES CREATED (tests/**, by test-engineer, uncommitted):
  tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala  66314a9b10f65f551d629cde88e70bce85aa2864ef35577af88576f865aecf07
  tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala  d453f7d1d4df7b9b79af77fc85fb93411a7b2736a54c47abb73e45164072058f
  tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml  7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306
  tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml  ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321
  tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala  f2f16d6016e8a14dbee3ac259a9824d5257ff7ac3539adbee276e25800da2f8d
  tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json  9244be3fca0a7332224010bd91209eccbaa75b7e15bff814c9717de689b04cac
FILES CREATED (records, by orchestrator, uncommitted): 009-017 and logs/010-*, logs/011-*, logs/013-*,
  logs/014-* under docs/agent-runs/phase-11/p11-p1/.
FILES MODIFIED:
  tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala
  d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf. The change: registry entries for
  the two new specs (T1a). Records 000-008 were not modified.
COMMANDS RUN (test-engineer; verified by the orchestrator from the logs, records 011 and 014):
  final state T2 (all `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64`):
  hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck -> exit 0
  "hadoop/testOnly …HadoopTestWiringSpec …P11GraphFixtureAdversarialSpec …P11IdentityAdversarialSpec" -> exit 0, 19/19
  "contractTests/testOnly scholarchain.contracts.P11GraphFixtureRecordContractSpec" -> exit 0, 4/4
  check -> exit 0, 6478 run, 6478 passed, 0 failed/aborted/canceled/ignored/pending, 630 s
  History: T1 check exit 1, failing only HadoopTestWiringSpec (registry), fixed in T1a; T1a check
  exit 0, 6477.
TEST RESULTS: per project contractTests 916 (+4), core 1737, core212 1737, hadoop 1991 (+11),
  sparkAnalytics 97, entityResolution/rag/services/storage 0. Total 6478 against the 6463 baseline;
  +15 = the new P11 tests (4 of them negative controls). No baseline test changed outcome.
VALIDATION RESULTS: record integrity (009 §2); hook root behavioural check (011 §2); CR-1 APPROVE
  with 8 minor findings (012), all repaired (013/014); CR-2 APPROVE with 4 minor findings (016), of
  which N-2..N-4 are corrected by the erratum in 016 §2 and N-1 is open (log wording only).
  .claude/.last-test-run was refreshed by markTestRun (23:16:44 -0600), never by hand.
ASSUMPTIONS: AS-1..AS-8 stay UNCONFIRMED; no test asserts researcher-level behavior. The expected
  JSON is a FIXTURE EXPECTATION, NOT OBSERVED.
RISKS: synthetic fixtures only (R-2); B02 discrimination depends on hashed IDs (R-3); ASCII mention
  IDs cannot tell signed from unsigned order (R-4); A04 covers Latin against Cyrillic only (R-5);
  UUID test directories accumulate under modules/hadoop/target (O-2); Write/Edit tools decode \u
  escapes, so re-check non-ASCII after any edit of P11IdentityAdversarialSpec.
MANUAL ACTION REQUIRED: human acceptance decision for the P1 local preparation (no commit, push or
  merge is authorized by this continuation).
BLOCKED-ON OWNER: none for P1. Remaining rows are listed in records 015 §4 and 016 §2.
BLOCKED-ON EVIDENCE: records 004, 015 §4, 016 §2.
NEXT GATE: human acceptance of P1 local preparation, which is NOT the Phase 11 verdict. The full
  Phase 11 review needs the integrated snapshot of record 004 §2 (D-SNAP).
```

## Findings and owners

| ID | Severity | Status | Owner |
|---|---|---|---|
| T1 F-1 registry | minor | resolved (T1a) | test-engineer |
| PREP-1 work-order path list missed the registry test | minor | recorded | orchestrator |
| CR-1 F-1..F-8 | minor | resolved (T2; records 013-016) | test-engineer, orchestrator |
| CR-2 N-1 "consumable" measure string at `P11GraphFixtureAdversarialSpec.scala:593` | minor | OPEN, for the next test-engineer order | test-engineer |
| CR-2 N-2..N-4 | minor | corrected in record 016 §2 | orchestrator |
| CO-1 metric invariants not constrained | observation | contract decision pending | spark-engineer, domain-engineer |
| CO-2 dangling evidence ID undetectable | observation | contract decision pending | rag-engineer, domain-engineer |
| Production defects | — | none exposed | — |
