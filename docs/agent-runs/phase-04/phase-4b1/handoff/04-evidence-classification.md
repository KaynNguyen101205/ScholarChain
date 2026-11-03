# Evidence classification

No mutation was rerun and no historical log was created. Existing reports are unchanged. "Final source" means the bytes in `raw/integrated/08-changed-files-final-2.sha256`.

## A. Retained raw output and matching source hashes

The source link for A1 to A3 is the mtime association in `01-state-hash-reconciliation.md`: there is no pre-gate snapshot.

| ID | Result | Raw output |
|---|---|---|
| A1 | Integrated `check`, exit 0: contractTests 541, core 1052, core212 1052, hadoop 91, sparkAnalytics 5, all Passed; boundary clean | `raw/review-repair-2/gate3-check.out.txt`, `.exit.txt` |
| A2 | Hadoop adversarial tests: 66 of 66, 6 suites | `raw/review-repair-2/gate2-hadoop-testOnly.out.txt` |
| A3 | `/tmp/hadoop` unchanged across the final two gates: 139 entries, `cmp` exit 0 | `raw/review-repair-2/tmp-hadoop-*.txt` |
| A4 | Vector file reproduces from its generator, `--check` "identical (1 file)" at 17:08:42 after both files' last change; hashes equal in `03` and `08` | `raw/test-engineer/python-check.out.txt` |
| A5 | Production jar listing: 4923 entries, 0 test, spike or adversarial entries, 4 TextNormalization entries. The jar dates from 16:35, sbt reported it up to date at 17:15, and only test files changed afterwards (`03` to `08`) | `raw/integrated/01-`, `02-` |

The core and core212 counts in A1 are the only final-source evidence for the Scala 2.12 variant.

## Raw output retained, but for an earlier source state

These do not meet A, because the source later changed. They remain valid as records of what ran at that time.

| Result | Raw output | Source difference |
|---|---|---|
| Spike runMain, `job_local243265165_0001`, 13 of 13, all counters | `raw/hadoop-spike/gate2-runMain-repaired.out.txt` | `LocalJobSpike.scala` changed afterwards. `main` was not rerun |
| Mutations c0, m1 to m4 | `raw/review-repair/mutation-*`, with `mutation-run.sh`, `mutation-core-site.xml` | Ran against spec hash `0a97e189...`, before N1. The current spec is `16d882b5...`. The spike file equals the mutation base |
| Discovery of 5 suites by `definedTestNames` | `raw/integrated/01-` | Before `SpikeScratchContainmentSpec`. A1's log shows that suite ran once |
| 21 of 21 vector-model mutations | `raw/test-engineer/vector-power.out.txt`, `vector_power.py` | Measures the vector file, not the Scala tests |
| Earlier `check` runs | `raw/hadoop-spike/`, `raw/repair/`, `raw/review-repair/`, `raw/test-engineer/` | Superseded by A1. The test-engineer run is a recorded failure |

## B. Reviewer conclusions from code inspection

From reports `13`, `17`, `21`. The reviewer ran nothing and recomputed no hash.

- The normalization matches the frozen rules, and no path throws for any input.
- DOI wrapper handling, single unwrapping and shape boundaries are correct.
- Core gained no parser, policy, threshold or identity logic, and there is no Hadoop-to-entityResolution edge.
- Shared source is valid for both Scala variants.
- No spike path reports success after failure, and refusals happen before the first write.
- N1 is closed for every possible job ID.
- The two new tests would fail under the old `endsWith` rule. This was reasoned, never observed.
- The m4 limit is acceptable for the spike only.
- The incident causes nothing in delivered code. The ID match in `02-` now gives direct support.

## C. Owner-reported results without retained raw output

| Claim | Report | Status |
|---|---|---|
| Eight mutants killed | `03` | No raw output. Mentions of mutation in `raw/` belong to other runs |
| First jar check: 0 of 2 hadoop and 0 of 138 core test-class files in the jar | `05` | No raw output. The final listing in A5 is a separate check |
| Positive control: all 532 core main files in the jar | `05` | No raw output. A5 confirms only the 4 TextNormalization entries |
| Formatting dialect matcher across six patterns | `05` | No raw output |
| Golden outputs computed by a separate inline Python program | `03` | Generator not retained, finding F4 |
| `/tmp` statements | `07`, `11` | No raw output of those listings |
| Byte-identical spike outputs across 8 runs | `07` | No raw output |
| The 129-run scratch layout survey and the 84-attempt count | `15` | No raw output |

## D. Unmeasured behavior

- **G1:** unrepresented raw DBLP shapes stay open.
- **G2:** ORCID record and works payloads stay open.
- DBLP parsing, and any record reader or real ingestion job.
- The Phase 4 two-job gate, which a word-count spike does not satisfy.
- EMR behavior, and job-jar execution on any cluster.
- ORCID ingestion, linkage quality and identity quality.
- Whether the two reducers ran concurrently. Only completion was observed.
- Intermediate compression, multi-split input, and reader behavior at split boundaries.
- Independent normalization tests on Scala 2.12. They run on Scala 3 only, and core212 has only the module's shared spec.
- Direct proof of independence from clocks, randomness, environment and network.
- JDKs other than this one. NFC and lower-casing use the running JDK's Unicode tables.
- Hadoop's true default for `hadoop.tmp.dir` in m4.

## Retained limitations

- `lexicalDoi` can return a `normalized` value longer than `Limits.MaxTokenLength`: 512 of U+0130 gives 1024. `WorkRecord.doi` would reject it, so a producer must handle that Left.
- Spike containment gaps: removing `hadoop.tmp.dir` and `mapreduce.cluster.temp.dir` is not caught; nothing proves that no write went elsewhere; a link changed after the check and before the first write is uncovered; the `IndependentJobSpec` signal is limited as described in `02-`.
- Timeout-test sensitivity: the 8 second hang tests assert that the mapper started, so heavy load could make them flaky.
- Hadoop layout names in `SpikeScratchContainmentSpec` could change on an upgrade.
- The non-failing shutdown trace after `hadoop/Test/runMain`.
- Findings F4 and L1 stay open as Low.
- The accepted Phase 3 whitespace history stands: `git diff --cached --check` did not pass, with 127 findings in 12 historical evidence files. It is not rewritten.
- Reviewer APPROVE is not human acceptance. No human has accepted 4B1.
