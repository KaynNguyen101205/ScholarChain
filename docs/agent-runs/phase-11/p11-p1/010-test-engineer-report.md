# Record 010: test-engineer reports for P11-P1-T1 and amendment T1a (stored by the orchestrator)

Author of the reports: test-engineer. Stored by the orchestrator, 2026-11-13. The full report texts
are kept verbatim as files; this record indexes them and summarizes. Human acceptance is not
recorded here.

## 1. Dispatch

- T1: record 005 §5 work order, verbatim, dispatched in this session. Deviation from record 005 §4
  step 2: records 002, 003 and 006 were given as paths with full SHA-256 values for the agent to
  verify (it reported all three matched), not pasted inline. Added constraints from the human's
  continuation order narrowed the order (AS-1..AS-8 unconfirmed, no substitute verifier, independent
  expectations, raw logs per gate, exact counts).
- T1a: amendment issued by the orchestrator after T1 returned BLOCKED-ON. It widened the path list by
  one test-engineer-owned file,
  `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala`,
  allowing only the two registry entries for the new specs. Basis: `docs/agents.md` gives `tests/**`
  to test-engineer, and the human's continuation order limits test-engineer to `tests/**`. Record
  005 §5 did not anticipate that this existing test keeps a hand-written registry of every source in
  the tree (a preparation gap; the orchestrator's, not the agent's).

## 2. Reports (verbatim files)

| File | SHA-256 | Content |
|---|---|---|
| `logs/010-t1-test-engineer-report.md` | `f6eee7d9c0d55e3c66ef92e270047ba5d422a589e7028db1ce8525b70fd5ddd1` | T1 report as written to `tests/target/p11-p1/test-engineer-report.md` before T1a |
| `logs/010-test-engineer-report-final.md` | `6dac6a1472ee252d19146efd4767af324fec25c073734a8b1a590da8568a0871` | Same file after the T1a section was appended |

T1 returned STATUS BLOCKED-ON (owner: orchestrator, to widen the path list). T1a returned STATUS
COMPLETE.

## 3. Raw gate logs (copies of `tests/target/p11-p1/logs/`, which is gitignored)

| Step | Command (all `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 …`) | Exit | Log | SHA-256 |
|---|---|---|---|---|
| T1-00 | `hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck` | 0 | `logs/010-t1-00-scalafmtCheck.log` | `7a935454…3c4b` |
| T1-01 | `hadoop/Test/scalafmt contractTests/Test/scalafmt` | 0 | `logs/010-t1-01-scalafmt.log` | `b1685c78…fb4b` |
| T1-02 | `"hadoop/testOnly …P11GraphFixtureAdversarialSpec …P11IdentityAdversarialSpec"` | 0 | `logs/010-t1-02-hadoop-testOnly.log` | `4611df67…7f47` |
| T1-03 | `"contractTests/testOnly scholarchain.contracts.P11GraphFixtureRecordContractSpec"` | 0 | `logs/010-t1-03-contract-testOnly.log` | `eb1aba9a…6486` |
| T1-04 | `check` | 1 | `logs/010-t1-04-check.log` | `7678f8dc7c2e59a91d851130b4292e2b01d576dda60ec6da4b19ea8d381656a8` |
| T1a-10 | `hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck` | 0 | `logs/010-t1a-10-scalafmtCheck.log` | `9408e585…39e0` |
| T1a-11 | `"hadoop/testOnly …HadoopTestWiringSpec …P11GraphFixtureAdversarialSpec …P11IdentityAdversarialSpec"` | 0 | `logs/010-t1a-11-wiring-testOnly.log` | `15aa4ad5…4f28` |
| T1a-12 | `check` | 0 | `logs/010-t1a-12-check.log` | `67988dc8b29945fa4b3a9828dc86ab4284e8654ed038bacc98e24a4da46f4242` |

## 4. Summary of results as reported (verified independently in record 011)

| Command | Run | Passed | Failed | Aborted | Ignored | Canceled | Pending |
|---|---|---|---|---|---|---|---|
| T1-02 hadoop P11 testOnly | 10 | 10 | 0 | 0 | 0 | 0 | 0 |
| T1-03 contract P11 testOnly | 4 | 4 | 0 | 0 | 0 | 0 | 0 |
| T1-04 check | 6477 | 6476 | 1 (`HadoopTestWiringSpec` registry) | 0 | 0 | 0 | 0 |
| T1a-11 testOnly (3 suites) | 18 | 18 | 0 | 0 | 0 | 0 | 0 |
| T1a-12 check | 6477 | 6477 | 0 | 0 | 0 | 0 | 0 |

Test-engineer findings: T1 F-1 (minor, test wiring registry, owner test-engineer) resolved by T1a.
No production defect found. Contract observations CO-1 (researcher-metrics-v1 accepts M_A=3, A_r ≠
T/P, W unrelated to edge weights; owners spark-engineer for the metric contract, domain-engineer for
the validator) and CO-2 (AnswerClaim cannot detect a dangling evidence ID; owners rag-engineer and
domain-engineer) are reported, not asserted. Residual risks R-2..R-5 in the T1 report.
