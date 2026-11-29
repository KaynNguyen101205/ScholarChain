# Hadoop tests: requirement to test case to log (HADOOP-10)

Written 2026-11-29 by the orchestrator (Claude Code). It cites test cases that exist in `modules/hadoop/src/test/scala/scholarchain/hadoop/` and the lines where a full `sbt check` printed them as passing. A test file that exists is not counted as a test that ran: every row below has a log line.

## Which revision the log belongs to

- Log: [sbt-clean-check-20261129-07e644d.log.gz](sbt-clean-check-20261129-07e644d.log.gz), the full output of `sbt -J-Xmx6g -J-Xss4M clean check` run on a fresh clone of the pushed branch at commit `07e644d`, started 2026-11-29 about 08:23 and finished 09:07:51 (`[success] Total time: 2686 s`), exit success. sha256 of the uncompressed log: `960ed26176da2e07f2bb96b60bbb9c78b84f1146df0d98fe13c8796ddb231867`. Test counts printed by `markTestRun`: contractTests 2222, core 2813, core212 2813, entityResolution 160, hadoop 2439, rag 879, services 160, sparkAnalytics 574, storage 735, all Passed (hadoop line: log line 19272).
- Later commits on the branch (`1f17991`, `45759fe`, `d75d441`, `4f0393c` and any after) changed documents and evidence only. `git diff --stat 07e644d HEAD -- 'modules/*/src' build.sbt project .scalafmt.conf tests` is empty when this note was written (the only file under `modules/` changed since is `modules/hadoop/JOBS.md`, a document that sbt does not compile), so the test and source files cited below are identical at both revisions and the line numbers hold for both. If code under those paths changes after this date, this log no longer covers it and a new check is needed.
- Earlier log for a different merged tree: [sbt-clean-check-20261128.md](sbt-clean-check-20261128.md) and its `.log.gz` (same test counts).

## Requirement to test case to log line

"Source line" is the line of the `test(...)` call in the file; "log line" is the line of `[info] - <test name>` in the uncompressed log, under the `[info] <Spec>:` header of that spec. No cited test line carries `FAILED`.

| HADOOP-10 requirement | Spec and test case | Source line | Log line |
|---|---|---|---|
| Parser | `DblpRecordParserSpec`: "each child reaches its own field, in document order" | 18 | 14518 |
| Parser, malformed input | `DblpRecordParserSpec`: "malformed bytes are a failure, never an exception" | 67 | 14523 |
| Parser, encodings | `DblpRecordParserSpec`: "a high byte under US-ASCII is rejected, not replaced with U+FFFD" | 93 | 14525 |
| Pair generation, teams of 0 and 1 | `PairGenerationSpec`: "teams of 0 and 1 give no pairs" | 128 | 15437 |
| Pair generation, teams of 2, 3, 5, 8 | `PairGenerationSpec`: "teams of 2, 3, 5 and 8 give n(n-1)/2 pairs, each unordered pair once, none a self-pair"; the body asserts the exact counts 1, 3, 10 and 28, the endpoint set, canonical order and no self-pair | 136 | 15438 |
| Pair generation, order independence | `PairGenerationSpec`: "the pair set and the keys do not depend on author order" | 182 | 15441 |
| Pair bound | `PairGenerationSpec`: "the per-task pair bound fails the job rather than dropping a pair" | 218 | 15446 |
| Key functions | `IdentifierKeySpec`: "a key round-trips its fields, and its scope is the family letter and scope fields" | 14 | 16736 |
| Key functions, partitioning | `IdentifierKeySpec`: "every key of one scope reaches one partition, for any reducer count" | 71 | 16741 |
| Normalization (job run) | `SourceNormalizeJobSpec`: "the broad run succeeds, publishes, and passes openSource" | 101 | 14801 |
| Normalization, reject reasons | `SourceNormalizeJobSpec`: "every reachable reject reason is written once and counted, with its counter" | 123 | 14803 |
| Determinism, normalization | `SourceDeterminismSpec`: C1 same input and RunId give byte-identical outputs; C3 reducer counts 1, 2, 4 give the same line multisets | 63, 81 | 15260, 15262 |
| Determinism, Crossref | `CrossrefDeterminismSpec`: "C1 OBSERVED input: the same input and RunId give byte-identical files" | 31 | 15403 |
| Determinism, identifiers | `IdentifierDeterminismSpec`: "C1: the same upstreams and RunId give byte-identical part files and completions" | 82 | 17198 |
| Determinism, candidates | `CandidateDeterminismSpec`: "C1: the same upstreams and RunId give byte-identical parts and completions" | 58 | 17478 |
| Determinism, graph export | `GraphExportDeterminismSpec`: "(b) reducers 1 and 2: equal line multisets per table and partition, byte-equal content" | 67 | 16005 |
| Local run of a real job entry point | `BoundOverrideEntryPointSpec`: "LocalCandidateRunner main: both flags reach the child, which prints and records them" | 314 | 15395 |
| Local run, bound failure | `BoundOverrideEntryPointSpec`: "LocalCandidateRunner main: a work-dir bound below the run's use stops it BOUND_EXCEEDED" | 351 | 15396 |

## What this does and does not show

- `BoundOverrideEntryPointSpec` starts `scholarchain.hadoop.LocalCandidateRunner` and `LocalIdentifierRunner` as a child JVM (`java -cp`, supervised by `LocalRunSupervisor`) and checks what the child prints and records. It is a local run of the job entry point, not a mini-cluster test.
- Hadoop jobs on EMR are evidenced separately, by run records and not by unit tests: [run 37](run37-c50k-full-chain-ohio/README.md) (local runner on the EMR node) and [run 39](run39-c50k-full-chain-yarn-ohio/README.md) (12 of 12 YARN applications).
- The 2439 hadoop tests in total are counted by `markTestRun`; this table cites 19 of them. The per-job contract text is in [modules/hadoop/JOBS.md](../../modules/hadoop/JOBS.md). Assertions were read for the pair-count case and the test names above; the other bodies were not re-read for this note.
