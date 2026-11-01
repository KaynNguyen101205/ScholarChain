STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: R01-TEST (Phase 2B Repair 01, F10, live formatter hook, bound negative cases)

Summary:
- Part A: `contractTests` has 17 tests, 17 passed, 0 failed. It had 18; I merged one test.
- Part B: all 6 formatter fixtures behaved as expected, with one exception. The live warning for `Broken.scala` was not visible to me.
- Part C: 16 of 16 cases passed, 14 from your list and 2 controls I added. Baseline `check` passed in the copy. No production defect was found.
- Denials: none.

FILES CREATED:
- /home/namkhanh/ScholarChain/tests/adversarial/build-gates/harness.py
  sha256 46f246eab500a9be593bc1908ee9139c9b39d4ba5afd74fb93c72ad5b16d59c6
- /home/namkhanh/ScholarChain/tests/adversarial/build-gates/synth_repo.py
  sha256 3fcf5aa1f77c148ea8cb788bbca5106060b57b34a54bdb376bbc01d6cb171537
- Disposable and git-ignored, under /home/namkhanh/ScholarChain/tests/target/repair-01/:
  - results.tsv, sha256 8d637957adc928cc1a1f93f3df774d858e3338917c27931ce86e2fdbe395a53d
  - implementation-manifest.sha256 and its .sha256 file
  - logs/
  - fmt/
  - synth-repo/
  - copy-1/

FILES MODIFIED:
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/WireContractSpec.scala
  sha256 2ec0acda46a10ac8f96e1ffa6e2d1a49136f3f26e3218f24330b7d1972dce618
- The `.gitkeep` in tests/adversarial is untouched.

COMMANDS RUN: each sbt run below used `timeout 480 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -Dsbt.supershell=false -Dsbt.color=false`.
- Active checkout: `contractTests/scalafmtAll contractTests/test contractTests/scalafmtCheckAll`, exit 0. Log: tests/target/repair-01/logs/a01-contract.log.
- `python3 -I tests/adversarial/build-gates/harness.py manifest`, then `verify` twice.
  - The last `verify` ran after all cases and reported differences [].
- `harness.py prepare copy-1`: baseline `check` in the copy, exit 0.
- `harness.py cases copy-1 N1`, then `cases copy-1` with the other 15 ids. Harness exit 0.
  - Logs: tests/target/repair-01/logs/c-<case>.log, with c-F9-A-before.log for the pre-clean.
- `contractTests/test` was not rerun at the end. Nothing changed after Part A, and the WireContractSpec hash is the same before and after Part C.
- Not run in the active checkout, as ordered: `check`, `markTestRun`, `clean`, root `fmt`, `packageJobs`, `dockerLocal`.

TEST RESULTS:

Part A, contractTests:
- 17 succeeded, 0 failed, 0 canceled, 0 ignored, 0 pending.
- Baseline `check` in the copy ran these tests, all Passed:
  - contractTests 17, core 6, core212 6, hadoop 3, sparkAnalytics 5
  - entityResolution 0, rag 0, services 0, storage 0

F10 renames:
- All 9 fragment tests now read as "this fixture writes its ..." or "this fixture escapes ...".
- The `encoding rule:` prefix is gone. `encodingRules` is now `fixtureWireText`, and the Part 2 comment was rewritten.
- The file header already disclaimed general policy, so it did not change.

F10 merge decisions:
- MERGED: "semantically equal" and "exact text" are now "the golden from core equals the contract copy as data, then as exact text".
  - Equal text implies equal JSON, so the semantic test provably could not fail alone.
  - Both assertions remain, in that order.
  - Each carries a `withClue`, so a failure still tells data drift from layout drift. Nothing asserted changed.
  - CONTRACT-02 said to keep both semantic and exact. Both assertions are kept, in one test. The orchestrator should overrule this if that order meant two separate tests.
- KEPT: the 9 fragment tests.
  - The reviewer's claim that they cannot fail alone does not hold. The exact-text tests compare the golden, contract copy, and encoder with one another. The fragments are a separate copy held in the spec.
  - Case R1 proves this. Moving all three together left 16 passing and only the Int fragment test failing.
  - R1 tested one fragment. The other 8 rest on the same structure.
  - They also supply the "failure still names the rule" diagnostic the human-level consolidation order asked for.
- KEPT, because each can fail alone:
  - the encoder exact-text test
  - the read-gives-sample test
  - the resource-separation test
  - the re-render control
  - the 3 rejection tests

Part B, live formatter hook. Before hashes come from byte-identical `.txt` twins in fmt/before, which the hook skips. The hook's modification notice appeared on the Write result for a to d.

| Fixture | Before sha256 | After sha256 | Result |
|---|---|---|---|
| a Default.scala | 16176251... | 0b183bbd... | Reformatted, scala3 |
| b .../src/test/scala/Shared.scala | 29f09b2a... | c50a8de7... | Reformatted under scala212, not rejected |
| c .../src/test/scala-3/Three.scala | 68e06241... | 9c848d7b... | Reformatted, scala3 enum |
| d probe.sbt | 95d70b37... | 2fa52b28... | Reformatted |
| e Broken.scala | c117d3a9... | c117d3a9... | Tool call succeeded, file left as written, no hook message visible |
| f notes.txt | n/a | 26de34fb... | Unchanged on read-back, no output |

Direct replay of the unmodified hook:
- Fresh.scala: exit=0, no output, result byte-identical to the live Default.scala.
- Broken.scala: exit=0, file unchanged, stderr verbatim:
  `WARNING from format-scala: scalafmt failed on /home/namkhanh/ScholarChain/tests/target/repair-01/fmt/replay/Broken.scala; fix the syntax, then run sbt fmt`

Limit on row e:
- The warning was NOT observed live, only in the replay.
- The hook writes to stderr and exits 0, and the Write result showed me nothing.

Dialect controls, which I added:
- The Shared text outside the core glob was rejected under scala3. So was the enum text under the scala212 glob.
- `.sbt` selection needed a third attempt. The plain sbt text and a symbol literal were both accepted under scala3, so neither discriminates.
- Procedure syntax does discriminate. ctl/proc.sbt was reformatted, and the same text in a `.scala` file was left as written.
- Consequence: a symbol literal alone does not prove scala212, as the work order suggested. The procedure syntax in Shared.scala does.

Part C:
- Manifest: 44 files, sha256 bceb5f00b3af61211652248c15208c10d632f1cdd7096a1f17c332e3c99cea20.
- The copy matched with no differences before and after baseline.
- Baseline marker: absent before, created by sbt.
  - sha256 8293fdea8c40d792942a50df0198e5591b04550cdbf2d0c0aa074e7b8bcbd270
  - mtime 2026-11-01T00:10:33.210623 (ns 1793509833210622947)
- Every case below left the marker hash and mtime unchanged at that value.
- Every case also passed `restored`, `only_mutated_paths`, `formatting_ok`, and `markTestRun_absent`.
- Precise mutations and commands are in results.tsv.

| Case | Command | Exit | Intended error observed | Verdict |
|---|---|---|---|---|
| B1 | check | 1 | hadoop: dependency on core212 (compile) is not ratified | PASS |
| B2 | check | 1 | sparkAnalytics: dependency on core (compile->compile;test->test) is not ratified | PASS |
| B3 | check | 1 | storage / Compile: artifact org.synth:foo_2.12:1.0: cross-version suffix _2.12 on a _3 project | PASS |
| B4 | check | 1 | sparkAnalytics / Compile: artifact org.synth:foo_3:1.0: cross-version suffix _3 on a _2.12 project | PASS |
| B5 | check | 1 | hadoop / Compile: unexpected output of core212 | PASS |
| B6 | check | 1 | hadoop / Runtime: artifact org.apache.hadoop:hadoop-client-runtime:3.4.2: Provided artifact on the Runtime classpath | PASS |
| N1 | check | 1 | sparkAnalytics / Compile: artifact org.synth:foo_3.3.9:1.0: full-cross suffix _3.3.9 on a _2.12 project | PASS |
| N2 | check | 1 | Same foo_3.3.9 line, reached through plain-wrapper | PASS |
| N3 | check | 1 | sparkAnalytics / Compile: artifact org.synth:foo_2.12.17:1.0: full-cross suffix _2.12.17 does not match this project's Scala 2.12.18 | PASS |
| N4 | check | 1 | hadoop / Compile: artifact org.synth:foo_sjs1_3:1.0: non-JVM platform suffix _sjs1_3 on a JVM project | PASS |
| N5 | check | 1 | hadoop / Compile: artifact org.synth:foo_2.12_1.0:1.0: sbt plugin suffix _2.12_1.0 on an application classpath | PASS |
| P1 | packageJobs | 1 | N1 error, 2 commands succeeded first, no assembly jar in the copy | PASS |
| F9-A | Test/compile | 0 | See below | PASS |
| F9-CTRL (added) | Test/compile | 1 | Syntax errors in both Stray.scala files, with sourcesInBase true | PASS |
| C1 | checkScalaBoundary, export | 0 | checkScalaBoundary: 9 projects, 27 classpaths, clean; both jars on the classpath | PASS |
| R1 (added) | contractTests/test | 1 | Tests: succeeded 16, failed 1; only the Int fragment test failed, naming both forms | PASS |

- Check-based B and N cases: exactly 4 commands succeeded before the failure, in order checkJdk, checkVersionMirrors, scalafmtCheckAll, scalafmtSbtCheck. checkScalaBoundary was the only failed task.
- scalafmtSbtCheck looked at 3 sources against 2 at baseline, so it included the mutation file.
- Every mutated Scala or sbt file also passed standalone pinned `scalafmt --test`, except F9-A and F9-CTRL, whose strays are deliberately invalid.
- F9-A: core and core212 output was cleaned first in the copy, and both variants recompiled 4 test sources.
  - CompatFixture and VariantMarker are fresh in both variants, plus VariantMarker.tasty in core.
  - No Stray output exists, and the log does not name Stray.
- B6 also names `hadoop-client-api` on Runtime. The harness did not require this line, and I did not trace why it appears.

Marker cases reused, not rerun: compile failure, failing test, aborted suite, zero tests, format failure, direct `markTestRun`.
- Basis: `cmp` found project/BuildGates.scala identical to docs/agent-runs/phase-02/phase-2b/repair-01/pre-repair-source/project/BuildGates.scala.
- A `diff` of the markTestRun body in build.sbt against that snapshot's build.sbt was empty.
- Evidence: docs/agent-runs/phase-02/phase-2b/logs/build/iso/results.tsv and results-2.tsv.

VALIDATION RESULTS:
- Active checkout matches the manifest after all cases (differences []).
- `harness.py` touched no controlled path in the active checkout. No marker in the active checkout was addressed.
- tests/target/repair-01/results.tsv is confirmed git-ignored.
- The canonical `check` is left for the orchestrator.

DENIALS: none. No guard or permission rejected any command.

SCOPE DEPARTURES, all under tests/**:
- Extra cases F9-CTRL and R1, so the F9-A pass and the F10 keep decision can be falsified.
- Extra fmt fixtures: the before/ twins and the ctl/ dialect controls.
- results.tsv has 4 extra columns beyond those requested: `only_mutated_paths`, `formatting_ok`, `markTestRun_absent`, `verdict`.
- C1 also ran `export sparkAnalytics/Compile/dependencyClasspath` to prove the artifacts really resolved.
- F9-A ran `core/clean core212/clean` first, in the copy only.
- N1 ran alone first, so it is the first results.tsv row. The reason: a no-op root `.sbt` setting would have invalidated the whole set.
- The manifest stage writes one additional file, implementation-manifest.sha256.sha256.
- sbt used its normal user-level caches.

ASSUMPTIONS:
- "Phase 2B snapshot" means the pre-repair-source archive.
- Merging the semantic assertion into the exact-text test satisfies "do not change what is asserted".

RISKS:
- Live syntax-error warnings may not reach the writing agent, as row e shows. Any change belongs to `factory-engineer`, who owns the hook. I made none.
- The harness is run by hand and is not wired into `sbt check`, so these cases guard only the runs that call it.
- Its expected strings hard-code 9 projects, 27 classpaths, Scala 2.12.18, and Hadoop 3.4.2, so a graph or version change needs a harness update.
- The synthetic jars hold only text, so these cases exercise name classification, not real Scala binaries. The name-based limit noted in ScalaBoundary.scala still stands.
- C1 covers two unrelated names only.
- The 4 extra columns' `formatting_ok` value depends partly on the absence of one log string. The stronger evidence is the success count and the standalone scalafmt check.
- R1 proves independence for one of the nine fragment tests.

MANUAL ACTION REQUIRED:
- The human checks of secret-file paths stay with the human, as ordered.
- Orchestrator: run the canonical `check`.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: canonical JDK-17 `check` by the orchestrator, then `code-reviewer`.

Stop hook: verify-tests-ran blocked one stop attempt on a stale marker, listing 8 paths. As ordered, I did nothing for it, and it may block again.
