# Record 021: P11-P1 acceptance package (supersedes record 017 as the current handoff)

Author: orchestrator, 2026-11-14. **This supersedes record 017 as the current handoff.** Record 017
stays unchanged as the 2026-11-13 handoff; its findings table is updated by records 018-020. This
record does not accept anything on the human's behalf, and nothing is staged or committed.

```text
STATUS: COMPLETE
OWNER: orchestrator (main session in /home/namkhanh/ScholarChain-phase11-tests)
WORK ORDER: human order "P11-P1 — FINAL LOCAL CLEANUP BEFORE HUMAN ACCEPTANCE" (2026-11-14), on top
  of human order 000 and the 2026-11-13 continuation. Delegated: test-engineer P11-P1-T3; code-reviewer
  CR-3.
FILES CREATED (this order): records 018-021; logs/019-*, logs/020-*, and
  logs/021-candidate-commit-inventory.sha256.
FILES MODIFIED (this order):
  tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala
  (line 593 only; by test-engineer)
COMMANDS RUN: record 018 §3 and record 020 §2 (read-only git); TaskStop of the obsolete polling
  shell bfh5qt2i6. Gates were run by test-engineer and verified by the orchestrator (record 019 §3).
TEST RESULTS: final `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` exit 0, 6478
  run / 6478 passed / 0 failed, aborted, canceled, ignored or pending (logs/019-t3-32-check.log).
  This equals T2. Against the 6463 baseline: +15 P11 tests (contractTests +4, hadoop +11).
VALIDATION RESULTS: CR-3 APPROVE, N-1 CLOSED (record 020). All CR-1, CR-2 and CR-3 findings closed.
  The M-1 and M-2 dispositions in record 020 §2-§3 narrow record 018's claims and were not
  re-reviewed.
ASSUMPTIONS: AS-1..AS-8 UNCONFIRMED. The expected-value JSON is a FIXTURE EXPECTATION, NOT OBSERVED.
RISKS: results valid at 234cc8c only (record 018 §3, consequences); synthetic fixtures only; A04 covers
  Latin against Cyrillic only; B02 cannot separate signed from unsigned order with ASCII IDs; UUID
  test directories accumulate under modules/hadoop/target.
MANUAL ACTION REQUIRED: the human acceptance decision; then, separately, any commit decision.
BLOCKED-ON OWNER: none for P1. Remaining rows: record 015 §4 as corrected by records 016 §2 and 018 §3.
BLOCKED-ON EVIDENCE: records 018 §3, 020 §2.
NEXT GATE: human acceptance of P11-P1 as LOCAL PREPARATION ONLY. The full Phase 11 verdict needs the
  integrated committed snapshot through Phase 10 (record 004 §2, D-SNAP).
```

## 1. Final changed-file scope (tests)

Unchanged since record 019 §4:

| Status | Path | SHA-256 |
|---|---|---|
| M | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | `d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf` |
| A | `tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml` | `7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306` |
| A | `tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml` | `ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321` |
| A | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala` | `1df60a9487615ab14aafded3c18175d75cdc8765ef146dde83122c54790ed044` |
| A | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala` | `d453f7d1d4df7b9b79af77fc85fb93411a7b2736a54c47abb73e45164072058f` |
| A | `tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json` | `9244be3fca0a7332224010bd91209eccbaa75b7e15bff814c9717de689b04cac` |
| A | `tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala` | `f2f16d6016e8a14dbee3ac259a9824d5257ff7ac3539adbee276e25800da2f8d` |

## 2. Candidate commit inventory

`logs/021-candidate-commit-inventory.sha256` (written after this record) lists, in `sha256sum`
format, every candidate path:
- the 7 test paths above;
- every file under `docs/agent-runs/phase-11/p11-p1/`: records 000-021 and all of `logs/`. That covers
  the preparation session (records 000-008, `logs/002-rev1.snapshot.md`,
  `logs/005-rev1.snapshot.md`, `logs/006-baseline-check.log`) and both execution sessions (records
  009-021 with their logs).

The inventory file cannot list its own hash, so it is a candidate path that does not appear in its
own list.

Excluded, by repository rule:
- `tests/target/**`: gitignored. Archived copies of its reports and logs are in `logs/`.
- `modules/hadoop/target/**`: gitignored build output, including the regenerated B03 exports.
- `.claude/.last-test-run`: gitignored marker.
- `.variants/**`: generated build output.

Nothing outside `tests/**` and `docs/agent-runs/phase-11/p11-p1/**` is a candidate. No production,
build, hook or constitutional file changed. The logs total about 21 MB. Raw `.log` files are already
tracked under `docs/agent-runs` elsewhere in the repository.

## 3. Recommendation

Accept P11-P1 as **LOCAL PREPARATION ONLY** at baseline `234cc8c`, on the scope in §1 and §2. This
acceptance would cover:
- the mention-level Hadoop tests A04, A10, B01-B04, E06 and F05, with their negative controls;
- the A07 artifact check;
- the G1/G2 fixture-expectation artifact.

It would not cover any researcher-level graph, storage, vector, RAG or API behavior, nor the Phase 11
verdict.
