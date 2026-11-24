# Record 014: orchestrator verification of repair T2

Author: orchestrator, 2026-11-13 (UTC-6). Observed with the orchestrator's own commands. The
orchestrator did not rerun sbt (it would contend with the same `target/`); it verified the agent's
logs, the files and the repository state. Human acceptance is not recorded here.

## 1. Tested state after T2

- HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, index empty, nothing committed.
- `logs/014-tested-state-manifest.txt` (SHA-256 `a0bb3ab8…7e80`):

| Status | Path | SHA-256 | vs record 011 |
|---|---|---|---|
| M | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | `d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf` | unchanged |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml` | `7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306` | unchanged |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml` | `ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321` | unchanged |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala` | `66314a9b10f65f551d629cde88e70bce85aa2864ef35577af88576f865aecf07` | changed |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala` | `d453f7d1d4df7b9b79af77fc85fb93411a7b2736a54c47abb73e45164072058f` | changed |
| ?? | `tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json` | `9244be3fca0a7332224010bd91209eccbaa75b7e15bff814c9717de689b04cac` | changed (citation only) |
| ?? | `tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala` | `f2f16d6016e8a14dbee3ac259a9824d5257ff7ac3539adbee276e25800da2f8d` | changed |

- No other path outside `docs/agent-runs/phase-11/p11-p1/` changed. The Phase 5 checkout shows 0
  `P11`/`phase-11` paths.
- Patches: `logs/014-t2-delta.patch` (T1a → T2, 374 lines, SHA-256 `3b251715…3802`), built by
  extracting the T1a version of each changed file from `logs/011-scoped-tests-diff.patch` (each
  extraction hashed equal to its record 011 value) and `diff -u` against the current file;
  `logs/014-scoped-tests-diff.patch` (baseline → T2, 1812 lines, SHA-256 `d12cea83…1e5b`).

## 2. Checks of the repairs

- JSON: the only difference from the T1a version is line 137, `README:73` → `README:74`; no value
  changed.
- F-1: `P11IdentityAdversarialSpec.scala` has 0 non-ASCII bytes and 8 lines with `\u0` escapes.
- Delta review: every removed assertion (`maskedProblems` calls in the B01/B02 negative controls and
  E06 `check`) is replaced by a call to the new path-scoped `maskedProblems(output, …)`, which keeps
  the old byte comparison and adds three stricter checks. The new negative controls assert specific
  messages. No expected value changed; no test removed.
- HadoopTestWiringSpec: the stop hook listed it as newer than the marker at 23:0x, but its hash is
  unchanged (`d328f437…`) and its mtime (22:31:17) predates the 22:41:21 marker; the hook's
  directory-time comparison is a known best-effort limit (`docs/agents.md`, Test freshness).

## 3. Gate results, checked from the logs

| Log | Test lines | Failed | Aborted | Canceled | Ignored | Pending | ScalaTest summary | Exit |
|---|---|---|---|---|---|---|---|---|
| T2-20 scalafmtCheck | — | — | — | — | — | — | — | 0 |
| T2-21 hadoop testOnly | 19 | 0 | 0 | 0 | 0 | 0 | succeeded 19 | 0 |
| T2-22 contract testOnly | 4 | 0 | 0 | 0 | 0 | 0 | succeeded 4 | 0 |
| T2-23 check | 6478 (all line-anchored) | 0 | 0 | 0 | 0 | 0 | — | 0 |

T2-23 `markTestRun` and comparison:

| Project | Baseline 006 | T1a (011) | T2 | Delta T2 vs baseline | Result |
|---|---|---|---|---|---|
| contractTests | 912 | 916 | 916 | +4 (P11-A07 × 4) | Passed |
| core | 1737 | 1737 | 1737 | 0 | Passed |
| core212 | 1737 | 1737 | 1737 | 0 | Passed |
| entityResolution | 0 | 0 | 0 | 0 | Passed |
| hadoop | 1980 | 1990 | 1991 | +11 (graph fixture 9, identity 2) | Passed |
| rag, services, storage | 0 | 0 | 0 | 0 | Passed |
| sparkAnalytics | 97 | 97 | 97 | 0 | Passed |
| Total | 6463 | 6477 | 6478 | +15 | — |

The +1 against T1a is the new test "P11-E06 negative control: a RunId copied into a non-provenance
mentions field is reported" (T2-23 line 39510). `[success] Total time: 630 s`, `EXIT=0`. Marker
`.claude/.last-test-run` mtime 2026-11-13 23:16:44.751 -0600, written by `markTestRun`.

The 15 P11 tests in T2-23: contractTests lines 166-169 (A07 × 4); hadoop lines 39502-39510 (B01,
B02, B01/B02/E06 negative controls, B03/F05, B03 negative controls, B04, B04 negative control, E06,
E06 negative control); lines 40036-40037 (A04, A10). Line 16: CO-1 observation, printed only.

## 4. Status of CR-1 findings

| Finding | Owner | Status |
|---|---|---|
| F-1, F-2, F-4, F-7 | test-engineer | Repaired in T2; gate exit 0; awaiting CR-2 |
| F-3 | test-engineer (spec comment) / orchestrator (002, 005) | Spec repaired in T2; record part in map revision 2 (record 015) |
| F-5 | orchestrator | Done: `logs/010-dispatch-texts.md`, `logs/013-t2-dispatch.md` |
| F-6 | test-engineer (report) / orchestrator (002) | Report repaired in T2; record part in record 015 |
| F-8 | orchestrator | Record 015 |

No production defect has been exposed by slice P1.
