# SP-G1-2 repair report (spark-engineer): CR-G1-1 findings 1 to 4

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: SP-G1-2 (orchestrator record 11, docs/agent-runs/phase-06/integration-01/11-sp-g1-repair-order.txt), repairing CR-G1-1 (record 09) findings 1 to 4. The order targets sbt project `sparkAnalytics`, Scala 2.12, depending on `core212` only. No build, core or dependency change was made.

FILES CREATED: none. Report only: modules/spark/target/phase06-int/g1/sp-g1-repair-report.md; log 14-fmt-own-and-compile.log; log 15-repair-gate.log.

FILES MODIFIED (all under modules/spark/**; SHA-256 after the change):
- modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala  8a392b4041001160b22787985d9e986dfeacb7cfb3dbb8461aff9501fbb48aef
- modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala  ab6d24574559e43acfc6940e62f7a279eafb5252cd8031ce5336e37dafb3cc68
- modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingCohortProbe.scala  8f5a7133cec34fdd980cf1ba48e456fab13cdf7cca51c6ff5463d95edfec1268
- modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala  31b5a6538ffa4a10cc4fd5f4ddeaac200cc826a61002204da664b7c322243f60
- modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala  f3b75dad66a056519ed3c090ae0f96f6c481c36584e55f1b95d441f889089904

Pin check after the repair: `sha256sum -c 07-g1-delta-files.sha256` gives OK for 6 files. It gives FAILED for the 4 pinned files changed here, which is expected: CollabGraphJob.scala, MentionMapping.scala, ResolutionMappingCohortProbe.scala and ResolutionMappingSourceSpec.scala. MappingContentSpec.scala was not in the pin set because it was unchanged from HEAD. ResolutionMappingSource.scala, CollabModel.scala, MappingContent.scala, the fixture, CollabGraphJobSpec and RealInputGateSpec are unchanged.

## Repairs

1. LOW, cache release (CollabGraphJob.run).
   - Choice: a narrow pattern match on the concrete type. The `MentionMapping` trait is unchanged.
   - New `private[collab] def releasingMapping[A](mapping: MentionMapping)(body: => A): A` runs `try body finally` and matches `case r: ResolutionMappingSource => r.release(); case _ => ()`.
   - The CLI for-comprehension now reads `built <- releasingMapping(mapping)(CollabGraph.build(spark, input, mapping, config))`. The cache is released after a build refusal, after a success and after a throw. Refusal codes and exit codes come from `build` unchanged.
   - Releasing before `CollabOutputs.write` costs no re-read. `build` reads the mapping rows once, into an eager reliable checkpoint (CollabGraph.scala:529-531, `persist` = `checkpoint(eager = true)`), and nothing after that uses `mapRaw`.
2. LOW, empty accepted set (MentionMapping).
   - `ProductionPolicySha256 = leastAccepted(ResolutionAcceptance.Production.Accepted)`. `leastAccepted` is `toVector.sorted.headOption.getOrElse(NoAcceptedPolicySha256)`, so it never throws.
   - `NoAcceptedPolicySha256 = "(none accepted)"` is not in hash form. It is declared before its users, so it is already set when they initialize.
   - New `ProductionAcceptedRendered = renderAccepted(Production.Accepted)` renders the whole set, sorted and joined by ", " (or the marker when empty). It is used in the labelProblem refusal message and in the MAPPING_SOURCE_UNAVAILABLE message.
   - `labelProblem(p)` now delegates to `private[collab] labelProblemUnder(p, Production.setName, Production.accepts, ProductionAcceptedRendered)`. Membership is still `p.policySha256.exists(ResolutionAcceptance.Production.accepts)`.
   - F-17: there is no new digest literal. ResolutionAcceptanceSpec passed 16/16, including the accepted-digest holder scan.
3. LOW, the probe's output guard (ResolutionMappingCohortProbe, test classpath).
   - The anchor is now `ownRepositoryRoot`, the real path of the repository the probe's own class was loaded from (`<repo>/modules/spark/target/scala-2.12/test-classes` or the tests jar). It is found by `repositoryRootOf`: the first `target` ancestor under `modules/spark` that holds `ResolutionReader.scala`. It is never taken from `--out`.
   - `outputTargetIn(repo, out)` normalizes `out` and resolves the symbolic links of its deepest existing ancestor, looked up with NOFOLLOW_LINKS. The result must lie strictly under `<repo>/modules/spark/target/phase06-int/g1`.
   - The guard refuses:
     - look-alike checkouts
     - `..` traversal
     - the root itself
     - sibling prefixes such as `g1x`
     - links that leave the root
     - dangling links (refused as an IllegalArgumentException)
   - `main` uses the validated `OutputTarget`. `allowedRootOf(out)` is kept and returns `outputTargetOf(out).root`.
   - The probe was NOT re-run against real cohorts. That was not needed: the guard is covered by synthetic temporary trees under modules/spark/target/collab-spec.
4. NIT, the stale test (MappingContentSpec, formerly line 507).
   - The test is renamed to "production resolver: without its J11 run arguments MAPPING_SOURCE_UNAVAILABLE, naming them; with them it opens the run (an absent run: MAPPING_SOURCE_REFUSED)".
   - It asserts:
     - the exact "Missing arguments: --resolution-run, --resolution-run-id, --resolution-snapshot." text, built from `ResolutionArguments`
     - that the message names the rendered accepted set
     - that, with all arguments given and an absent run directory, the result is MAPPING_SOURCE_REFUSED with detail prefix `RUN_DIRECTORY_NOT_OPENED: `

## Feature tests added (ResolutionMappingSourceSpec, 9 new; all passed)

- Finding 1:
  - "CLI: the ResolutionMappingSource cache is released after a build refusal (G4, exit 3)". This is the S2 export through ProductionResolver wrapped by a capturing resolver. Cache level is MEMORY_AND_DISK at resolve time and NONE after run. Exit 3, FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED, nothing written.
  - "CLI: the cache is released after a label refusal too; the refusal code is unchanged". This is a seam-opened stand-in run. Result: MAPPING_LABEL_INVALID, exit 3, NONE after run.
  - "releasingMapping: releases after a result, a refusal or a throw; other mappings untouched". Covers Right, Left and a thrown exception. The released source still yields its expected rows on recompute. A fixture mapping is a no-op.
- Finding 2:
  - "empty accepted set: no throw; the constant is a non-hash marker; RESOLUTION refused". FIXTURE mappings are unaffected, and the message contains `(EmptySet: (none accepted))`.
  - "accepted set rendering is deterministic and names every value; membership decides". Covers a two-value set in both insertion orders. Both members are accepted.
  - "production: the constant is a member of ResolutionAcceptance.Production; same semantics". labelProblem equals labelProblemUnder(Production) on 5 provenances, and acceptance is equivalent to `Production.accepts` membership.
- Finding 3:
  - "probe output guard: anchored on the repository the probe runs in". `ownRepositoryRoot` equals `ResolutionRunFixture.repositoryRoot.toRealPath`, an independent derivation.
  - "probe output guard: a look-alike checkout, traversal or the root itself is refused". The look-alike has the old-accepted layout and is accepted only when it is itself the anchor.
  - "probe output guard: a link inside the root that leaves it, or dangles, is refused". A link that stays inside the root is accepted.
- Finding 4: the adjusted MappingContentSpec test above.

## COMMANDS RUN

All commands ran from /home/namkhanh/ScholarChain-phase06-integration with sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64, one sbt at a time.

- `sha256sum -c docs/agent-runs/phase-06/integration-01/07-g1-delta-files.sha256` before editing gave 10/10 OK.
- Log 14 (14-fmt-own-and-compile.log): scalafmtOnly on the changed files, then "sparkAnalytics/Test/compile". EXIT 0.
  - DISCLOSURE: one of the arguments was mistyped without a project prefix (`"Test/scalafmtOnly <abs path of ResolutionMappingSourceSpec.scala>"`), so sbt aggregated it over all 11 projects.
  - Each project formatted only that one named spark file. The log shows "Formatting 1 Scala sources" per project.
  - A `find` for files newer than record 11, outside modules/spark and excluding target, .git, .variants and .bsp, listed nothing. No file outside modules/spark/** changed.
  - A scoped "sparkAnalytics/Test/scalafmtOnly" of the same file ran afterwards in the same command, and the gate's format check passed.
- Log 15 (15-repair-gate.log), the order's gate verbatim: "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.ResolutionAcceptanceSpec scholarchain.spark.collab.ResolutionMappingSourceSpec scholarchain.spark.collab.MappingContentSpec scholarchain.spark.collab.CollabGraphJobSpec scholarchain.spark.collab.RealInputGateSpec scholarchain.spark.adversarial.g1.TeG1ResolutionMappingSpec scholarchain.adversarial.spark.collab.Te1MappingContentSpec" "sparkAnalytics/scalafmtCheckAll". EXIT 0.
- Not run: the full sparkAnalytics/test, sbt check, the cohort probe, any graph build on real input, the fixture-rule authorization, network or AWS, and any git stage, commit or push.

## TEST RESULTS (log 15)

The run took 8 min 34 s.

| Measure | Result |
|---|---|
| Suites | 7 completed, 0 aborted |
| Tests | 95 succeeded, 0 failed, 2 canceled, 0 ignored, 0 pending |
| Final line | "All tests passed." |

| Suite | Result |
|---|---|
| ResolutionAcceptanceSpec | 16/16 |
| ResolutionMappingSourceSpec | 25/25 (16 before plus 9 new) |
| MappingContentSpec | 14/14 |
| CollabGraphJobSpec | 5/5 |
| RealInputGateSpec | 4/4 |
| TeG1ResolutionMappingSpec | 18/18 |
| Te1MappingContentSpec | 13 passed, 2 canceled |

The 2 canceled tests are (7a) and (7b). They fail an `assume` because local runs are absent. This is the same pre-existing environment assumption recorded in record 10. They are test-engineer's tests and were not touched.

Compile warnings: 3, all pre-existing and in unchanged code. MappingContentSpec:593 has a non-exhaustive match. ResolutionStub in MappingContentSpec and in RealInputGateSpec has an outer-reference type test.

## VALIDATION RESULTS

- scalafmtCheckAll: success. sbt-scalafmt's incremental check reported "Checking 2" and "Checking 3" sources in modules/spark.
- F-17 holds: ResolutionAcceptanceSpec 16/16. The full accepted hex still appears in ResolutionAcceptance.scala and ResolutionAcceptance$Production$.class only.
- G4 refusal and exit codes are unchanged: the CLI tests give exit 3 FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED and exit 3 MAPPING_LABEL_INVALID, and the existing `--snapshot` test gives exit 2.
- Output schemas: unchanged. No output table, manifest field or contract changed.
- Invariants: no graph invariant code changed.

## ASSUMPTIONS

- `ExceptionInInitializerError` cannot be reproduced by flipping `ResolutionAcceptance.Production`, which is a constant. The empty case is therefore tested through the pure functions `leastAccepted`, `renderAccepted` and `labelProblemUnder` that the object initializer and `labelProblem` call.
- A success-path `CollabGraph.build` with a `ResolutionMappingSource` needs the fixture-rule authorization, which the order forbids here. The success path of the release is therefore tested at `releasingMapping` (a Right result), and the CLI path is tested end to end on two build refusals.

## RISKS

- An `out` written through a symlinked alias of the worktree is resolved through real paths. A dangling final link and links leaving g1 are refused, but a race between the check and the write, where a link is created afterwards, is not prevented. The probe is test-only.
- `ProductionPolicySha256` keeps its String type because tests/** use it as a String. With an empty set it holds a non-hash marker, which every RESOLUTION check refuses (fail closed).
- Findings 5 and 6 (optional label check, manifest revision, D-1) remain open, as the order puts them out of scope.

MANUAL ACTION REQUIRED: none from spark-engineer. The orchestrator runs the single sbt check. Code review of this repair delta follows.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator's sbt check, a code-reviewer pass over the SP-G1-2 delta, then human acceptance.
