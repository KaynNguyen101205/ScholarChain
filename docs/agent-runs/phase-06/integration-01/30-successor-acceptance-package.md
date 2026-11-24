# Record 30: successor acceptance package, G1 mapping projection (orchestrator)

**Status:** prepared for owner acceptance under the record 17 order. This record accepts nothing. Nothing is staged, committed or pushed.

**Base:** HEAD `4519e2103c04c09c2bab0478020fadfc0e095679` on `phase-06-integration-local`, in `~/ScholarChain-phase06-integration`.

## 1. Predecessor (record 13) preserved

| Item | SHA-256 | State |
|---|---|---|
| `13-g1-final-files.sha256` | `2b54a19335e6cc9cb452481d96b06e72482c356754ca2dc770e8faeac34663d3` | Byte-identical; not edited |
| `13-g1-final.diff` | `fc6e00e57e9225f7648ab3557f223a3140be02ca349a53d57ca190fe3d2a6f37` | Byte-identical; not edited |
| `17-predecessor-r13-sources.tar` | `df51f26e2612076855a4d649a2e4b0dad356d492f64af74f42ad04057f4f7e58` | Deterministic tar of the 13 reviewed files. Extracted and verified 13/13 against record 13 (record 18). |

- The record-13 predecessor was gated by `sbt check` EXIT 0 (record 16, log `logs/14-sbt-check.log`). That log is historical evidence for the predecessor bytes only. It is not a result for the successor bytes.

## 2. Successor inventory (fresh)

- **Inventory file:** `27-final-files.sha256` (SHA-256 `db0dbad29632b3675965f8e46a7fa5eb84a4bd9870ac07a24a6efceca3374b9d`).
- **Verified:** 17 of 17 OK after the final review and after the final check.
- **HEAD-relative diff:** `27-final-delta-vs-head.diff` (SHA-256 `1c79e73d5f456daf5a9d15ffdcdc64d9b3bc609cd92e0bb76d7c164d2c648781`). It covers every file in full, including `CollabOutputs.scala`, which resolves CR-PROJ-1 NIT 4.
- **Status relative to record 13:** NEW means new to the inventory.

| Status vs record 13 | Path | Owner |
|---|---|---|
| NEW (modified vs HEAD) | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala` | spark-engineer |
| NEW (added) | `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingProjection.scala` | spark-engineer |
| NEW (added) | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingProjectionSpec.scala` | spark-engineer |
| NEW (added) | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeProjResolutionMappingProjectionSpec.scala` | test-engineer |
| CHANGED | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala` | spark-engineer |
| CHANGED | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala` | spark-engineer |
| CHANGED | `modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala` | spark-engineer |
| CHANGED | `modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala` | spark-engineer |
| CHANGED | `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala` | spark-engineer |
| CHANGED | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingCohortProbe.scala` | spark-engineer |
| CHANGED | `modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala` | spark-engineer |
| CHANGED | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeG1ResolutionMappingSpec.scala` | test-engineer |
| UNCHANGED | `modules/spark/src/test/scala/scholarchain/spark/ResolutionRunFixture.scala` | spark-engineer |
| UNCHANGED | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphJobSpec.scala` | spark-engineer |
| UNCHANGED | `modules/spark/src/test/scala/scholarchain/spark/collab/MappingContentSpec.scala` | spark-engineer |
| UNCHANGED | `modules/spark/src/test/scala/scholarchain/spark/collab/RealInputGateSpec.scala` | spark-engineer |
| UNCHANGED | `tests/adversarial/spark/src/test/scala/scholarchain/adversarial/spark/collab/Te1MappingContentSpec.scala` | test-engineer |

- **Counts:** 4 new to the inventory, 8 changed, 5 unchanged. That is 17 files: 14 under `modules/spark/**` and 3 under `tests/**`.
- **Not touched:** `modules/core`, the build files, `modules/hadoop` source, `CollabGraph.scala` and any shared contract.
- **Scala boundary:** `sparkAnalytics` only (Scala 2.12, `core212`). `checkScalaBoundary` was clean.

## 3. Projection rule (`dblp-source-projection-v0`, Spark-local DRAFT)

The sequence, as the owner ordered (A → D):

**A. The reader validates everything first.**
- A projection can start only from a `ResolutionMappingSource`, whose constructor is private and which is built from `ResolutionReader.ValidatedResolution`. That means all six artifacts and every listed file were size- and hash-checked and decoded.
- Nothing is filtered before the reader returns Right.
- An invalid OPENALEX line or file is still a reader refusal (RECORD_DECODE_FAILED, WRONG_SIZE or WRONG_HASH, UNLISTED_FILE, missing file).

**B. Source from the accepted schema.**
- The source is `authorship-v1` `provenance.sources`: `SourceRef.sourceType`, a closed `SourceType` enum, together with `SourceRef.snapshot`.
- Policy `researcher-resolution-v1` §7.6, A.10 and X-7 say an authorship line cites exactly one source entry: DBLP for the J01 (DBLP_EXTRACT) mention, OPENALEX for the J02 (SOURCE_NORMALIZE) mention.
- No ID prefix is read.
- The completion must declare exactly one DBLP_EXTRACT upstream (paired with DBLP) and one SOURCE_NORMALIZE upstream (paired with OPENALEX). Otherwise the result is MAPPING_UPSTREAM_INVALID.
- The DBLP_EXTRACT run and snapshot must equal the J09 manifest's `run.upstream`. Otherwise the result is MAPPING_NOT_BOUND, checked in the adapter and again, unchanged, in `CollabGraph.build`.
- The J11 run's own runId and composite snapshot are used only to open the run.

**C and D. Per-row classes.** Precedence is fixed, so the classes are disjoint:

| # | Condition | Class |
|---|---|---|
| 1 | Not exactly one SourceRef | SOURCE_REF_COUNT_INVALID (error) |
| 2 | DBLP with the DBLP_EXTRACT snapshot | In scope |
| 2 | DBLP with any other snapshot | DBLP_SNAPSHOT_NOT_BOUND (error) |
| 3 | OPENALEX with the SOURCE_NORMALIZE snapshot | Declared non-DBLP |
| 3 | OPENALEX with any other snapshot | NON_DBLP_SNAPSHOT_UNDECLARED (error) |
| 4 | Any other source type | SOURCE_TYPE_UNDECLARED (error) |
| 5 | Declared non-DBLP row whose mentionId or workId is in the J09 export | NON_DBLP_ROW_IN_EXPORT (error) |
| 5 | Declared non-DBLP row otherwise | EXCLUDED, counted by source type |
| 6 | In-scope rows sharing a mentionId | All DUPLICATE_DBLP_MAPPING (error) |
| 7 | In-scope row whose mention is not in J09 | UNEXPECTED_DBLP_MENTION (error) |
| 8 | In-scope row whose J09 mention has another workId | DBLP_WORK_MISMATCH (error) |
| 9 | Otherwise | MATCHED |
| — | J09 mention with no in-scope row | MISSING_DBLP_MAPPING (error) |

**Outcomes.**
- Any error, or a failed reconciliation, gives MAPPING_PROJECTION_REFUSED. The detail lists all 9 categories with their counts, no mapping is returned, and the reader cache is released, including when an exception is thrown.
- Error rows are never counted as exclusions.
- On success, the rows are the MATCHED rows with mentionId, workId and researcherId exactly as J11 wrote them, null resolution becomes UNCOVERED, other statuses are unchanged, and no identity component is recomputed.

**Graph side, unchanged.**
- `CollabGraph.build` is untouched: binding, MAPPING_ROW_MISMATCH, coverage, row validity, and G4 FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED.
- `ProductionResolver` now calls `openProjected`.
- `open` itself stays unfiltered.

**Diagnostics** (`ResolutionMappingProjection.Diagnostics`).
- The record holds driver-side counts only:
  - ruleVersion, scope, and export identity;
  - totalRows, excludedBySourceType, inScopeDblpRows, matchedRows;
  - exportMentions, exportMentionsWithInScopeRows;
  - projectedByStatus (5 statuses);
  - errors (9 categories).
- Reconciliation:
  - total = excluded + inScope + sourceErrorRows;
  - inScope = matched + coverageErrorRows;
  - exportMentions = missing + withInScope;
  - matched ≤ withInScope;
  - Σstatus = matched;
  - with no error, matched = exportMentions = inScope.
- Rendering is deterministic and in fixed order.
- New refusal codes: MAPPING_PROJECTION_REFUSED and MAPPING_PROJECTION_INVALID. Earlier G1 codes: MAPPING_SOURCE_REFUSED and MAPPING_UPSTREAM_INVALID.

## 4. Manifest: local DRAFT revision and compatibility

**`collab-graph-run-manifest-v2`** is a Spark-local DRAFT. No shared-contract acceptance is claimed (G5 is open).
- **Fields:** v1 plus `inputs.mapping.projection`, which holds:
  - rule, ruleStatus, ruleText;
  - dblpSource and excludedSources;
  - export {exportRunId, manifestSha256};
  - counts, excludedBySourceType, projectedByStatus, errors (9);
  - reconciliation entries.

**Writer.**
- It writes v2 only for a projected mapping. Every other run is written as v1, byte-identical to before.
- `publishingProblem` refuses with MAPPING_PROJECTION_INVALID before anything is written when:
  - the projection is not on a RESOLUTION_RUN mapping;
  - there are errors, or reconciliation fails;
  - the binding mismatches;
  - the export identity differs from the build input;
  - matchedRows ≠ `mapping.rows`, or the count is missing.

**`readVerified`.**
- v0 and v1 without the projection block verify under their unchanged rules.
- v2 needs the block and gets the full rule: the binding, the export identity against `inputs`, 9 zero error categories and 5 statuses, the sums, the excluded-source keyset equal to the declared set (R1), `mapping.rows` = matched, and all reconciliation entries passed.
- A projection block under any revision other than v2 is refused as VERIFY_MANIFEST_MALFORMED (R2).

**Still accepted (stated, not fixed):**
- An unknown, non-string or absent revision without the block is accepted under no revision rule. This is CR-6 F3, which needs its own order.
- The manifest is unsigned, so a fully consistent rewrite is not detected (P-L1 below).
- `inspectMappingContent` reads v2 as v1 (NOT_APPLICABLE RESOLUTION_RUN).

**v2 field set changed during this order** (export block added in SP-PROJ-2).
- No v2 manifest exists outside the test temporary directories under `modules/spark/target/collab-spec/`.
- The cohort probe writes text reports only.

## 5. Tests: fixture versus real-artifact probes

### Fixture tests (SYNTHETIC only; no cohort artifact read; authorization passed only on SYNTHETIC input)

- `ResolutionMappingProjectionSpec`: 19 tests (spark-engineer). Mutation checks caught 4 of 4 mutations (SP-PROJ-1) and failed all 8 targeted tests (SP-PROJ-2).
- `TeProjResolutionMappingProjectionSpec`: 20 tests (test-engineer, independent). P-01 to P-20 cover the owner's §4 list: mixed source with verification first; reader refusal of out-of-scope defects; binding; coverage; UNEXPECTED and MISSING; null to UNCOVERED; IDs and statuses unchanged; diagnostics separating exclusions from all errors; v2, v1 and v0 manifests; 21 tamper cases; graph-side checks not weakened; CLI behaviour; session settings. P-19 and P-20 exposed two defects, both repaired in SP-PROJ-2 without editing the tests.
- `ResolutionMappingSourceSpec`: 27 tests. `TeG1ResolutionMappingSpec`: 18 tests. G1-17 now expects MAPPING_PROJECTION_REFUSED for a non-covering run, and G4 for a covering SYNTHETIC run.

### Real-artifact cohort probe (read and validate only)

- **No graph:** no `CollabGraph.build`, no graph CLI, no authorization.
- **Bytes:** final, per log `logs/g1-proj/21-probe.log`, EXIT 0.
- **Output files:** `logs/g1-proj/probe-b2-sp-proj-2.txt` (SHA-256 `96cd10e2…2469`) and `logs/g1-proj/probe-4e-sp-proj-2.txt` (`bd746e9b…f696`). Both are byte-identical to the SP-PROJ-1 probe outputs.
- **Inputs:** input digests were identical before and after (`73f7543a…12e8`).

| | B2 | 4e |
|---|---|---|
| J11 run (own identity) | `run-5a72800000000000000000000000b2c0` / `2026-10-03__openalex-venue-year-2026-11-11` | `run-5a728000000000000000000000004ec0` / `2026-10-03__api-pilot-2026-11-02` |
| DBLP_EXTRACT binding | `run-5ab20000000000000000000000000d01` / `2026-10-03`, MATCH | `run-4e000000000000000000000000000d01` / `2026-10-03`, MATCH |
| Declared excluded source | SOURCE_NORMALIZE OPENALEX `run-5ab2…0d02` / `openalex-venue-year-2026-11-11` | SOURCE_NORMALIZE OPENALEX `run-4e00…0d02` / `api-pilot-2026-11-02` |
| Reused J09 export | `run-6e09000000000000000000000000b201`, manifest `7878b4e7…2534` (re-verified) | `run-6e090000000000000000000000004e01`, manifest `1153418f…9256` (re-verified) |
| Total input mapping rows | 20475 | 44 |
| Out of scope, by source | OPENALEX 20161 | OPENALEX 19 |
| In-scope DBLP / matched to the export / export mentions | 314 / 314 / 314 | 25 / 25 / 25 |
| UNCOVERED in the projected set | 100 | 6 |
| Other projected statuses | ACCEPTED 115, CONFLICT 6, REJECTED 16, UNRESOLVED 77 | ACCEPTED 12, UNRESOLVED 7, CONFLICT 0, REJECTED 0 |
| Mismatch and refusal categories | All 9 = 0 | All 9 = 0 |
| Reconciliation | 20475 = 20161 + 314 + 0; 314 = 314 + 0; 314 = 0 + 314; Σstatus 314; 6/6 PASS | 44 = 19 + 25 + 0; 25 = 25 + 0; 25 = 0 + 25; Σstatus 25; 6/6 PASS |

- **Predecessor figures:** the record-05 probe showed 20475/44 total and 314/25 DBLP rows inside the export. The new run was not forced to match them; it agrees.
- **Scope of these numbers:** they are counts of validated input. They are not graph output, not R4, and not per-edge verification.

## 6. Commands, exit codes and cancellations (successor bytes)

All commands ran with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`, one sbt at a time.

| Step | Command and log | Exit and result |
|---|---|---|
| SP-PROJ-1 gate | `logs/g1-proj/05-gate.log` | EXIT 1: 358 passed, 1 failed (TeG1 G1-17, old expectation), 3 canceled. Superseded. |
| TE-PROJ-1 gate | `logs/te-proj/10-gate.log` | EXIT 1: 154 passed, 2 failed (P-19 and P-20, real defects), 3 canceled. Repaired. |
| SP-PROJ-2 focused gate | `checkScalaBoundary`, `sparkAnalytics/Test/compile`, `testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.*`, `sparkAnalytics/scalafmtCheckAll` (`logs/g1-proj/20-gate.log`) | **EXIT 0**: 387 passed, 0 failed, 3 canceled. Boundary clean. |
| SP-PROJ-2 probe | `sparkAnalytics/Test/runMain …ResolutionMappingCohortProbe` for B2 and 4e (`logs/g1-proj/21-probe.log`) | **EXIT 0** |
| **Final `sbt check`, once, on the frozen 17 files** | `sbt … check` (`logs/28-sbt-check.log`, SHA-256 `034b23abab369d96cfea3451c88d3c9e938b495293eaa44a4c1932180e13cd29`) | **EXIT 0** in 2933 s. Boundary clean. markTestRun: contractTests 2218, core 2808, core212 2808, entityResolution 160, hadoop 2402, sparkAnalytics 484, rag, services and storage 0. All Passed, 0 FAILED. Marker 2026-11-14T18:45:18Z. |

- **Canceled tests in the final check:** 3, all `assume()` guards for absent historical local runs: Te1MappingContentSpec (7a) and (7b), and the Run A/B contract case. The predecessor had the same three. None tests the new code.
- **Pins after the final check:** 17/17 OK. The checked bytes are the frozen inventory.

## 7. Reviews and findings

| Review | Verdict | Findings and disposition |
|---|---|---|
| CR-PROJ-1, production delta (record 23) | APPROVE | LOW 1: relabelled revision bypass. Narrow part repaired (R2); the general case is CR-6 F3. LOW 2: export identity and row count not bound. Repaired (R3). NIT 3: release on throw. Repaired (R4). NIT 4: diff form. Resolved by record 27. |
| TE-PROJ-1, independent tests (record 24) | 2 defects | P-19 (R1) and P-20 (R2) repaired. Tests unchanged. |
| CR-PROJ-2, final frozen delta (record 29) | APPROVE | P-L1, P-N1 and P-N2 are open (below). |

## 8. Open ledger (nothing silently closed)

| ID | Item | Owner |
|---|---|---|
| P-L1 (LOW) | A consistent two-field v2 rewrite that declares DBLP or CROSSREF as an excluded source still verifies. Optional fix: tie excludedSources and dblpSource to the rule's declared roles. | spark-engineer |
| P-N1 (NIT) | TeProj header lines 47-48 and the names of P-19 and P-20 ("DEFECT-PROBE") are stale. | test-engineer |
| P-N2 (NIT) | TeG1 header line 49 says "the one build" that passes G4 authorization; G1-16 also does. | test-engineer |
| CR-6 F3 | Unknown or absent manifest revisions are accepted, now including v2 relabels with the block removed. | spark-engineer (own order) |
| CR-6 F1, F2, F4–F7 | Unchanged from the Phase 6 SP-7 ledger (record 41, local-prep-01) | spark-engineer |
| Earlier G1 limits | The completion bytes and the J11 composite snapshot are not in the manifest. The outcome's completion SHA is not compared. Upstream runs are not reopened. Local POSIX only. | spark-engineer |
| Consult (advisory) | entity-resolution-engineer has not reviewed the source-discriminator reading (§7.6, A.10, X-7), the SOURCE_NORMALIZE↔OPENALEX pairing, or NON_DBLP_ROW_IN_EXPORT. The record-17 order did not require it. Under the ownership map, a consumer-side projection changes no resolution contract, so the consult is recommended, not blocking. | entity-resolution-engineer |
| Reader observation | The Scala 2.12 reader accepted two AUTHORSHIPS lines with one mentionId (policy §7.6 key uniqueness). The projection refuses this for DBLP rows; excluded duplicates are not checked. | spark-engineer and entity-resolution-engineer |
| Scale | `diagnose` runs about 20 count jobs. Revisit before production scale. | spark-engineer |
| Stale reference | The record-22 G2 command uses `--snapshot`, which is now `--resolution-snapshot`. Record 22 is not edited. | orchestrator (note) |
| Hadoop | No standalone `PublicationGate.openGraphExport` run on the J09 exports (record 16). | hadoop-engineer |

## 9. Remaining blockers

- **G4:** no accepted incomplete-work policy. Every RESOLUTION mapping, projected or not, is refused unless a human explicitly authorizes a narrow test.
- **Graph production:** needs G4, or that explicit authorization, plus G3 work identity (today `identity-v0`, DBLP workIds, no deduplication). The outputs are on the DRAFT v2 manifest with G5 open. The projection now removes the earlier MAPPING_ROW_MISMATCH blocker for both cohorts.
- **R4:** per-edge evidence verification (each edge's evidence IDs resolve, in the same bound run, to records naming the edge's endpoints and window) is neither implemented nor run. The bound inputs exist for both cohorts.

## 10. Preservation

| Item | State |
|---|---|
| `main` | `f8dc8b4`, unchanged |
| `origin/main` and `publication/phase5-sanitized` | `2304221`, unchanged |
| `phase-06-local-prep` | `49a5297`, unchanged |
| `~/ScholarChain` status fingerprint | `3fd8be4f…73a1`, unchanged |
| `~/ScholarChain-phase06` | HEAD `49a5297`; `git status --porcelain` empty |
| J11 completions, DBLP upstream trees and J09 exports | Hash-identical before and after the probes; not regenerated |

No staging, commit, push, merge, rebase, cleanup, acquisition, AWS, provider or spending.
