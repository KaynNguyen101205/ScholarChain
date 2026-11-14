# Record 011: orchestrator verification of slice P1 (T1 + T1a)

Author: orchestrator, 2026-11-13 (local time UTC-6). Every value here was observed by the
orchestrator with its own commands; none is copied from the agent's report without a check. The
orchestrator did not rerun sbt: the gate logs below were produced by test-engineer in this worktree,
and the orchestrator verified them by hash, markers and repository state. Human acceptance is not
recorded here.

## 1. Tested state

- Worktree `/home/namkhanh/ScholarChain-phase11-tests`, branch `phase-11-adversarial-local`, HEAD
  `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (unchanged), index empty, nothing committed.
- Changed paths outside `docs/agent-runs/phase-11/p11-p1/` (`git status --porcelain=v1
  --untracked-files=all`): exactly the seven paths in `logs/011-tested-state-manifest.txt`
  (SHA-256 `18197e2f…c360c`):

| Status | Path | SHA-256 |
|---|---|---|
| M | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | `d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf` |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml` | `7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306` |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml` | `ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321` |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala` | `a616d923a4ba271f91da52d5b9936178a4588ccd37ef91b77ebccab6aa481511` |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala` | `f58784bfc36b1572d1470433ec115dd21ef74df0a2f3afe245547d156ca5a44f` |
| ?? | `tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json` | `32f782d19b077f56f8738c55be5ecb3c38af1305a0ecfc631cd7d0119e26b7fa` |
| ?? | `tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala` | `311b19513d1796279a767152510b7a813c0837dcf2547138fab4605ab833ce3c` |

- All seven are under `tests/**` (test-engineer). The six P11 files hashed identically after T1 and
  after T1a. No production, build, hook, policy, prompt or constitutional file changed. `git diff`
  of `HadoopTestWiringSpec.scala`: one trailing comma added to the former last entry, one comment
  line, two registry entries; no assertion changed.
- Scoped diff for review: `logs/011-scoped-tests-diff.patch` (1644 lines, SHA-256
  `dc6f38e7…a0d2`): `git diff -- tests/` plus `git diff --no-index /dev/null <file>` for each
  untracked file.

## 2. Hook root (record 009 §5, behavioural check)

The first test-engineer writes landed under this worktree's `tests/**`. `git -C
/home/namkhanh/ScholarChain status --porcelain=v1 --untracked-files=all` showed 0 paths matching
`P11` or `phase-11` after T1 and again after T1a. The guard was therefore anchored on this worktree.

## 3. Gate results, checked from the logs

Counting rule: `[info] - ` occurrences (test lines), `FAILED ***`, `*** ABORTED`, `!!! CANCELED`,
`!!! IGNORED`, `(pending)`, the `EXIT=` line appended by the wrapper, and the `markTestRun` lines.

| Log | SHA-256 verified | Test lines | Failed | Aborted | Canceled | Ignored | Pending | Exit |
|---|---|---|---|---|---|---|---|---|
| T1-02 hadoop P11 testOnly | yes | 10 | 0 | 0 | 0 | 0 | 0 | 0 |
| T1-03 contract P11 testOnly | yes | 4 | 0 | 0 | 0 | 0 | 0 | 0 |
| T1-04 check | yes (`7678f8dc…56a8`) | 6477 | 1 | 0 | 0 | 0 | 0 | 1 |
| T1a-10 scalafmtCheck | yes | — | — | — | — | — | — | 0 |
| T1a-11 testOnly (3 suites) | yes | 18 | 0 | 0 | 0 | 0 | 0 | 0 |
| T1a-12 check | yes (`67988dc8…4242`) | 6477 | 0 | 0 | 0 | 0 | 0 | 0 |

- T1-04 failure (log line 9620): `HadoopTestWiringSpec` "every source file in this tree has a
  compiled class beside the others": the hand-kept registry lacked the two new specs.
  `markTestRun failed, marker not written`; hadoop 1990 tests: Failed. `Total time: 6568 s`. During
  that run another worktree session (Phase 7, `/home/namkhanh/ScholarChain-phase07-storage`) was
  running sbt (load average 12-24 on 16 CPUs); T1a-12 took 537 s, so the duration is attributed to
  contention, not to the tests.
- T1a-12: `[success] Total time: 537 s`; 6476 test lines start a line and one (line 2517) is printed
  after an SLF4J warning on the same line, so the occurrence count is 6477.

T1a-12 `markTestRun` per project, compared with the baseline (record 006):

| Project | Baseline 006 | T1a-12 | Delta | Result |
|---|---|---|---|---|
| contractTests | 912 | 916 | +4 (P11-A07 × 4) | Passed |
| core | 1737 | 1737 | 0 | Passed |
| core212 | 1737 | 1737 | 0 | Passed |
| entityResolution | 0 | 0 | 0 | Passed |
| hadoop | 1980 | 1990 | +10 (P11Graph… 8, P11Identity… 2) | Passed |
| rag | 0 | 0 | 0 | Passed |
| services | 0 | 0 | 0 | Passed |
| sparkAnalytics | 97 | 97 | 0 | Passed |
| storage | 0 | 0 | 0 | Passed |
| Total | 6463 | 6477 | +14 | — |

The +14 equals the new P11 tests exactly; no baseline test disappeared, failed, or was skipped.
Marker: `.claude/.last-test-run` mtime 2026-11-13 22:41:21.520 -0600 (previously 17:20:12), content
`2026-11-14T04:41:21.521960838Z`, written by `markTestRun` (never edited by hand).

## 4. The 14 P11 tests (names from T1a-12)

contractTests (`P11GraphFixtureRecordContractSpec`, log lines 852-855): P11-A07 × 4 (label and
UNCONFIRMED assumptions; edge rows build/validate/round-trip; metric rows build/validate/round-trip;
artifact equals record 003 §3.2 and §4). hadoop (`P11GraphFixtureAdversarialSpec`, lines
29703-29710): B01; B02; B01/B02/E06 negative controls; B03/F05; B03 negative controls; B04; B04
negative control; E06. hadoop (`P11IdentityAdversarialSpec`, lines 39737-39738): A04; A10.
Observation line 16: `P11-OBSERVATION researcher-metrics-v1 accepts M_A=3 (wrong per record 003): true`
(CO-1; printed, not asserted).

## 5. Spot checks by the orchestrator

- Artifact `g1-expected.independent.json`: `status` = "FIXTURE EXPECTATION, NOT OBSERVED"; a
  `notEvidenceOf` statement; AS-1..AS-8 each `UNCONFIRMED` with owner. Every G1 edge, metric,
  connectivity, bridge and coreness value and every G2 value equals record 003 §3.2/§4; the
  orchestrator recomputed A, C, E and R1 by hand from README:66-102 and they agree. G2 values not
  stated in record 003 are isolated under `derivedForRecordShape` and excluded from the comparison.
  Researcher, run, version and component IDs are labelled placeholders.
- Fixture XML G1/G3: hand-written, labelled SYNTHETIC, fictional names, shapes equal record 003 §3
  and §5 (t4 has no `<year>`).
- Independence: expected pair order (B02) and feature-pair orientation (A10) use
  `java.util.Arrays.compareUnsigned` over UTF-8 bytes; neither spec calls `PairOrder` or
  `UnsignedUtf8`. Imports: hadoop-tree specs import `scholarchain.blocking`, `scholarchain.domain`,
  `scholarchain.hadoop` and test support only; the contract spec imports `scholarchain.domain` and
  `ContractSupport` only. No Spark, storage, rag or services import; no Scala 2.12 or `core212` code
  touched; no build change.
- No test asserts graph metrics, components, paths, communities, bridges, coreness, storage, vectors,
  RAG verification or services; no substitute verifier exists. The negative claim case (CL-2) stays
  BLOCKED D-P9.

## 6. Commands not run by the orchestrator

- No sbt command was rerun by the orchestrator; it relied on the agent's logs, verified above. A
  second concurrent sbt run would have contended for the same `target/` output.
- No command was run in `/home/namkhanh/ScholarChain` other than `git status` and `git rev-parse`.
  That checkout's HEAD moved from `07c494e1…` (record 001) to `230422145a660b03444128554724a0e8b9c8239e`
  during this session, which is concurrent Phase 5 work outside this session.

## 7. Findings at this point

| ID | Severity | Location | Status | Owner |
|---|---|---|---|---|
| T1 F-1 | minor | `HadoopTestWiringSpec.scala:64-146` registry | Resolved in T1a; gate exit 0 | test-engineer |
| PREP-1 | minor | record 005 §5 path list | Did not include the existing registry test that every new file in `tests/adversarial/hadoop` must update | orchestrator (process) |
| CO-1 | observation | `GraphRecords.scala:274-330` | Not asserted; awaits a Phase 6 metric contract decision | spark-engineer (contract), domain-engineer (validator) |
| CO-2 | observation | `RuntimeRecords.scala:488-505` | Not asserted; BLOCKED D-P9 | rag-engineer, domain-engineer |

No production defect was exposed by slice P1.
