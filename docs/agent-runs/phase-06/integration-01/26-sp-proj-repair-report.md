# SP-PROJ-2 report (spark-engineer, orchestrator record 25)

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: SP-PROJ-2, docs/agent-runs/phase-06/integration-01/25-sp-proj-repair-order.txt (owner authorization record 17). Inputs read: records 23 (CR-PROJ-1) and 24 (TE-PROJ-1).

SCALA BOUNDARY: sbt project `sparkAnalytics`, Scala 2.12, `core212` only. No `core` or Scala 3 artifact. Only `modules/spark/**` was edited. `checkScalaBoundary` reported "9 projects, 27 classpaths, clean" in logs 15 and 20.

FILES CREATED:
- modules/spark/target/phase06-int/g1-proj/sp-proj-repair-report.md (this report)
- modules/spark/target/phase06-int/g1-proj/probe-b2-sp-proj-2.txt, sha256 96cd10e28696c2542d6287ac18ce188610d50c7c0bba90dbf620cbd2c9682469
- modules/spark/target/phase06-int/g1-proj/probe-4e-sp-proj-2.txt, sha256 bd746e9bf0c2cecb42b3c76a648d98971ab9ebba253d6e56a2855ad342ff1696
- Logs under modules/spark/target/phase06-int/g1-proj/logs/: 13-pins-before.txt, 14-fmt-compile.log, 15-fmt-compile.log, 16-iter-proj-specs.log, 17-inputs-before.txt, 18-mutation-attempt1-compile-error.log, 19-mutation.log, 20-gate.log, 20-gate.log.start, 21-probe.log, 22-inputs-after.txt
- probe-b2.txt and probe-4e.txt were not overwritten.

FILES MODIFIED (all under modules/spark/**, all were pinned in record 20):

| File | Record 20 sha256 | Now sha256 | Lines |
|---|---|---|---|
| src/main/scala/scholarchain/spark/collab/ResolutionMappingProjection.scala | d30b97e7…de1bc | 311be91081ce72700a02b11c49583ced91a6f07a70b9d9ac727c39a1afe8adce | 593 -> 689 |
| src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala | 061b79ee…51fb4a | 1c2040731329a397cea207e3ff1302f0b5710911f6b58eafa9de30026e252a7e | 305 -> 319 |
| src/main/scala/scholarchain/spark/collab/CollabOutputs.scala | 05f90981…990c | 19dd64c81395d1fb85fecf31704ab6c7b7b5ec1cb7a12c329b42788a00802b57 | 1119 -> 1163 |
| src/test/scala/scholarchain/spark/collab/ResolutionMappingProjectionSpec.scala | 77888711…660b8b | 3a9d17d0014119218e29d9d6fa1616a2b8744b83c28bc43986b673c4e967d397 | 902 -> 1222 |

The other 11 record-20 pins are unchanged, except TeG1ResolutionMappingSpec.scala, which test-engineer changed under record 24 (now 2361a781…25be). TeProjResolutionMappingProjectionSpec.scala is unchanged at 4204dd51…9ef5, so P-19 and P-20 are the unaltered acceptance criteria. `git status --porcelain` lists the same paths as at session start. Nothing is staged or committed.

## 1. Repairs

**R1 (TE P-19).** `ResolutionMappingProjection.manifestProblem` now refuses a v2 block whose exclusions contradict its declared sources (VERIFY_MANIFEST_MALFORMED):
- `excludedSources` must be an array of objects, each with a string `sourceType`.
- No source type may appear twice. This is my reading of "exactly"; the writer never emits duplicates.
- The keys of `excludedBySourceType` must be exactly those source types. Its counts must still be non-negative integers summing to `excludedRows`, as before.
- `excludedRows > 0` requires a non-empty `excludedSources`.

**R2 (TE P-20, CR-PROJ-1 finding 1, narrow part).** `CollabOutputs.revisionMappingProblem` refuses an `inputs.mapping.projection` key (any value, null included) under any `schemaVersion` other than `collab-graph-run-manifest-v2`. That covers v0, v1, an unknown string, a non-string value, and an absent `schemaVersion`. The refusal is VERIFY_MANIFEST_MALFORMED. No revision allow-list was added.
- **Still accepted, unchanged:** a manifest without that key whose `schemaVersion` is:
  - v0, under its original rules;
  - v1, under the v1 rules;
  - an unknown string, a non-string value, or absent, with no revision rule at all. This is CR-6 F3, still open, and it needs its own order.
- A v2 manifest still needs its block.
- `inspectMappingContent` is unchanged. It reads only the content binding and does not apply the projection rules, as before.

**R3 (CR-PROJ-1 finding 2).**
- **Recording:** the v2 block has a new `export` object, `{exportRunId, manifestSha256}`. Each value is the projection input's provenance value or null; FLAT_SYNTHETIC input has neither.
- **Write side:** `publishingProblem(p, input, mappingRows)` now refuses MAPPING_PROJECTION_INVALID, before anything is created, when:
  - the projection's export identity differs from `result.input`'s `exportRunId` or `manifestSha256`;
  - `matchedRows` differs from the run's `mapping.rows` count;
  - `mapping.rows` is not recorded.
- **Read side:** `manifestProblem` requires `export.exportRunId` and `export.manifestSha256` to be present, each a string or null, and equal to the manifest's own `inputs.exportRunId` and `inputs.manifestSha256`, which must also be present as a string or null. Otherwise VERIFY_MANIFEST_MALFORMED.
- The existing `counts.mapping.rows == matchedRows` read check is unchanged.
- Signature change: `publishingProblem(p: MappingProvenance)` became `publishingProblem(p, input: InputProvenance, mappingRows: Option[Long])`. The only callers are `CollabOutputs.write` and my spec. No test under `tests/**` calls it.

**R4 (CR-PROJ-1 finding 3).** `openProjected` wraps `project` in a new `private[collab] releasingOnThrow`. If projection throws, the reader cache is released and the same throwable is rethrown. A throwable raised by the release itself is attached to it with `addSuppressed` and never replaces it. A Left result is still released, as before.

**Unchanged:** projection semantics, all 9 error categories, refusal and exit codes, graph-side checks (CollabGraph.scala is untouched: binding, MAPPING_ROW_MISMATCH, coverage), G4, and v1 output.

## 2. Output schema: change to the DRAFT v2 revision

`collab-graph-run-manifest-v2` is a Spark-local DRAFT. It has not been published or accepted, and its field set changed in this order. `inputs.mapping.projection` now holds:
- `rule`, `ruleStatus`, `ruleText`;
- `export` (new): `exportRunId` and `manifestSha256`, each a string or null;
- `dblpSource`, `excludedSources[]` (`role`, `sourceType`, `runId`, `snapshot`);
- `counts` (the 7 keys), `excludedBySourceType`, `projectedByStatus` (5 statuses), `errors` (9 categories), `reconciliation[]` (`check`, `passed`).

v1 and v0 output are unchanged. A v2 manifest written before this change has no `export` block and is now refused by `readVerified`.

**Where v2 manifests exist.** A scan of /home/namkhanh/ScholarChain-phase06-integration, /home/namkhanh/ScholarChain and /tmp found 266 files named `collab-graph-run-manifest.json` labelled v2, all in test temp dirs:
- 159 under modules/spark/target/collab-spec/ResolutionMappingProjectionSpec/
- 107 under modules/spark/target/collab-spec/TeProjResolutionMappingProjectionSpec/

There are none anywhere else. An earlier `find / -xdev` attempt returned nothing because `-xdev` skipped the /home mount on this host, so I did not use that result.

**The probe writes text only.** Confirmed: g1-proj/ holds only `.txt`/`.md` files, `logs/`, and an empty `spark-local/`. There is no manifest. The probe never calls `CollabGraph.build` or `CollabOutputs.write`; its report says `graph.build=NOT CALLED`.

## 3. Feature tests (modules/spark/src/test/.../ResolutionMappingProjectionSpec.scala)

New tests:
- **SP-PROJ-2 R3, read side.** The block records export A, equal to `inputs`. These 11 tampers are each MALFORMED: export run or sha changed; export run null or a number; export run or sha removed; block removed or null; `inputs.exportRunId` changed or removed; `inputs.manifestSha256` null. Two controls verify: the untouched copy, and a consistent change of both records (a stated LIMIT).
- **SP-PROJ-2 R3, write side.** Projected on export A, then built on:
  - another export run;
  - another manifest sha;
  - an input with no identity.

  Each is MAPPING_PROJECTION_INVALID with nothing written; the graph build itself passes. `mapping.rows` of 15, or absent, is refused. The pure rule gives None for 16, a problem for 15, and a problem for None. Control: the rebuilt result with its own counts publishes COMPLETE and verifies.
- **SP-PROJ-2 R1.** 13 tampers are each MALFORMED: an exclusion moved to CROSSREF with the sum kept; the type renamed; `excludedSources` emptied; the declared type renamed; a source listed twice; a source without a type; a type that is not a string; an entry that is not an object; not an array; removed; `excludedBySourceType` emptied, with or without re-summed counts; a negative count. Two controls verify: zero exclusions of the declared type, and (a stated LIMIT) no declared source and no exclusion.
- **SP-PROJ-2 R2.** 7 cases with the block kept are each MALFORMED: relabelled v1; v1 with an error of 5; v1 with a null block; v0; v3; a non-string revision; the revision removed. 5 cases without the block VERIFY, pinned so that a future CR-6 F3 change is visible: v1, v0, unknown, non-string, absent. v2 without the block is MALFORMED.
- **SP-PROJ-2 R4, cache release.** Projection over input whose mentions throw on the executors. The planted message is in the thrown cause chain, and the persistent-RDD set returns to its prior state. A sensitivity control in the same test shows that an opened source does persist a cache. The same run projects normally afterwards.
- **SP-PROJ-2 R4, `releasingOnThrow`.** It rethrows the same instance and releases once. A failing release is attached as suppressed, and the original propagates. With no throw, there is no release.

Existing pure `publishingProblem` assertions were updated to the new signature, with the same expectations.

**Mutation check (log 19).** I reverted R1 (three checks), R3 read, R3 write, R2, R4's wrapper, and R4's release call in place. The result was exit 1 with 8 of 8 targeted tests failing: all 6 new SP-PROJ-2 tests plus P-19 and P-20. The sources were restored, and `sha256sum -c` reported OK for all three. Log 18 is a first attempt whose mutation did not compile (`try ()`), so no test ran; it was restored OK the same way.

## 4. Commands and exit codes (JDK 17, one sbt process at a time)

| Log | Command | Exit | Result |
|---|---|---|---|
| 13 | `sha256sum -c 20-sp-proj-files.sha256` | 1 | 15/16 OK; the one FAILED was TeG1, as record 24 explains |
| 14 | scalafmtOnly (3 main files, spec); `checkScalaBoundary`; `sparkAnalytics/Test/compile` | 1 | compile error in my new test (`import spark.implicits._` on a def) |
| 15 | Test/scalafmtOnly spec; `checkScalaBoundary`; `sparkAnalytics/Test/compile` | 0 | |
| 16 | `testOnly ResolutionMappingProjectionSpec TeProjResolutionMappingProjectionSpec` | 0 | 39 succeeded, 0 failed |
| 18 | mutation attempt 1 | 1 | mutation did not compile; sources restored OK |
| 19 | mutation `testOnly … -- -z SP-PROJ-2 -z DEFECT-PROBE` | 1 (expected) | 0 succeeded, 8 failed; restored OK |
| 20 | **GATE** (below) | **0** | |
| 21 | probe b2 and 4e, two `Test/runMain`, new `--out` names | 0 | |
| 17, 22 | input tree digests, before and after | n/a | identical |

GATE command, verbatim:

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.*" "sparkAnalytics/scalafmtCheckAll"
```

It ran on the final bytes: the 20-gate.log.start pins re-checked OK after the gate.

TEST RESULTS (log 20):
- checkScalaBoundary: clean.
- Test/compile: success.
- testOnly: Suites completed 25, aborted 0. Tests 387 succeeded, 0 failed, 3 canceled, 0 ignored. "All tests passed." Run time 47 min 36 s.
- scalafmtCheckAll: success.
- P-19: an exclusion moved to an undeclared type -> VERIFY_MANIFEST_MALFORMED; excludedSources emptied -> VERIFY_MANIFEST_MALFORMED.
- P-20: relabelled v1 with the block kept -> VERIFY_MANIFEST_MALFORMED; the same with an error recorded -> VERIFY_MANIFEST_MALFORMED.

Per suite (pass/fail/cancel):

| Suite | Pass | Fail | Cancel |
|---|---|---|---|
| ResolutionMappingProjectionSpec | 19 | 0 | 0 |
| TeProjResolutionMappingProjectionSpec | 20 | 0 | 0 |
| ResolutionMappingSourceSpec | 27 | 0 | 0 |
| TeG1ResolutionMappingSpec | 18 | 0 | 0 |
| ResolutionReaderSpec | 53 | 0 | 0 |
| ResolutionAcceptanceSpec | 16 | 0 | 0 |
| ResolutionReaderFifoSpec | 15 | 0 | 0 |
| KnownGraphSpec | 27 | 0 | 0 |
| UncertaintySpec | 26 | 0 | 0 |
| InputIntegritySpec | 19 | 0 | 0 |
| ReaderHardeningSpec | 17 | 0 | 0 |
| MappingContentSpec | 14 | 0 | 0 |
| S2EndToEndSpec | 8 | 0 | 0 |
| FailClosedSpec | 8 | 0 | 0 |
| ProvenanceRulesSpec | 6 | 0 | 0 |
| CollabGraphJobSpec | 5 | 0 | 0 |
| CommunityReproducibilitySpec | 4 | 0 | 0 |
| RealInputGateSpec | 4 | 0 | 0 |
| AqeOnSpec | 2 | 0 | 0 |
| NoCollectSpec | 1 | 0 | 0 |
| Te1CoreFixtureSpec | 33 | 0 | 0 |
| Te1MappingContentSpec | 13 | 0 | 2 |
| Te1ReaderContractSpec | 13 | 0 | 1 |
| Te1NewGraphsSpec | 11 | 0 | 0 |
| Te1AdversarialInputSpec | 8 | 0 | 0 |

The 3 cancellations are the same `assume()` guards for absent local historical runs that TE-PROJ-1 reported: (7a), (7b), and the Run A/B contract.

## 5. Cohort probe (real artifacts, read and validate only, final bytes)

The command is log 11's, with only `--out` changed to probe-b2-sp-proj-2.txt and probe-4e-sp-proj-2.txt. Both new reports are byte-identical to SP-PROJ-1's probe-b2.txt and probe-4e.txt (same SHA-256). This is expected: no projection semantics changed, and the probe writes no manifest, so R1 to R3 are not on its path. The `export=` line shows what R3 now records and checks for the production CLI path, which passes the same input to both steps. In both runs:
- `mode=READ_AND_VALIDATE_ONLY`; the J09 reader and the J11 adapter returned RIGHT; binding MATCH.
- `graph.build=NOT CALLED`; no authorization was passed.
- Inputs unchanged: logs 17 and 22 are identical (sha256 73f7543a…12e8, the same as SP-PROJ-1's logs 06 and 12).

**B2.** Result: PROJECTED (dblp-source-projection-v0).
- dblpSource: DBLP_EXTRACT DBLP run-5ab20000000000000000000000000d01 / 2026-10-03.
- excludedSources: SOURCE_NORMALIZE OPENALEX run-5ab20000000000000000000000000d02 / openalex-venue-year-2026-11-11.
- export: run-6e09000000000000000000000000b201, manifest sha256:7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534.
- Counts:
  - totalRows 20475; excludedRows 20161 (OPENALEX=20161); inScopeDblpRows 314; matchedRows 314; exportMentions 314; exportMentionsWithInScopeRows 314.
  - projectedByStatus: ACCEPTED 115, CONFLICT 6, REJECTED 16, UNCOVERED 100, UNRESOLVED 77.
  - errorRows 0 (source 0, coverage 0); missingExportMentions 0.
- Errors, all 0: SOURCE_REF_COUNT_INVALID, SOURCE_TYPE_UNDECLARED, NON_DBLP_SNAPSHOT_UNDECLARED, DBLP_SNAPSHOT_NOT_BOUND, NON_DBLP_ROW_IN_EXPORT, DUPLICATE_DBLP_MAPPING, UNEXPECTED_DBLP_MENTION, DBLP_WORK_MISMATCH, MISSING_DBLP_MAPPING.
- Reconciliation: 6 of 6 PASS. reconciles=true, hasErrors=false.
- Independent recount: projection.rows.count 314, distinct mentionIds 314.

**4e.** Result: PROJECTED.
- dblpSource: DBLP_EXTRACT DBLP run-4e000000000000000000000000000d01 / 2026-10-03.
- excludedSources: SOURCE_NORMALIZE OPENALEX run-4e000000000000000000000000000d02 / api-pilot-2026-11-02.
- export: run-6e090000000000000000000000004e01, manifest sha256:1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256.
- Counts:
  - totalRows 44; excludedRows 19 (OPENALEX=19); inScopeDblpRows 25; matchedRows 25; exportMentions 25; exportMentionsWithInScopeRows 25.
  - projectedByStatus: ACCEPTED 12, CONFLICT 0, REJECTED 0, UNCOVERED 6, UNRESOLVED 7.
  - errorRows 0; missingExportMentions 0.
- Errors: all 9 categories 0.
- Reconciliation: 6 of 6 PASS. reconciles=true, hasErrors=false.
- Independent recount: projection.rows.count 25, distinct 25.

INVARIANT RESULTS: in both cohorts the following hold, with every error category at 0:
- totalRows = excludedRows + inScopeDblpRows + sourceErrorRows;
- inScopeDblpRows = matchedRows + coverageErrorRows;
- exportMentions = MISSING + exportMentionsWithInScopeRows;
- matchedRows <= exportMentionsWithInScopeRows;
- sum(projectedByStatus) = matchedRows;
- matchedRows = exportMentions = inScopeDblpRows.

VALIDATION RESULTS:
- P-19 and P-20 pass without edits to tests/**.
- Mutation detection is 8 of 8.
- The full focused gate exits 0.
- Probe outputs are identical to SP-PROJ-1; inputs are byte-identical before and after.

ASSUMPTIONS:
- The export identity may be null on both sides (FLAT_SYNTHETIC). Requiring it to be non-null would break the SYNTHETIC v2 tests P-12 and P-17, and it was not ordered.
- `inputs.exportRunId` and `inputs.manifestSha256` must be present, as a string or null, in a v2 manifest. The writer always writes both.
- A repeated source type in `excludedSources` is malformed, as my reading of "exactly".
- R2 checks key presence, so `projection: null` under v1 is refused too.

RISKS:
- The checks are internal consistency only, and the manifest is unsigned. A rewrite that keeps every relation is not detected; two tests pin this as a stated LIMIT.
- Two inputs without an export identity (both null) are not told apart at write.
- `ruleStatus`, `ruleText`, and the `role`/`runId`/`snapshot` fields of `excludedSources` are not checked. Nothing reopens the export or the J11 run.
- CR-6 F3 is still open: unknown, absent, or non-string revisions without a projection key still verify under no revision rule.
- `inspectMappingContent` does not apply the R2 rule. It never applied projection rules.
- v2 manifests written before this change (test temp dirs only) no longer verify.
- `diagnose` still runs about 20 count jobs (CR-PROJ-1 risk), unchanged.
- The focused gate takes 47.6 min on this host.

MANUAL ACTION REQUIRED:
- The orchestrator re-pins the 4 files above in the successor inventory, runs `code-reviewer`, and runs the final `sbt check`. No `sbt check`, full `sparkAnalytics/test`, graph build, graph CLI, or real-input authorization was run here.
- Ledger: CR-PROJ-1 finding 1 (general case) stays open with CR-6 F3.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: `code-reviewer` review of the SP-PROJ-2 delta, then the orchestrator's `sbt check`.
