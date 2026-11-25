# TE-PROJ-1 report (test-engineer, orchestrator record 21)

STATUS: FAILED (gate exit 1: 2 failing tests, kept on purpose because they expose production defects; every other test passed)
OWNER: test-engineer
WORK ORDER: TE-PROJ-1, docs/agent-runs/phase-06/integration-01/21-te-proj-order.txt (owner authorization record 17 section 4)

SCALA BOUNDARY: sparkAnalytics, Scala 2.12, core212 and modules/spark classes only. No Scala 3 or core artifact. Test sources only, under tests/adversarial/spark/src/test/**.

FILES CREATED:
- tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeProjResolutionMappingProjectionSpec.scala, sha256 4204dd513629dcfd3fdb7ab3a84de63a7f984ebf6e15c1386e7c6e89abf59ef5
- tests/target/phase06-int/te-proj/te-proj-report.md (this report) and docs/agent-runs/phase-06/integration-01/logs/te-proj/01-test-compile.log, 02-iter-g1.log, 10-gate.log, 11-scalafmtCheckAll.log

FILES MODIFIED:
- tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeG1ResolutionMappingSpec.scala: pinned c2cd478c...c09c in records 13 and 20, now 2361a7815b98789da277512af27736c011f2fa190f5a3bd1d605a769377725be. Because of this, `sha256sum -c 20-sp-proj-files.sha256` gives 15 of 16 OK, and the one FAILED line is this intended change.
  - Header (CR-G1-2 NIT 2): it now names all three private[spark] members that the package placement is used for, `ResolutionReader.openWith`, `ResolutionReader.ReaderBounds` and `ResolutionMappingSource.fromReader`, plus a TE-PROJ-1 note.
  - G1-17: the run that binds to S2 but does not cover it now expects MAPPING_PROJECTION_REFUSED, exit 3, nothing written, with detail prefix `dblp-source-projection-v0 refused: `, `DBLP_SNAPSHOT_NOT_BOUND=11`, `MISSING_DBLP_MAPPING=25` and `excludedRows=0`. A new SYNTHETIC run covers the tracked S2 export exactly: one DBLP line for each of the 25 S2 mentions, under snapshot 2026-10-03, with DBLP_EXTRACT run-...4a020d01. It keeps the G4 case: FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED, exit 3, nothing written, no authorization passed. Helper `s2CoveringFiles` and literal `ProjectionRefused` were added, and the title was updated. The reader, binding and usage cases are unchanged.
- No production file was edited. modules/spark/** was not written. The other 15 pinned files are OK against record 20.

COMMANDS RUN (JDK 17, one sbt process at a time, logs under tests/target/phase06-int/te-proj/logs/):
1. `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/compile"` (first attempt: compile error in my own file, fixed; rerun exit 0)
2. Iteration: `"sparkAnalytics/testOnly scholarchain.spark.adversarial.g1.*"` gave 36 passed and 1 failed, the first form of the defect probe, later split into P-19 and P-20.
3. GATE: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.* scholarchain.spark.collab.ResolutionMappingProjectionSpec scholarchain.spark.collab.ResolutionMappingSourceSpec" "sparkAnalytics/scalafmtCheckAll"` exited 1. Test/compile succeeded. testOnly failed with TestsFailedException. sbt therefore did not run the third command.
4. `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/scalafmtCheckAll"` ran separately and exited 0 ([success]).
5. sha256sum on my files, and `sha256sum -c` of record 20 (15 of 16 OK, explained above).
- Not run: `sbt check` and the full `sparkAnalytics/test`, both forbidden by the order. The Stop hook verify-tests-ran asked for `sbt check` because the marker predates the spark-engineer delta. I declined. Per the order, the orchestrator runs the final check.

TEST RESULTS (gate, 10-gate.log): Suites completed 9, aborted 0. Tests: 154 succeeded, 2 failed, 3 canceled, 0 ignored, 0 pending.
| Spec | pass | fail | cancel |
|---|---|---|---|
| TeG1ResolutionMappingSpec | 18 | 0 | 0 |
| TeProjResolutionMappingProjectionSpec | 18 | 2 | 0 |
| Te1CoreFixtureSpec | 33 | 0 | 0 |
| Te1MappingContentSpec | 13 | 0 | 2 |
| Te1ReaderContractSpec | 13 | 0 | 1 |
| Te1NewGraphsSpec | 11 | 0 | 0 |
| Te1AdversarialInputSpec | 8 | 0 | 0 |
| ResolutionMappingProjectionSpec (spark-engineer) | 13 | 0 | 0 |
| ResolutionMappingSourceSpec (spark-engineer) | 27 | 0 | 0 |

The 3 cancellations come from assume() guards on local historical runs that are absent: (7a) "local runs absent", (7b) "run 60690 absent" and the Run A/B contract "no local run pair A/B is present". They were canceled the same way before this order, and no test of mine is among them.

TeProjResolutionMappingProjectionSpec tests (owner list, record 17 section 4):
- P-01 valid mixed-source run (3 files, one OpenAlex-only): rows are exactly the 11 export rows. Diagnostics: total 14, OPENALEX excluded 3, inScope 11, matched 11, exportMentions 11, statuses ACCEPTED 7, CONFLICT 1, REJECTED 1, UNCOVERED 1, UNRESOLVED 1, all 9 errors 0, reconciles. The scope comes from DBLP_EXTRACT and SOURCE_NORMALIZE. Provenance equals the unprojected provenance plus the projection, and the unprojected source keeps 14 rows. PASS.
- P-02 verification precedes projection: each defect sits only in the OpenAlex-only file: ACCEPTED without a researcher, an unknown source-type wire value, a lower-case resolution, a truncated line, a same-length byte change (WRONG_HASH), an unlisted OpenAlex-only file (UNLISTED_FILE), and a deleted listed file (MISSING_FILE). Every case is MAPPING_SOURCE_REFUSED with the reader code, never a projection result, also through ProductionResolver, and no cache is left behind. PASS.
- P-03 invalid out-of-scope input through the CLI: reader refusal, exit 3, nothing written. PASS.
- P-04 incorrect extraction run or snapshot: wrong export run, wrong export snapshot, composite snapshot, OpenAlex snapshot or OpenAlex run; DBLP_EXTRACT naming another run or snapshot; `project` on an unbound source repeating the check; SOURCE_NORMALIZE naming the export. All are MAPPING_NOT_BOUND. PASS.
- P-05 DBLP rows under a wrong snapshot (all rows, the J11 composite, the OpenAlex upstream snapshot) are DBLP_SNAPSHOT_NOT_BOUND plus MISSING. They are never counted in scope or as excluded. PASS.
- P-06 DBLP rows absent from the export: an export subset gives UNEXPECTED=2; a work outside the export and a new mention on an export work give UNEXPECTED=2; a mention under another work, inside or outside the export, gives DBLP_WORK_MISMATCH=1. PASS.
- P-07 missing mappings: one missing gives MISSING=1; an export superset gives MISSING=2; an OpenAlex-only run gives MISSING=11. PASS.
- P-08 J11's own researcher IDs are kept: two mentions of one name get two IDs, and OpenAlex rows reuse some of them. No merge and no recompute happen. Two null resolutions give UNCOVERED=2 with no researcher, and the other statuses are unchanged. PASS.
- P-09 all nine categories at once: exact counts RefCount 2, TypeUndeclared 1, NonDblpSnap 1, DblpSnap 1, NonDblpInExport 2, Duplicate 2, Unexpected 1, WorkMismatch 1, Missing 1. Excluded 2 (OPENALEX only), total 21, inScope 12, matched 8, source errors 7, coverage errors 4. The detail lists all nine. No mapping is returned and no cache is left, also through ProductionResolver. PASS.
- P-10 fourteen single-category cases: zero sources with a pointer, two DBLP sources, DBLP plus OPENALEX sources, OPENALEX with the DBLP or composite snapshot, ARXIV, SCHOLARCHAIN_DERIVED, a DBLP row under the OpenAlex snapshot, OPENALEX naming a J09 mention or work or replacing a DBLP row, and three duplicate forms. In each case the legitimate exclusion count stays exactly 1. PASS.
- P-11 sourceClassOf table, including case sensitivity and ORCID; equal upstream snapshots, decided by source type alone, end to end; scopeOf needs exactly one DBLP_EXTRACT and exactly one SOURCE_NORMALIZE. PASS.
- P-12 a v2 manifest records the rule, its status, the text, dblpSource, excludedSources, counts, excludedBySourceType, all 9 errors at 0, all 5 statuses and the reconciliation, and mapping.rows=11. readVerified gives Right, and the binding is NOT_APPLICABLE. PASS.
- P-13 an unprojected RESOLUTION run and a fixture run publish v1 with no projection key and verify; a v0 relabelling verifies. PASS.
- P-14 21 tampers of a v2 manifest (block removed or null, rule, each count, errors, statuses, dblpSource, reconciliation, string and negative counts, mapping.rows, kind) are each VERIFY_MANIFEST_MALFORMED, and the untouched control verifies. PASS.
- P-15 the write-time publishing rule: errors recorded, not reconciled, unknown rule, DBLP source not the binding, or a projection on a FIXTURE mapping each give MAPPING_PROJECTION_INVALID with nothing written. PASS.
- P-16 graph-side checks on a projected mapping are not weakened: MAPPING_ROW_MISMATCH, MAPPING_COVERAGE_MISMATCH, MAPPING_NOT_BOUND, and G4 on SYNTHETIC and J09-classed input. The unprojected mixed source is still MAPPING_ROW_MISMATCH. ProductionResolver projects and its build is G4. PASS.
- P-17 the CLI on SYNTHETIC input: projection refusal exit 3 and G4 exit 3, nothing written, cache released. The authorized SYNTHETIC run exits 0 with a v2 manifest that verifies. This also addresses CR-G1-2 INFO 3, an end-to-end success path. PASS.
- P-18 the projection restores the caller's three SQL settings on success and on refusal. PASS.
- P-19 DEFECT-PROBE: FAIL, kept.
- P-20 DEFECT-PROBE: FAIL, kept.

DEFECTS FOUND (owner: spark-engineer, CollabOutputs.readVerified / ResolutionMappingProjection.manifestProblem; failing tests kept):
1. P-19, TeProjResolutionMappingProjectionSpec.scala:1205. A v2 manifest whose exclusions contradict its own declared sources still verifies. Two sum-preserving tampers of a published v2 manifest both returned VERIFIED:
   - (a) excludedBySourceType OPENALEX 3 changed to OPENALEX 2 plus CROSSREF 1. CROSSREF is not a declared source, so under the rule this manifest records, that row would be SOURCE_TYPE_UNDECLARED, an error, yet errors are all 0.
   - (b) excludedSources emptied while excludedRows stays 3.
   The published record then counts something as an exclusion that the rule calls an error, against the owner order's "Do not count these as legitimate OpenAlex exclusions". manifestProblem checks the sums but never checks that the keys of excludedBySourceType equal the source types in excludedSources.
2. P-20, TeProjResolutionMappingProjectionSpec.scala:1227. Downgrading v2 to v1 bypasses the projection rule. Relabelling a v2 manifest `collab-graph-run-manifest-v1` while keeping inputs.mapping.projection verifies, even with a non-zero error count (MISSING_DBLP_MAPPING=5) that v2 would refuse. The writer never emits a projection under v1 (revisionOf), so a v1 manifest that carries one is malformed. As things stand, a reader of that run receives an unchecked projection record.
   Severity: moderate. These are tamper-detection gaps in the local DRAFT v2 rule (G5 open). They do not affect the projection result itself or the graph gates. If the owner prefers to accept them as limitations, the test-engineer would need a work order to re-scope P-19 and P-20. I did not weaken them.

VALIDATION RESULTS:
- Projection semantics (owner order 2 A-D): every behavior I tested matched my independent expectations. The reader runs before the projection; errors are never exclusions; canonical IDs and statuses are preserved; null resolution becomes UNCOVERED; the diagnostics reconcile in every case, checked by my own equations as well as the implementation's.
- scalafmtCheckAll: exit 0.
- Record 13 pinned file (TeG1) changed as ordered; the other 15 record-20 pins are OK.

ASSUMPTIONS:
- The S2 export is a tracked test resource (GraphExportReaderSpec.S2), not a cohort artifact. Its mention IDs were read through the production export reader only to write SYNTHETIC J11 lines, and no authorization was passed on it.
- The SYNTHETIC J11 runs state the accepted policy SHA-256 and REAL_SAMPLE_DERIVED, following the TE-G1 practice (CR-G1-2 INFO 5), so the production reader opens them. Every build that passes the authorization uses SYNTHETIC TE-1 input.
- I did not read record 20 (the implementer's report) or spark-engineer's ResolutionMappingProjectionSpec.

RISKS:
- Two v2 tamper gaps remain (defects 1 and 2). More generally, readVerified checks only the internal consistency of the manifest, with no manifest digest, so a fully consistent false rewrite of all counts cannot be detected. ruleText and ruleStatus are not checked.
- A v0 manifest carrying a projection block is accepted under the historical v0 rules. I did not assert on this because v0 is frozen. The downgrade path is the same as in defect 2.
- `scopeOf` failure (MAPPING_UPSTREAM_INVALID from `project`) can only be reached in memory, because the codec admits each role exactly once. It is tested only at the scopeOf level.
- The projection does not compare J11 position or year with J09. That is outside the rule as specified.
- Runtime: the gate testOnly took 779 s on a shared host, where another worktree's sbt check was running at the start.

MANUAL ACTION REQUIRED:
- Route defects 1 and 2 to spark-engineer, or have the owner accept them as limitations.
- The orchestrator runs the final sbt check after the delta is frozen.
- Re-pin TeG1ResolutionMappingSpec.scala at 2361a781...25be and add TeProjResolutionMappingProjectionSpec.scala at 4204dd51...9ef5 in the successor inventory.

BLOCKED-ON OWNER: spark-engineer (defects 1 and 2)
BLOCKED-ON EVIDENCE: tests/target/phase06-int/te-proj/logs/10-gate.log lines 182-187 (P-19 and P-20 got VERIFIED where VERIFY_MANIFEST_MALFORMED was expected)
NEXT GATE: spark-engineer repair or owner disposition of P-19 and P-20, then rerun of this focused gate, code-reviewer review, and the orchestrator's sbt check


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `logs/01-test-compile.log` -> `docs/agent-runs/phase-06/integration-01/logs/te-proj/01-test-compile.log`
