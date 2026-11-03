# test-engineer report, work order 4B1-TEST-1 (stored by the orchestrator, as delivered)

STATUS: COMPLETE. The work order is done, but `check` is RED on purpose. One test exposes a defect in hadoop-engineer's spike, and I left it failing as ordered.

Finding, one defect:
- Test: `SpikeRefusalSpec`, "a dangling symbolic link that points outside the target is refused".
- Owner: hadoop-engineer.
- Observed: `java.nio.file.NoSuchFileException` where `SpikeRefused` was expected. The spike's own comment on `run` says refusals throw `SpikeRefused`.
- Cause: in `checkedWorkDir` (`LocalJobSpike.scala`, about lines 221-226), the ancestor search uses NOFOLLOW_LINKS, so it stops on the dangling link. `existing.toRealPath()` then throws.
- Severity: low. It fails closed. The added test "a dangling symbolic link fails closed: no mapper starts and nothing is written" passes.

No normalization defect was found. All 85 contract tests pass.

OWNER: test-engineer

WORK ORDER: 4B1-TEST-1. `tests/contracts` is `contractTests` (Scala 3, test only, against `core`). `tests/adversarial/hadoop` compiles into the `hadoop` Test configuration (Scala 3, against `core`). LIMIT: `core212` (Scala 2.12) is not reachable from these tests. Only the module's shared spec covers it, and I did not exercise it directly apart from the `check` run below.

FILES CREATED (all under /home/namkhanh/ScholarChain):
- tests/contracts/src/test/scala/scholarchain/contracts/TextNormalizationContractSpec.scala
- tests/contracts/src/test/resources/contracts/text-normalization-vectors.independent.json
- tests/contracts/tools/gen_text_normalization_vectors.py
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/AdversarialHadoopSupport.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/AdversarialMappers.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeResultSpec.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/IndependentJobSpec.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeFailurePathSpec.scala
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeRefusalSpec.scala

One unintended out-of-scope file also exists: tests/contracts/tools/__pycache__/gen_text_normalization_vectors.cpython-312.pyc. See MANUAL ACTION REQUIRED.

FILES MODIFIED: None. No production code, module-local test, build file or hook was edited. Nothing was staged or committed.

COMMANDS RUN (repository root, Java 17, `./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh`, no network):
- python3 -I tests/contracts/tools/gen_text_normalization_vectors.py, then --check: "identical (1 file)", exit 0. The final --check ran after the generator's last edit.
- Gate 1 "contractTests/testOnly scholarchain.contracts.TextNormalizationContractSpec", run twice.
- Gate 2 "hadoop/testOnly scholarchain.adversarial.hadoop.*", run twice.
- Gate 3 "show hadoop/Test/definedTestNames" "show hadoop/Test/unmanagedSources".
- Gate 4 check.
- python3 -I on a throwaway mutation script: /tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/vector_power.py

Each repeated gate had a source change behind it. No artifact was missing and nothing was downloaded.

TEST RESULTS:

| Command | Run | Tests | Passed | Failed | Exit |
|---|---|---|---|---|---|
| Gate 1 | first | 85 | 84 | 1 | 1 |
| Gate 1 | final | 85 | 85 | 0 | 0 |
| Gate 2 | first | 58 | 57 | 1 | 1 |
| Gate 2 | final | 59 | 58 | 1 | 1 |
| Gate 3 | only | n/a | n/a | n/a | 0 |
| Gate 4 check | only | see below | see below | 1 | wrapper exit 1 |

- Gate 1 first run: the one failure was my own test's wrong assumption, not a defect. Reflection saw the JVM-mangled private `scholarchain$domain$TextNormalization$$$hasDoiShape`. I excluded `$` names from the name assertion only. The single-String parameter check still covers every matched method.
- Gate 2 first run: same failure as the final run. It also had one compile warning from my `-1.second`, now fixed. I added the fail-closed test between the two runs.
- Gate 2 final, by suite (5 suites completed, 0 aborted): `SpikeResultSpec` 13, `IndependentJobSpec` 5, `HadoopTestWiringSpec` 8, `SpikeFailurePathSpec` 15, `SpikeRefusalSpec` 18 (17 pass, 1 fail).
- Gate 4 markTestRun lines: contractTests 541 Passed, core 1052 Passed, core212 1052 Passed, entityResolution 0 Passed, hadoop 81 Failed, rag 0 Passed, services 0 Passed, sparkAnalytics 5 Passed, storage 0 Passed.
- Gate 4 detail: the log has exactly one `*** FAILED ***` test line, the same dangling-link test, so hadoop is 80 passed and 1 failed. It ended "markTestRun failed, marker not written". checkScalaBoundary reported 9 projects, 27 classpaths, clean. No [warn] lines appeared.

Failures with owner: 1, the dangling-link test above, owner hadoop-engineer.

VALIDATION RESULTS:
- Gate 3 lists all 5 adversarial suites once each, beside `scholarchain.compat.HadoopClientCompatSpec` and `scholarchain.hadoop.spike.LocalJobSpikeSpec`. `unmanagedSources` lists all 7 adversarial files once each, beside the 4 module files.
- `HadoopTestWiringSpec` passed. The compiled class is in the hadoop Test output, and every TASTy file in the package names a source under `tests/adversarial/hadoop`.
- Required item 1: all stated counters, the part files and `_SUCCESS` matched values derived by hand, checked through `run`, `verify`, and the bytes on disk.
- Required item 2: the independent job passed with its own mapper, partitioner, reducer and `Job` submission, using 2 reducers. Its Hadoop temporary paths were configured below the fresh directory. Its check found no new `hadoop*` or `mapred*` names in /tmp or java.io.tmpdir, and no new entries in the working directory.
- Required item 4: all covered. Verify mutation coverage is 14 output changes, 5 status changes, 24 counter changes and 3 missing counter groups, all detected. The unmutated control verifies clean.
- Default locale: 3 child JVMs (tr-TR, az-AZ, lt-LT), with no `Locale.setDefault` in the shared JVM. Each child also proved its own default mapping differs from ROOT.
- Also passed: every Unicode code point for the whitespace predicate, and every single scalar for `canonical` and `folded` against a JDK reference and for `folded` idempotence. Every single UTF-16 code unit and supplementary code point was run through all three functions with no exception.
- Vector file: 458 `canonical`, 458 `folded` and 359 `lexicalDoi` vectors (one `canonical`/`folded` input and one DOI input added after the first size listing), from the separate Python model. Python's unicodedata is Unicode 15.0.
- Vector sensitivity: 21 of 21 deliberately broken Python models were caught, and the control showed 0 differences. This measures the vector file only. It does not measure the hand-written Scala tests, and no mutant was run against the real Scala code.
- Parallel interference: none seen. Four concurrent spike jobs passed, and suites ran in parallel on all 3 Hadoop runs. No JVM or classloading failure, so nothing for build-engineer.

RULES WITH NO TEST, OR ONLY PARTIAL TESTS:
- `core212` behavior: not tested here.
- Independence from clocks, randomness, environment and network: only indirect, through repeat calls and the 3 locales.
- Preserving raw strings outside normalized outputs: only `LexicalDoi.original` is checked.
- Rule 9 no-multi-value API: reflection covers `TextNormalization` only.
- Final sigma next to punctuation: hand cases use plain letters only, because Java and Python decide this context differently, so it is excluded from Python vectors.
- Production jar excludes tests: only the main classes directory was checked. `packageJobs` was not run.
- Test resource root `tests/adversarial/hadoop/src/test/resources`: unexercised, because no resource was needed.
- `verify` on `failure`, `outputBytes` and `jobId`: not mutated, since no stated rule requires them.
- Non-zero process exit from `main`: only the in-process exception is tested.

ASSUMPTIONS:
- Text.isBlank and Text.isToken are modelled in Python from their current source and the JDK predicate documentation, as the rules cite them by name.
- I treated the dangling link as a defect because the work order requires refusal of a work directory outside the target, and the spike documents refusals as `SpikeRefused`. If the human accepts any fail-closed exception, the strict test would need that decision first.

Independence disclosure. To find signatures I read more than strictly the public signatures:
- `LocalJobSpike.scala` lines 25-134, which include its expected-value constants, and lines 176-215.
- After the failure, `checkedWorkDir` for diagnosis.
- `Validation.scala` lines 1-115.
- `TextNormalization.scala` lines 14-59, plus a few doc lines shown by grep.
- `SpikeJobClasses.scala` lines 20-30 for the mapper type shape.
- Grep lines from `LocalJobSpikeSpec`, and report 07.

I did not read the bodies of the TextNormalization functions, `TextNormalizationSpec`, or the golden file. Expected values come from the work order's rules or hand derivation, and no test reuses a module helper.

RISKS:
- The 8 second hang tests assert the mapper started, so heavy load could make them flaky. They passed on all 3 Hadoop runs.
- A dangling link pointing inside the target is untested and may hit the same exception.
- The stubborn-mapper test proves a bounded failing outcome, not that the thread stopped. The test releases it afterwards.
- The Python and JDK Unicode versions differ. Vector inputs avoid characters whose data changed, so this does not cover the full range. The exhaustive single-scalar reference uses the same JDK as the code under test, so it cannot expose a JDK defect.
- The temporary-path leak check matches name prefixes only.
- `modules/hadoop/target/adversarial-hadoop/` keeps run directories, including dangling links to removed /tmp directories. This is by rule: tests never delete there.

MANUAL ACTION REQUIRED:
1. Remove /home/namkhanh/ScholarChain/tests/contracts/tools/__pycache__/ in a separate terminal after review. It holds one .pyc that my throwaway script created by importing the generator. It is outside the work order's file list and is not Git-ignored, so a broad `git add` would pick it up. My `rm -r` was BLOCKED by guard-dangerous as a recursive deletion, and I did not work around it.
2. Archive these logs from /home/namkhanh/ScholarChain/modules/hadoop/target/test-engineer-logs/:
   - gate1-contract-testOnly-first-run.out.txt
   - gate1-contract-testOnly.out.txt
   - gate2-hadoop-testOnly-first-run.out.txt
   - gate2-hadoop-testOnly.out.txt
   - gate3-hadoop-discovery.out.txt
   - gate4-check.out.txt
   - gate4-check.exit.txt
   - python-check.out.txt
   - vector-power.out.txt

Stop hook: not reported as of this hand-off. `.claude/.last-test-run` is still 16:48:26, because `check` did not write it. Any block now is a real failed gate, not the known mtime-only case, so I did not rerun sbt for it.

BLOCKED-ON OWNER: None for this work order. Repair owner for the green `check`: hadoop-engineer.

BLOCKED-ON EVIDENCE: modules/hadoop/target/test-engineer-logs/gate2-hadoop-testOnly.out.txt line 33, and gate4-check.out.txt line 1217.

NEXT GATE: The orchestrator routes the defect to hadoop-engineer, or takes the human's decision on it. After the repair, the owner reruns gate 2 and the integrated `check`, then code-reviewer. Phase 4 is not complete.
