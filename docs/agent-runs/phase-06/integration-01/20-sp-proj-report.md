# SP-PROJ-1 report (spark-engineer), phase-06 integration-01

```text
STATUS: BLOCKED-ON (implementation, feature tests and cohort probe complete; the focused gate is
        358 passed / 1 failed / 3 canceled, and the one failure is test-engineer's TeG1 G1-17
        line 845, which asserts the pre-projection outcome that this order replaces)
OWNER: spark-engineer
WORK ORDER: SP-PROJ-1 (orchestrator record 19; owner order record 17 sections 2-5; checkpoint record 18)
SCALA BOUNDARY: sbt project sparkAnalytics, Scala 2.12, core212 only. checkScalaBoundary clean
  (9 projects, 27 classpaths) in logs 05, 07 and 10. Only modules/spark/** was edited.
FILES CREATED:
  modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingProjection.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingProjectionSpec.scala
  modules/spark/target/phase06-int/g1-proj/{sp-proj-report.md, probe-b2.txt, probe-4e.txt, logs/*, spark-local/}
FILES MODIFIED (all modules/spark/**):
  modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala, CollabGraphJob.scala, CollabModel.scala,
  CollabOutputs.scala, MappingContent.scala, MentionMapping.scala;
  modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala, ResolutionMappingCohortProbe.scala
COMMANDS RUN: section 8
TEST RESULTS: section 7
VALIDATION RESULTS: sections 6 and 9 (cohort probe; inputs byte-identical before and after)
ASSUMPTIONS: section 10
RISKS: section 11
MANUAL ACTION REQUIRED: orchestrator: route the G1-17 update to test-engineer, then run the final sbt check
  once the delta is frozen (not run here, by order).
BLOCKED-ON OWNER: test-engineer (TeG1ResolutionMappingSpec G1-17, first assertion)
BLOCKED-ON EVIDENCE: logs/05-gate.log line 762-763: "G1-17 ... *** FAILED *** Expected
  "[FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZ]ED", but got "[MAPPING_PROJECTION_REFUS]ED"
  (TeG1ResolutionMappingSpec.scala:845)"
NEXT GATE: test-engineer G1-17 update and independent projection tests; code-reviewer review of this
  delta; orchestrator sbt check; owner acceptance.
```

## 1. Changed paths and SHA-256 (final bytes)

| Path (modules/spark/...) | Base | SHA-256 |
|---|---|---|
| src/main/scala/scholarchain/spark/collab/ResolutionMappingProjection.scala | new | `d30b97e7c30eeb869b7d538cf38e3350fbdc2d0d9669430b5eaa9325fb4de1bc` |
| src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala | record 13 | `061b79ee7e538d58412116053e0eecca859f4b6d741861620728994efa51fb4a` |
| src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala | record 13 | `93d0848f543834bf5999f3795af18f8cb7f39534b222cd363a1982191e32a57b` |
| src/main/scala/scholarchain/spark/collab/CollabModel.scala | record 13 | `4c272bc3b461f86912f5fe6dc8fc34050ac8b077ed8cf0009f72ad84ba748366` |
| src/main/scala/scholarchain/spark/collab/CollabOutputs.scala | HEAD 4519e21 | `05f90981f61eca47b9b496ea8ae2735b6b0748c588f5256dc1f2f83f00dd990c` |
| src/main/scala/scholarchain/spark/collab/MappingContent.scala | record 13 | `cbe938040e22a104bad33754f2f7c97dc5a25ce44d6d693e53aa874515851335` |
| src/main/scala/scholarchain/spark/collab/MentionMapping.scala | record 13 | `5fab9b1708fd07c52b9c8dab4dd0be2a6c35d032fe076846a3dac20d4df12aa1` |
| src/test/scala/scholarchain/spark/collab/ResolutionMappingProjectionSpec.scala | new | `778887119b4fc4506f3c48c69f0de898daeec905ece7371b367712fc44660b8b` |
| src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala | record 13 | `b81d7e8eb91414ac34a55c53b09c9b0ccdb31aedcc764c363e7fe367f108f219` |
| src/test/scala/scholarchain/spark/collab/ResolutionMappingCohortProbe.scala | record 13 | `7ad3befee849b74a82d1fd91e285d125347e10a98bd72aba014d67acc38179df` |

- Record 13 preserved: `13-g1-final-files.sha256` (`2b54a193…63d3`), `13-g1-final.diff` (`fc6e00e5…6f37`) and `17-predecessor-r13-sources.tar` (`df51f26e…7e58`) are byte-unchanged. `sha256sum -c` against record 13 now gives 6 OK (ResolutionRunFixture, CollabGraphJobSpec, MappingContentSpec, RealInputGateSpec, and both test-engineer files) and 7 FAILED, exactly the 7 record-13 paths changed above.
- Not touched: modules/core/**, build files, tests/**, modules/hadoop/**, records, shared contracts.

## 2. The exact projection rule (`dblp-source-projection-v0`, Spark-local DRAFT)

Order, as the owner order fixes it:

- **A. Verification first.** `ResolutionMappingSource.project(spark, source, input)` takes a `ResolutionMappingSource`, which exists only over a `ResolutionReader.ValidatedResolution` (all six artifacts, every listed file read, size and SHA-256 checked, decoded, (a) to (g)). Nothing is filtered before the reader returns Right.
- **B. Source per row, from the schema.** The row's `authorship-v1` `provenance.sources: Vector[SourceRef]`, with `SourceRef.sourceType` (the closed `SourceType` wire enum) and `SourceRef.snapshot`. No ID prefix is read.
  - Policy basis, confirmed: `researcher-resolution-v1` §7.6 "Output provenance" and A.10 say that an authorship line's `sources` is "exactly the one `provenance.sources` entry of the mention's line (X-7 guarantees exactly one, of the mention's run of origin)". X-7 says that entry's `sourceType` is the run of origin: `DBLP` for J01 (DBLP_EXTRACT) and `OPENALEX` for J02 (SOURCE_NORMALIZE, "opened as an OpenAlex J02 run").
- **Scope from the completion's upstreams.** The completion must name exactly one `DBLP_EXTRACT` upstream (paired with `DBLP`) and exactly one `SOURCE_NORMALIZE` upstream (paired with `OPENALEX`). Otherwise the refusal is MAPPING_UPSTREAM_INVALID. The source's DBLP_EXTRACT binding must equal the J09 manifest's `run.upstream`, or the refusal is MAPPING_NOT_BOUND.
- **Per-row class, in this precedence:**
  1. The number of `sources` entries is not 1: **SOURCE_REF_COUNT_INVALID**.
  2. One `DBLP` entry whose snapshot equals the DBLP_EXTRACT snapshot: **in scope**. Any other snapshot: **DBLP_SNAPSHOT_NOT_BOUND**.
  3. One `OPENALEX` entry whose snapshot equals the SOURCE_NORMALIZE snapshot: a declared non-DBLP row. Another snapshot: **NON_DBLP_SNAPSHOT_UNDECLARED**.
  4. One entry of any other type: **SOURCE_TYPE_UNDECLARED**.
  5. A declared non-DBLP row whose mentionId or workId is in the J09 export: **NON_DBLP_ROW_IN_EXPORT**. This is my addition: it makes an exclusion strictly "outside the export". Otherwise the row is **EXCLUDED**, counted by source type.
  6. An in-scope row whose mentionId has more than one in-scope row: **DUPLICATE_DBLP_MAPPING**, counting every such row.
  7. An in-scope row whose mentionId is not a J09 mention: **UNEXPECTED_DBLP_MENTION**.
  8. An in-scope row whose mentionId is a J09 mention under another workId: **DBLP_WORK_MISMATCH** (the "ambiguous" case).
  9. Any other in-scope row: **MATCHED**.
- **Export side.** A J09 mention with no in-scope DBLP row is **MISSING_DBLP_MAPPING**, counted in export mentions, not rows.
- **Decision.** Any non-zero error category, or a failed reconciliation, gives `MAPPING_PROJECTION_REFUSED`.
  - The refusal is typed: `Refusal.projection = Some(Diagnostics)`.
  - Its detail lists all nine categories with their counts, then the totals.
  - No mapping is returned, and error rows are never counted as exclusions.
- **On success.** A new `ResolutionMappingSource` shares the validated run.
  - Its rows are the in-scope DBLP rows, which are exactly the matched rows when there is no error.
  - mentionId, workId and researcherId are kept exactly as J11 wrote them. A null resolution becomes UNCOVERED, and other statuses are unchanged. Nothing is recomputed.
  - Its provenance carries the diagnostics.
- **Production wiring.**
  - `ProductionResolver` now calls `ResolutionMappingSource.openProjected`, which is `open` bound to the export followed by `project`. On a refusal it releases the reader's cache.
  - `ResolutionMappingSource.open` is still unfiltered, so TeG1 G1-16 still holds: an unprojected source with an OpenAlex row is refused MAPPING_ROW_MISMATCH by the build.
- **Graph side unchanged.** `CollabGraph.scala` is not in the delta. Binding, label, content, MAPPING_ROW_INVALID, MAPPING_CONFLICT, MAPPING_ROW_MISMATCH, MAPPING_COVERAGE_MISMATCH and G4 apply to the projected mapping as before. Tests show G4, MAPPING_ROW_MISMATCH and MAPPING_COVERAGE_MISMATCH still firing on projected mappings.
- **Distribution.**
  - Classification is a narrow map over the reader's persisted records. Joins are shuffles.
  - For the projection's own jobs only, the session's two broadcast thresholds are set to -1 and the runtime bloom filter is off. The caller's explicit values are restored afterwards, and this is tested.
  - The only driver action is `count()`, in job group `scholarchain.collab-mapping-projection`. A listener test checks this: no collecting call site and no BroadcastExchange.
- New CollabRefusal codes: `MAPPING_PROJECTION_REFUSED` and `MAPPING_PROJECTION_INVALID` (the latter is the manifest-v2 publishing rule).

## 3. Diagnostic representation

`ResolutionMappingProjection.Diagnostics` holds driver-side counts only and is deterministic (tested by comparing two projections).

- **Fields:**
  - `ruleVersion`
  - `scope`: the DeclaredSource of DBLP_EXTRACT and the declared non-DBLP sources, each with role, type, runId and snapshot
  - `exportRunId`, `exportManifestSha256`
  - `totalRows`, `excludedBySourceType` (one entry per declared non-DBLP type), `inScopeDblpRows`, `matchedRows`
  - `exportMentions`, `exportMentionsWithInScopeRows`
  - `projectedByStatus`: ACCEPTED, CONFLICT, REJECTED, UNCOVERED and UNRESOLVED, always all five
  - `errors`: all nine categories, always present, in fixed order
- **Reconciliation.** Every check must hold:
  1. totalRows = excludedRows + inScopeDblpRows + sourceErrorRows
  2. inScopeDblpRows = matchedRows + coverageErrorRows
  3. exportMentions = MISSING_DBLP_MAPPING + exportMentionsWithInScopeRows
  4. matchedRows <= exportMentionsWithInScopeRows
  5. sum(projectedByStatus) = matchedRows
  6. With no error: matchedRows = exportMentions = inScopeDblpRows
- `render` gives fixed-order lines, as in the probe reports. `refusalDetail` is the refusal text.

## 4. Manifest decision and compatibility

- **Decision: yes, record it.** A graph built from a projected mapping consumes a strict subset of the J11 run (B2: 314 of 20475 rows). The v1 manifest records only the J11 runId, the policy and the binding. Without the rule and its counts, a consumer of the graph could not tell that rows were excluded or that coverage was exact.
- **New local DRAFT revision: `collab-graph-run-manifest-v2`** = v1 plus `inputs.mapping.projection`, holding:
  - `rule`, `ruleStatus` ("DRAFT Spark-local rule (SP-PROJ-1, owner order record 17 section 2); not a shared contract") and `ruleText`
  - `dblpSource {role, sourceType, runId, snapshot}` and `excludedSources [...]`
  - `counts {totalRows, excludedRows, inScopeDblpRows, matchedRows, exportMentions, exportMentionsWithInScopeRows, errorRows}`
  - `excludedBySourceType {}`, `projectedByStatus {}` and `errors {}` (all nine)
  - `reconciliation [{check, passed}]`
  - `contractStatus` names the revision as a DRAFT.
- **Writer.** It publishes v2 exactly when the mapping carries a projection, that is, a projected `ResolutionMappingSource`. Every other run publishes v1, unchanged: `revisionOf` and the mapping block only gain a trailing field when a projection is present. A test shows that a fixture run still writes v1 with no `projection` key.
  - New write-time rule: a projection only on a RESOLUTION/RESOLUTION_RUN mapping, with no errors, reconciled, and with dblpSource equal to the binding. Otherwise `MAPPING_PROJECTION_INVALID`, and nothing is written (tested with a FIXTURE mapping that claims a projection).
- **`readVerified`:**
  - v0: original rules, unchanged.
  - v1: v1 rules, unchanged.
  - v2: v1 rules plus `ResolutionMappingProjection.manifestProblem`:
    - the block is present and the mapping is RESOLUTION/RESOLUTION_RUN
    - the rule id is known and dblpSource equals the binding
    - every count is a non-negative integer
    - errors are exactly the nine categories, all 0, and errorRows is 0
    - projectedByStatus is exactly the five statuses
    - the sums hold, and total = excluded + inScope
    - inScope = matched = exportMentions = exportMentionsWithInScopeRows
    - the run's own `counts["mapping.rows"]` equals matchedRows
    - every reconciliation entry passed
  - Any failure is `VERIFY_MANIFEST_MALFORMED`. Tested: block removed, unknown rule, a non-zero error, matchedRows changed, mapping.rows changed, a failed reconciliation, and dblpSource changed. An untouched copy verifies.
- **`inspectMappingContent`:** reads v2 as v1, giving NOT_APPLICABLE(RESOLUTION_RUN) (tested).
- **Not claimed:** no shared-contract or cross-phase acceptance (G5 open). No real graph was built.

## 5. What the order's test list maps to (ResolutionMappingProjectionSpec, 13 tests, SYNTHETIC only)

| Owner requirement (record 17 §4) | Test |
|---|---|
| Valid mixed-source input; verification precedes projection | "valid mixed-source run…": all 18 records (16 DBLP, 2 OpenAlex) are read by the reader, equal to the completion's AUTHORSHIPS `records`, before the projection. The result is 16 matched rows equal to an independent table, with OPENALEX=2 excluded and every error 0 |
| Invalid out-of-scope input: reader refusal preserved | "an invalid out-of-scope (OpenAlex) record…": an undecodable OpenAlex line gives MAPPING_SOURCE_REFUSED / RECORD_DECODE_FAILED, both through `openProjected` and through the resolver. A changed OpenAlex-only file gives WRONG_SIZE/WRONG_HASH |
| Correct binding and exact coverage | "correct binding and exact coverage…" (production path and resolver; G4 still refuses) |
| Wrong extraction run and snapshot | "wrong extraction run or snapshot…": MAPPING_NOT_BOUND in the adapter and in `project`. DBLP rows citing another snapshot give DBLP_SNAPSHOT_NOT_BOUND=16 and MISSING=16 |
| DBLP rows absent from the export; missing mappings | "DBLP rows absent…": UNEXPECTED=2 (w7), and separately MISSING=2. The detail lists all nine categories |
| Null to UNCOVERED | "null resolution stays UNCOVERED…": w3/D is UNCOVERED, and the OpenAlex null row is not counted |
| Canonical IDs and statuses unchanged | same test: projected rows equal the J11 records field by field |
| Diagnostics separate exclusions from errors | "every error category is counted…": one run hits all nine categories (2/1/1/1/1/2/2/1/3). Exclusions are OPENALEX=2 only, total=22, reconciliation passes, nothing is returned, and the cache is released |
| (extra) pure rule; graph-side checks unchanged; count-only jobs and settings restored; manifest v2 accept and refuse; misplaced projection refused; CLI refusals before the projection unchanged (the G1-17 remainder) | the other six tests |

- **Mutation check (log 08).** Four mutations, each detected:
  - NON_DBLP_SNAPSHOT_UNDECLARED counted as an exclusion: 2 tests failed.
  - The unexpected-mention check removed: 2 failed.
  - Projected rows left unfiltered: 5 failed.
  - Errors ignored in `project`: 4 failed.
  - Both sources were restored byte-identical (SHA-256 before = after).
- **Existing tests I changed (ResolutionMappingSourceSpec), because the behavior intentionally changed:**
  - "CLI over the S2 export …": the KG-row run bound to S2 now gives MAPPING_PROJECTION_REFUSED (DBLP_SNAPSHOT_NOT_BOUND=16, MISSING_DBLP_MAPPING=25), with exit 3 and nothing written. A new S2-covering run (25 DBLP rows, UNCOVERED) reaches G4 (exit 3).
  - "CLI: … cache is released after a build refusal (G4)": uses the S2-covering run.
  - New test: a projection refusal returns no mapping and leaves no persisted reader RDD on the mapping side.
  - Probe-guard tests: the root is now `ProbeTail` = `modules/spark/target/phase06-int/g1-proj`, and `g1/` is refused. There is a new test for sbt's forked-runMain anchor (section 9).
  - New helpers: `s2CoveringRun` and `s2Record`.
- **CR-G1-2 NIT 1 (spark-engineer)** is fixed, documentation only: the `releasingMapping` comment no longer says the rows are read once. NIT 2 (test-engineer's TeG1 header) stays open. CR-6 F1–F7 are untouched and stay open.

## 6. Cohort probe results (real artifacts, read and validate only; kept separate from the fixture tests)

`ResolutionMappingCohortProbe` (test classpath):
- It applies `ResolutionMappingSource.project` onto the J09 input exactly as `ProductionResolver` does.
- It never calls `CollabGraph.build`, never invokes the graph CLI, and never passes the authorization.
- It writes only `probe-b2.txt` (`96cd10e2…2469`) and `probe-4e.txt` (`bd746e9b…f696`) under g1-proj.

| Item | B2 | 4e |
|---|---|---|
| J11 run (opened with its own identity) | run-5a72800000000000000000000000b2c0 / 2026-10-03__openalex-venue-year-2026-11-11; completion `b59349f3…9640` | run-5a728000000000000000000000004ec0 / 2026-10-03__api-pilot-2026-11-02; completion `3a1c6fee…0601` |
| Reader / adapter | RIGHT (production reader, `ResolutionAcceptance.Production`, policy `d537eacd…fe53`) | RIGHT |
| Extraction binding (DBLP_EXTRACT) | run-5ab20000000000000000000000000d01 / 2026-10-03 (dblp-slice-v2); MATCH with the J09 upstream | run-4e000000000000000000000000000d01 / 2026-10-03 (dblp-slice-v1); MATCH |
| Declared non-DBLP source (SOURCE_NORMALIZE) | OPENALEX run-5ab20000000000000000000000000d02 / openalex-venue-year-2026-11-11 | OPENALEX run-4e000000000000000000000000000d02 / api-pilot-2026-11-02 |
| Reused J09 export | run-6e09000000000000000000000000b201; manifest `7878b4e7…2534` EQUAL; works/authorships/pairs 100/314/666 EQUAL to the manifest | run-6e090000000000000000000000004e01; `1153418f…9256` EQUAL; 10/25/38 EQUAL |
| Total input mapping rows | 20475 | 44 |
| Excluded by source | OPENALEX 20161 | OPENALEX 19 |
| In-scope DBLP rows | 314 | 25 |
| Matched to the export | 314 (export mentions 314; with in-scope rows 314) | 25 (25; 25) |
| UNCOVERED in the projected set | 100 | 6 |
| Other projected statuses | ACCEPTED 115 (115 with researcherId), CONFLICT 6, REJECTED 16, UNRESOLVED 77 | ACCEPTED 12 (12 with researcherId), CONFLICT 0, REJECTED 0, UNRESOLVED 7 |
| Error categories | all 9 = 0 | all 9 = 0 |
| Reconciliation | 20475 = 20161 + 314 + 0; 314 = 314 + 0; 314 = 0 + 314; statuses sum 314; all 6 PASS | 44 = 19 + 25 + 0; 25 = 25 + 0; 25 = 0 + 25; statuses sum 25; all 6 PASS |
| Result | PROJECTED; a graph manifest would be v2 | PROJECTED; v2 |

- **Independent cross-checks in the same report:**
  - The projected rows counted again by status equal the diagnostics.
  - The unprojected typed source split, computed without the rule, gives these results. B2: DBLP 2026-10-03, 314 rows, all inside J09; OPENALEX 20161 rows, all outside. 4e: DBLP 25 inside; OPENALEX 19 outside.
  - In both cohorts, 0 rows name a J09 mentionId under another workId, and 0 J09 mentions lack a row.
- These are counts of validated input, not graph output, R4 or per-edge evidence. The predecessor numbers were not used as targets; the run arrived at them independently.
- **Inputs unchanged.** Tree SHA-256 values of both J11 run directories (30 and 26 files) and both J09 run trees (428 and 76 files), plus both J09 manifests and both J11 completions, are identical before and after (logs 06 and 12 are byte-identical, `73f7543a…12e8`). Nothing new was written under the earlier `g1/`.

## 7. Test results

| Run | Scope | Result |
|---|---|---|
| log 05, the order's gate verbatim | checkScalaBoundary; Test/compile; testOnly `scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.*`; scalafmtCheckAll | **EXIT 1.** Boundary clean. 24 suites, 359 tests: **358 succeeded, 1 failed, 3 canceled**. The failure is TeG1 G1-17 (:845). Canceled: Te1MappingContentSpec (7a) and (7b), and Te1ReaderContractSpec "contract: Run A…/Run B…" (pre-existing assume: local runs absent). scalafmtCheckAll was **not reached** (sbt stops after the failed testOnly). Took 79 min. ResolutionMappingProjectionSpec 12/12, ResolutionMappingSourceSpec 26/26, TeG1 17/18, all other suites pass |
| log 07, after the gate | checkScalaBoundary; Test/compile; testOnly ResolutionMappingProjectionSpec + ResolutionMappingSourceSpec; scalafmtCheckAll | **EXIT 0**: 39/39 (13 + 26), boundary clean, format clean |
| log 10, after the probe-anchor fix | scalafmtOnly (2 own files); checkScalaBoundary; Test/compile; testOnly ResolutionMappingSourceSpec; scalafmtCheckAll | **EXIT 0**: 27/27, boundary clean, format clean |
| log 08 | mutation check | 4/4 mutations detected; restored byte-identical |

- **Evidence ordering, stated plainly:**
  - Main sources are byte-identical to the bytes the log-05 gate ran.
  - Three test-classpath files changed after log 05:
    - ResolutionMappingProjectionSpec gained the "CLI over S2 … unchanged" test (final bytes run in log 07).
    - ResolutionMappingSourceSpec gained the bg-jobs guard test (final bytes run in log 10).
    - ResolutionMappingCohortProbe got the anchor fix (compiled and format-checked in log 10, and used by the log-11 probe).
  - The other suites of the gate were not re-run on the final bytes. The orchestrator's sbt check covers that.
- Compile warnings: 3, all pre-existing (MappingContentSpec:593 and the ResolutionStub outer-reference warnings).

## 8. Commands and exit codes

All commands ran from `/home/namkhanh/ScholarChain-phase06-integration` as `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 …`, one sbt at a time. Logs are in `modules/spark/target/phase06-int/g1-proj/logs/`.

| Log | Command (sbt arguments) | Exit |
|---|---|---|
| 01 | `"sparkAnalytics/compile"` | 0 |
| 02 | `"sparkAnalytics/Compile/scalafmtOnly <7 own main files>" "sparkAnalytics/Test/scalafmtOnly <3 own test files>" "sparkAnalytics/Test/compile"` | 0 |
| 03 | `"sparkAnalytics/testOnly …ResolutionMappingProjectionSpec …ResolutionMappingSourceSpec"` | 1: 37/38. My cache assertion was too broad, because the J09 export reader's pre-existing cache on the CLI path was counted. The test was narrowed to the mapping side |
| 04 | `"sparkAnalytics/Test/scalafmtOnly <ResolutionMappingSourceSpec>"` | 0 |
| 05 | `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.*" "sparkAnalytics/scalafmtCheckAll"` | **1** (G1-17), see section 7 |
| 06 / 12 | read-only `find … sha256sum` fingerprints of the inputs | identical |
| 07 | `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly …ProjectionSpec …SourceSpec" "sparkAnalytics/scalafmtCheckAll"` | 0 |
| 08 | mutation script: 4 × `"sparkAnalytics/testOnly …ResolutionMappingProjectionSpec"` on mutated sources, restored after each | each 1 (expected); restored |
| 09 | `"sparkAnalytics/Test/compile" "sparkAnalytics/Test/runMain …CohortProbe --cohort b2 …"` | **1**: the probe refused in `outputTargetOf` before any read. sbt's forked runMain loads the tests jar from `<repo>/target/bg-jobs/…`, which the SP-G1-2 anchor did not recognize. Nothing was read or written |
| 10 | `"sparkAnalytics/Test/scalafmtOnly <probe, SourceSpec>" checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly …ResolutionMappingSourceSpec" "sparkAnalytics/scalafmtCheckAll"` | 0 |
| 11 | `"sparkAnalytics/Test/runMain …CohortProbe --cohort b2 …" "sparkAnalytics/Test/runMain …CohortProbe --cohort 4e …"` (the full arguments are the first line of the log) | **0** |

Not run, by order: sbt check, the full sparkAnalytics/test, any graph build or graph CLI on real input, the authorization on real input, git staging or commits, network, and AWS.

## 9. Probe guard change (disclosed)

- `ResolutionMappingCohortProbe.repositoryRootOf` now also accepts `<repo>/target/bg-jobs/…` (sbt's forked runMain copy), and only when `<repo>/modules/spark/src/main/scala/scholarchain/spark/ResolutionReader.scala` exists.
- The first form, `<repo>/modules/spark/target`, is unchanged.
- The output root is `g1-proj`, and `out` must be strictly under it after link resolution, as before.
- New test: a look-alike's bg-jobs anchors to that look-alike only. A bare bg-jobs tree, or a bg-jobs directory not directly under `target`, is never the anchor. A path outside any module tree throws.
- The SP-G1-2 guard had never been exercised by a real `runMain` (record 12: "the probe was NOT re-run").

## 10. Assumptions

- SOURCE_NORMALIZE is the OpenAlex J02 run, so its pairing with OPENALEX is fixed by policy §7.6 "Upstream re-open" and X-7. No other non-DBLP role or source type is excludable.
- `SourceRef` carries a snapshot but no run. So per row, the binding is the snapshot equality. The run binding is the adapter's DBLP_EXTRACT check against the J09 manifest, which is unchanged.
- J09 mention identity is the distinct non-null (mentionId, workId) of `CollabInput.mentions`. A non-DBLP row collides with the export if its mentionId or workId appears among the J09 works or mentions.
- The manifest v2 revision is chosen per run (v2 only with a projection), so every existing v1 producer and test stays byte-compatible.

## 11. Risks and open questions

1. **test-engineer (blocking for a green gate):** TeG1 G1-17's first assertion (:845) expects G4 for a run whose DBLP rows do not cover S2. Under this order the intended result is MAPPING_PROJECTION_REFUSED (exit 3, nothing written).
   - The remaining G1-17 assertions are not reached in TeG1. My test "CLI over S2: reader, binding and usage refusals come before the projection, unchanged" checks the same remainder and passes.
   - TeG1 G1-12, G1-14 and G1-16 pass unchanged.
2. **entity-resolution-engineer consult:** confirm the discriminator reading (§7.6, A.10, X-7) and the SOURCE_NORMALIZE to OPENALEX pairing, and whether NON_DBLP_ROW_IN_EXPORT belongs in the rule. The rule is a Spark-local DRAFT (G5 open).
3. **Observation, reader behavior (not changed here):** the Scala 2.12 `ResolutionReader` accepted a run with two AUTHORSHIPS lines for one mentionId; my every-error fixture passed the reader. Policy §7.6 states mentionId is "unique within the run". The projection refuses that for DBLP rows (DUPLICATE_DBLP_MAPPING), but duplicate non-DBLP rows are excluded without a uniqueness check. Whether the reader should enforce the key is a separate decision.
4. **Manifest limits:**
   - The manifest is unsigned.
   - From code reading, not tested: a v2 manifest relabelled as v1 is read under v1 rules, which ignore the block.
   - From code reading, a pre-existing behavior: `readVerified` applies no revision rule to an unknown schemaVersion string, while `inspectMappingContent` refuses one.
   - The completion bytes are still not recorded in the manifest (record 05, item (i)).
5. **Projected rows** recompute only the source class, not the export joins. This is sound because a projection is returned only with zero errors over the reader-pinned records, and `CollabGraph.build` re-checks the row mismatch and coverage.
6. **Still open, outside this order:** G4, G3, R4, graph production, per-edge evidence, CR-G1-2 NIT 2, CR-6 F1–F7, and the stale record-22 `--snapshot` flag.


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `src/main/.../collab/ResolutionMappingSource.scala` -> `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala`
- `src/test/.../collab/ResolutionMappingSourceSpec.scala` -> `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala`
