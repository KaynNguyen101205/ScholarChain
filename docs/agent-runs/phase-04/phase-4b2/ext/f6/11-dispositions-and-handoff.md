# F6 repair: dispositions and refreshed handoff (orchestrator)

**No human acceptance of 4B2 exists.** Nothing was staged, committed or pushed. Phase 4 is not complete. G1 and G2 stay open. J02 to J06 and J09 were not started. No cleanup ran; nothing was deleted. Earlier APPROVE reports (`../../18`, `../09`) and all earlier evidence are unchanged. This order's reviews are appended as `08` and `10`.

## Interruption

An HTTP 429 cut off test-engineer after one read-only command. `03` records the reconciliation: no artifact, run or side effect. The same agent was resumed. The interrupted turn is not counted as a result.

## Finding dispositions

| ID | Source | Severity | Disposition | Evidence |
|---|---|---|---|---|
| F6 | Review `../09` | Low, non-blocking then | **Closed.** Every unsuccessful path after the commit settles before `DblpPipeline.run` returns. This covers a gate refusal, any non-fatal exception, an outcome-write failure, and a breach. Settling withdraws the commit by renaming it to `_run-completion.json.revoked`, keeping the bytes, never overwriting and deleting nothing. REVOKED is reported only if the name is gone and a fresh `openPairs` refuses; otherwise the state is REVOCATION_FAILED, with `pairsPublished` true and a nonzero exit. The final state is documented in JOBS.md | `04` (exposed: 3 failing), `06`, `08` APPROVE, `10` APPROVE |
| D1 | Review `08` | Low, documentation | **Closed.** JOBS.md now says "non-fatal" (NonFatal), and the Crashes bullet adds fatal throwables | `09`, `10` |
| R2, JOBS.md:285 wording | Review `08` | Residual, documentation | **Closed.** The text now says a stray `_run-outcome.json.tmp` can remain after a failure that occurs once the temporary file exists | `09`, `10` |
| R1 | Review `08` | Residual risk | **Carried.** If the commit's rename reports failure after the target exists (Hadoop raw local copy-then-delete fallback), the state stays STAGED_NOT_COMMITTED and nothing is withdrawn. Judged implausible on local POSIX. Optional hardening for hadoop-engineer | `08` |
| R3 | Review `08`, from `../09` | Residual risk | **Carried.** Withdrawal after a late breach is not exercised end to end through the driver | `08` |
| F5 | Review `../../18` | Low | **Carried**, unchanged | — |
| EXT-1, EXT-2 | External review | — | **No regression.** The breach and manifest specs passed in f2-focused, f3-check and f3-check-2. Reviewer verified | `06`, `08` |

## Results

| Gate or run | Who | Exit | Totals | Snapshot |
|---|---|---|---|---|
| `f1-expose` (before the repair) | test-engineer | `exit=1`, intended | 10 passed, 3 failed: cases 1 to 3 | `108df477...bcda`, pre = post |
| `f2-focused` | hadoop-engineer | `exit=0` | 108 passed, 0 failed (10 suites) | `8aa2d205...0f02`, pre = post |
| `f3-check` | hadoop-engineer | `exit=0` | contractTests 541, core 1052, core212 1052, hadoop 572, sparkAnalytics 5 | `8aa2d205...0f02`. **Superseded** by f3-check-2 after the JOBS.md-only change |
| `final-runs-4` | orchestrator | real 0, fixture 0 | Real and fixture both SUCCEEDED; 18 of 18 and 16 of 16 listed files verified | `8aa2d205...0f02`. **Superseded** by final-runs-5 |
| **`f3-check-2`, final integrated check** | hadoop-engineer | **`exit=0`** | **contractTests 541, core 1052, core212 1052, hadoop 572, sparkAnalytics 5, all Passed; 0 warn, 0 error, 0 failed lines** | **`7c5852c61159933f6c854fd4d32ee0dd231b63c67d45a9e08bc04d9172207fa7`**, 196 paths, pre = post, 2 pin differences (the expected pair) |
| **`final-runs-5`, cited runs** | orchestrator | **pre 0, export 0, real 0, fixture 0, post 0** | See below | Equal to f3-check-2, byte for byte |

The final-runs-5 runs used a fresh directory, an empty network namespace and Java 17:

| | Real (REAL_RESERIALIZED, 2026-10-03) | Fixture (SYNTHETIC) |
|---|---|---|
| Outcome | SUCCEEDED, exit 0, `pairs.published=true`, `run.completion=COMMITTED` | The same |
| Works, DOI, mentions | 10, 5, 25 | 4, —, 8 |
| Teams, maximum team | 10, 7 | 4, 3 |
| Pairs = budget | 38 = 38 | 5 = 5 |
| Rejects | 0 | 2, UNSUPPORTED_RECORD_TYPE |
| Listed files verified, size and SHA-256 | 18 of 18 | 16 of 16 |
| `.revoked` present, stderr | No, 0 bytes | No, 0 bytes |

**Common to the gates and runs:**
- Each cited gate and run kept its raw log, exit file, pre and post snapshots, and listings of the repository root and `/tmp/hadoop`, before and after.
- Each listing was identical before and after. `/tmp/hadoop` stayed at 139 entries.
- The development runs dev-01 to dev-04 and dev-1 are not cited, and are kept in `raw/f1` and `raw/f2`.
- The marker was refreshed only by markTestRun, in f3-check and in f3-check-2. No hand edit.

**Source change against x3, 8 paths:**
- Modified: `PipelineDriver.scala`, `PublicationGate.scala`, `JOBS.md`, `LocalPipelineRunner.scala`, `AdversarialPipelineChild.scala`, `HadoopTestWiringSpec.scala`.
- New: `PostCommitWithdrawalSpec.scala`, `DblpPostCommitFailureAdversarialSpec.scala`.
- No core, build, ledger, dependency, hook or marker change.

**The 4B2 delta** against the pre-4B2 baseline is now 60 paths: `raw-final-4b2-delta-paths-f6.txt`, with hashes in `raw-final-4b2-delta-f6.sha256`, taken from the f3-check-2 snapshot.

## Remaining limitations

- **Concurrent readers.** Between the commit and settlement, a reader may accept the pairs. This holds for every success, and for a failure until it is settled. Revocation cannot take back what a reader already read. No isolation is claimed.
- **Fatal errors and crashes.** A JVM crash, SIGKILL or power loss after the commit leaves the run committed. So does a fatal throwable that NonFatal does not catch, which reaches an in-process caller.
- **REVOCATION_FAILED.** The pairs stay acceptable until a human acts.
- **A failed outcome write** can leave `_run-outcome.json.tmp` in place.
- **Carried risks and limits:** R1, R3 and F5; the F2 limit (a file restored during J01 passes both checks); G1 and G2.
- **Size limit.** A failed run's `run-outcome.json` and writes by outside processes are not covered, as before.
- **Earlier limits:** everything in `../../19-acceptance-package.md` section 8 and `../10`.
- **Evidence gaps, unchanged:** no exit files for h1, h2, t1 or r1; the expected-value script was not retained. The F6 run verifier `raw/verify-runs-4.py` and the run scripts `raw/final-runs-4.sh` and `raw/final-runs-5.sh` are retained.

## Residues, unchanged

`/tmp/hadoop` (139 entries), the six repository-root trees, the stray `.pyc`, and `~/.java/.userPrefs`. Nothing was deleted.
