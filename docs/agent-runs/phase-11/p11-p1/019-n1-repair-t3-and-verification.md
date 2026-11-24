# Record 019: N-1 repair (test-engineer P11-P1-T3) and orchestrator verification

Author: orchestrator, 2026-11-14 (UTC-6). The orchestrator observed every value below with its own
commands. It did not rerun sbt; it verified the agent's logs, the file, and the repository state.
Human acceptance is not recorded here.

## 1. Dispatch and report

- Work order (verbatim): `logs/019-t3-dispatch.md`, SHA-256 `79be172a…a77a524`. It routes CR-2 N-1
  (record 016) to its owner, test-engineer, as a wording-only change.
- Report: `logs/019-test-engineer-report-t3.md`, SHA-256
  `0942bb829a5a2767db4463b2f3cca4bf498e4ad6745f35d3ab96edaf90fef84f`. It is a copy of the full report
  file; the "T3 (N-1)" section starts at line 296. STATUS COMPLETE.

## 2. The change (verified)

`tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala`
changed from `66314a9b10f65f551d629cde88e70bce85aa2864ef35577af88576f865aecf07` to
`1df60a9487615ab14aafded3c18175d75cdc8765ef146dde83122c54790ed044`.

Verification: the T2 version was rebuilt from `logs/014-scoped-tests-diff.patch` and hashed to
`66314a9b…cf07`. `diff` against it shows exactly one line changed (593); full patch in
`logs/019-t3-delta.patch`:

```diff
-      s"p11-b03 consumable mention-level export (not committed): runDir=${e.runDir} " +
+      s"p11-b03 regenerated per-run mention-level J09 export (not committed): runDir=${e.runDir} " +
```

- The file has no non-ASCII byte.
- `P11IdentityAdversarialSpec.scala` is unchanged (`d453f7d1…058f`).
- All other P11 paths are unchanged (record 014 hashes).
- The agent did not use the example wording. That wording would have exceeded the 100-column format
  limit, and scalafmt would have reflowed other lines.
- The new text implies no downstream consumer.

Observed measure lines: T3-31 `…p11-g1-export-bce6d4a3-…/run=run-6c1e5f60… manifestSha256=sha256:a34f081c…`
and T3-32 `…p11-g1-export-93c4431c-…/run=run-b1944ef3… manifestSha256=sha256:ec5554ef…`. Directory,
RunId and manifest hash differ per run, which is what the wording now states.

## 3. Gates (all `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 …`), checked from the logs

| Step | Command | Exit | Test lines (anchored) | Failed / aborted / canceled / ignored / pending / `[error]` | Log | SHA-256 |
|---|---|---|---|---|---|---|
| T3-30 | `hadoop/Test/scalafmtCheck contractTests/Test/scalafmtCheck` | 0 | — | 0 | `logs/019-t3-30-scalafmtCheck.log` | `7bb2fd1d9182944f45e831e302d758fbcbdb11a0a60578f6a51d0536b90af2dd` |
| T3-31 | `"hadoop/testOnly …HadoopTestWiringSpec …P11GraphFixtureAdversarialSpec …P11IdentityAdversarialSpec"` | 0 | 19 ("succeeded 19") | 0 | `logs/019-t3-31-hadoop-testOnly.log` | `7160d2bc12b31d1a67882c09deea6a53c977b3c5bfdc5d33405cae6f968e7510` |
| T3-32 | `check` | 0 | 6478 | 0 | `logs/019-t3-32-check.log` | `209f01f1d6f4e152bc1225c686a6dd8b4345c500904f678c6d26ad0e2bf00816` |

T3-32 `markTestRun`: contractTests 916, core 1737, core212 1737, entityResolution 0, hadoop 1991,
rag 0, services 0, sparkAnalytics 97, storage 0, all Passed. The total, 6478, equals T2: no test was
added or removed. `[success] Total time: 1418 s`. The Phase 6 integration and Phase 13 worktrees were
running sbt concurrently (load average about 37 on 16 CPUs at 02:06), which explains 1418 s against
630 s in T2.

Marker `.claude/.last-test-run`: mtime 2026-11-14 02:10:30.505 -0600, written by `markTestRun`.

## 4. Final tested state

`logs/019-final-tested-state-manifest.txt` (SHA-256 `b1d74ce5…4563`) and
`logs/019-final-scoped-tests-diff.patch` (baseline → final, 1812 lines, SHA-256 `c481ecb8…b9a4`):

| Status | Path | SHA-256 |
|---|---|---|
| M | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala` | `d328f4377e9cac83409b40601aa1385ba02e4ae1a74664f5ad2802df16ec3fbf` |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml` | `7e49d856f09d0106f8264856c3ac8fe5b825f59f6b5df5a4efe997874fc8d306` |
| ?? | `tests/adversarial/hadoop/src/test/resources/p11/g3.synthetic.xml` | `ce6b17cd9567989dce34b66b90a196e112cae2427f494e7149ff573b9af61321` |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11GraphFixtureAdversarialSpec.scala` | `1df60a9487615ab14aafded3c18175d75cdc8765ef146dde83122c54790ed044` |
| ?? | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/P11IdentityAdversarialSpec.scala` | `d453f7d1d4df7b9b79af77fc85fb93411a7b2736a54c47abb73e45164072058f` |
| ?? | `tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json` | `9244be3fca0a7332224010bd91209eccbaa75b7e15bff814c9717de689b04cac` |
| ?? | `tests/contracts/src/test/scala/scholarchain/contracts/P11GraphFixtureRecordContractSpec.scala` | `f2f16d6016e8a14dbee3ac259a9824d5257ff7ac3539adbee276e25800da2f8d` |

N-1 status: repaired by its owner, with the gate green. Closure is subject to the CR-3 review
(record 020).
