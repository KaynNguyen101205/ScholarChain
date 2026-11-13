# Record 015: single full `check` after the Phase 7B delta stabilized (orchestrator)

Run by the orchestrator once, after S1, S2, T1 and S3 (records 008, 011, 012, 014). LOCAL results only;
AWS NOT RUN.

## Command

From `/home/namkhanh/ScholarChain-phase07-storage`:

```text
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check > modules/storage/target/phase7b/gates/check/check.log 2>&1
```

- Start 2026-11-13T11:11:19-06:00 (load average 34.42, 36.25, 32.39; the machine is shared with other
  sessions).
- End 2026-11-13T11:28:35-06:00.

## Result

| Item | Observed |
|---|---|
| Exit code (`check.exit`) | **0** |
| `[success] Total time` | 1001 s (`check.log:41837`) |
| Format check | scalafmt checks passed (`check.log:9-11`) |
| `*** FAILED ***` markers | 0 |
| `[error]` lines | 0 |
| markTestRun (`check.log:41828-41836`) | contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, rag 0, services 0, sparkAnalytics 97, storage 379; all "Passed" |
| Total tests | **6,842** = Phase 7A accepted 6,810 + 32 new storage-classpath tests (379 − 347) |
| `.claude/.last-test-run` | rewritten by markTestRun at 2026-11-13 11:28:34 |

The log has `Job aborted … ListedFileChangedException` lines at INFO level (for example `check.log:10383`,
`35153`). They come from `sparkAnalytics` `GraphExportReader*Spec` negative tests that expect that
exception. Those suites passed (97 of 97).

## Tested content is the reviewed content

- `pre-check.sha256` (12 changed non-record files, taken before the run) gives 12/12 OK after the run.
- `build.sbt` and `project/` are unchanged from HEAD (`git diff --quiet` succeeded).

The 32 new storage-classpath tests:
- module: QuerySessionRetryWindowSpec 9, LoadValidationSpec +1, NeptuneLoaderSpec +7 net (12 → 19);
- adversarial: QuerySessionTtlBoundAdversarialSpec 4, NeptuneJobRecoveryAdversarialSpec 8,
  ContentOracleAdversarialSpec +3.
- Total 9 + 1 + 7 + 4 + 8 + 3 = 32.

## Evidence archived

Everything below is under `docs/agent-runs/phase-07/phase-7b/gates/`, with 31 files in total (5.4 MB):
- `S1/`, `S2/`, `T1/`, `check/`;
- `review/`, holding the diffs supplied to code-reviewer.

`check.log` SHA-256 `1a9083cd1b61d09acac5e52a257f0dbe57d4dc95055a8ca85948aacf3a5b816d`.

Not repeated: no further full `check` is planned unless a later repair changes source, tests, resources or
build files.
