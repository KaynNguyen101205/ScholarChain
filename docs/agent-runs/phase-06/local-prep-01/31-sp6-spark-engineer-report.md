# SP-6 report: spark-engineer, PHASE-06-LOCAL-PREP-01 (record 30)

Build variant: `sparkAnalytics`, Scala 2.12.18, depends on `core212` only. JDK 17 (`-java-home /usr/lib/jvm/java-17-openjdk-amd64`). Spark 3.5.8, local[2]. Labels: SYNTHETIC FIXTURE EVIDENCE only. These are not real researcher results.

```text
STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 SP-6 (docs/agent-runs/phase-06/local-prep-01/30-te4-ng-reproduction-and-sp6-order.md, items 1-7)
FILES CREATED: none (in source; this report only)
FILES MODIFIED:
  /home/namkhanh/ScholarChain-phase06/modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala  sha256 465bc802688bb039d47f1e21d902bc390dbed64462d7531522d1be96ef9b93ce
  /home/namkhanh/ScholarChain-phase06/modules/spark/src/test/scala/scholarchain/spark/collab/ReaderHardeningSpec.scala  sha256 fdac17c769b116acb664573cf6c6d1748bd40c8b57482a7b6f48ceb5d9c1bc61
COMMANDS RUN: see "Commands" below (all exit codes observed)
TEST RESULTS: sbt "sparkAnalytics/test": 19 suites, 290 tests, 290 succeeded, 0 failed, 0 aborted, EXIT=0
VALIDATION RESULTS: sbt fmt EXIT=0; Run A (60690) COMPLETE, verify ACCEPTED 19 tables; Run B (60691) COMPLETE, verify ACCEPTED 18 tables
ASSUMPTIONS: see below
RISKS: see below
MANUAL ACTION REQUIRED: none from spark-engineer. Full `sbt check` and marker were NOT run (forbidden by the order); the orchestrator decides when.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer re-run of TE-4 / code-reviewer review of SP-6
```

## Per-item disposition

### Item 1: one canonical file identity, safe paths to Spark (DONE)

Root cause (N-g): `DataFrame.inputFiles` returns URI strings that are already percent-encoded. The old `filesRead` did `new Path(f)`, which treats its argument as an unencoded path string and escapes it again. A run directory such as `a b` then came back as `a%20b`, so it did not match the digested listing, and `write` reported READBACK_FAILED.

Fix, in `CollabOutputs.scala`:

- `filesRead(dir, df)` now maps every `inputFiles` entry through `pathOfUri(f) = new Path(new java.net.URI(f))`, then through `relativeTo(dir, _)`.
- `relativeTo` is documented as THE canonical file identity: the decoded path relative to the decoded path of `dir`. The digest listing, the `write` readback, and `readVerified` all go through it. There is one helper, shared by `write` and `readVerified`.
- Found by the new non-ASCII test: `symlinkUnder` built `java.nio.file.Paths.get(dir.toUri)`, and java.nio rejects a raw non-ASCII URI with `IllegalArgumentException: Bad escape`. It now uses `Paths.get(dir.toUri.getPath)`, the decoded path string.
- Paths given to Spark stay explicit file paths with `basePath`, from the same listing. Glob and path-list characters (`{ } , * ? [ ]`) in the run path are refused before any read. This is unchanged and is now tested at the parent-directory level (item 3).

### Item 2: TE-4's two N-g tests pass unedited (DONE)

`Te1ReaderContractSpec` passed 14 of 14 in the gate, including:

- `N-g: a run written under a directory named 'a b' (space) is COMPLETE and verifies`
- `N-g: a run written under a directory named 'p%20q' (percent) is COMPLETE and verifies`

I did not edit anything under `tests/adversarial/spark/**`. Current sha256 values:

- Te1AdversarialInputSpec.scala: ed028eb6e02a1664e50d43113799d4de1e8ffd81c55fb989a6f539cd21761358
- Te1CoreFixtureSpec.scala: 748dabd27133eaae0411ebdd3155060d4ca096f3822ccc93a6d1e5a82502fd06
- Te1NewGraphsSpec.scala: 4ffecc470bd0cd180fda28e5810c580724fa332d5eb2eb5066c8282ad2f14c7d
- Te1ReaderContractSpec.scala: da3133fc51c2de8abe0476485cf9f10eff7f13a3bfec2b8a4feeadeb1bc053fa (mtime 12:44:42, before my gate started at 13:09)
- Te1Support.scala: 178e024dea3071e1556dc2c400a148655d50ae4893da96ba754ca3664a574e36
- oracle.out.json: be00cbeb241eb2b55ce413d427e1dfc0c0ca752549a5148446fb450bf8b58174 (equals record 11)

No TE assertion is broken.

### Item 3: module tests for odd run-directory names (DONE)

These are in `ReaderHardeningSpec`. Each test writes the full synthetic run under a parent directory with that name. It then asserts four things:

- `write` status COMPLETE
- `readVerified` is Right (ACCEPTED)
- the table keySet equals the manifest
- each table's row count equals the manifest's declared rows; `coauthor-edges` and `researcher-metrics` rows are equal (`sameRows`) to an ordinary-path run

| Parent dir name | Character class | Result |
|---|---|---|
| `a b` | space | COMPLETE + ACCEPTED |
| `p%20q` | literal `%20` | COMPLETE + ACCEPTED |
| `p%25q` | literal `%25` | COMPLETE + ACCEPTED |
| `h#q` | `#` | COMPLETE + ACCEPTED |
| `café-ü中` | non-ASCII | COMPLETE + ACCEPTED |
| `g{1}`, `c,d`, `s*t`, `q?r`, `b[1]` | glob / path-list, refused by design | `write` returns OutputInvalid; `readVerified` of a copied run returns VERIFY_PATH_INVALID |

### Item 4: mutation evidence (DONE, with one honest qualification)

Mutation 1 put `filesRead` back to the old `new Path(f)` (`sp6-mutation.log`). Of the 6 N-g module tests, 4 FAILED and 2 succeeded, EXIT=1:

- FAILED: `a b` (space), `p%20q`, `p%25q`, `h#q`, each READBACK_FAILED
- succeeded: the non-ASCII test, because `new Path` adds no extra escaping difference for non-ASCII, and the refusal test, which does not depend on `filesRead`

The non-ASCII test therefore does not guard the URI fix. It guards the java.nio fix instead.

Mutation 2 put `symlinkUnder` back to `Paths.get(dir.toUri)` (`sp6-mutation2.log`). The non-ASCII test FAILED, EXIT=1. This matches the pre-fix failure in `sp6-t1.log`: 30 succeeded, 1 failed, `Bad escape`.

Both mutations were restored. `sha256sum -c` against the backup gave OK, and the current file still hashes to 465bc802688bb039d47f1e21d902bc390dbed64462d7531522d1be96ef9b93ce, which is the backup's hash.

### Item 5: V01-V18 still refused (DONE)

The gate passed the TE test `F1 reproduction: per variant, readVerified accepted AND returned data differs is a defect`. It also passed the TE-1 verifier rule test and the F1 time-of-check test. No variant is both accepted and returns different data.

### Item 6: gate (DONE)

Per-suite counts. All suites had 0 failures, 0 errors and 0 skipped.

TE suites (test-engineer, `tests/adversarial/spark`), 66 tests:

| Suite | Tests |
|---|---|
| Te1AdversarialInputSpec | 8 |
| Te1CoreFixtureSpec | 33 |
| Te1NewGraphsSpec | 11 |
| Te1ReaderContractSpec | 14 |

Module suites, 224 tests:

| Suite | Tests |
|---|---|
| compat.SparkCompatibilitySpec | 5 |
| GraphExportReaderBoundSpec | 15 |
| GraphExportReaderSpec | 77 |
| collab.AqeOnSpec | 2 |
| collab.CollabGraphJobSpec | 5 |
| collab.CommunityReproducibilitySpec | 4 |
| collab.FailClosedSpec | 8 |
| collab.InputIntegritySpec | 19 |
| collab.KnownGraphSpec | 27 |
| collab.NoCollectSpec | 1 |
| collab.ProvenanceRulesSpec | 6 |
| collab.ReaderHardeningSpec | 17 |
| collab.RealInputGateSpec | 4 |
| collab.S2EndToEndSpec | 8 |
| collab.UncertaintySpec | 26 |

Total: 290 run, 290 succeeded. The run took 20 min 33 s.

Runs:

| Run | Output | Manifest sha256 | --verify-run |
|---|---|---|---|
| A, synthetic known graph (w7) | `synthetic/run=run-00000000000000000000000000060690`, COMPLETE, EXIT=0 | 4766224faaaf3c15859626aa1fdea731864a2814b3fb9a79a44f0e0c5d460537 | ACCEPTED 19 tables, EXIT=0 |
| B, S2 fixture mapping over the J09 export | `s2/run=run-00000000000000000000000000060691`, COMPLETE, EXIT=0 | 61b90ae875be24ecf384754465fbae33d9f404bddf4d6cf5f0abfda8b2066722 | ACCEPTED 18 tables, EXIT=0 |

Run B settings: windows 1973-1999, 2000-2022 and 1973-2022; compare 1973-1999>2000-2022; path pairs file `s2-path-pairs.tsv`.

Earlier manifests 60680-60689 are unchanged. Their hashes equal the values recorded in sp2-sp5 reports:

- 60680: 34066dfc…
- 60681: dcdf9fb7…
- 60682: a8864075…
- 60683: 01c25a6e…
- 60684: 4f2194b4…
- 60685: 4c13e1c9…
- 60686: 66966df7…
- 60687: af556d26…
- 60688: d22e9142…
- 60689: ef6ceab2…

### Item 7: this report written before hand-back (DONE)

## Commands

All commands ran from `/home/namkhanh/ScholarChain-phase06` with the JDK 17 java-home, one sbt at a time. Each sbt start was gated by the waiter (`pgrep -x java` plus the `/proc/<pid>/cwd` check).

| Command | Log | Result |
|---|---|---|
| `sbt "sparkAnalytics/testOnly ...ReaderHardeningSpec ...Te1ReaderContractSpec"` | sp6-t1.log | EXIT=1, 30 passed, 1 failed (non-ASCII, `Bad escape`). Led to the symlinkUnder fix. |
| `sbt "sparkAnalytics/testOnly ...ReaderHardeningSpec"` | sp6-t2.log | EXIT=0, 17/17 |
| Mutation 1 testOnly | sp6-mutation.log | EXIT=1, 4 failed (expected); restored, sha256 OK |
| Mutation 2 testOnly | sp6-mutation2.log | EXIT=1, 1 failed (expected); restored, sha256 OK |
| `sbt fmt` | sp6-gate-fmt.log | FMT_EXIT=0 |
| `sbt "sparkAnalytics/test"` | sp6-gate-test.log | EXIT=0, 290/290 (13:09:58 to 13:31:10) |
| Run A, Run B, `--verify-run` A and B | sp6-runA/B.log, sp6-verifyA/B.log | each EXIT=0 |

Logs are in `/tmp/claude-1000/-home-namkhanh-ScholarChain-phase06/3bde9c2e-9e3f-4834-a7c3-f44489297f4d/scratchpad/`.

## Output schemas and invariants

There is no schema change in SP-6. The table set, columns, and manifest fields are as in SP-5. The SP-6 behavior change is limited to file identity in `filesRead` and to path decoding in `symlinkUnder`.

Invariants re-observed in the gate:

- known-graph values against records 02/08/13: KnownGraphSpec 27/27, UncertaintySpec 26/26, Te1CoreFixtureSpec 33/33. No expected values were changed.
- no collect of the graph: NoCollectSpec
- provenance on every element: ProvenanceRulesSpec
- closed-world verified read: ReaderHardeningSpec and Te1ReaderContractSpec

## Constraint compliance

- Only `modules/spark/**` was edited, and only the two files listed above.
- `modules/core` and `tests/**` show no change from me. The core status is clean; `tests/adversarial/spark/` is untracked and owned by test-engineer.
- `build.sbt`, `.scalafmt.conf` and `project/*` were not touched. Their ` M` status predates SP-6 and is the build-engineer's.
- No commit, merge, rebase, push or stash.
- `.claude/.last-test-run` was not touched. Its mtime is still 06:42:48.
- No full `sbt check`, no AWS, no network.
- No hook blocked any SP-6 command.
- The Stop hook `verify-tests-ran` repeatedly asked for `sbt check`. I declined each time because the order forbids it.
- I stopped seven stale background waiter loops of my own (they polled a finished task file); exit 144 is SIGTERM. No java process is running at hand-back.

## Assumptions

- "Refused by design" for `{ } , * ? [ ]` is acceptable under item 3. These characters are Hadoop glob or path-list syntax. Allowing them would require escaping that `DataFrameReader` path handling does not reliably support.
- A literal `%` in a directory name is supported, not refused, and is tested for both `%20` and `%25`.

## Risks

- The identity fix assumes `inputFiles` always returns encoded URI strings. That holds for Spark 3.5.8 file sources, as the tests show. A future Spark change would surface as READBACK_FAILED (fail-closed), not as silent acceptance.
- Odd-name coverage is local FS only. S3A key encoding is untested: there are no AWS calls in this phase.
- `symlinkUnder` is a local-FS check only, unchanged in scope.
